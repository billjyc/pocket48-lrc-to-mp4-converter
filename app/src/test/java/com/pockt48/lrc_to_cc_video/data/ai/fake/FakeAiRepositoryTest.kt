package com.pockt48.lrc_to_cc_video.data.ai.fake

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorCodes
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSource
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeAiRepositoryTest {
    private val examples = AiTestFixtures.examples()

    private fun repository(initialCapabilities: com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities? = examples.capabilities) =
        FakeAiRepository(
            examples = examples,
            credentials = mapOf("demo" to "example", "other" to "secret"),
            initialCapabilities = initialCapabilities,
            clock = { AiTestFixtures.BASE_TIME_MS },
            keyGenerator = { "fake-key" },
        )

    @Test
    fun offlineFlowSummaryReadableHighlightsFailedThenRetryUpdatesVersion() = runTest {
        val fake = repository()
        val active = fake.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        assertEquals(AiAccountScope.of(AiTestFixtures.server, "demo"), active.scope)
        assertTrue(fake.capabilities.value.gate.canAnalyze)
        assertTrue(fake.capabilities.value.gate.canRequestHighlights)

        val v1 = fake.syncJob("job_demo").requireSuccess()
        assertEquals(AiJobState.PartialFailed, v1.status.status)
        assertEquals(8L, v1.status.revision)
        assertEquals(1L, v1.resultVersion)
        assertEquals("主播与观众互动。", v1.result?.summary?.overview)
        assertEquals("开场", v1.result?.summary?.chapters?.single()?.title)
        assertTrue(v1.result?.highlights.isNullOrEmpty())
        assertEquals("failed", v1.status.modules.highlights.wireValue)
        assertEquals("highlight_timeout", v1.status.error?.code)
        assertTrue(v1.status.error?.retryable == true)
        assertFalse(v1.resultSyncPending)

        assertEquals(v1, fake.jobSnapshot("job_demo"))

        val retryStatus = fake.retryJob("job_demo").requireSuccess()
        assertEquals(AiJobState.Completed, retryStatus.status)
        assertEquals(12L, retryStatus.revision)
        assertEquals(2L, retryStatus.resultVersion)

        val afterRetry = fake.jobSnapshot("job_demo")!!
        assertEquals(1L, afterRetry.resultVersion)
        assertTrue(afterRetry.resultSyncPending)
        assertEquals("主播与观众互动。", afterRetry.result?.summary?.overview)

        val v2 = fake.syncJob("job_demo").requireSuccess()
        assertEquals(2L, v2.resultVersion)
        assertFalse(v2.resultSyncPending)
        assertEquals("回应观众", v2.result?.highlights?.single()?.title)
        assertEquals(11000L, v2.result?.highlights?.single()?.startMs)
        assertEquals(41000L, v2.result?.highlights?.single()?.endMs)
        assertEquals(listOf("s1"), v2.result?.highlights?.single()?.evidenceSegmentIds)
        assertEquals(listOf("d1"), v2.result?.highlights?.single()?.evidenceDanmakuIds)
        assertEquals("主播与观众互动。", v2.result?.summary?.overview)

        val secondRetry = fake.retryJob("job_demo")
        val terminal = secondRetry.requireFailure() as AiFailure.Api
        assertEquals(409, terminal.status)
        assertEquals(AiErrorCodes.TerminalState, terminal.error.code)
        assertFalse(terminal.error.retryable)
    }

    @Test
    fun logoutAndAccountSwitchIsolateCachedSnapshots() = runTest {
        val fake = repository()
        fake.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        val v1 = fake.syncJob("job_demo").requireSuccess()
        assertNotNull(fake.jobSnapshot("job_demo"))

        assertTrue(fake.logout() is AiCallResult.Success)
        assertEquals(AiSessionState.LoggedOut, fake.session.value)
        assertFalse(fake.capabilities.value.gate.canAnalyze)
        assertNull(fake.jobSnapshot("job_demo"))

        fake.login(AiTestFixtures.server, "other", "secret").requireSuccess()
        assertNull(fake.jobSnapshot("job_demo"))
        assertTrue(fake.syncJob("job_demo").requireSuccess().resultVersion >= 0)

        fake.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        val cached = fake.jobSnapshot("job_demo")
        assertNotNull(cached)
        assertEquals(v1.status, cached!!.status)
        assertEquals("主播与观众互动。", cached.result?.summary?.overview)
    }

    @Test
    fun missingCapabilitiesDefaultsDisabledAndBlocksEntries() = runTest {
        val fake = repository(initialCapabilities = null)
        fake.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        assertFalse(fake.capabilities.value.gate.canUpload)
        assertFalse(fake.capabilities.value.gate.canAnalyze)
        assertFalse(fake.capabilities.value.gate.canRequestHighlights)

        val refresh = fake.refreshCapabilities()
        val failure = refresh.requireFailure() as AiFailure.Api
        assertEquals(503, failure.status)
        assertEquals("capabilities_unavailable", failure.error.code)
        assertTrue(failure.error.retryable)
        assertFalse(fake.capabilities.value.gate.canAnalyze)

        assertEquals(
            AiFailure.CapabilityDisabled("analysis"),
            fake.createJob("op", examples.create).requireFailure(),
        )
        assertEquals(
            AiFailure.CapabilityDisabled("upload"),
            fake.declareAudioUpload("up", examples.declare).requireFailure(),
        )
        assertEquals(
            AiFailure.CapabilityDisabled("analysis"),
            fake.retryJob("job_demo").requireFailure(),
        )
        assertFalse(fake.capabilities.value.gate.canAnalyze)
    }

    @Test
    fun invalidCredentialsAndResetAreRepeatable() = runTest {
        val fake = repository()
        val invalid = fake.login(AiTestFixtures.server, "demo", "wrong")
        val failure = invalid.requireFailure() as AiFailure.Api
        assertEquals(401, failure.status)
        assertEquals(AiErrorCodes.InvalidCredentials, failure.error.code)
        assertEquals(AiSessionState.LoggedOut, fake.session.value)

        fake.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        fake.syncJob("job_demo").requireSuccess()
        fake.retryJob("job_demo").requireSuccess()
        fake.reset()

        assertEquals(AiSessionState.LoggedOut, fake.session.value)
        assertFalse(fake.capabilities.value.gate.canAnalyze)
        assertNull(fake.jobSnapshot("job_demo"))

        fake.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        val afterReset = fake.syncJob("job_demo").requireSuccess()
        assertEquals(AiJobState.PartialFailed, afterReset.status.status)
        assertEquals(1L, afterReset.resultVersion)
        assertEquals("主播与观众互动。", afterReset.result?.summary?.overview)
    }

    @Test
    fun fakeDataEntryCoversCreateUploadAndReanalysis() = runTest {
        val fake = FakeAiRepository.fromJson(AiTestFixtures.examplesJson())
        fake.login(AiTestFixtures.server, "demo", "example").requireSuccess()

        val created = fake.createJob("create-op", examples.create).requireSuccess()
        assertEquals("job_demo", created.jobId)
        assertEquals(AiJobState.PartialFailed, created.status)

        assertEquals(examples.grant, fake.declareAudioUpload("up-op", examples.declare).requireSuccess())
        assertEquals(examples.verified, fake.completeAudioUpload("up_demo").requireSuccess())
        assertTrue(fake.discardAudioUpload("up_demo") is AiCallResult.Success)

        assertTrue(fake.syncJob("job_demo") is AiCallResult.Success)
        val reanalyzed = fake.reanalyzeHighlights(
            "job_demo",
            "re-op",
            examples.reanalysis.copy(baseResultVersion = 1),
        )
        assertEquals(2L, reanalyzed.requireSuccess().resultVersion)
        val v2 = fake.syncJob("job_demo").requireSuccess()
        assertEquals("回应观众", v2.result?.highlights?.single()?.title)
    }

    @Test
    fun createdJobBindsResultsToSubmittedSourceAcrossRetry() = runTest {
        val fake = repository()
        fake.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        val source = AiSource("asset-42", "real-fingerprint", 1_816_000L)
        val created = fake.createJob("create-op", examples.create.copy(source = source)).requireSuccess()
        assertEquals("job_demo", created.jobId)

        val v1 = fake.syncJob("job_demo").requireSuccess()
        assertEquals(AiSourceIdentity.from(source), AiSourceIdentity.from(checkNotNull(v1.result)))

        val retried = fake.retryJob("job_demo").requireSuccess()
        assertEquals(2L, retried.resultVersion)
        val v2 = fake.syncJob("job_demo").requireSuccess()
        val result = checkNotNull(v2.result)
        assertEquals("asset-42", result.sourceId)
        assertEquals("real-fingerprint", result.sourceFingerprint)
        assertEquals(1_816_000L, result.durationMs)
        val highlight = result.highlights.single()
        assertTrue(highlight.startMs >= 0L)
        assertTrue(highlight.endMs > highlight.startMs)
        assertTrue(highlight.endMs <= result.durationMs)
        assertEquals(11_000L, highlight.startMs)
        assertEquals(41_000L, highlight.endMs)
    }

    @Test
    fun shortSourceDurationScalesSampleRangesWithinDuration() = runTest {
        val fake = repository()
        fake.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        val source = AiSource("asset-short", "short-fingerprint", 20_000L)
        fake.createJob("create-op", examples.create.copy(source = source)).requireSuccess()
        fake.retryJob("job_demo").requireSuccess()
        val result = checkNotNull(fake.syncJob("job_demo").requireSuccess().result)
        assertEquals("asset-short", result.sourceId)
        assertEquals(20_000L, result.durationMs)
        val highlight = result.highlights.single()
        assertTrue(highlight.startMs >= 0L)
        assertTrue(highlight.endMs > highlight.startMs)
        assertTrue(highlight.endMs <= 20_000L)
        val chapter = result.summary.chapters.single()
        assertTrue(chapter.startMs >= 0L)
        assertTrue(chapter.endMs > chapter.startMs)
        assertTrue(chapter.endMs <= 20_000L)
    }

    private fun <T> AiCallResult<T>.requireSuccess(): T = (this as AiCallResult.Success).value

    private fun <T> AiCallResult<T>.requireFailure(): AiFailure = (this as AiCallResult.Failure).failure
}
