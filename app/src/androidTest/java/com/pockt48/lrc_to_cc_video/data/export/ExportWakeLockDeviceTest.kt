package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 导出 PARTIAL_WAKE_LOCK 生命周期：仅导出期间持有、续期、切换任务释放、幂等清理。 */
@RunWith(AndroidJUnit4::class)
class ExportWakeLockDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    @Test
    fun acquireRenewSwitchAndReleaseAreBoundedAndIdempotent() {
        val controller = ExportWakeLock(context, tagPrefix = "muke:test")
        try {
            assertFalse(controller.isHeld)
            assertNull(controller.heldTaskId)
            assertTrue("获取测试 WakeLock 失败", controller.acquire("task-a", 60_000L))
            assertTrue(controller.isHeld)
            assertEquals("task-a", controller.heldTaskId)
            assertTrue(controller.acquire("task-a", 60_000L))
            assertTrue(controller.renew("task-a", 60_000L))
            assertFalse("不得为其他任务续期", controller.renew("other", 60_000L))
            val power = dumpPower()
            assertTrue("系统电源状态中应存在本应用持有的导出 WakeLock", power.contains("muke:test:task-a"))
            assertTrue(controller.acquire("task-b", 60_000L))
            assertEquals("新任务应替换旧任务锁", "task-b", controller.heldTaskId)
            controller.release("task-a")
            assertTrue("释放过期任务不得释放当前任务锁", controller.isHeld)
            controller.release()
            assertFalse(controller.isHeld)
            assertNull(controller.heldTaskId)
            controller.release()
            controller.release("task-b")
            assertFalse(controller.isHeld)
        } finally {
            controller.release()
        }
    }

    private fun dumpPower(): String {
        val pfd: ParcelFileDescriptor = instrumentation.uiAutomation.executeShellCommand("dumpsys power")
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().toString(Charsets.UTF_8) }
    }
}
