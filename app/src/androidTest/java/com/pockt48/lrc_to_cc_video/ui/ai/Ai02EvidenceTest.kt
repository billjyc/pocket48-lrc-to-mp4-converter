package com.pockt48.lrc_to_cc_video.ui.ai

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * AI-02 关键页面渲染证据（Fake 状态夹具，非真实服务数据）。
 * 截图写入 files/ai02-evidence，通过 adb run-as 归档到 docs/optimization/ai-02/evidence。
 */
class Ai02EvidenceTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = File(context.filesDir, "ai02-evidence")

    @Before
    fun prepare() {
        directory.mkdirs()
    }

    @Test
    fun loginDark() = capture("a02-login-dark", AiTestStates.baseState(AiScreen.Login, loggedIn = false), dark = true)

    @Test
    fun loginLight() = capture("a02-login-light", AiTestStates.baseState(AiScreen.Login, loggedIn = false), dark = false)

    @Test
    fun consentDark() = capture("a04-consent-dark", AiTestStates.consentState(agreed = true))

    @Test
    fun transferDark() = capture("a05-transfer-dark", AiTestStates.transferState())

    @Test
    fun runningDark() = capture("a06-running-dark", AiTestStates.runningState())

    @Test
    fun partialDark() = capture("a07-partial-dark", AiTestStates.partialState())

    @Test
    fun highlightsDark() = capture("a08-highlights-dark", AiTestStates.resultsState())

    @Test
    fun highlightsLight() = capture("a08-highlights-light", AiTestStates.resultsState(), dark = false)

    @Test
    fun summaryDark() = capture("a09-summary-dark", AiTestStates.resultsState(tab = AiResultTab.Summary))

    @Test
    fun danmuDark() = capture("a10-danmu-dark", AiTestStates.resultsState(tab = AiResultTab.Danmu))

    @Test
    fun reanalysisDark() = capture("a11-reanalysis-dark", AiTestStates.reanalysisState())

    @Test
    fun previewDark() = capture(
        "a12-preview-dark",
        AiTestStates.previewState(),
        player = FakeAiVideoPlayer(),
    )

    @Test
    fun highlightsNarrowLargeFont() = capture(
        "a08-highlights-360-large-font",
        AiTestStates.resultsState(),
        width = 360.dp,
        fontScale = 1.3f,
    )

    @Test
    fun consentNarrowLargeFontLight() = capture(
        "a04-consent-360-large-font-light",
        AiTestStates.consentState(agreed = true),
        dark = false,
        width = 360.dp,
        fontScale = 1.3f,
    )

    private fun capture(
        name: String,
        state: AiWorkspaceUiState,
        dark: Boolean = true,
        width: Dp? = null,
        fontScale: Float = 1f,
        player: FakeAiVideoPlayer? = null,
    ) {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = dark) {
                val density = LocalDensity.current
                val widthModifier = if (width != null) Modifier.requiredWidth(width) else Modifier.fillMaxSize()
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(
                        widthModifier.fillMaxHeight().background(androidx.compose.material3.MaterialTheme.colorScheme.background)
                            .testTag("ai-evidence-root"),
                        contentAlignment = androidx.compose.ui.Alignment.TopStart,
                    ) {
                        AiWorkspaceScreen(
                            state = state,
                            onEvent = {},
                            onPickVideo = {},
                            onOpenSettings = {},
                            videoPlayer = player,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        if (player != null) {
            compose.waitUntil(5_000) { player.seeks.isNotEmpty() }
        }
        val bitmap = compose.onNodeWithTag("ai-evidence-root").captureToImage().asAndroidBitmap()
        write(name, bitmap)
    }

    private fun write(name: String, bitmap: Bitmap) {
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
