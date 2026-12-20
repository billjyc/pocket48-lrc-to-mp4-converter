package com.pockt48.lrc_to_cc_video.ui.settings

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.MainActivity
import com.pockt48.lrc_to_cc_video.data.settings.workspacePreferences
import java.util.UUID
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

class OutputSettingsTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(WorkspacePreferencesSnapshotRule()).around(compose)

    @Test
    fun canEditDefaultPictureViaExportEntryAndSaveAValidatedFolder() {
        compose.onNodeWithText("设置").performClick()
        compose.onNodeWithText("默认导出设置").performScrollTo().performClick()
        compose.onNodeWithText("输出帧率").assertDoesNotExist()
        compose.onNodeWithText("24 FPS").assertDoesNotExist()
        // UX-06：默认导出设置只读展示摘要，不出现可编辑的比例/分辨率选项。
        compose.onNodeWithText("当前默认画面").assertExists()
        // 只读摘要可能包含任意已保存比例，不可点击才是只读语义。
        compose.onNode(hasText("8:3") and hasClickAction()).assertDoesNotExist()
        compose.onNode(hasText("16:9") and hasClickAction()).assertDoesNotExist()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("前往默认画面设置").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("前往默认画面设置").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("默认画面").fetchSemanticsNodes().isNotEmpty()
        }
        // 先归一化到另一组配置，确保后续 8:3/960×360 一定产生脏状态并可验证保存；
        // 测试结束后由快照规则恢复测试前的真实用户配置。
        select("16:9")
        select("1920×1080")
        if (compose.onAllNodesWithText("保存新项目默认样式").fetchSemanticsNodes()
                .any { !it.config.contains(SemanticsProperties.Disabled) }
        ) {
            compose.onNodeWithText("保存新项目默认样式").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("设置已保存。").fetchSemanticsNodes().isNotEmpty()
            }
        }
        select("8:3")
        select("960×360")
        compose.onNodeWithText("当前生效尺寸：960×360").performScrollTo().assertExists()
        // 保存按钮位于固定底栏，不在滚动容器内。
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("保存新项目默认样式").fetchSemanticsNodes()
                .any { !it.config.contains(SemanticsProperties.Disabled) }
        }
        compose.onNodeWithText("保存新项目默认样式").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("设置已保存。").fetchSemanticsNodes().isNotEmpty()
        }
        // 从默认画面返回后回到默认导出设置，摘要立即显示已保存新规格。
        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("960×360").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("8:3").performScrollTo().assertExists()
        compose.onNodeWithContentDescription("返回").performClick()
        // 首页只保留「默认画面」一行分辨率摘要；默认导出设置行仅说明格式与音轨。
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("960×360", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("MP4 · H.264 · 无音频").assertExists()

        compose.onNodeWithText("存储管理").performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("../other")
        compose.onNodeWithText("保存文件夹").assertIsNotEnabled()
        val folder = "幕刻回放测试-${UUID.randomUUID().toString().take(8)}"
        compose.onNode(hasSetTextAction()).performTextReplacement(folder)
        select("保存文件夹")
        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("相册 · Movies/$folder").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("存储管理").performScrollTo().performClick()
        compose.onNodeWithText(folder).assertExists()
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
