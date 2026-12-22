package com.pockt48.lrc_to_cc_video.data.export

import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged

/** 前台导出运行类型；同一时刻只允许一个导出运行身份占用编码器。 */
internal enum class ExportRunKind { Single, ProjectBatch, AiClips }

/** 导出停止原因：用户主动取消与系统中断必须分别记录，不能混同为 Cancelled。 */
internal enum class ExportStopReason {
    UserCancelled,
    LeftForeground,
    ScreenLocked,
    ProcessInterrupted,
}

internal enum class ExportStartDenial {
    NotForeground,
    ScreenLocked,
    PermissionMissing,
    Busy,
}

internal sealed interface ExportRunStart {
    data class Started(val runId: String) : ExportRunStart
    data class Denied(val reason: ExportStartDenial) : ExportRunStart
}

internal data class ExportRunIdentity(
    val id: String,
    val kind: ExportRunKind,
    val ownerId: String?,
    val startedAtMs: Long,
)

/** 导出因离开应用或锁屏被系统中断（区别于用户主动取消的 Cancelled）。 */
internal class ExportForegroundInterruptedException :
    kotlinx.coroutines.CancellationException("导出因离开应用或锁屏中断")

internal data class ExportHostState(
    val attached: Boolean = false,
    val resumed: Boolean = false,
    val windowFocused: Boolean = true,
    val screenInteractive: Boolean = true,
    val keyguardLocked: Boolean = false,
    val progressUiReady: Boolean = false,
) {
    val interactiveForeground: Boolean
        get() = attached && resumed && windowFocused && screenInteractive && !keyguardLocked

    /** 未接入宿主时（纯 JVM/旧设备测试）保持宽松；真实应用在 MainActivity 启动即 attachHost。 */
    val allowsForegroundWork: Boolean
        get() = !attached || interactiveForeground
}

/**
 * D3-01 前台导出会话：
 * - 以运行 ID 绑定一次导出/一批导出；旧运行回调无法撤销新运行；
 * - 只有宿主已接入、Activity 处于交互前台、屏幕可交互未锁定、权限齐备且进度界面已就绪才允许开始编码；
 * - 进入后台或锁屏撤销当前运行资格并记录系统中断原因；旋转/配置重建只短暂失去交互前台，不撤销运行身份；
 * - 发布与队列切项前再次校验交互前台准入，撤销后不会继续发布或启动下一项。
 */
internal class ExportForegroundSession(
    private val clock: () -> Long = System::currentTimeMillis,
    private val runIdFactory: () -> String = { UUID.randomUUID().toString() },
) {
    private val lock = Any()
    private val _host = MutableStateFlow(ExportHostState())
    val host: StateFlow<ExportHostState> = _host.asStateFlow()
    private val _run = MutableStateFlow<ExportRunIdentity?>(null)
    val run: StateFlow<ExportRunIdentity?> = _run.asStateFlow()
    private val _stopReason = MutableStateFlow<Pair<String, ExportStopReason>?>(null)
    val stopReason: StateFlow<Pair<String, ExportStopReason>?> = _stopReason.asStateFlow()

    /** MainActivity 创建时接入真实宿主生命周期。 */
    fun attachHost() = synchronized(lock) {
        _host.value = _host.value.copy(attached = true)
    }

    fun onActivityResumed(windowFocused: Boolean = true) = synchronized(lock) {
        _host.value = _host.value.copy(attached = true, resumed = true, windowFocused = windowFocused)
    }

    /** 权限弹窗、分屏失焦或旋转会触发 pause；仅关闭交互准入，不直接判定用户取消。 */
    fun onActivityPaused() = synchronized(lock) {
        _host.value = _host.value.copy(attached = true, resumed = false)
    }

    fun onWindowFocusChanged(focused: Boolean) = synchronized(lock) {
        _host.value = _host.value.copy(attached = true, windowFocused = focused)
    }

    /**
     * 真正进入后台（onStop 且非配置重建）撤销当前运行资格；
     * 配置重建保持同一运行身份，等待新 Activity 重新绑定界面。
     */
    fun onActivityStopped(changingConfigurations: Boolean) = synchronized(lock) {
        val current = _host.value
        _host.value = current.copy(
            attached = true,
            resumed = false,
            progressUiReady = if (changingConfigurations) current.progressUiReady else false,
        )
        if (!changingConfigurations) revokeActiveLocked(ExportStopReason.LeftForeground)
    }

    fun onActivityDestroyed(changingConfigurations: Boolean) = synchronized(lock) {
        _host.value = _host.value.copy(attached = true, resumed = false)
        if (!changingConfigurations) revokeActiveLocked(ExportStopReason.LeftForeground)
    }

    /** 熄屏/锁屏广播或显式屏幕状态更新。 */
    fun onScreenState(screenInteractive: Boolean, keyguardLocked: Boolean) = synchronized(lock) {
        _host.value = _host.value.copy(
            attached = true,
            screenInteractive = screenInteractive,
            keyguardLocked = keyguardLocked,
        )
        if (!screenInteractive || keyguardLocked) revokeActiveLocked(ExportStopReason.ScreenLocked)
    }

    fun setProgressUiReady(ready: Boolean) = synchronized(lock) {
        _host.value = _host.value.copy(progressUiReady = ready)
    }

    fun isHostAttached(): Boolean = _host.value.attached

    /**
     * 当前是否处于允许发起导出的前台（权限由调用方另行校验）。
     * 权限对话框返回瞬间窗口焦点可能尚未恢复，因此此处与 [beginRun] 一致，
     * 只要求已 resume、屏幕可交互且未锁定；真正的编码准入仍由 [awaitEncodingStart]/[awaitAdmission]
     * 等待窗口焦点恢复，不会在失焦期间开始编码。
     */
    fun canRequestStart(): Boolean {
        val host = _host.value
        return !host.attached || (host.resumed && host.screenInteractive && !host.keyguardLocked)
    }

    /**
     * 为一次单次导出、项目批次或 AI 片段队列占用运行身份。
     * 未接入宿主时（纯 JVM/旧设备测试）允许直接创建；真实应用必须先通过前台判断。
     */
    fun beginRun(
        kind: ExportRunKind,
        ownerId: String? = null,
        permissionReady: Boolean = true,
    ): ExportRunStart = synchronized(lock) {
        if (_run.value != null) return ExportRunStart.Denied(ExportStartDenial.Busy)
        if (!permissionReady) return ExportRunStart.Denied(ExportStartDenial.PermissionMissing)
        val host = _host.value
        if (host.attached) {
            if (host.keyguardLocked || !host.screenInteractive) {
                return ExportRunStart.Denied(ExportStartDenial.ScreenLocked)
            }
            if (!host.resumed) {
                return ExportRunStart.Denied(ExportStartDenial.NotForeground)
            }
        }
        val run = ExportRunIdentity(runIdFactory(), kind, ownerId, clock())
        // P2-01：运行身份切换时清空上一任务的进度界面就绪标记，避免无关旧状态误放行新运行。
        _host.value = _host.value.copy(progressUiReady = false)
        _run.value = run
        _stopReason.value = null
        ExportRunStart.Started(run.id)
    }

    fun currentRunId(): String? = _run.value?.id

    fun isRunActive(runId: String): Boolean = _run.value?.id == runId && stopReasonFor(runId) == null

    fun stopReasonFor(runId: String): ExportStopReason? =
        _stopReason.value?.takeIf { it.first == runId }?.second

    /** 用户主动取消：仅在尚未被系统中断撤销时记录，避免系统中断被改写为用户取消。 */
    fun markUserCancelled(runId: String? = _run.value?.id) = synchronized(lock) {
        val target = runId
        if (target != null && _run.value?.id == target && _stopReason.value?.first != target) {
            _stopReason.value = target to ExportStopReason.UserCancelled
        }
    }

    /** 进程死亡恢复兜底：只影响对应旧运行 ID。 */
    fun markProcessInterrupted(runId: String) = synchronized(lock) {
        if (_run.value?.id == runId && _stopReason.value == null) {
            _stopReason.value = runId to ExportStopReason.ProcessInterrupted
        }
    }

    private fun revokeActiveLocked(reason: ExportStopReason) {
        val current = _run.value ?: return
        if (_stopReason.value?.first == current.id) return
        _stopReason.value = current.id to reason
    }

    fun finishRun(runId: String) = synchronized(lock) {
        if (_run.value?.id == runId) {
            _run.value = null
            // 终态后清除进度界面就绪，下一运行必须由对应进度界面重新上报。
            _host.value = _host.value.copy(progressUiReady = false)
        }
    }

    /** 开始编码前必须满足：进度界面已显示、交互前台可用且未被撤销。 */
    fun canStartEncoding(runId: String): Boolean = synchronized(lock) {
        val current = _run.value
        if (current == null || current.id != runId) return false
        if (_stopReason.value?.first == runId) return false
        val host = _host.value
        if (!host.attached) return true
        host.interactiveForeground && host.progressUiReady
    }

    /** 发布、队列切项等关键步骤准入：保持交互前台且未被撤销；不要求进度页始终留在同一 Composable。 */
    fun canContinueRun(runId: String): Boolean = synchronized(lock) {
        val current = _run.value
        if (current == null || current.id != runId) return false
        if (_stopReason.value?.first == runId) return false
        _host.value.allowsForegroundWork
    }

    /**
     * 当前运行是否仅处于「临时失焦/旋转/权限弹窗」挂起状态：
     * 运行仍有效且未被撤销，但宿主暂时不处于交互前台。
     * 卡死检测在此期间不应把等待准入计为无进展，系统撤销或用户取消仍按停止原因处理。
     */
    fun isTemporarilySuspended(runId: String): Boolean = synchronized(lock) {
        val current = _run.value
        if (current == null || current.id != runId) return false
        if (_stopReason.value?.first == runId) return false
        val host = _host.value
        host.attached && !host.interactiveForeground
    }

    /** 编码开始前等待界面就绪/前台可用；被撤销或运行结束时返回 false。 */
    suspend fun awaitEncodingStart(runId: String): Boolean {
        if (!_host.value.attached) return true
        return combine(_run, _host, _stopReason) { run, host, stop ->
            when {
                run?.id != runId -> false
                stop?.first == runId -> false
                !host.attached -> true
                host.interactiveForeground && host.progressUiReady -> true
                else -> null
            }
        }.distinctUntilChanged().first { it != null } == true
    }

    /** 下一片段/发布前等待交互前台恢复；若运行被撤销则立即返回 false，不自动重试。 */
    suspend fun awaitContinue(runId: String): Boolean = awaitAdmission(runId)

    /**
     * 编码循环/安全边界准入（P2-01）：
     * - 临时失焦（权限弹窗、应用内确认框、旋转重建、分屏失焦）只挂起等待，不记录为取消/中断；
     * - 系统撤销运行（进入后台/锁屏/进程中断）或用户取消时立即返回 false；
     * - 等待基于 StateFlow 组合，可被协程取消立即打断，无阻塞、忙等或 Thread.sleep。
     */
    suspend fun awaitAdmission(runId: String): Boolean {
        if (!_host.value.attached) return true
        return combine(_run, _host, _stopReason) { run, host, stop ->
            when {
                run?.id != runId -> false
                stop?.first == runId -> false
                !host.attached -> true
                host.interactiveForeground -> true
                else -> null
            }
        }.distinctUntilChanged().first { it != null } == true
    }

    companion object {
        fun denialMessage(reason: ExportStartDenial): String = when (reason) {
            ExportStartDenial.NotForeground -> "导出需要保持幕刻在前台，请返回应用后重试"
            ExportStartDenial.ScreenLocked -> "请先解锁屏幕后再开始导出"
            ExportStartDenial.PermissionMissing -> "缺少必要权限，无法开始导出"
            ExportStartDenial.Busy -> "已有导出任务正在进行，请等待完成后再开始"
        }
    }
}
