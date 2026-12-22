package com.pockt48.lrc_to_cc_video.data.export

import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportForegroundSessionTest {
    private fun foregroundSession() = ExportForegroundSession(
        clock = { 1_000L },
        runIdFactory = object : () -> String {
            private var count = 0
            override fun invoke(): String = "run-${++count}"
        },
    )

    @Test
    fun nonForegroundAndMissingPermissionDenyStart() {
        val session = foregroundSession()
        session.attachHost()
        val denied = session.beginRun(ExportRunKind.Single)
        assertEquals(ExportRunStart.Denied(ExportStartDenial.NotForeground), denied)

        session.onActivityResumed()
        val noPermission = session.beginRun(ExportRunKind.Single, permissionReady = false)
        assertEquals(ExportRunStart.Denied(ExportStartDenial.PermissionMissing), noPermission)

        session.onScreenState(screenInteractive = true, keyguardLocked = true)
        val locked = session.beginRun(ExportRunKind.Single)
        assertEquals(ExportRunStart.Denied(ExportStartDenial.ScreenLocked), locked)

        session.onScreenState(screenInteractive = true, keyguardLocked = false)
        val started = session.beginRun(ExportRunKind.Single, ownerId = "project-1")
        assertTrue(started is ExportRunStart.Started)
        val busy = session.beginRun(ExportRunKind.ProjectBatch)
        assertEquals(ExportRunStart.Denied(ExportStartDenial.Busy), busy)
        session.finishRun((started as ExportRunStart.Started).runId)
        assertTrue(session.beginRun(ExportRunKind.Single) is ExportRunStart.Started)
    }

    @Test
    fun permissionDialogPauseAndRotationKeepRunButBackgroundRevokesIt() {
        val session = foregroundSession()
        session.attachHost()
        session.onActivityResumed()
        val runId = (session.beginRun(ExportRunKind.ProjectBatch) as ExportRunStart.Started).runId

        // 权限弹窗：仅 onPause，不撤销运行，也不把短暂失焦判定为用户取消。
        session.onActivityPaused()
        assertNull(session.stopReasonFor(runId))
        assertFalse(session.canContinueRun(runId))
        session.onActivityResumed()
        assertTrue(session.canContinueRun(runId))

        // 旋转/配置重建：onStop(changingConfigurations=true) + 新 Activity 重新绑定，同一运行身份保留。
        session.onActivityPaused()
        session.onActivityStopped(changingConfigurations = true)
        assertNull(session.stopReasonFor(runId))
        session.onActivityResumed(windowFocused = true)
        assertTrue(session.canContinueRun(runId))
        assertEquals(runId, session.currentRunId())

        // 真正进入后台：撤销运行资格并记系统中断；之后用户取消请求不能覆盖系统中断原因。
        session.onActivityPaused()
        session.onActivityStopped(changingConfigurations = false)
        assertEquals(ExportStopReason.LeftForeground, session.stopReasonFor(runId))
        session.markUserCancelled(runId)
        assertEquals(ExportStopReason.LeftForeground, session.stopReasonFor(runId))
        assertFalse(session.canContinueRun(runId))

        session.finishRun(runId)
        session.onActivityResumed()
        assertEquals(ExportRunStart.Started("run-2"), session.beginRun(ExportRunKind.Single))
    }

    @Test
    fun screenOffAndLockRevokeWithDistinctReason() {
        val session = foregroundSession()
        session.attachHost()
        session.onActivityResumed()
        val runId = (session.beginRun(ExportRunKind.AiClips) as ExportRunStart.Started).runId

        session.onScreenState(screenInteractive = false, keyguardLocked = true)
        assertEquals(ExportStopReason.ScreenLocked, session.stopReasonFor(runId))
        assertFalse(session.canContinueRun(runId))
        session.finishRun(runId)
    }

    @Test
    fun encodingWaitsForProgressUiReadyAndForeground() = runTest {
        val session = foregroundSession()
        session.attachHost()
        session.onActivityResumed()
        val runId = (session.beginRun(ExportRunKind.Single) as ExportRunStart.Started).runId
        assertFalse(session.canStartEncoding(runId))

        val wait = async { session.awaitEncodingStart(runId) }
        runCurrent()
        assertFalse(wait.isCompleted)

        session.setProgressUiReady(true)
        runCurrent()
        assertTrue(wait.await())
        assertTrue(session.canStartEncoding(runId))

        // 进度界面卸载后不开始新编码；再次显示时恢复。
        session.setProgressUiReady(false)
        assertFalse(session.canStartEncoding(runId))
        session.setProgressUiReady(true)
        assertTrue(session.canStartEncoding(runId))
    }

    @Test
    fun backgroundBeforeEncodingReturnsFalseWithoutMarkingUserCancelled() = runTest {
        val session = foregroundSession()
        session.attachHost()
        session.onActivityResumed()
        val runId = (session.beginRun(ExportRunKind.Single) as ExportRunStart.Started).runId
        val wait = async { session.awaitEncodingStart(runId) }
        runCurrent()
        session.onActivityPaused()
        assertNull(session.stopReasonFor(runId))
        session.onActivityStopped(changingConfigurations = false)
        runCurrent()
        assertFalse(wait.await())
        assertEquals(ExportStopReason.LeftForeground, session.stopReasonFor(runId))
    }

    @Test
    fun userCancelledAndSystemInterruptionAreDistinctAndOldRunCannotAffectNewRun() {
        val session = foregroundSession()
        session.attachHost()
        session.onActivityResumed()
        val first = (session.beginRun(ExportRunKind.Single) as ExportRunStart.Started).runId
        session.markUserCancelled(first)
        assertEquals(ExportStopReason.UserCancelled, session.stopReasonFor(first))
        session.finishRun(first)

        val second = (session.beginRun(ExportRunKind.ProjectBatch) as ExportRunStart.Started).runId
        assertNull(session.stopReasonFor(second))
        // 旧任务/旧回调只按运行 ID 生效，不能撤销新运行。
        session.markUserCancelled(first)
        session.markProcessInterrupted(first)
        session.finishRun(first)
        assertNull(session.stopReasonFor(second))
        assertTrue(session.canContinueRun(second))

        session.onScreenState(screenInteractive = false, keyguardLocked = true)
        assertEquals(ExportStopReason.ScreenLocked, session.stopReasonFor(second))
        assertNotNull(session.stopReasonFor(second))
    }

    @Test
    fun admissionWaitsForTemporaryFocusLossAndRotationWithoutRecordingStop() = runTest {
        val session = foregroundSession()
        session.attachHost()
        session.onActivityResumed()
        val runId = (session.beginRun(ExportRunKind.Single) as ExportRunStart.Started).runId

        // 临时窗口失焦（确认弹窗/权限弹窗/分屏失焦）：挂起等待，不记录取消或中断。
        session.onWindowFocusChanged(false)
        assertFalse(session.canContinueRun(runId))
        assertNull(session.stopReasonFor(runId))
        val focusWait = async { session.awaitAdmission(runId) }
        runCurrent()
        assertFalse(focusWait.isCompleted)
        session.onWindowFocusChanged(true)
        runCurrent()
        assertTrue(focusWait.await())
        assertNull(session.stopReasonFor(runId))

        // 旋转/配置重建期间暂停准入，重建后恢复；运行身份与停止原因均保持。
        session.onActivityPaused()
        session.onWindowFocusChanged(false)
        session.onActivityStopped(changingConfigurations = true)
        val rotationWait = async { session.awaitAdmission(runId) }
        runCurrent()
        assertFalse(rotationWait.isCompleted)
        assertNull(session.stopReasonFor(runId))
        session.onActivityResumed(windowFocused = true)
        runCurrent()
        assertTrue(rotationWait.await())
        assertEquals(runId, session.currentRunId())
        assertNull(session.stopReasonFor(runId))
    }

    @Test
    fun admissionReturnsFalseOnBackgroundScreenOffAndUserCancelWhileWaiting() = runTest {
        val session = foregroundSession()
        session.attachHost()
        session.onActivityResumed()
        val run1 = (session.beginRun(ExportRunKind.Single) as ExportRunStart.Started).runId
        session.onActivityPaused()
        val backgroundWait = async { session.awaitAdmission(run1) }
        runCurrent()
        assertFalse(backgroundWait.isCompleted)
        session.onActivityStopped(changingConfigurations = false)
        runCurrent()
        assertFalse(backgroundWait.await())
        assertEquals(ExportStopReason.LeftForeground, session.stopReasonFor(run1))
        session.finishRun(run1)

        session.onActivityResumed()
        val run2 = (session.beginRun(ExportRunKind.ProjectBatch) as ExportRunStart.Started).runId
        session.onWindowFocusChanged(false)
        val screenWait = async { session.awaitAdmission(run2) }
        runCurrent()
        assertFalse(screenWait.isCompleted)
        session.onScreenState(screenInteractive = false, keyguardLocked = true)
        runCurrent()
        assertFalse(screenWait.await())
        assertEquals(ExportStopReason.ScreenLocked, session.stopReasonFor(run2))
        session.finishRun(run2)

        session.onScreenState(screenInteractive = true, keyguardLocked = false)
        session.onActivityResumed()
        session.onWindowFocusChanged(false)
        val run3 = (session.beginRun(ExportRunKind.AiClips) as ExportRunStart.Started).runId
        val cancelWait = async { session.awaitAdmission(run3) }
        runCurrent()
        assertFalse(cancelWait.isCompleted)
        session.markUserCancelled(run3)
        runCurrent()
        assertFalse(cancelWait.await())
        assertEquals(ExportStopReason.UserCancelled, session.stopReasonFor(run3))
        session.finishRun(run3)
    }

    @Test
    fun staleProgressReadyFromFinishedRunCannotAdmitNextRun() = runTest {
        val session = foregroundSession()
        session.attachHost()
        session.onActivityResumed()
        val first = (session.beginRun(ExportRunKind.Single) as ExportRunStart.Started).runId
        session.setProgressUiReady(true)
        assertTrue(session.canStartEncoding(first))
        session.finishRun(first)

        val second = (session.beginRun(ExportRunKind.Single) as ExportRunStart.Started).runId
        // 旧运行的 UI ready 布尔已在 begin/finish 清理，不能误放行新运行。
        assertFalse(session.canStartEncoding(second))
        val wait = async { session.awaitEncodingStart(second) }
        runCurrent()
        assertFalse(wait.isCompleted)
        session.setProgressUiReady(true)
        runCurrent()
        assertTrue(wait.await())
        assertTrue(session.canStartEncoding(second))
    }

    @Test
    fun permissionReturnBeforeWindowFocusRestoredAllowsStartRequestButEncodingStillWaits() = runTest {
        val session = foregroundSession()
        session.attachHost()
        session.onActivityResumed()
        // 权限弹窗关闭瞬间窗口焦点可能尚未恢复：允许发起导出请求，但不能在失焦时开始编码。
        session.onWindowFocusChanged(false)
        assertTrue("权限回调瞬间焦点尚未恢复不应误拒绝前台导出", session.canRequestStart())
        val started = session.beginRun(ExportRunKind.Single)
        assertTrue(started is ExportRunStart.Started)
        val runId = (started as ExportRunStart.Started).runId
        session.setProgressUiReady(true)
        assertFalse(session.canStartEncoding(runId))
        val wait = async { session.awaitEncodingStart(runId) }
        runCurrent()
        assertFalse("失焦期间不得开始编码", wait.isCompleted)
        session.onWindowFocusChanged(true)
        runCurrent()
        assertTrue(wait.await())

        // 真正进入后台/锁屏时仍必须拒绝发起导出。
        session.finishRun(runId)
        session.onActivityPaused()
        assertFalse(session.canRequestStart())
        session.onActivityResumed()
        session.onScreenState(screenInteractive = false, keyguardLocked = true)
        assertFalse(session.canRequestStart())
        session.onScreenState(screenInteractive = true, keyguardLocked = true)
        assertFalse(session.canRequestStart())
    }

    @Test
    fun temporarySuspensionIsTrueOnlyForActiveUnrevokedRun() {
        val session = foregroundSession()
        session.attachHost()
        session.onActivityResumed()
        val runId = (session.beginRun(ExportRunKind.Single) as ExportRunStart.Started).runId
        assertFalse(session.isTemporarilySuspended(runId))

        // 取消确认框/权限弹窗/分屏失焦/旋转：仅挂起等待，不标记系统中断。
        session.onWindowFocusChanged(false)
        assertTrue(session.isTemporarilySuspended(runId))
        assertTrue(session.isTemporarilySuspended(runId))
        session.onActivityPaused()
        assertTrue(session.isTemporarilySuspended(runId))
        session.onActivityStopped(changingConfigurations = true)
        assertTrue(session.isTemporarilySuspended(runId))
        assertNull(session.stopReasonFor(runId))
        session.onActivityResumed(windowFocused = true)
        assertFalse(session.isTemporarilySuspended(runId))

        // 系统撤销/用户取消/运行结束或旧运行 ID 均不属于临时挂起。
        session.onScreenState(screenInteractive = false, keyguardLocked = true)
        assertFalse(session.isTemporarilySuspended(runId))
        session.finishRun(runId)
        assertFalse(session.isTemporarilySuspended(runId))

        session.onScreenState(screenInteractive = true, keyguardLocked = false)
        session.onActivityResumed()
        val next = (session.beginRun(ExportRunKind.ProjectBatch) as ExportRunStart.Started).runId
        session.onWindowFocusChanged(false)
        assertTrue(session.isTemporarilySuspended(next))
        assertFalse("旧运行 ID 不得影响新运行判断", session.isTemporarilySuspended(runId))
        session.markUserCancelled(next)
        assertFalse(session.isTemporarilySuspended(next))
        session.finishRun(next)
    }

    @Test
    fun unattachedLegacySessionRemainsPermissiveForPureJvmTests() {
        val session = ExportForegroundSession()
        val started = session.beginRun(ExportRunKind.Single)
        assertTrue(started is ExportRunStart.Started)
        val runId = (started as ExportRunStart.Started).runId
        assertTrue(session.canStartEncoding(runId))
        assertTrue(session.canContinueRun(runId))
        assertTrue(session.canRequestStart())
    }

    @Test
    fun onlyAnActualAdmissionWaitCanSuspendTheWatchdog() = runTest {
        val session = foregroundSession()
        session.attachHost()
        session.onActivityResumed()
        val run = session.beginRun(ExportRunKind.Single) as ExportRunStart.Started
        val gate = ExportAdmissionGate(session, run.runId)
        session.onWindowFocusChanged(false)
        assertFalse(gate.waiting)
        val pending = async { gate.awaitAdmission() }
        runCurrent()
        assertTrue(gate.waiting)
        pending.cancel()
        pending.join()
        assertFalse(gate.waiting)

        for (stage in listOf(ExportStage.Encoding, ExportStage.Finalizing, ExportStage.Saving)) {
            var now = 0L
            val detector = ExportStallDetector("test", 1000000L, 30, 180000L) { now }
            detector.onStage(stage)
            repeat(18) {
                now += 10000L
                if (gate.waiting) detector.onActivity()
                assertEquals(it == 17, detector.heartbeat(0).stalled)
            }
        }
    }
}
