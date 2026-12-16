package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** 采集 B-03 输出规格浮层关键真实渲染状态（测试夹具状态，不代表真机编码认证）。 */
class Ux03B03EvidenceTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "ux03-b03-evidence")

    @Before
    fun prepare() {
        dir.mkdirs()
    }

    private fun spec(width: Int = 1280, height: Int = 720, fps: Int = 30) = OutputSpec(width, height, fps)

    private fun show(
        editor: MutableState<EditorUiState>,
        width: Dp? = null,
        fontScale: Float = 1f,
        darkTheme: Boolean = true,
    ) {
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = darkTheme) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(
                        if (width != null) Modifier.requiredWidth(width).fillMaxHeight()
                        else Modifier.fillMaxSize(),
                    ) {
                        EditorWorkspaceScreen(
                            state = editor.value,
                            createPreview = { _, _ ->
                                PreviewPainter {
                                    object : PreviewFrame {
                                        override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
                                    }
                                }
                            },
                            playback = playback,
                            onEvent = {},
                            onBack = {},
                            onTemplate = {},
                            onLibrary = {},
                            loadImage = { _, _ -> error("Unexpected image request") },
                            loadVideoThumbnail = { _, _ -> null },
                            outputChoices = WorkspaceOutput(
                                null,
                                editor.value.style.size,
                                emptyList(),
                                setOf(editor.value.style.size),
                            ),
                            onOutputRequest = {},
                            onGenerate = {},
                            onFullscreen = {},
                        )
                    }
                }
            }
        }
    }

    private fun openAndCapture(name: String) {
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("output-spec-overlay").assertExists()
        compose.waitForIdle()
        captureRoot(name)
    }

    private fun captureRoot(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun unverifiedBlockState() {
        val currentSpec = spec()
        val state = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 30,
            capability = OutputSpecOverlayFixtures.capability(
                spec = currentSpec,
                state = CapabilityState.Unverified,
                declaration = CapabilityQueryResult.Supported(listOf(OutputSpecOverlayFixtures.encoder)),
                verifiedMatch = VerifiedMatchResult.NotMatched,
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
            ),
        )
        show(mutableStateOf(state))
        openAndCapture("01-overlay-unverified-block")
    }

    @Test
    fun verifiedAvailableState() {
        val currentSpec = spec(fps = 24)
        val state = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 24,
            capability = OutputSpecOverlayFixtures.capability(
                spec = currentSpec,
                state = CapabilityState.Available,
                declaration = CapabilityQueryResult.Supported(listOf(OutputSpecOverlayFixtures.encoder)),
                verifiedMatch = OutputSpecOverlayFixtures.verifiedMatch(currentSpec),
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
            ),
        )
        show(mutableStateOf(state))
        openAndCapture("02-overlay-verified-24fps")
    }

    @Test
    fun queryFailedWarningState() {
        val currentSpec = spec()
        val state = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 30,
            capability = OutputSpecOverlayFixtures.capability(
                spec = currentSpec,
                state = CapabilityState.QueryFailed,
                declaration = CapabilityQueryResult.QueryFailed,
                verifiedMatch = VerifiedMatchResult.NotMatched,
                policy = ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
            ),
        )
        show(mutableStateOf(state))
        openAndCapture("03-overlay-query-failed-warning")
    }

    @Test
    fun pendingDecisionState() {
        val currentSpec = spec()
        val state = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 30,
            capability = OutputSpecOverlayFixtures.capability(
                spec = currentSpec,
                state = null,
                declaration = CapabilityQueryResult.QueryFailed,
                policy = ExportPolicyResolution.PendingDecision("ambiguous-encoder-match", "pending"),
            ),
        )
        show(mutableStateOf(state))
        openAndCapture("04-overlay-pending-decision")
    }

    @Test
    fun loadingState() {
        val currentSpec = spec()
        val state = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 30,
            capability = OutputSpecOverlayFixtures.capability(
                spec = currentSpec,
                state = null,
                declaration = CapabilityQueryResult.NotQueried,
                policy = null,
                loading = true,
            ),
        )
        show(mutableStateOf(state))
        openAndCapture("05-overlay-loading")
    }

    @Test
    fun aspectChangeConfirmationDialog() {
        val state = OutputSpecOverlayFixtures.state(
            size = VideoSize.MEDIUM,
            frameRateFps = 30,
        )
        show(mutableStateOf(state))
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("output-resolution-720p").performClick()
        compose.onNodeWithTag("output-aspect-dialog").assertExists()
        compose.waitForIdle()
        val dialog = compose.onNodeWithTag("output-aspect-dialog").captureToImage().asAndroidBitmap()
        File(dir, "06-overlay-aspect-confirm-dialog.png").outputStream().use {
            dialog.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun lightThemeLargeFontNarrowScreen() {
        val currentSpec = spec()
        val state = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 30,
            capability = OutputSpecOverlayFixtures.capability(
                spec = currentSpec,
                state = CapabilityState.Unsupported,
                declaration = CapabilityQueryResult.Unsupported,
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
            ),
        )
        show(mutableStateOf(state), width = 360.dp, fontScale = 1.5f, darkTheme = false)
        openAndCapture("07-overlay-360dp-large-font-light")
    }
}
