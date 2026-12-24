package com.pockt48.lrc_to_cc_video.ui.editor

import android.os.Build
import com.pockt48.lrc_to_cc_video.data.capability.AndroidDeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.data.export.scanAvcSurfaceEncoders
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualTrialCapabilityTest {
    @Test
    fun supportedRatioCanBePreviewedWithoutClaimingHardwareIdentity() = runBlocking {
        val query = AndroidDeclarationCapabilityQuery(Dispatchers.IO)
        val state = MutableStateFlow(EditorUiState(
            projectId = "local", ready = true, frameRateFps = 30,
            style = VideoStyle(size = VideoSize.PORTRAIT_MEDIUM),
        ))
        val encoders = scanAvcSurfaceEncoders().encoders
        val supported = encoders.any { it.supports(1280, 720, 30) }
        val spec = OutputSpec(1280, 720, 30)
        val declaration = query.query(spec)
        if (Build.VERSION.SDK_INT == 28) assertEquals(CapabilityQueryResult.QueryFailed, declaration)
        val controller = VisualTrialController(
            this, state, null, query,
            commit = { _, _ -> error("试用不应写草稿") },
            publish = { _, _ -> error("试用不应发布") },
        )
        controller.start(ratio = "16:9")
        val result = withTimeout(10_000L) { state.first { it.trial?.loading == false } }
        assertEquals(VideoSize.PORTRAIT_MEDIUM, result.style.size)
        val trial = checkNotNull(result.trial)
        if (declaration is CapabilityQueryResult.Supported || (Build.VERSION.SDK_INT == 28 && supported)) {
            assertEquals(trial.error, VideoSize.LANDSCAPE_MEDIUM, trial.style?.size)
        } else {
            assertTrue(trial.style == null && (trial.error != null || trial.options.isNotEmpty()))
        }
    }
}
