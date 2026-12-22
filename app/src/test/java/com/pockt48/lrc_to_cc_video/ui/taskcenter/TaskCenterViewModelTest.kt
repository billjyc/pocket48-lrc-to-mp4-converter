package com.pockt48.lrc_to_cc_video.ui.taskcenter

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.task.TaskAction
import com.pockt48.lrc_to_cc_video.domain.task.TaskBucket
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterAccountSession
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterReadModel
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterSession
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterSource
import com.pockt48.lrc_to_cc_video.domain.task.TaskFreshness
import com.pockt48.lrc_to_cc_video.domain.task.TaskKey
import com.pockt48.lrc_to_cc_video.domain.task.TaskKind
import com.pockt48.lrc_to_cc_video.domain.task.TaskOwner
import com.pockt48.lrc_to_cc_video.domain.task.TaskProgress
import com.pockt48.lrc_to_cc_video.domain.task.TaskReason
import com.pockt48.lrc_to_cc_video.domain.task.TaskRow
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceFailure
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceId
import com.pockt48.lrc_to_cc_video.domain.task.TaskSourceSlice
import com.pockt48.lrc_to_cc_video.domain.task.TaskStage
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TaskCenterViewModelTest {
    private val scopeA = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "alice")
    private val scopeB = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "bob")

    private class FakeSession(initial: AiAccountScope?) : TaskCenterSession {
        val flow = MutableStateFlow(initial)
        override val activeScope: Flow<AiAccountScope?> = flow
    }

    private class FakeAccount(initial: AiSessionState) : TaskCenterAccountSession {
        val flow = MutableStateFlow(initial)
        override val state: Flow<AiSessionState> = flow
    }

    private class FakeSource(
        override val id: TaskSourceId = TaskSourceId.SingleExport,
        private val loading: Boolean = false,
        private val failures: List<TaskSourceFailure> = emptyList(),
        private val offline: Boolean = false,
        private val suspendForever: Boolean = false,
        private val rows: (TaskOwner) -> List<TaskRow> = { emptyList() },
    ) : TaskCenterSource {
        val tick = MutableStateFlow(0)
        override fun observe(owner: TaskOwner, generation: Long): Flow<TaskSourceSlice> =
            if (suspendForever) {
                flow { awaitCancellation() }
            } else {
                tick.map {
                    TaskSourceSlice(
                        source = id,
                        owner = owner,
                        generation = generation,
                        rows = rows(owner),
                        failures = failures,
                        loading = loading,
                        offline = offline,
                    )
                }
            }
    }

    private class ScriptedAiSource : TaskCenterSource {
        override val id = TaskSourceId.AiTasks
        data class Call(val owner: TaskOwner, val generation: Long, val response: CompletableDeferred<TaskSourceSlice>)
        val calls = mutableListOf<Call>()

        fun call(index: Int): Call = synchronized(calls) { calls[index] }

        fun complete(index: Int, rows: List<TaskRow>) {
            val call = call(index)
            call.response.complete(
                TaskSourceSlice(
                    source = id,
                    owner = call.owner,
                    generation = call.generation,
                    rows = rows,
                ),
            )
        }

        override fun observe(owner: TaskOwner, generation: Long): Flow<TaskSourceSlice> = flow {
            val deferred = CompletableDeferred<TaskSourceSlice>()
            synchronized(calls) { calls += Call(owner, generation, deferred) }
            emit(deferred.await())
        }
    }

    private fun aiRow(ownerScope: AiAccountScope, title: String, uri: String): TaskRow =
        TaskRow(
            key = TaskKey(TaskOwner.Ai(ownerScope), TaskKind.AiCloudAnalysis, "job:$title"),
            projectId = null,
            title = title,
            stage = TaskStage(TaskKind.AiCloudAnalysis, "ai.cloud.completed"),
            bucket = TaskBucket.Finished,
            progress = TaskProgress.Determinate(100),
            updatedAtMs = 100L,
            freshness = TaskFreshness.Live,
            target = com.pockt48.lrc_to_cc_video.domain.task.TaskResultRef(
                com.pockt48.lrc_to_cc_video.domain.task.TaskResultKind.AiResult,
                "job:$title",
                uri = uri,
                available = true,
            ),
            version = 1L,
        )

    private fun row(
        kind: TaskKind,
        id: String,
        bucket: TaskBucket,
        owner: TaskOwner = TaskOwner.Device,
        actions: Set<TaskAction> = emptySet(),
        reason: TaskReason? = null,
        updatedAtMs: Long? = 1_000L,
        freshness: TaskFreshness = TaskFreshness.Live,
        progress: TaskProgress? = TaskProgress.Unknown,
        version: Long = 1L,
        stageCode: String = "export.saved",
    ): TaskRow = TaskRow(
        key = TaskKey(owner, kind, id),
        projectId = null,
        title = id,
        stage = TaskStage(kind, stageCode),
        bucket = bucket,
        progress = progress,
        updatedAtMs = updatedAtMs,
        freshness = freshness,
        reason = reason,
        actions = actions,
        version = version,
    )

    private fun viewModel(
        session: FakeSession,
        account: FakeAccount,
        device: List<TaskCenterSource>,
        ai: List<TaskCenterSource> = emptyList(),
    ): TaskCenterViewModel = TaskCenterViewModel(
        readModel = TaskCenterReadModel(session, device, ai),
        account = account,
    )

    @Test
    fun restoringDetailWaitsForInitialSelection() {
        org.junit.Assert.assertFalse(TaskCenterUiState(loading = true).shouldLeaveDetail)
        org.junit.Assert.assertTrue(TaskCenterUiState(loading = false).shouldLeaveDetail)
    }

    @Test
    fun sortingPrioritizesVerificationThenActiveThenPendingThenFinishedAndKeepsGroupOrderByUpdatedAt() = runTest {
        val verification = row(
            TaskKind.SingleExport, "verify", TaskBucket.Pending,
            actions = setOf(TaskAction.Recheck),
            reason = TaskReason("export_result_unknown"),
            updatedAtMs = 50L,
        )
        val verifyRequest = row(
            TaskKind.SingleExport, "verify-request", TaskBucket.Pending,
            actions = setOf(TaskAction.VerifyRequest),
            reason = TaskReason("create_outcome_unknown"),
            updatedAtMs = 60L,
        )
        val active = row(TaskKind.ReplayDownload, "active", TaskBucket.Active, updatedAtMs = 100L)
        val pending = row(
            TaskKind.SingleExport, "pending", TaskBucket.Pending,
            reason = TaskReason("clip_failed", retryable = true),
            updatedAtMs = 200L,
        )
        val finished = row(TaskKind.SingleExport, "finished", TaskBucket.Finished, updatedAtMs = 300L)

        val ordered = TaskCenterRules.order(listOf(finished, pending, verification, active, verifyRequest))
        assertEquals(listOf("verify-request", "verify", "active", "pending", "finished"), ordered.map { it.key.sourceId })
        // 进度心跳只改 progress/version，不改有效更新时间，排序保持稳定。
        val heartbeat = listOf(finished, pending, verification, active.copy(progress = TaskProgress.Determinate(90), version = 99L), verifyRequest)
        assertEquals(listOf("verify-request", "verify", "active", "pending", "finished"), TaskCenterRules.order(heartbeat).map { it.key.sourceId })
    }

    @Test
    fun filtersUseRealBucketsAndAccountErrorsDoNotBecomeEmptyState() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val cleanup = mutableListOf<() -> Unit>()
        try {
            val session = FakeSession(null)
            val account = FakeAccount(AiSessionState.LoggedOut)
            val active = row(TaskKind.ReplayDownload, "active", TaskBucket.Active, updatedAtMs = 2L)
            val pending = row(TaskKind.ReplayDownload, "pending", TaskBucket.Pending, updatedAtMs = 1L)
            val finished = row(TaskKind.ReplayDownload, "finished", TaskBucket.Finished, updatedAtMs = 3L)
            val vm = viewModel(
                session,
                account,
                device = listOf(FakeSource(id = TaskSourceId.ReplayDownloads) { listOf(finished, pending, active) }),
            )
            cleanup += { vm.viewModelScope.cancel() }
            val states = mutableListOf<TaskCenterUiState>()
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect { states += it }
            }
            advanceUntilIdle()
            assertEquals(3, vm.uiState.value.rows.size)
            assertEquals(TaskCenterAccountUi.LoggedOut, vm.uiState.value.account)

            vm.onEvent(TaskCenterUiEvent.SelectFilter(TaskCenterFilter.Active))
            advanceUntilIdle()
            assertEquals(listOf("active"), vm.uiState.value.rows.map { it.key.sourceId })
            vm.onEvent(TaskCenterUiEvent.SelectFilter(TaskCenterFilter.Pending))
            advanceUntilIdle()
            assertEquals(listOf("pending"), vm.uiState.value.rows.map { it.key.sourceId })
            vm.onEvent(TaskCenterUiEvent.SelectFilter(TaskCenterFilter.Finished))
            advanceUntilIdle()
            assertEquals(listOf("finished"), vm.uiState.value.rows.map { it.key.sourceId })
            job.cancel()

            // 数据读取失败必须有错误来源，不能被当作“暂无任务记录”。
            val failed = viewModel(
                session,
                account,
                device = listOf(
                    FakeSource(
                        id = TaskSourceId.SingleExport,
                        failures = listOf(TaskSourceFailure(TaskSourceId.SingleExport, "journal_unreadable", "导出日志损坏")),
                    ),
                ),
            )
            cleanup += { failed.viewModelScope.cancel() }
            val failedJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                failed.uiState.collect { }
            }
            advanceUntilIdle()
            assertTrue(failed.uiState.value.hasSourceFailure)
            assertFalse(failed.uiState.value.showEmpty)
            failedJob.cancel()

            val empty = viewModel(
                session,
                account,
                device = listOf(FakeSource(id = TaskSourceId.SingleExport)),
            )
            cleanup += { empty.viewModelScope.cancel() }
            val emptyJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                empty.uiState.collect { }
            }
            advanceUntilIdle()
            assertFalse(empty.uiState.value.hasSourceFailure)
            assertTrue(empty.uiState.value.showEmpty)
            emptyJob.cancel()
        } finally {
            cleanup.forEach { it() }
            advanceUntilIdle()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun switchingAccountClearsOldAccountDetailAndKeepsDeviceRows() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val cleanup = mutableListOf<() -> Unit>()
        try {
            val session = FakeSession(scopeA)
            val account = FakeAccount(AiSessionState.Active(scopeA, expiresAtMs = Long.MAX_VALUE))
            val deviceRow = row(TaskKind.SingleExport, "device-row", TaskBucket.Finished)
            val aiRow = row(
                TaskKind.AiCloudAnalysis,
                "job:1",
                TaskBucket.Active,
                owner = TaskOwner.Ai(scopeA),
                stageCode = "ai.cloud.running",
            )
            val deviceSource = FakeSource(id = TaskSourceId.SingleExport) { listOf(deviceRow) }
            val aiSource = FakeSource(id = TaskSourceId.AiTasks, rows = { owner ->
                if (owner is TaskOwner.Ai && owner.scope == scopeA) listOf(aiRow) else emptyList()
            })
            val vm = viewModel(session, account, device = listOf(deviceSource), ai = listOf(aiSource))
            cleanup += { vm.viewModelScope.cancel() }
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect { }
            }
            advanceUntilIdle()
            assertEquals(2, vm.uiState.value.allRows.size)
            val selected = aiRow.key
            vm.onEvent(TaskCenterUiEvent.OpenTask(selected))
            advanceUntilIdle()
            assertEquals(selected, vm.uiState.value.selectedKey)
            assertEquals("job:1", vm.uiState.value.selectedTask?.key?.sourceId)

            // 切换账号：旧账号详情立即清除，只保留设备记录，旧 AI 行不再出现。
            session.flow.value = scopeB
            account.flow.value = AiSessionState.Active(scopeB, expiresAtMs = Long.MAX_VALUE)
            advanceUntilIdle()
            assertNull(vm.uiState.value.selectedKey)
            assertNull(vm.uiState.value.selectedTask)
            assertEquals(listOf("device-row"), vm.uiState.value.allRows.map { it.key.sourceId })
            assertFalse(vm.uiState.value.allRows.any { it.key.owner is TaskOwner.Ai })

            // 登录过期同样清理 AI 详情并保留可读设备行。
            vm.onEvent(TaskCenterUiEvent.OpenTask(deviceRow.key))
            advanceUntilIdle()
            session.flow.value = null
            account.flow.value = AiSessionState.Expired(scopeB, expiresAtMs = 0L)
            advanceUntilIdle()
            assertEquals(TaskCenterAccountUi.Expired, vm.uiState.value.account)
            assertEquals(deviceRow.key, vm.uiState.value.selectedKey)
            job.cancel()
        } finally {
            cleanup.forEach { it() }
            advanceUntilIdle()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun loadingAndOfflineStatesAreDistinctFromEmptyAndStaleSelectionIsReported() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val cleanup = mutableListOf<() -> Unit>()
        try {
            val session = FakeSession(null)
            val account = FakeAccount(AiSessionState.LoggedOut)
            val loadingVm = viewModel(
                session,
                account,
                device = listOf(FakeSource(id = TaskSourceId.SingleExport, suspendForever = true)),
            )
            cleanup += { loadingVm.viewModelScope.cancel() }
            val loadingJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                loadingVm.uiState.collect { }
            }
            advanceUntilIdle()
            assertTrue(loadingVm.uiState.value.loading)
            assertTrue(loadingVm.uiState.value.showInitialLoading)
            assertFalse(loadingVm.uiState.value.showEmpty)
            loadingJob.cancel()

            val offlineRow = row(
                TaskKind.SingleExport, "offline-row", TaskBucket.Finished,
                freshness = TaskFreshness.Offline,
            )
            val offlineVm = viewModel(
                session,
                account,
                device = listOf(FakeSource(id = TaskSourceId.SingleExport) { listOf(offlineRow) }),
            )
            cleanup += { offlineVm.viewModelScope.cancel() }
            val offlineJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                offlineVm.uiState.collect { }
            }
            advanceUntilIdle()
            assertTrue(offlineVm.uiState.value.offline)
            assertEquals(listOf("offline-row"), offlineVm.uiState.value.allRows.map { it.key.sourceId })

            val selectedKey = TaskKey(TaskOwner.Device, TaskKind.SingleExport, "missing-task")
            offlineVm.onEvent(TaskCenterUiEvent.OpenTask(selectedKey))
            advanceUntilIdle()
            assertTrue(offlineVm.uiState.value.selectedMissing)
            assertNull(offlineVm.uiState.value.selectedTask)
            offlineJob.cancel()
        } finally {
            cleanup.forEach { it() }
            advanceUntilIdle()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun accountFirstAndDelayedOldSnapshotNeverLeakIntoAnyIntermediateState() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val cleanup = mutableListOf<() -> Unit>()
        try {
            val session = FakeSession(scopeA)
            val account = FakeAccount(AiSessionState.Active(scopeA, expiresAtMs = Long.MAX_VALUE))
            val deviceRow = row(TaskKind.SingleExport, "device-row", TaskBucket.Finished)
            val deviceSource = FakeSource(id = TaskSourceId.SingleExport) { listOf(deviceRow) }
            val aiSource = ScriptedAiSource()
            val vm = viewModel(session, account, device = listOf(deviceSource), ai = listOf(aiSource))
            cleanup += { vm.viewModelScope.cancel() }
            val states = mutableListOf<TaskCenterUiState>()
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect { states += it }
            }
            advanceUntilIdle()
            assertEquals(1, aiSource.calls.size)
            aiSource.complete(0, listOf(aiRow(scopeA, "A-old", "content://a/old")))
            advanceUntilIdle()
            assertTrue(vm.uiState.value.allRows.any { it.title == "A-old" })
            assertTrue(vm.uiState.value.allRows.any { it.key.sourceId == "device-row" })

            // 账号状态先变为 B，而旧账号快照/来源仍停留在 A：后续每一个 UiState 都不得含 A 数据。
            val mark = states.size
            account.flow.value = AiSessionState.Active(scopeB, expiresAtMs = Long.MAX_VALUE)
            advanceUntilIdle()
            val afterAccountChange = states.drop(mark)
            assertTrue(afterAccountChange.isNotEmpty())
            afterAccountChange.forEach { state ->
                assertFalse(state.allRows.any { it.title == "A-old" || it.target?.uri == "content://a/old" })
                assertFalse(state.rows.any { it.title == "A-old" })
                assertEquals(TaskCenterAccountUi.Active, state.account)
            }
            // 设备级任务在安全情况下保持可见。
            assertTrue(vm.uiState.value.allRows.any { it.key.sourceId == "device-row" })

            // 来源随后切到 B，且新账号加载缓慢；旧 A 缓存仍不得回流。
            session.flow.value = scopeB
            advanceUntilIdle()
            assertFalse(vm.uiState.value.allRows.any { it.title == "A-old" })
            // 新账号数据到达后只显示 B 数据与设备任务。
            val bCallIndex = aiSource.calls.indexOfLast { it.owner is TaskOwner.Ai && it.owner.scope == scopeB }
            aiSource.complete(bCallIndex, listOf(aiRow(scopeB, "B-new", "content://b/new")))
            advanceUntilIdle()
            assertTrue(vm.uiState.value.allRows.any { it.title == "B-new" })
            assertFalse(vm.uiState.value.allRows.any { it.title == "A-old" })
            assertTrue(vm.uiState.value.allRows.any { it.key.sourceId == "device-row" })
            job.cancel()
        } finally {
            cleanup.forEach { it() }
            advanceUntilIdle()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun snapshotFirstAndDelayedAccountChangeDropsNewScopeRowsUntilAccountArrives() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val cleanup = mutableListOf<() -> Unit>()
        try {
            val session = FakeSession(scopeA)
            val account = FakeAccount(AiSessionState.Active(scopeA, expiresAtMs = Long.MAX_VALUE))
            val deviceRow = row(TaskKind.SingleExport, "device-row", TaskBucket.Finished)
            val aiSource = ScriptedAiSource()
            val vm = viewModel(
                session, account,
                device = listOf(FakeSource(id = TaskSourceId.SingleExport) { listOf(deviceRow) }),
                ai = listOf(aiSource),
            )
            cleanup += { vm.viewModelScope.cancel() }
            val states = mutableListOf<TaskCenterUiState>()
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect { states += it }
            }
            advanceUntilIdle()
            aiSource.complete(0, listOf(aiRow(scopeA, "A-old", "content://a/old")))
            advanceUntilIdle()

            // 来源（快照）先切到 B，账号会话状态延迟到达仍为 A。
            val mark = states.size
            session.flow.value = scopeB
            advanceUntilIdle()
            val bCallIndex = aiSource.calls.indexOfLast { it.owner is TaskOwner.Ai && it.owner.scope == scopeB }
            aiSource.complete(bCallIndex, listOf(aiRow(scopeB, "B-new", "content://b/new")))
            advanceUntilIdle()
            states.drop(mark).forEach { state ->
                assertFalse("账号仍为 A 时不得显示 B 的任务", state.allRows.any { it.title == "B-new" })
                assertFalse(state.allRows.any { it.title == "A-old" })
            }
            assertTrue(vm.uiState.value.allRows.any { it.key.sourceId == "device-row" })

            // 账号状态随后到达 B，校验通过后才显示 B 数据。
            account.flow.value = AiSessionState.Active(scopeB, expiresAtMs = Long.MAX_VALUE)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.allRows.any { it.title == "B-new" })
            assertFalse(vm.uiState.value.allRows.any { it.title == "A-old" })
            job.cancel()
        } finally {
            cleanup.forEach { it() }
            advanceUntilIdle()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun aToBToAQuickSwitchRejectsFirstASessionLateResultAndClearsDetailOnLogout() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val cleanup = mutableListOf<() -> Unit>()
        try {
            val session = FakeSession(scopeA)
            val account = FakeAccount(AiSessionState.Active(scopeA, expiresAtMs = Long.MAX_VALUE))
            val deviceRow = row(TaskKind.SingleExport, "device-row", TaskBucket.Finished)
            val aiSource = ScriptedAiSource()
            val vm = viewModel(
                session, account,
                device = listOf(FakeSource(id = TaskSourceId.SingleExport) { listOf(deviceRow) }),
                ai = listOf(aiSource),
            )
            cleanup += { vm.viewModelScope.cancel() }
            val states = mutableListOf<TaskCenterUiState>()
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect { states += it }
            }
            advanceUntilIdle()
            val firstA = listOf(aiRow(scopeA, "A-first", "content://a/first"))
            aiSource.complete(0, firstA)
            advanceUntilIdle()
            vm.onEvent(TaskCenterUiEvent.OpenTask(firstA.single().key))
            advanceUntilIdle()
            assertEquals("A-first", vm.uiState.value.selectedTask?.title)

            // A -> B：旧详情立即清除，B 数据后到。
            val switchMark = states.size
            session.flow.value = scopeB
            account.flow.value = AiSessionState.Active(scopeB, expiresAtMs = Long.MAX_VALUE)
            advanceUntilIdle()
            states.drop(switchMark).forEach { state ->
                assertNull(state.selectedKey)
                assertNull(state.selectedTask)
                assertFalse(state.allRows.any { it.title == "A-first" })
            }
            val bCallIndex = aiSource.calls.indexOfLast { it.owner is TaskOwner.Ai && it.owner.scope == scopeB }
            aiSource.complete(bCallIndex, listOf(aiRow(scopeB, "B-row", "content://b/row")))
            advanceUntilIdle()

            // B -> A：第二次 A 只接受新结果，第一次 A 的迟到完成不能重新进入。
            val backMark = states.size
            session.flow.value = scopeA
            account.flow.value = AiSessionState.Active(scopeA, expiresAtMs = Long.MAX_VALUE)
            advanceUntilIdle()
            states.drop(backMark).forEach { state ->
                assertFalse(state.allRows.any { it.title == "A-first" })
                assertFalse(state.allRows.any { it.title == "B-row" })
            }
            val secondACall = aiSource.calls.indexOfLast { it.owner is TaskOwner.Ai && it.owner.scope == scopeA }
            aiSource.complete(secondACall, listOf(aiRow(scopeA, "A-second", "content://a/second")))
            advanceUntilIdle()
            assertTrue(vm.uiState.value.allRows.any { it.title == "A-second" })
            assertFalse(vm.uiState.value.allRows.any { it.title == "A-first" })
            assertTrue(vm.uiState.value.allRows.any { it.key.sourceId == "device-row" })

            // 打开详情后退出登录：AI 数据、详情与选择立即清空，设备任务保留。
            val secondRow = aiRow(scopeA, "A-second", "content://a/second")
            vm.onEvent(TaskCenterUiEvent.OpenTask(secondRow.key))
            advanceUntilIdle()
            assertTrue(vm.uiState.value.selectedTask != null)
            val logoutMark = states.size
            session.flow.value = null
            account.flow.value = AiSessionState.LoggedOut
            advanceUntilIdle()
            states.drop(logoutMark).forEach { state ->
                assertNull(state.selectedKey)
                assertNull(state.selectedTask)
                assertFalse(state.allRows.any { it.key.owner is TaskOwner.Ai })
                assertEquals(TaskCenterAccountUi.LoggedOut, state.account)
            }
            assertTrue(vm.uiState.value.allRows.any { it.key.sourceId == "device-row" })

            // 过期后切换其他账号同样不泄露旧账号数据。
            val loginMark = states.size
            session.flow.value = scopeB
            account.flow.value = AiSessionState.Active(scopeB, expiresAtMs = Long.MAX_VALUE)
            advanceUntilIdle()
            states.drop(loginMark).forEach { state ->
                assertFalse(state.allRows.any { it.title == "A-second" })
            }
            job.cancel()
        } finally {
            cleanup.forEach { it() }
            advanceUntilIdle()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun resubscribeAfterAccountSwitchDoesNotReplayOldAccountUiState() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val cleanup = mutableListOf<() -> Unit>()
        try {
            val session = FakeSession(scopeA)
            val account = FakeAccount(AiSessionState.Active(scopeA, expiresAtMs = Long.MAX_VALUE))
            val deviceRow = row(TaskKind.SingleExport, "device-row", TaskBucket.Finished)
            val aiSource = ScriptedAiSource()
            val vm = viewModel(
                session, account,
                device = listOf(FakeSource(id = TaskSourceId.SingleExport) { listOf(deviceRow) }),
                ai = listOf(aiSource),
            )
            cleanup += { vm.viewModelScope.cancel() }
            val firstJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect { }
            }
            advanceUntilIdle()
            aiSource.complete(0, listOf(aiRow(scopeA, "A-secret", "content://a/secret")))
            advanceUntilIdle()
            assertTrue(vm.uiState.value.allRows.any { it.title == "A-secret" })
            firstJob.cancel()
            advanceUntilIdle()

            // 停止订阅期间切换账号；重新订阅的第一个 UiState 不得重放旧账号缓存。
            session.flow.value = scopeB
            account.flow.value = AiSessionState.Active(scopeB, expiresAtMs = Long.MAX_VALUE)
            advanceUntilIdle()
            val resubscribed = mutableListOf<TaskCenterUiState>()
            val secondJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect { resubscribed += it }
            }
            advanceUntilIdle()
            assertTrue(resubscribed.isNotEmpty())
            resubscribed.forEach { state ->
                assertFalse(state.allRows.any { it.title == "A-secret" })
                assertFalse(state.rows.any { it.title == "A-secret" })
            }
            // 设备任务保留在安全缓存中。
            assertTrue(vm.uiState.value.allRows.any { it.key.sourceId == "device-row" })
            secondJob.cancel()
        } finally {
            cleanup.forEach { it() }
            advanceUntilIdle()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun accountSwitchDuringFirstReadDiscardsOldScopeData() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val cleanup = mutableListOf<() -> Unit>()
        try {
            val session = FakeSession(scopeA)
            val account = FakeAccount(AiSessionState.Active(scopeA, expiresAtMs = Long.MAX_VALUE))
            val deviceRow = row(TaskKind.SingleExport, "device-row", TaskBucket.Finished)
            val aiSource = ScriptedAiSource()
            val vm = viewModel(
                session, account,
                device = listOf(FakeSource(id = TaskSourceId.SingleExport) { listOf(deviceRow) }),
                ai = listOf(aiSource),
            )
            cleanup += { vm.viewModelScope.cancel() }
            val states = mutableListOf<TaskCenterUiState>()
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect { states += it }
            }
            advanceUntilIdle()
            assertEquals(1, aiSource.calls.size)

            // 首次读取仍挂起时切换账号。
            val mark = states.size
            session.flow.value = scopeB
            account.flow.value = AiSessionState.Active(scopeB, expiresAtMs = Long.MAX_VALUE)
            advanceUntilIdle()
            // 旧账号首次读取迟到完成也不得进入任何后续 UiState。
            aiSource.complete(0, listOf(aiRow(scopeA, "A-late", "content://a/late")))
            advanceUntilIdle()
            states.drop(mark).forEach { state ->
                assertFalse(state.allRows.any { it.title == "A-late" })
                assertFalse(state.rows.any { it.title == "A-late" })
            }
            val bCallIndex = aiSource.calls.indexOfLast { it.owner is TaskOwner.Ai && it.owner.scope == scopeB }
            aiSource.complete(bCallIndex, listOf(aiRow(scopeB, "B-row", "content://b/row")))
            advanceUntilIdle()
            assertTrue(vm.uiState.value.allRows.any { it.title == "B-row" })
            assertFalse(vm.uiState.value.allRows.any { it.title == "A-late" })
            assertTrue(vm.uiState.value.allRows.any { it.key.sourceId == "device-row" })
            job.cancel()
        } finally {
            cleanup.forEach { it() }
            advanceUntilIdle()
            Dispatchers.resetMain()
        }
    }
}
