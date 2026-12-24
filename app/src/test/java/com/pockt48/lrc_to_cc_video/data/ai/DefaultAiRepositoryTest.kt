package com.pockt48.lrc_to_cc_video.data.ai

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiCredentialStore
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiOperationJournal
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiSnapshotStore
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccessToken
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorCodes
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookup
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationKind
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.model.StoredAiCredentials
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DefaultAiRepositoryTest {
    private val examples = AiTestFixtures.examples()
    private val api = ScriptedAiMobileApi()
    private val credentials = InMemoryAiCredentialStore()
    private val snapshots = InMemoryAiSnapshotStore()
    private val journal = InMemoryAiOperationJournal()
    private var now = AiTestFixtures.BASE_TIME_MS
    private var keySeq = 0
    private lateinit var repository: DefaultAiRepository

    private val demoScope = AiAccountScope.of(AiTestFixtures.server, "demo")
    private val authError = AiErrorInfo(
        code = AiErrorCodes.AuthenticationRequired,
        message = "请重新登录",
        retryable = false,
        requestId = "req_auth",
    )

    @Before
    fun setUp() {
        repository = newRepository()
        api.onLogin = { _, request ->
            AiCallResult.Success(AiAccessToken("token-${request.username}", "Bearer", now + AiTestFixtures.DAY_MS))
        }
        api.onCapabilities = { _, _ -> AiCallResult.Success(examples.capabilities) }
        api.onLogout = { _, _ -> AiCallResult.Success(Unit) }
        api.onDeclare = { _, _, _, _ -> AiCallResult.Success(examples.grant) }
        api.onComplete = { _, _, _ -> AiCallResult.Success(examples.verified) }
        api.onDiscard = { _, _, _ -> AiCallResult.Success(Unit) }
        api.onCreate = { _, _, _, _ -> AiCallResult.Success(examples.status) }
        api.onStatus = { _, _, _ -> AiCallResult.Success(examples.status) }
        api.onResult = { _, _, _ -> AiCallResult.Success(examples.result) }
        api.onRetry = { _, _, _, _ -> AiCallResult.Success(examples.statusV2) }
    }

    private fun newRepository(): DefaultAiRepository =
        DefaultAiRepository(
            api = api,
            credentials = credentials,
            snapshots = snapshots,
            journal = journal,
            clock = { now },
            keyGenerator = { "key-${++keySeq}" },
        )

    private suspend fun loginDemo(): AiSessionState.Active =
        repository.login(AiTestFixtures.server, "demo", "example").requireSuccess()

    @Test
    fun loginStoresCredentialsQueriesCapabilitiesAndLogoutClearsEverything() = runTest {
        val active = loginDemo()
        assertEquals(demoScope, active.scope)
        assertEquals(AiSessionState.Active(demoScope, now + AiTestFixtures.DAY_MS), repository.session.value)
        assertEquals("token-demo", credentials.load()?.accessToken)
        assertEquals(1, api.capabilityCalls.size)
        assertEquals("token-demo", api.capabilityCalls.single().second)
        assertTrue(repository.capabilities.value.gate.canAnalyze)
        assertTrue(repository.capabilities.value.gate.canRequestHighlights)

        val logout = repository.logout()
        assertTrue(logout is AiCallResult.Success)
        assertEquals(AiSessionState.LoggedOut, repository.session.value)
        assertNull(credentials.load())
        assertEquals(AiCapabilitiesState.Disabled, repository.capabilities.value)
        assertEquals(1, api.logoutCalls.size)
        assertEquals("token-demo", api.logoutCalls.single().second)

        val refresh = repository.refreshCapabilities()
        assertEquals(AiFailure.NotAuthenticated, refresh.requireFailure())
        assertEquals(1, api.capabilityCalls.size)
        val create = repository.createJob("op", examples.create)
        assertEquals(AiFailure.NotAuthenticated, create.requireFailure())
        assertTrue(api.createCalls.isEmpty())
    }

    @Test
    fun loginFailureDoesNotStoreCredentialsOrCapabilities() = runTest {
        api.onLogin = { _, _ ->
            AiCallResult.Failure(
                AiFailure.Api(
                    401,
                    AiErrorInfo(AiErrorCodes.InvalidCredentials, "用户名或密码错误", false, "req_login"),
                ),
            )
        }
        val result = repository.login(AiTestFixtures.server, "demo", "wrong")
        val failure = result.requireFailure() as AiFailure.Api
        assertEquals(401, failure.status)
        assertEquals(AiErrorCodes.InvalidCredentials, failure.error.code)
        assertEquals(AiSessionState.LoggedOut, repository.session.value)
        assertNull(credentials.load())
        assertFalse(repository.capabilities.value.gate.canAnalyze)
        assertTrue(api.capabilityCalls.isEmpty())
    }

    @Test
    fun unauthorized401ExpiresSessionAndSameAccountResumesPendingCreateWithSameKey() = runTest {
        loginDemo()
        api.onCreate = { _, _, _, _ -> AiCallResult.Failure(AiFailure.Network("超时")) }
        val first = repository.createJob("op-1", examples.create)
        assertEquals("超时", (first.requireFailure() as AiFailure.Network).message)
        val pending = journal.recordsFor(demoScope).single()
        assertEquals(AiOperationKind.CreateJob, pending.kind)
        assertEquals(AiOperationState.Pending, pending.state)
        assertEquals("key-1", pending.idempotencyKey)
        assertEquals(AiJsonCodec.encodeCreateJob(examples.create), pending.requestSnapshot)

        api.onCreate = { _, _, _, _ ->
            AiCallResult.Failure(AiFailure.Api(401, authError))
        }
        val expired = repository.createJob("op-1", examples.create)
        val expiredFailure = expired.requireFailure() as AiFailure.Api
        assertEquals(401, expiredFailure.status)
        assertEquals(AiErrorCodes.AuthenticationRequired, expiredFailure.error.code)
        assertTrue(repository.session.value is AiSessionState.Expired)
        assertNull(credentials.load())
        assertFalse(repository.capabilities.value.gate.canAnalyze)
        assertEquals(2, api.createCalls.size)
        assertTrue(api.createCalls.all { it.idempotencyKey == "key-1" })
        assertEquals(AiOperationState.Pending, journal.recordsFor(demoScope).single().state)

        val paused = repository.syncJob("job_demo")
        assertEquals(AiFailure.NotAuthenticated, paused.requireFailure())
        assertTrue(api.statusCalls.isEmpty())

        loginDemo()
        api.onCreate = { _, _, _, _ -> AiCallResult.Success(examples.status) }
        val resumed = repository.createJob("op-1", examples.create)
        assertEquals("job_demo", resumed.requireSuccess().jobId)
        assertEquals(3, api.createCalls.size)
        assertTrue(api.createCalls.all { it.idempotencyKey == "key-1" })
        val succeeded = journal.recordsFor(demoScope).single()
        assertEquals(AiOperationState.Succeeded, succeeded.state)
        assertEquals("job_demo", succeeded.jobId)
        val snapshot = repository.jobSnapshot("job_demo")
        assertNotNull(snapshot)
        assertEquals("local_demo", snapshot!!.source?.sourceId)
        assertEquals(8L, snapshot.status.revision)
        assertTrue(snapshot.resultSyncPending)

        // 切换账号：同操作标识生成独立键，且看不到 demo 的快照。
        val other = repository.login(AiTestFixtures.server, "other", "secret").requireSuccess()
        val otherScope = AiAccountScope.of(AiTestFixtures.server, "other")
        assertEquals(otherScope, other.scope)
        assertNull(repository.jobSnapshot("job_demo"))
        val otherCreate = repository.createJob("op-1", examples.create)
        assertEquals("job_demo", otherCreate.requireSuccess().jobId)
        assertEquals(4, api.createCalls.size)
        assertEquals("key-2", api.createCalls.last().idempotencyKey)
        assertEquals("key-2", journal.recordsFor(otherScope).single().idempotencyKey)
        assertEquals("key-1", journal.recordsFor(demoScope).single().idempotencyKey)
        assertNotNull(repository.jobSnapshot("job_demo"))

        loginDemo()
        val demoSnapshot = repository.jobSnapshot("job_demo")
        assertNotNull(demoSnapshot)
        assertEquals(1, journal.recordsFor(demoScope).size)
    }

    @Test
    fun localExpiryBlocksRequestsWithoutCallingServer() = runTest {
        api.onLogin = { _, _ ->
            AiCallResult.Success(AiAccessToken("token-demo", "Bearer", now + 500))
        }
        loginDemo()
        now += 600
        val result = repository.syncJob("job_demo")
        assertEquals(AiFailure.NotAuthenticated, result.requireFailure())
        assertTrue(api.statusCalls.isEmpty())
        val state = repository.session.value as AiSessionState.Expired
        assertEquals(demoScope, state.scope)
        assertNull(credentials.load())
        assertFalse(repository.capabilities.value.gate.canAnalyze)
    }

    @Test
    fun restoreSessionLoadsActiveCredentialsAndExpiresStaleOnes() = runTest {
        val empty = newRepository()
        empty.restoreSession()
        assertEquals(AiSessionState.LoggedOut, empty.session.value)

        loginDemo()
        api.capabilityCalls.clear()
        val restored = newRepository()
        restored.restoreSession()
        assertEquals(demoScope, (restored.session.value as AiSessionState.Active).scope)
        assertEquals(1, api.capabilityCalls.size)
        assertTrue(restored.capabilities.value.gate.canAnalyze)

        credentials.save(
            StoredAiCredentials(demoScope, "expired-token", now - 1),
        )
        api.capabilityCalls.clear()
        val expired = newRepository()
        expired.restoreSession()
        val state = expired.session.value as AiSessionState.Expired
        assertEquals(demoScope, state.scope)
        assertNull(credentials.load())
        assertTrue(api.capabilityCalls.isEmpty())
        assertEquals(AiCapabilitiesState.Disabled, expired.capabilities.value)
    }

    @Test
    fun missingCapabilitiesDisableGatesAndBlockOperations() = runTest {
        loginDemo()
        api.onCapabilities = { _, _ -> AiCallResult.Failure(AiFailure.Network("offline")) }
        val refresh = repository.refreshCapabilities()
        assertEquals("offline", (refresh.requireFailure() as AiFailure.Network).message)
        assertEquals(AiCapabilitiesState.Disabled, repository.capabilities.value)
        assertFalse(repository.capabilities.value.gate.canAnalyze)

        assertEquals(
            AiFailure.CapabilityDisabled("analysis"),
            repository.createJob("op", examples.create).requireFailure(),
        )
        assertEquals(
            AiFailure.CapabilityDisabled("upload"),
            repository.declareAudioUpload("up", examples.declare).requireFailure(),
        )
        assertEquals(
            AiFailure.CapabilityDisabled("analysis"),
            repository.retryJob("job_demo").requireFailure(),
        )
        assertTrue(api.createCalls.isEmpty())
        assertTrue(api.declareCalls.isEmpty())
        assertTrue(api.retryCalls.isEmpty())

        api.onCapabilities = { _, _ ->
            AiCallResult.Success(examples.capabilities.copy(highlightsEnabled = false, features = listOf("inline_danmaku")))
        }
        assertTrue(repository.refreshCapabilities() is AiCallResult.Success)
        val gate = repository.capabilities.value.gate
        assertTrue(gate.canAnalyze)
        assertFalse(gate.canRequestHighlights)
        assertTrue(gate.canSubmitInlineDanmaku)
        assertFalse(gate.canReanalyzeHighlights)
        assertFalse(gate.canChooseReviewBudget)

        assertEquals(
            AiFailure.CapabilityDisabled("highlights"),
            repository.createJob("op-highlights", examples.create).requireFailure(),
        )
        assertTrue(api.createCalls.isEmpty())
        val noHighlights = examples.create.copy(options = AiCreateOptions("zh", highlights = false))
        assertEquals("job_demo", repository.createJob("op-summary", noHighlights).requireSuccess().jobId)
        assertEquals(1, api.createCalls.size)

        api.onCapabilities = { _, _ ->
            AiCallResult.Success(examples.capabilities.copy(highlightsEnabled = true, features = listOf("highlights")))
        }
        assertTrue(repository.refreshCapabilities() is AiCallResult.Success)
        val noInline = examples.create.copy(options = AiCreateOptions("zh", highlights = true))
        assertEquals(
            AiFailure.CapabilityDisabled("inline_danmaku"),
            repository.createJob("op-inline", noInline).requireFailure(),
        )
    }

    @Test
    fun createJobPersistsKeyBeforeNetworkReusesOnFailureAndRotatesOnChange() = runTest {
        loginDemo()
        var attempt = 0
        api.onCreate = { _, _, _, _ ->
            attempt++
            if (attempt == 1) {
                AiCallResult.Failure(AiFailure.Network("超时"))
            } else {
                AiCallResult.Success(examples.status)
            }
        }
        assertEquals(
            "超时",
            (repository.createJob("op-create", examples.create).requireFailure() as AiFailure.Network).message,
        )
        val pending = journal.recordsFor(demoScope).single()
        assertEquals("key-1", pending.idempotencyKey)
        assertEquals(AiOperationState.Pending, pending.state)
        assertEquals(AiJsonCodec.encodeCreateJob(examples.create), pending.requestSnapshot)
        assertNull(pending.jobId)

        assertTrue(repository.createJob("op-create", examples.create) is AiCallResult.Success)
        assertEquals(listOf("key-1", "key-1"), api.createCalls.map { it.idempotencyKey })
        val succeeded = journal.recordsFor(demoScope).single()
        assertEquals(AiOperationState.Succeeded, succeeded.state)
        assertEquals("job_demo", succeeded.jobId)
        val snapshot = repository.jobSnapshot("job_demo")!!
        assertEquals("local_demo", snapshot.source?.sourceId)
        assertEquals(8L, snapshot.status.revision)

        val changed = examples.create.copy(options = AiCreateOptions("zh", highlights = false))
        assertTrue(repository.createJob("op-create", changed) is AiCallResult.Success)
        assertEquals("key-2", api.createCalls.last().idempotencyKey)
        val changedRecord = journal.recordsFor(demoScope).single()
        assertEquals("key-2", changedRecord.idempotencyKey)
        assertEquals(AiJsonCodec.encodeCreateJob(changed), changedRecord.requestSnapshot)

        assertTrue(repository.createJob("op-create", changed) is AiCallResult.Success)
        assertEquals("key-2", api.createCalls.last().idempotencyKey)
        assertEquals(4, api.createCalls.size)
    }

    @Test
    fun duplicateConcurrentSubmissionReusesSameKey() = runTest {
        loginDemo()
        val gate = CompletableDeferred<Unit>()
        api.onCreate = { _, _, _, _ ->
            gate.await()
            AiCallResult.Success(examples.status)
        }
        val first = async { repository.createJob("op-dup", examples.create) }
        withTimeout(1000) {
            while (api.createCalls.isEmpty()) yield()
        }
        val second = async { repository.createJob("op-dup", examples.create) }
        withTimeout(1000) {
            while (api.createCalls.size < 2) yield()
        }
        gate.complete(Unit)
        awaitAll(first, second).forEach { assertTrue(it is AiCallResult.Success) }
        assertEquals(setOf("key-1"), api.createCalls.map { it.idempotencyKey }.toSet())
        assertEquals(AiOperationState.Succeeded, journal.recordsFor(demoScope).single().state)
    }

    @Test
    fun retryIdempotencyReusesKeyUntilResolvedThenNewUserActionGetsNewKey() = runTest {
        loginDemo()
        assertTrue(repository.syncJob("job_demo") is AiCallResult.Success)
        var attempt = 0
        api.onRetry = { _, _, _, _ ->
            attempt++
            when (attempt) {
                1 -> AiCallResult.Failure(AiFailure.Network("超时"))
                2 -> AiCallResult.Success(examples.statusV2)
                else -> AiCallResult.Failure(
                    AiFailure.Api(
                        409,
                        AiErrorInfo(AiErrorCodes.TerminalState, "任务已结束", false, "req_terminal"),
                    ),
                )
            }
        }
        assertEquals(
            "超时",
            (repository.retryJob("job_demo").requireFailure() as AiFailure.Network).message,
        )
        val pending = journal.recordsFor(demoScope).single()
        assertEquals(AiOperationKind.RetryJob, pending.kind)
        assertEquals(AiOperationState.Pending, pending.state)
        assertEquals("key-1", pending.idempotencyKey)

        assertTrue(repository.retryJob("job_demo") is AiCallResult.Success)
        assertEquals(listOf("key-1", "key-1"), api.retryCalls.map { it.idempotencyKey })
        val succeeded = journal.recordsFor(demoScope).single()
        assertEquals(AiOperationState.Succeeded, succeeded.state)
        val snapshot = repository.jobSnapshot("job_demo")!!
        assertEquals(12L, snapshot.status.revision)
        assertEquals(2L, snapshot.status.resultVersion)
        assertEquals(1L, snapshot.resultVersion)
        assertTrue(snapshot.resultSyncPending)

        val third = repository.retryJob("job_demo")
        assertEquals(409, (third.requireFailure() as AiFailure.Api).status)
        assertEquals(listOf("key-1", "key-1", "key-2"), api.retryCalls.map { it.idempotencyKey })
        assertTrue(journal.recordsFor(demoScope).isEmpty())
    }

    @Test
    fun partialFailurePreservesSummaryRetryUpdatesToV2AndStaleResponsesAreIgnored() = runTest {
        loginDemo()
        val v1 = repository.syncJob("job_demo").requireSuccess()
        assertEquals(8L, v1.status.revision)
        assertEquals(AiJobState.PartialFailed, v1.status.status)
        assertEquals(1L, v1.resultVersion)
        assertEquals("主播与观众互动。", v1.result?.summary?.overview)
        assertTrue(v1.result?.highlights.isNullOrEmpty())
        assertEquals("failed", v1.status.modules.highlights.wireValue)
        assertFalse(v1.resultSyncPending)

        assertTrue(repository.retryJob("job_demo") is AiCallResult.Success)
        val afterRetry = repository.jobSnapshot("job_demo")!!
        assertEquals(12L, afterRetry.status.revision)
        assertEquals(2L, afterRetry.status.resultVersion)
        assertEquals(1L, afterRetry.resultVersion)
        assertEquals("主播与观众互动。", afterRetry.result?.summary?.overview)
        assertTrue(afterRetry.resultSyncPending)

        api.onStatus = { _, _, _ -> AiCallResult.Success(examples.statusV2) }
        api.onResult = { _, _, _ -> AiCallResult.Failure(AiFailure.Network("offline")) }
        val failedResult = repository.syncJob("job_demo")
        assertEquals("offline", (failedResult.requireFailure() as AiFailure.Network).message)
        val cached = repository.jobSnapshot("job_demo")!!
        assertEquals("主播与观众互动。", cached.result?.summary?.overview)
        assertEquals(1L, cached.resultVersion)
        assertEquals(2L, cached.status.resultVersion)
        assertTrue(cached.resultSyncPending)

        api.onResult = { _, _, _ -> AiCallResult.Success(examples.resultV2) }
        val v2 = repository.syncJob("job_demo").requireSuccess()
        assertEquals(2L, v2.resultVersion)
        assertFalse(v2.resultSyncPending)
        assertEquals("回应观众", v2.result?.highlights?.single()?.title)
        assertEquals(11000L, v2.result?.highlights?.single()?.startMs)
        assertEquals(41000L, v2.result?.highlights?.single()?.endMs)
        assertEquals("主播与观众互动。", v2.result?.summary?.overview)

        val resultCallsBeforeStale = api.resultCalls.size
        api.onStatus = { _, _, _ -> AiCallResult.Success(examples.status) }
        api.onResult = { _, _, _ -> AiCallResult.Success(examples.result) }
        val staleSync = repository.syncJob("job_demo").requireSuccess()
        assertEquals(12L, staleSync.status.revision)
        assertEquals(2L, staleSync.resultVersion)
        assertEquals("回应观众", staleSync.result?.highlights?.single()?.title)
        assertEquals(resultCallsBeforeStale, api.resultCalls.size)

        api.onStatus = { _, _, _ -> AiCallResult.Success(examples.statusV2.copy(revision = 13, resultVersion = 3)) }
        api.onResult = { _, _, _ -> AiCallResult.Success(examples.resultV2) }
        val staleResult = repository.syncJob("job_demo").requireSuccess()
        assertEquals(13L, staleResult.status.revision)
        assertEquals(2L, staleResult.resultVersion)
        assertEquals("回应观众", staleResult.result?.highlights?.single()?.title)
        assertEquals("h1", staleResult.result?.highlights?.single()?.id)
        assertTrue(staleResult.resultSyncPending)
    }

    @Test
    fun resultContractMismatchIsRejectedAndKeepsOldSummary() = runTest {
        loginDemo()
        assertTrue(repository.syncJob("job_demo") is AiCallResult.Success)
        api.onStatus = { _, _, _ -> AiCallResult.Success(examples.statusV2) }
        api.onResult = { _, _, _ ->
            AiCallResult.Success(examples.resultV2.copy(sourceFingerprint = "other"))
        }
        val result = repository.syncJob("job_demo")
        assertTrue(result.requireFailure() is AiFailure.InvalidResponse)
        val snapshot = repository.jobSnapshot("job_demo")!!
        assertEquals(1L, snapshot.resultVersion)
        assertEquals("主播与观众互动。", snapshot.result?.summary?.overview)
        assertEquals(12L, snapshot.status.revision)
        assertTrue(snapshot.resultSyncPending)
    }

    @Test
    fun uploadOperationsUseIdempotencyAndCapabilityGates() = runTest {
        loginDemo()
        assertEquals(examples.grant, repository.declareAudioUpload("up-op", examples.declare).requireSuccess())
        assertEquals("key-1", api.declareCalls.single().idempotencyKey)
        val record = journal.recordsFor(demoScope).single()
        assertEquals(AiOperationKind.UploadGrant, record.kind)
        assertEquals(AiOperationState.Succeeded, record.state)
        assertEquals(AiJsonCodec.encodeDeclare(examples.declare), record.requestSnapshot)

        // 同一操作成功后重放仍复用原键与同一请求，不会重复创建上传对象。
        assertEquals(examples.grant, repository.declareAudioUpload("up-op", examples.declare).requireSuccess())
        assertEquals(listOf("key-1", "key-1"), api.declareCalls.map { it.idempotencyKey })

        val changed = examples.declare.copy(channels = 1)
        assertEquals(examples.grant, repository.declareAudioUpload("up-op", changed).requireSuccess())
        assertEquals("key-2", api.declareCalls.last().idempotencyKey)

        assertEquals(examples.verified, repository.completeAudioUpload("up_demo").requireSuccess())
        assertEquals(1, api.completeCalls.size)
        assertTrue(repository.discardAudioUpload("up_demo") is AiCallResult.Success)
        assertEquals(1, api.discardCalls.size)
    }

    @Test
    fun logoutClearsLocalCredentialsEvenWhenServerCallFails() = runTest {
        loginDemo()
        api.onLogout = { _, _ -> AiCallResult.Failure(AiFailure.Network("offline")) }
        val result = repository.logout()
        assertEquals("offline", (result.requireFailure() as AiFailure.Network).message)
        assertEquals(AiSessionState.LoggedOut, repository.session.value)
        assertNull(credentials.load())
        assertEquals(AiCapabilitiesState.Disabled, repository.capabilities.value)
    }

    @Test
    fun reanalyzeHighlightsRespectsGatesAndIdempotency() = runTest {
        loginDemo()
        assertTrue(repository.syncJob("job_demo") is AiCallResult.Success)
        api.onReanalyze = { _, _, _, _, _ -> AiCallResult.Success(examples.statusV2) }
        val result = repository.reanalyzeHighlights("job_demo", "re-1", examples.reanalysis)
        assertEquals(2L, result.requireSuccess().resultVersion)
        assertEquals("key-1", api.reanalyzeCalls.single().idempotencyKey)

        api.onCapabilities = { _, _ ->
            AiCallResult.Success(
                examples.capabilities.copy(
                    features = examples.capabilities.features - "highlight_review_budget",
                ),
            )
        }
        assertTrue(repository.refreshCapabilities() is AiCallResult.Success)
        val gated = repository.reanalyzeHighlights("job_demo", "re-2", examples.reanalysis)
        assertEquals(AiFailure.CapabilityDisabled("highlight_review_budget"), gated.requireFailure())
        val standard = examples.reanalysis.copy(
            preferences = com.pockt48.lrc_to_cc_video.domain.ai.model.AiPreferences(),
        )
        api.onReanalyze = { _, _, _, _, _ ->
            AiCallResult.Failure(AiFailure.Api(409, AiErrorInfo(AiErrorCodes.VersionConflict, "版本变化", false, "req_v")))
        }
        assertEquals(
            AiErrorCodes.VersionConflict,
            (repository.reanalyzeHighlights("job_demo", "re-3", standard).requireFailure() as AiFailure.Api).error.code,
        )
    }

    @Test
    fun lookupByLiveRestoresCompletedSnapshotWithoutAnyMutationOrProviderCalls() = runTest {
        loginDemo()
        val liveId = "1341159893559480320"
        val completedStatus = examples.statusV2.copy(
            jobId = "job_live",
            status = AiJobState.Completed,
            revision = 20L,
            resultVersion = 2L,
            warnings = emptyList(),
        )
        val completedResult = examples.resultV2.copy(
            jobId = "job_live",
            resultVersion = 2L,
        )
        api.onLookupByLive = { _, _, requested ->
            assertEquals(liveId, requested)
            AiCallResult.Success(
                AiLiveLookup(
                    liveId = liveId,
                    status = AiLiveLookupStatus.Completed,
                    jobId = "job_live",
                    jobStatus = AiJobState.Completed,
                    revision = 20L,
                    resultVersion = 2L,
                    modules = completedStatus.modules,
                    warnings = emptyList(),
                    error = null,
                    result = completedResult,
                ),
            )
        }
        val lookup = repository.lookupByLive(liveId).requireSuccess()
        assertEquals(AiLiveLookupStatus.Completed, lookup.status)
        assertEquals("job_live", lookup.jobId)
        val snapshot = requireNotNull(lookup.snapshot)
        assertEquals("job_live", snapshot.jobId)
        assertEquals(2L, snapshot.latestResultVersion)
        assertEquals("回应观众", snapshot.result?.highlights?.single()?.title)
        assertFalse(snapshot.resultSyncPending)
        assertEquals(snapshot, repository.jobSnapshot("job_live"))
        // 只读历史查询不得产生上传授权、创建任务、状态同步或结果拉取。
        assertEquals(1, api.lookupByLiveCalls.size)
        assertEquals("token-demo", api.lookupByLiveCalls.single().token)
        assertTrue(api.declareCalls.isEmpty())
        assertTrue(api.createCalls.isEmpty())
        assertTrue(api.statusCalls.isEmpty())
        assertTrue(api.resultCalls.isEmpty())
        assertTrue(api.retryCalls.isEmpty())
        assertTrue(journal.recordsFor(demoScope).isEmpty())
    }

    @Test
    fun lookupByLiveNotFoundIsEmptyAndLeavesNoLocalJob() = runTest {
        loginDemo()
        val liveId = "1297967327104274432"
        api.onLookupByLive = { _, _, requested ->
            AiCallResult.Success(AiLiveLookup(liveId = requested, status = AiLiveLookupStatus.NotFound))
        }
        val lookup = repository.lookupByLive(liveId).requireSuccess()
        assertEquals(AiLiveLookupStatus.NotFound, lookup.status)
        assertNull(lookup.jobId)
        assertNull(lookup.snapshot)
        assertNull(repository.jobSnapshot("job_live"))
        assertTrue(api.createCalls.isEmpty())
        assertTrue(api.declareCalls.isEmpty())
        assertTrue(api.statusCalls.isEmpty())
        assertTrue(api.resultCalls.isEmpty())
    }

    @Test
    fun lookupByLiveRejectsInvalidIdAndClassifiesOldServer404() = runTest {
        loginDemo()
        val invalid = repository.lookupByLive("bad.id")
        assertTrue(invalid.requireFailure() is AiFailure.InvalidRequest)
        assertTrue(api.lookupByLiveCalls.isEmpty())

        api.onLookupByLive = { _, _, _ ->
            AiCallResult.Failure(AiFailure.InvalidResponse("HTTP 404 错误响应无法解析", 404))
        }
        val oldServer = repository.lookupByLive("1341159893559480320").requireFailure()
        assertTrue(AiLiveLookupRules.isUnsupportedEndpoint(oldServer))
        assertTrue(api.createCalls.isEmpty())
        assertTrue(api.declareCalls.isEmpty())
    }

    @Test
    fun lookupByLiveRespectsAccountIsolationAndNeverLetsOlderCacheOverwriteNewer() = runTest {
        loginDemo()
        val liveId = "1341159893559480320"
        val newerStatus = examples.statusV2.copy(
            jobId = "job_live",
            status = AiJobState.Completed,
            revision = 20L,
            resultVersion = 2L,
            warnings = emptyList(),
        )
        val newerResult = examples.resultV2.copy(jobId = "job_live", resultVersion = 2L)
        api.onLookupByLive = { _, token, _ ->
            assertEquals("token-demo", token)
            AiCallResult.Success(
                AiLiveLookup(
                    liveId = liveId,
                    status = AiLiveLookupStatus.Completed,
                    jobId = "job_live",
                    jobStatus = AiJobState.Completed,
                    revision = 20L,
                    resultVersion = 2L,
                    modules = newerStatus.modules,
                    warnings = emptyList(),
                    error = null,
                    result = newerResult,
                ),
            )
        }
        assertEquals(2L, repository.lookupByLive(liveId).requireSuccess().snapshot?.resultVersion)

        // 旧版本响应不得覆盖较新缓存。
        val olderStatus = examples.status.copy(jobId = "job_live", status = AiJobState.Completed)
        api.onLookupByLive = { _, _, _ ->
            AiCallResult.Success(
                AiLiveLookup(
                    liveId = liveId,
                    status = AiLiveLookupStatus.Completed,
                    jobId = "job_live",
                    jobStatus = AiJobState.Completed,
                    revision = 8L,
                    resultVersion = 1L,
                    modules = olderStatus.modules,
                    warnings = emptyList(),
                    error = null,
                    result = examples.result.copy(jobId = "job_live", resultVersion = 1L),
                ),
            )
        }
        val older = repository.lookupByLive(liveId).requireSuccess()
        assertEquals(2L, older.snapshot?.resultVersion)
        assertEquals("回应观众", older.snapshot?.result?.highlights?.single()?.title)

        // 另一账号不可见 demo 的快照，并记录自己的查询结果。
        repository.login(AiTestFixtures.server, "other", "secret").requireSuccess()
        assertNull(repository.jobSnapshot("job_live"))
        api.onLookupByLive = { _, token, requested ->
            assertEquals("token-other", token)
            AiCallResult.Success(AiLiveLookup(liveId = requested, status = AiLiveLookupStatus.NotFound))
        }
        assertEquals(AiLiveLookupStatus.NotFound, repository.lookupByLive(liveId).requireSuccess().status)
        repository.login(AiTestFixtures.server, "demo", "example").requireSuccess()
        assertEquals(2L, repository.jobSnapshot("job_live")?.resultVersion)
        assertTrue(api.createCalls.isEmpty())
        assertTrue(api.declareCalls.isEmpty())
    }

    @Test
    fun highlightReviewCallsUseAuthenticatedTokenAndValidateContractIdentity() = runTest {
        loginDemo()
        val cloud = AiCloudHighlightReview(
            highlightId = "h1",
            status = AiReviewStatus.Adopted,
            edited = AiTimeRange(12_000, 30_000),
            baseResultVersion = 2,
            resultVersion = 2,
            reviewVersion = 3,
            updatedAtMs = 99,
        )
        api.onHighlightReviews = { _, token, jobId ->
            assertEquals("token-demo", token)
            assertEquals("job_live", jobId)
            AiCallResult.Success(AiCloudReviewSnapshot(jobId, 2, listOf(cloud)))
        }
        val snapshot = repository.highlightReviews("job_live").requireSuccess()
        assertEquals("job_live", snapshot.jobId)
        assertEquals(3L, snapshot.reviews.single().reviewVersion)
        assertEquals(1, api.highlightReviewsCalls.size)
        assertTrue(api.updateHighlightReviewCalls.isEmpty())

        api.onHighlightReviews = { _, _, _ ->
            AiCallResult.Success(AiCloudReviewSnapshot("other_job", 2, emptyList()))
        }
        assertTrue(repository.highlightReviews("job_live").requireFailure() is AiFailure.InvalidResponse)
        api.onHighlightReviews = { _, _, _ ->
            AiCallResult.Failure(AiFailure.InvalidResponse("HTTP 404", 404))
        }
        val oldServer = repository.highlightReviews("job_live").requireFailure()
        assertTrue(oldServer is AiFailure.InvalidResponse && oldServer.httpStatus == 404)

        val update = AiCloudReviewUpdate(
            expectedReviewVersion = 2,
            baseResultVersion = 2,
            status = AiReviewStatus.Adopted,
            edited = AiTimeRange(12_000, 30_000),
        )
        api.onUpdateHighlightReview = { _, token, jobId, highlightId, key, request ->
            assertEquals("token-demo", token)
            assertEquals("job_live", jobId)
            assertEquals("h1", highlightId)
            assertEquals("review-op-1", key)
            assertEquals(update, request)
            AiCallResult.Success(cloud.copy(reviewVersion = 3))
        }
        val updated = repository.updateHighlightReview("job_live", "h1", "review-op-1", update).requireSuccess()
        assertEquals(3L, updated.reviewVersion)
        assertEquals(1, api.updateHighlightReviewCalls.size)
        // 非法幂等键与不匹配的高光 ID 在发起网络请求前/后安全失败。
        assertTrue(
            repository.updateHighlightReview("job_live", "h1", "bad key", update).requireFailure()
                is AiFailure.InvalidRequest,
        )
        assertEquals(1, api.updateHighlightReviewCalls.size)
        api.onUpdateHighlightReview = { _, _, _, _, _, _ ->
            AiCallResult.Success(cloud.copy(highlightId = "h2"))
        }
        assertTrue(
            repository.updateHighlightReview("job_live", "h1", "review-op-2", update).requireFailure()
                is AiFailure.InvalidResponse,
        )
        api.onUpdateHighlightReview = { _, _, _, _, _, _ ->
            AiCallResult.Failure(
                AiFailure.Api(
                    409,
                    AiErrorInfo("review_conflict", "审核记录已在其他设备更新", false, "req_conflict"),
                ),
            )
        }
        val conflict = repository.updateHighlightReview("job_live", "h1", "review-op-3", update).requireFailure()
        assertTrue(conflict is AiFailure.Api && conflict.status == 409)
        assertEquals("review_conflict", (conflict as AiFailure.Api).error.code)
    }

    @Test
    fun batchHighlightReviewCallsValidateLocallyAndCheckResponseIdentity() = runTest {
        loginDemo()
        val request = AiCloudReviewBatchUpdate(
            baseResultVersion = 2,
            reviews = listOf(
                AiCloudReviewBatchItem(
                    highlightId = "h1",
                    expectedReviewVersion = 1,
                    status = AiReviewStatus.Adopted,
                    edited = AiTimeRange(1_500, 4_500),
                ),
                AiCloudReviewBatchItem(
                    highlightId = "h2",
                    expectedReviewVersion = 0,
                    status = AiReviewStatus.Rejected,
                    edited = null,
                ),
            ),
        )
        val snapshot = AiCloudReviewSnapshot(
            jobId = "job_live",
            resultVersion = 2,
            reviews = listOf(
                AiCloudHighlightReview(
                    highlightId = "h1",
                    status = AiReviewStatus.Adopted,
                    edited = AiTimeRange(1_500, 4_500),
                    baseResultVersion = 2,
                    resultVersion = 2,
                    reviewVersion = 2,
                    updatedAtMs = 100,
                ),
                AiCloudHighlightReview(
                    highlightId = "h2",
                    status = AiReviewStatus.Rejected,
                    edited = null,
                    baseResultVersion = 2,
                    resultVersion = 2,
                    reviewVersion = 1,
                    updatedAtMs = 100,
                ),
            ),
        )
        api.onUpdateHighlightReviews = { _, token, jobId, key, body ->
            assertEquals("token-demo", token)
            assertEquals("job_live", jobId)
            assertEquals("batch-key-1", key)
            assertEquals(request, body)
            AiCallResult.Success(snapshot)
        }
        val result = repository.updateHighlightReviews("job_live", "batch-key-1", request).requireSuccess()
        assertEquals(2, result.reviews.size)
        assertEquals(1, api.updateHighlightReviewsCalls.size)

        // 非法输入在发起网络请求前失败。
        assertTrue(
            repository.updateHighlightReviews("job_live", "bad key", request).requireFailure()
                is AiFailure.InvalidRequest,
        )
        assertTrue(
            repository.updateHighlightReviews(
                "job_live",
                "batch-key-2",
                request.copy(reviews = request.reviews + request.reviews.first()),
            ).requireFailure() is AiFailure.InvalidRequest,
        )
        assertTrue(
            repository.updateHighlightReviews("job_live", "batch-key-3", request.copy(reviews = emptyList()))
                .requireFailure() is AiFailure.InvalidRequest,
        )
        assertEquals(1, api.updateHighlightReviewsCalls.size)

        api.onUpdateHighlightReviews = { _, _, _, _, _ ->
            AiCallResult.Success(snapshot.copy(jobId = "other_job"))
        }
        assertTrue(
            repository.updateHighlightReviews("job_live", "batch-key-4", request)
                .requireFailure() is AiFailure.InvalidResponse,
        )
        api.onUpdateHighlightReviews = { _, _, _, _, _ ->
            AiCallResult.Failure(
                AiFailure.Api(
                    409,
                    AiErrorInfo("review_conflict", "审核记录已在其他设备更新", false, "req_conflict"),
                ),
            )
        }
        val conflict = repository.updateHighlightReviews("job_live", "batch-key-5", request).requireFailure()
        assertTrue(conflict is AiFailure.Api && conflict.status == 409)
        assertEquals("review_conflict", (conflict as AiFailure.Api).error.code)
    }

    private fun <T> AiCallResult<T>.requireSuccess(): T = (this as AiCallResult.Success).value

    private fun <T> AiCallResult<T>.requireFailure(): AiFailure = (this as AiCallResult.Failure).failure
}
