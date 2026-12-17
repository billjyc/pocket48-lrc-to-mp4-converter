package com.pockt48.lrc_to_cc_video.ui.ai

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.MainActivity
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** A01 创作首页实机渲染证据：真实 MainActivity + Debug Fake 装配，未登录状态。 */
class Ai02HomeEvidenceTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = File(context.filesDir, "ai02-evidence")

    @Before
    fun prepare() {
        directory.mkdirs()
    }

    @Test
    fun homeDark() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("发现直播精彩片段").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        capture("a01-home")
    }

    private fun capture(name: String) {
        val bitmap = compose.onNodeWithTag("workspace-home-content").captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
