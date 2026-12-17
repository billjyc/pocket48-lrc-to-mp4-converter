package com.pockt48.lrc_to_cc_video.data.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiRuntimeConfig
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskStart
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DisabledAiBackendTest {
    private val request = AiAudioUploadRequest(
        assetId = "asset-1",
        danmaku = AiDanmaku.None,
        options = AiCreateOptions("zh", true),
    )

    @Test
    fun disabledRepositoryNeverCallsNetworkAndExposesNoSessionOrCache() = runTest {
        val repository = DisabledAiRepository()
        repository.restoreSession()
        assertEquals(AiSessionState.LoggedOut, repository.session.value)
        assertFalse(repository.capabilities.value.gate.canAnalyze)
        assertEquals(AiCapabilitiesState.Disabled, repository.capabilities.value)

        val expected = AiFailure.CapabilityDisabled("ai_service_disabled")
        assertEquals(expected, repository.login(AiTestFixtures.server, "demo", "example").failure())
        assertEquals(expected, repository.refreshCapabilities().failure())
        assertEquals(expected, repository.declareAudioUpload("op", AiTestFixtures.examples().declare).failure())
        assertEquals(expected, repository.completeAudioUpload("up_demo").failure())
        assertEquals(expected, repository.discardAudioUpload("up_demo").failure())
        assertEquals(expected, repository.createJob("op", AiTestFixtures.examples().create).failure())
        assertEquals(expected, repository.retryJob("job_demo").failure())
        assertEquals(expected, repository.cancelJob("job_demo").failure())
        assertEquals(expected, repository.reanalyzeHighlights("job_demo", "op", AiTestFixtures.examples().reanalysis).failure())
        assertEquals(expected, repository.syncJob("job_demo").failure())
        assertNull(repository.jobSnapshot("job_demo"))
        assertTrue(repository.logout() is AiCallResult.Success)
    }

    @Test
    fun disabledUploadsRejectSubmitAndNeverExposeTasks() = runTest {
        val uploads = DisabledAiAudioUploads()
        val rejected = uploads.submit(request, forceNew = true) as AiUploadTaskStart.Rejected
        assertEquals("ai_service_disabled", rejected.error.code)
        assertFalse(rejected.error.retryable)
        assertTrue(uploads.states.value.isEmpty())
        assertTrue(uploads.restore().isEmpty())
        assertFalse(uploads.resume("task-1"))
        uploads.cancel("task-1")
        assertNull(uploads.observe("task-1").value)
    }

    @Test
    fun runtimeServiceGateDefaultsClosedAndOpensOnlyWithFakeOrExplicitProduction() {
        assertFalse(AiRuntimeConfig().serviceEnabled)
        assertFalse(AiRuntimeConfig(fakeMode = false, productionEnabled = false).serviceEnabled)
        assertTrue(AiRuntimeConfig(fakeMode = true).serviceEnabled)
        assertTrue(AiRuntimeConfig(fakeMode = false, productionEnabled = true).serviceEnabled)
    }

    private fun AiCallResult<*>.failure(): AiFailure = (this as AiCallResult.Failure).failure
}
