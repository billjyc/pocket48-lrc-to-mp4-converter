package com.pockt48.lrc_to_cc_video.testing

import android.app.Instrumentation
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.runner.Description
import org.junit.runner.notification.RunListener

/**
 * vivo/iQOO 仪器化测试前台引导（通过 `-e listener` 注入）。
 *
 * Funtouch/OriginOS 会拦截后台进程启动 Activity，Compose/ActivityScenario 测试自带的 Activity
 * 无法弹出，`am instrument` 卡在 `run started` 且不产生失败断言。这里在每个需要 Activity 的用例
 * 开始前（JUnit 规则执行前）以 shell 身份拉起 MainActivity 建立应用任务栈；非 vivo 设备与
 * 纯 headless 用例（无 Compose/ActivityScenario 规则字段）不执行引导，避免误触导出前台门禁。
 */
class VivoForegroundBootstrapListener : RunListener() {
    override fun testStarted(description: Description) {
        if (!isVivoDevice()) return
        if (!needsActivityBootstrap(description.className)) return
        try {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val target = instrumentation.targetContext
            val component = target.packageManager.getLaunchIntentForPackage(target.packageName)
                ?.component
                ?: return
            shell(instrumentation, "am start -W -n ${component.packageName}/${component.className}")
            Thread.sleep(BOOTSTRAP_SETTLE_MS)
        } catch (error: Throwable) {
            android.util.Log.w(TAG, "vivo foreground bootstrap skipped", error)
        }
    }

    private fun needsActivityBootstrap(className: String): Boolean = runCatching {
        val clazz = Class.forName(className, false, javaClass.classLoader)
        generateSequence(clazz) { it.superclass }
            .flatMap { it.declaredFields.asSequence() }
            .any { field ->
                val type = field.type.name
                type.startsWith("androidx.compose.ui.test") ||
                    type.startsWith("androidx.test.core.app.ActivityScenario") ||
                    type.startsWith("androidx.test.ext.junit.rules.ActivityScenarioRule")
            }
    }.getOrDefault(className.contains(".ui."))

    private fun isVivoDevice(): Boolean {
        val names = listOf(Build.MANUFACTURER, Build.BRAND).map { it.orEmpty().lowercase() }
        return names.any { "vivo" in it || "iqoo" in it } || vivoSystemProperty().isNotBlank()
    }

    private fun vivoSystemProperty(): String = runCatching {
        val properties = Class.forName("android.os.SystemProperties")
        properties.getMethod("get", String::class.java).invoke(null, "ro.vivo.os.name") as? String ?: ""
    }.getOrDefault("")

    private fun shell(instrumentation: Instrumentation, command: String) {
        val descriptor = instrumentation.uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
    }

    private companion object {
        const val TAG = "VivoBootstrap"
        const val BOOTSTRAP_SETTLE_MS = 500L
    }
}
