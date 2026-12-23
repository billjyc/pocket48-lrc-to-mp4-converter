package com.pockt48.lrc_to_cc_video.ui.ai

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** AI-04 恢复状态界面截图证据（真实 Compose 屏幕 + 状态夹具，非真实后端数据）。 */
class Ai04EvidenceScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = File(context.getExternalFilesDir(null), "ai04-screenshots")

    @Before
    fun prepare() {
        directory.mkdirs()
    }

    @Test
    fun cloudCheckingScreen() {
        val state = AiTestStates.baseState(screen = AiScreen.Recovering).copy(
            cloud = AiCloudRecoveryUi(
                liveId = "1341159893559480320",
                phase = AiCloudRecoveryPhase.Checking,
                message = "正在按当前账号与直播 ID 查询云端历史分析结果。",
            ),
        )
        capture("ai04-cloud-checking", state)
    }

    @Test
    fun cloudFailedScreen() {
        val state = AiTestStates.baseState(screen = AiScreen.Recovering).copy(
            cloud = AiCloudRecoveryUi(
                liveId = "1341159893559480320",
                phase = AiCloudRecoveryPhase.Failed,
                message = "暂时无法确认云端状态，请检查网络后重试；不会创建新任务",
                retryable = true,
            ),
        )
        capture("ai04-cloud-failed", state)
    }

    @Test
    fun recoveredResultsScreen() {
        capture("ai04-recovered-results", AiTestStates.resultsState())
    }

    private fun capture(name: String, state: AiWorkspaceUiState) {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1f)) {
                    Box(
                        Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background)
                            .testTag("ai04-screenshot-root"),
                    ) {
                        AiWorkspaceScreen(
                            state = state,
                            onEvent = {},
                            onPickVideo = {},
                            onOpenSettings = {},
                            videoPlayer = FakeAiVideoPlayer(),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        val bitmap = compose.onNodeWithTag("ai04-screenshot-root").captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
