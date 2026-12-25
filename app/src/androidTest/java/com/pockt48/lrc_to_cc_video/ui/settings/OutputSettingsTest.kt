package com.pockt48.lrc_to_cc_video.ui.settings

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.provider.DocumentsContract
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.MainActivity
import com.pockt48.lrc_to_cc_video.data.settings.workspacePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.util.UUID

class OutputSettingsTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(WorkspacePreferencesSnapshotRule()).around(compose)

    @Test
    fun editDefaultPictureAndSaveOnlyAValidatedPickerResult() {
        compose.onNodeWithText("设置").performClick()
        compose.onNodeWithText("默认导出设置").assertDoesNotExist()
        compose.onNodeWithText("输出帧率").assertDoesNotExist()
        compose.onNodeWithText("24 FPS").assertDoesNotExist()
        compose.onNode(hasText("8:3") and hasClickAction()).assertDoesNotExist()
        compose.onNode(hasText("16:9") and hasClickAction()).assertDoesNotExist()
        select("默认画面")
        // 先归一化到另一组配置，确保后续 8:3/960×360 一定产生脏状态并可验证保存；
        // 测试结束后由快照规则恢复测试前的真实用户配置。
        select("16:9")
        select("1920×1080")
        if (compose.onAllNodesWithText("保存").fetchSemanticsNodes()
                .any { !it.config.contains(SemanticsProperties.Disabled) }
        ) {
            compose.onNodeWithText("保存").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("设置已保存。").fetchSemanticsNodes().isNotEmpty()
            }
        }
        select("8:3")
        select("960×360")
        compose.onNodeWithText("当前生效尺寸：960×360").performScrollTo().assertExists()
        // 保存按钮位于固定顶栏，不在滚动容器内。
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("保存").fetchSemanticsNodes()
                .any { !it.config.contains(SemanticsProperties.Disabled) }
        }
        compose.onNodeWithText("保存").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("设置已保存。").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("8:3 · 960×360", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("默认导出设置").assertDoesNotExist()
        select("存储管理")
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        fun pick(id: String?) {
            val response = if (id == null) Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            else Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(
                DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", id),
            ))
            val monitor = instrumentation.addMonitor(IntentFilter(Intent.ACTION_OPEN_DOCUMENT_TREE), response, true)
            try {
                select("选择文件夹")
                compose.waitForIdle()
                assertEquals(1, monitor.hits)
            } finally {
                instrumentation.removeMonitor(monitor)
            }
        }
        val before = compose.onNodeWithTag("settings-folder").fetchSemanticsNode().config[SemanticsProperties.Text]
        pick(null)
        pick("primary:Movies/../other")
        compose.onNodeWithText("原保存位置未变", substring = true).assertExists()
        assertEquals(before, compose.onNodeWithTag("settings-folder").fetchSemanticsNode().config[SemanticsProperties.Text])
        val folder = "DCIM/幕刻回放测试/${UUID.randomUUID().toString().take(8)}"
        pick("primary:$folder")
        compose.waitUntil(10_000) { compose.onAllNodesWithText(folder).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("相册 · $folder").fetchSemanticsNodes().isNotEmpty()
        }
        select("存储管理")
        compose.onNodeWithText(folder).assertExists()
        assertEquals(folder, runBlocking { instrumentation.targetContext.workspacePreferences.data.first()[folderKey] })
        // 原始偏好（含用户非默认自定义项）由 WorkspacePreferencesSnapshotRule 在 finally 中恢复。
    }

    @Test
    fun snapshotRuleRestoresNonDefaultPreferencesAfterSuccessfulTest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val customFolder = "自定义目录-${UUID.randomUUID().toString().take(6)}"
        runBlocking(Dispatchers.IO) {
            context.workspacePreferences.edit { prefs ->
                prefs[folderKey] = customFolder
                prefs[sizeKey] = "PORTRAIT_MEDIUM"
                prefs[widthKey] = 720
                prefs[fontKey] = 30
            }
        }
        val body = object : Statement() {
            override fun evaluate() {
                runBlocking(Dispatchers.IO) {
                    context.workspacePreferences.edit { prefs ->
                        prefs[folderKey] = "测试临时目录"
                        prefs[sizeKey] = "SMALL"
                        prefs[widthKey] = 960
                        prefs[fontKey] = 20
                    }
                }
            }
        }
        WorkspacePreferencesSnapshotRule()
            .apply(body, Description.createTestDescription(javaClass, "success"))
            .evaluate()

        val restored = runBlocking(Dispatchers.IO) { context.workspacePreferences.data.first() }
        assertEquals(customFolder, restored[folderKey])
        assertEquals("PORTRAIT_MEDIUM", restored[sizeKey])
        assertEquals(720, restored[widthKey])
        assertEquals(30, restored[fontKey])
    }

    @Test
    fun snapshotRuleRestoresNonDefaultPreferencesWhenTestBodyThrows() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val customFolder = "自定义目录-${UUID.randomUUID().toString().take(6)}"
        runBlocking(Dispatchers.IO) {
            context.workspacePreferences.edit { prefs ->
                prefs[folderKey] = customFolder
                prefs[sizeKey] = "PORTRAIT_MEDIUM"
                prefs[widthKey] = 720
                prefs[fontKey] = 30
            }
        }
        val failing = object : Statement() {
            override fun evaluate() {
                runBlocking(Dispatchers.IO) {
                    context.workspacePreferences.edit { prefs ->
                        prefs[folderKey] = "失败前的临时写入"
                        prefs[sizeKey] = "SMALL"
                        prefs[widthKey] = 960
                        prefs[fontKey] = 20
                    }
                }
                throw AssertionError("模拟测试断言失败")
            }
        }
        val error = runCatching {
            WorkspacePreferencesSnapshotRule()
                .apply(failing, Description.createTestDescription(javaClass, "failure"))
                .evaluate()
        }.exceptionOrNull()

        assertTrue("期望原测试失败继续抛出：$error", error is AssertionError)
        val restored = runBlocking(Dispatchers.IO) { context.workspacePreferences.data.first() }
        assertEquals(customFolder, restored[folderKey])
        assertEquals("PORTRAIT_MEDIUM", restored[sizeKey])
        assertEquals(720, restored[widthKey])
        assertEquals(30, restored[fontKey])
    }

    private fun select(label: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(label).fetchSemanticsNodes().any { !it.config.contains(SemanticsProperties.Disabled) }
        }
        compose.onNodeWithText(label).performScrollTo().performClick()
    }

    private companion object {
        val folderKey = stringPreferencesKey("export_folder")
        val sizeKey = stringPreferencesKey("default_video_size")
        val widthKey = intPreferencesKey("default_video_width_px")
        val fontKey = intPreferencesKey("default_font_px")
    }
}

/** 保存真实测试前全部偏好快照，无论测试通过或断言失败都在 finally 中恢复。 */
private class WorkspacePreferencesSnapshotRule : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val snapshot = runBlocking(Dispatchers.IO) {
                context.workspacePreferences.data.first().asMap().toMap()
            }
            try {
                base.evaluate()
            } finally {
                runBlocking(Dispatchers.IO) {
                    context.workspacePreferences.edit { prefs ->
                        prefs.clear()
                        snapshot.forEach { (key, value) ->
                            @Suppress("UNCHECKED_CAST")
                            prefs[key as Preferences.Key<Any>] = value
                        }
                    }
                }
            }
        }
    }
}
