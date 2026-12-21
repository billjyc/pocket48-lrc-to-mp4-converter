package com.pockt48.lrc_to_cc_video.ui.taskcenter

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterAccountSession
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterReadModel
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterSnapshot
import com.pockt48.lrc_to_cc_video.domain.task.TaskFreshness
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceId
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * D3-04 任务中心只读 ViewModel（Review Fix P1-03）：
 * - 每次生成 UiState 前按当前完整账号作用域校验快照、每一行、错误与选择，旧账号数据不会进入中间发射；
 * - 账号变化时立即清理缓存 UiState 中的 AI 内容并保留独立设备级任务，重新订阅不会先重放旧账号数据；
 * - 仅在存在 UI 订阅时启动只读聚合订阅，退出任务中心后停止无意义读取；
 * - 不调用导出、上传、重试、恢复或 AI 同步等业务操作。
 */
@HiltViewModel
internal class TaskCenterViewModel @Inject constructor(
    private val readModel: TaskCenterReadModel,
    account: TaskCenterAccountSession,
) : ViewModel() {
    private data class SessionView(val state: AiSessionState, val epoch: Long)

    private val filter = MutableStateFlow(TaskCenterFilter.All)
    private val selection = MutableStateFlow<TaskKey?>(null)
    private val session = MutableStateFlow(SessionView(AiSessionState.LoggedOut, 0L))
    private val mutableUiState = MutableStateFlow(TaskCenterUiState())
    val uiState: StateFlow<TaskCenterUiState> = mutableUiState.asStateFlow()

    init {
        viewModelScope.launch {
            var previousScope: AiAccountScope? = null
            var seen = false
            var epoch = 0L
            account.state.collect { newSession ->
                val newScope = (newSession as? AiSessionState.Active)?.scope
                val scopeChanged = seen && (newSession !is AiSessionState.Active || newScope != previousScope)
                if (scopeChanged) {
                    val owner = selection.value?.owner
                    if (owner is TaskOwner.Ai) selection.value = null
                }
                // 仅在同一活动账号的重复会话通知中允许保留缓存 AI 数据；切换/过期/退出立即清除。
                val allowAiScope = if (seen && newSession is AiSessionState.Active && newScope == previousScope) {
                    newScope
                } else {
                    null
                }
                session.value = SessionView(newSession, ++epoch)
                // 在任何订阅者观察到旧缓存前立即净化 UiState，避免重新订阅重放旧账号内容。
                mutableUiState.value = sanitizeForSession(
                    cached = mutableUiState.value,
                    newSession = newSession,
                    allowAiScope = allowAiScope,
                    clearAiSelection = scopeChanged,
                )
                previousScope = newScope
                seen = true
            }
        }
        viewModelScope.launch {
            mutableUiState.subscriptionCount
                .map { it > 0 }
                .distinctUntilChanged()
                .collectLatest { active ->
                    if (!active) return@collectLatest
                    observeCenter().collect { mutableUiState.value = it }
                }
        }
    }

    private fun observeCenter(): Flow<TaskCenterUiState> = combine(
        readModel.observe(),
        session,
        filter,
        selection,
    ) { snapshot, view, activeFilter, selected ->
        val current = mutableUiState.value
        val placeholder = snapshot.loading && snapshot.rows.isEmpty()
        buildState(
            snapshot = snapshot,
            view = view,
            activeFilter = activeFilter,
            selected = selected,
            cachedDeviceRows = if (placeholder) {
                current.allRows.filter { it.key.owner is TaskOwner.Device }
            } else {
                emptyList()
            },
            cachedDeviceErrors = if (placeholder) {
                current.sourceErrors.filter { it.source in DEVICE_SOURCES }
            } else {
                emptyList()
            },
        )
    }

    private fun buildState(
        snapshot: TaskCenterSnapshot,
        view: SessionView,
        activeFilter: TaskCenterFilter,
        selected: TaskKey?,
        cachedDeviceRows: List<TaskRow>,
        cachedDeviceErrors: List<com.pockt48.lrc_to_cc_video.domain.task.TaskSourceFailure>,
    ): TaskCenterUiState {
        val activeScope = (view.state as? AiSessionState.Active)?.scope
        val snapshotMatchesScope = snapshot.aiScope == activeScope
        val placeholder = snapshot.loading && snapshot.rows.isEmpty()
        val acceptedRows = if (placeholder) {
            cachedDeviceRows
        } else {
            snapshot.rows.filter { row ->
                when (val owner = row.key.owner) {
                    TaskOwner.Device -> true
                    is TaskOwner.Ai -> activeScope != null && snapshotMatchesScope && owner.scope == activeScope
                }
            }
        }
        val ordered = TaskCenterRules.order(acceptedRows)
        val visible = TaskCenterRules.filter(ordered, activeFilter)
        val acceptedErrors = if (placeholder) {
            cachedDeviceErrors
        } else {
            snapshot.sourceErrors.filter { failure ->
                failure.source in DEVICE_SOURCES ||
                    (activeScope != null && snapshotMatchesScope && failure.source in AI_SOURCES)
            }
        }
        val offline = (if (snapshotMatchesScope) snapshot.offline else false) ||
            ordered.any { it.freshness == TaskFreshness.Offline }
        val loading = snapshot.loading || (view.state is AiSessionState.Active && !snapshotMatchesScope)
        val effectiveSelection = selected?.takeIf { key ->
            when (val owner = key.owner) {
                TaskOwner.Device -> true
                is TaskOwner.Ai -> activeScope != null && snapshotMatchesScope && owner.scope == activeScope
            }
        }
        val selectedTask = effectiveSelection?.let { key -> ordered.firstOrNull { it.key == key } }
        return TaskCenterUiState(
            filter = activeFilter,
            allRows = ordered,
            rows = visible,
            loading = loading,
            offline = offline,
            sourceErrors = acceptedErrors,
            account = accountUi(view.state),
            selectedKey = effectiveSelection,
            selectedTask = selectedTask,
            selectedMissing = effectiveSelection != null && selectedTask == null && !loading,
        )
    }

    private fun sanitizeForSession(
        cached: TaskCenterUiState,
        newSession: AiSessionState,
        allowAiScope: AiAccountScope?,
        clearAiSelection: Boolean,
    ): TaskCenterUiState {
        val keptAll = cached.allRows.filter { row ->
            when (val owner = row.key.owner) {
                TaskOwner.Device -> true
                is TaskOwner.Ai -> allowAiScope != null && owner.scope == allowAiScope
            }
        }
        val ordered = TaskCenterRules.order(keptAll)
        val visible = TaskCenterRules.filter(ordered, cached.filter)
        val keptErrors = cached.sourceErrors.filter { failure ->
            failure.source in DEVICE_SOURCES || (allowAiScope != null && failure.source in AI_SOURCES)
        }
        val keptSelection = cached.selectedKey?.takeIf { key ->
            when (val owner = key.owner) {
                TaskOwner.Device -> true
                is TaskOwner.Ai ->
                    !clearAiSelection && allowAiScope != null && owner.scope == allowAiScope
            }
        }
        val selectedTask = keptSelection?.let { key -> ordered.firstOrNull { it.key == key } }
        val loading = cached.loading || newSession is AiSessionState.Active
        return cached.copy(
            allRows = ordered,
            rows = visible,
            loading = loading,
            offline = if (allowAiScope == null) {
                ordered.any { it.freshness == TaskFreshness.Offline }
            } else {
                cached.offline
            },
            sourceErrors = keptErrors,
            account = accountUi(newSession),
            selectedKey = keptSelection,
            selectedTask = selectedTask,
            selectedMissing = keptSelection != null && selectedTask == null && !loading,
        )
    }

    private fun accountUi(session: AiSessionState): TaskCenterAccountUi = when (session) {
        is AiSessionState.Active -> TaskCenterAccountUi.Active
        is AiSessionState.Expired -> TaskCenterAccountUi.Expired
        AiSessionState.LoggedOut -> TaskCenterAccountUi.LoggedOut
    }

    fun onEvent(event: TaskCenterUiEvent) {
        when (event) {
            is TaskCenterUiEvent.SelectFilter -> filter.value = event.filter
            is TaskCenterUiEvent.OpenTask -> {
                val owner = event.key.owner
                if (owner is TaskOwner.Ai) {
                    val activeScope = (session.value.state as? AiSessionState.Active)?.scope
                    if (activeScope == null || activeScope != owner.scope) return
                }
                if (selection.value != event.key) selection.value = event.key
            }
            TaskCenterUiEvent.CloseTask -> selection.value = null
        }
    }

    private companion object {
        val DEVICE_SOURCES = setOf(
            TaskSourceId.ReplayDownloads,
            TaskSourceId.SingleExport,
            TaskSourceId.ProjectBatches,
        )
        val AI_SOURCES = setOf(
            TaskSourceId.AiTasks,
            TaskSourceId.AiClipExports,
        )
    }
}
