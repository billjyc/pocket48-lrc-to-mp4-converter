package com.pockt48.lrc_to_cc_video.data.ai

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiOperationJournal
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiCredentialStore
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiOperationJournal
import com.pockt48.lrc_to_cc_video.data.ai.store.InMemoryAiSnapshotStore
import com.pockt48.lrc_to_cc_video.data.ai.store.key
import com.pockt48.lrc_to_cc_video.data.ai.store.sha256Hex
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccessToken
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorCodes
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiJournalLoadResult
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiOperationJournal
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiSessionJournalAndConsistencyTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val examples = AiTestFixtures.examples()
    private val api = ScriptedAiMobileApi()
    private val credentials = InMemoryAiCredentialStore()
    private val snapshots = InMemoryAiSnapshotStore()
    private val journal = InMemoryAiOperationJournal()
    private var now = AiTestFixtures.BASE_TIME_MS
    private var keySeq = 0
    private lateinit var repository: DefaultAiRepository

    private val demoScope = AiAccountScope.of(AiTestFixtures.server, "demo")
    private val bobScope = AiAccountScope.of(AiTestFixtures.server, "bob")

    @Before
    fun setUp() {
        repository = newRepository(journal)
        api.onLogin = { _, request ->
            AiCallResult.Success(AiAccessToken("token-${request.username}", "Bearer", now + AiTestFixtures.DAY_MS))
        }
        api.onCapabilities = { _, _ -> AiCallResult.Success(examples.capabilities) }
        api.onLogout = { _, _ -> AiCallResult.Success(Unit) }
        api.onCreate = { _, _, _, _ -> AiCallResult.Success(examples.status) }
        api.onStatus = { _, _, _ -> AiCallResult.Success(examples.status) }
        api.onResult = { _, _, _ -> AiCallResult.Success(examples.result) }
        api.onRetry = { _, _, _, _ -> AiCallResult.Success(examples.statusV2) }
    }

    private fun newRepository(operationJournal: AiOperationJournal): DefaultAiRepository =
        DefaultAiRepository(
            api = api,
            credentials = credentials,
            snapshots = snapshots,
            journal = operationJournal,
            clock = { now },
            keyGenerator = { "key-${++keySeq}" },
        )

    private suspend fun loginAccount(username: String): AiSessionState.Active =
        repository.login(AiTestFixtures.server, username, "pw").requireSuccess()

    @Test
    fun pendingAccountARequestSwitchingToBDoesNotDeliverResultToB() = runTest {
        loginAccount("demo")
        val gate = CompletableDeferred<AiCallResult<AiJobStatus>>()
        api.onCreate = { _, _, _, _ -> gate.await() }
        val pendingA = async { repository.createJob("op-a", examples.create) }
        awaitUntil { api.createCalls.size == 1 }

        val activeB = loginAccount("bob")
        assertEquals(bobScope, activeB.scope)
        assertEquals("token-bob", credentials.load()?.accessToken)

        gate.complete(AiCallResult.Success(examples.status))
        assertEquals(AiFailure.SessionChanged, pendingA.await().requireFailure())
        assertEquals(bobScope, (repository.session.value as AiSessionState.Active).scope)
        assertEquals("token-bob", credentials.load()?.accessToken)
        assertNull(repository.jobSnapshot("job_demo"))

        // 已发送请求的结果安全落在原账号范围，供同账号恢复；B 仍不可见。
        assertEquals("job_demo", journal.recordsFor(demoScope).single().jobId)
        assertEquals(AiOperationState.Succeeded, journal.recordsFor(demoScope).single().state)
        assertTrue(journal.recordsFor(bobScope).isEmpty())
        assertNull(repository.jobSnapshot("job_demo"))

        loginAccount("demo")
        val recovered = repository.jobSnapshot("job_demo")
        assertNotNull(recovered)
        assertEquals(8L, recovered!!.status.revision)
    }

    @Test
    fun pendingSyncForAccountADoesNotDeliverToAccountB() = runTest {
        loginAccount("demo")
        val gate = CompletableDeferred<AiCallResult<AiJobStatus>>()
        api.onStatus = { _, _, _ -> gate.await() }
        val pendingSync = async { repository.syncJob("job_demo") }
        awaitUntil { api.statusCalls.size == 1 }

        loginAccount("bob")
        assertNull(repository.jobSnapshot("job_demo"))
        gate.complete(AiCallResult.Success(examples.status))
        assertEquals(AiFailure.SessionChanged, pendingSync.await().requireFailure())

        // 旧会话同步结果只落在 A 范围，B 界面仍读不到。
        assertNull(repository.jobSnapshot("job_demo"))
        loginAccount("demo")
        assertNotNull(repository.jobSnapshot("job_demo"))
    }

    @Test
    fun lateCapabilitiesFromOldSessionCannotOverwriteNewSession() = runTest {
        loginAccount("demo")
        api.capabilityCalls.clear()
        val gate = CompletableDeferred<AiCallResult<AiCapabilities>>()
        val bobCaps = examples.capabilities.copy(highlightsEnabled = false, features = emptyList())
        api.onCapabilities = { _, token ->
            if (token == "token-demo") {
                gate.await()
            } else {
                AiCallResult.Success(bobCaps)
            }
        }
        val oldRefresh = async { repository.refreshCapabilities() }
        awaitUntil { api.capabilityCalls.size == 1 }
        loginAccount("bob")
        assertTrue(repository.capabilities.value.gate.canAnalyze)
        assertFalse(repository.capabilities.value.gate.canRequestHighlights)

        gate.complete(AiCallResult.Success(examples.capabilities))
        assertEquals(AiFailure.SessionChanged, oldRefresh.await().requireFailure())
        assertTrue(repository.capabilities.value.gate.canAnalyze)
        assertFalse(repository.capabilities.value.gate.canRequestHighlights)
        assertEquals(bobCaps, repository.capabilities.value.capabilities)
        assertEquals("token-bob", credentials.load()?.accessToken)
    }

    @Test
    fun lateLoginResponseCannotOverrideNewerLoginSession() = runTest {
        val oldLoginGate = CompletableDeferred<AiCallResult<AiAccessToken>>()
        api.onLogin = { _, request ->
            if (request.username == "alice") {
                oldLoginGate.await()
            } else {
                AiCallResult.Success(
                    AiAccessToken("token-${request.username}", "Bearer", now + AiTestFixtures.DAY_MS),
                )
            }
        }
        val oldLogin = async { repository.login(AiTestFixtures.server, "alice", "pw") }
        awaitUntil { api.loginCalls.size == 1 }

        val newLogin = repository.login(AiTestFixtures.server, "bob", "pw")
        assertTrue(newLogin is AiCallResult.Success)
        assertEquals(bobScope, (repository.session.value as AiSessionState.Active).scope)
        assertEquals("token-bob", credentials.load()?.accessToken)

        oldLoginGate.complete(AiCallResult.Success(AiAccessToken("token-alice", "Bearer", now + AiTestFixtures.DAY_MS)))
        assertEquals(AiFailure.SessionChanged, oldLogin.await().requireFailure())
        assertEquals(bobScope, (repository.session.value as AiSessionState.Active).scope)
        assertEquals("token-bob", credentials.load()?.accessToken)
        assertTrue(repository.capabilities.value.gate.canAnalyze)
    }

    @Test
    fun lateLogoutResponseCannotClearNewSessionOrCredentials() = runTest {
        loginAccount("demo")
        val logoutGate = CompletableDeferred<AiCallResult<Unit>>()
        api.onLogout = { _, _ -> logoutGate.await() }
        val pendingLogout = async { repository.logout() }
        awaitUntil { api.logoutCalls.size == 1 }
        assertEquals(AiSessionState.LoggedOut, repository.session.value)
        assertNull(credentials.load())

        val newLogin = loginAccount("bob")
        assertEquals(bobScope, newLogin.scope)
        assertEquals("token-bob", credentials.load()?.accessToken)

        logoutGate.complete(AiCallResult.Success(Unit))
        assertEquals(AiFailure.SessionChanged, pendingLogout.await().requireFailure())
        assertEquals(bobScope, (repository.session.value as AiSessionState.Active).scope)
        assertEquals("token-bob", credentials.load()?.accessToken)
        assertTrue(repository.capabilities.value.gate.canAnalyze)
    }

    @Test
    fun corruptJournalBlocksNewRemoteRequestWithoutGeneratingKey() = runTest {
        val root = tempFolder.newFolder("journal")
        val fileJournal = FileAiOperationJournal(root, Dispatchers.Unconfined)
        val fileRepository = newRepository(fileJournal)
        assertTrue(fileRepository.login(AiTestFixtures.server, "demo", "pw") is AiCallResult.Success)
        val keyFile = File(
            File(root, sha256Hex(demoScope.key())),
            "${sha256Hex("CreateJob:op-corrupt")}.json",
        )
        keyFile.parentFile?.mkdirs()
        keyFile.writeText("corrupt record")
        val before = keySeq
        val result = fileRepository.createJob("op-corrupt", examples.create)
        assertTrue(result.requireFailure() is AiFailure.LocalStorage)
        assertEquals(before, keySeq)
        assertTrue(api.createCalls.isEmpty())
        assertEquals("corrupt record", keyFile.readText())

        val retryDir = File(
            File(root, sha256Hex(demoScope.key())),
            "${sha256Hex("RetryJob:job_demo")}.json",
        )
        retryDir.mkdirs()
        val retryResult = fileRepository.retryJob("job_demo")
        assertTrue(retryResult.requireFailure() is AiFailure.LocalStorage)
        assertEquals(before, keySeq)
        assertTrue(api.retryCalls.isEmpty())
    }

    @Test
    fun outOfOrderTicketsLateSuccessDoesNotOverwriteNewerJournalRecord() = runTest {
        loginAccount("demo")
        val oldGate = CompletableDeferred<AiCallResult<AiJobStatus>>()
        val request1 = examples.create
        val request2 = examples.create.copy(options = AiCreateOptions("zh", highlights = false))
        api.onCreate = { _, _, _, request ->
            if (request == request1) {
                oldGate.await()
            } else {
                AiCallResult.Success(examples.statusV2)
            }
        }
        val oldCall = async { repository.createJob("op-change", request1) }
        awaitUntil { api.createCalls.size == 1 }

        val newResult = repository.createJob("op-change", request2).requireSuccess()
        assertEquals(12L, newResult.revision)
        val newerRecord = journal.recordsFor(demoScope).single()
        assertEquals("key-2", newerRecord.idempotencyKey)
        assertEquals(AiOperationState.Succeeded, newerRecord.state)
        assertEquals(AiJsonCodec.encodeCreateJob(request2), newerRecord.requestSnapshot)

        oldGate.complete(AiCallResult.Success(examples.status))
        val oldStatus = oldCall.await().requireSuccess()
        assertEquals(12L, oldStatus.revision)
        assertEquals(2L, oldStatus.resultVersion)
        val afterOld = journal.recordsFor(demoScope).single()
        assertEquals("key-2", afterOld.idempotencyKey)
        assertEquals(AiOperationState.Succeeded, afterOld.state)
        assertEquals(AiJsonCodec.encodeCreateJob(request2), afterOld.requestSnapshot)
        assertEquals(12L, repository.jobSnapshot("job_demo")!!.status.revision)
    }

    @Test
    fun outOfOrderTicketsLateFailureDoesNotDeleteNewerJournalRecord() = runTest {
        loginAccount("demo")
        val oldGate = CompletableDeferred<AiCallResult<AiJobStatus>>()
        val request1 = examples.create
        val request2 = examples.create.copy(options = AiCreateOptions("zh", highlights = false))
        api.onCreate = { _, _, _, request ->
            if (request == request1) {
                oldGate.await()
            } else {
                AiCallResult.Success(examples.statusV2)
            }
        }
        val oldCall = async { repository.createJob("op-change", request1) }
        awaitUntil { api.createCalls.size == 1 }
        assertTrue(repository.createJob("op-change", request2) is AiCallResult.Success)

        oldGate.complete(
            AiCallResult.Failure(
                AiFailure.Api(
                    409,
                    AiErrorInfo(AiErrorCodes.IdempotencyConflict, "请求内容已改变", false, "req_conflict"),
                ),
            ),
        )
        assertEquals(409, (oldCall.await().requireFailure() as AiFailure.Api).status)
        val afterOld = journal.recordsFor(demoScope).single()
        assertEquals("key-2", afterOld.idempotencyKey)
        assertEquals(AiOperationState.Succeeded, afterOld.state)
        assertEquals(AiJsonCodec.encodeCreateJob(request2), afterOld.requestSnapshot)
        assertEquals(12L, repository.jobSnapshot("job_demo")!!.status.revision)
    }

    @Test
    fun lateFailureAfterSameOperationSucceededCannotRollBackRecord() = runTest {
        loginAccount("demo")
        val gates = mutableListOf<CompletableDeferred<AiCallResult<AiJobStatus>>>()
        api.onCreate = { _, _, _, _ ->
            val gate = CompletableDeferred<AiCallResult<AiJobStatus>>()
            gates += gate
            gate.await()
        }
        val first = async { repository.createJob("op-dup", examples.create) }
        awaitUntil { api.createCalls.size == 1 }
        val second = async { repository.createJob("op-dup", examples.create) }
        awaitUntil { api.createCalls.size == 2 }
        assertEquals(setOf("key-1"), api.createCalls.map { it.idempotencyKey }.toSet())

        gates[0].complete(AiCallResult.Success(examples.status))
        assertTrue(first.await() is AiCallResult.Success)
        val succeeded = journal.recordsFor(demoScope).single()
        assertEquals("key-1", succeeded.idempotencyKey)
        assertEquals(AiOperationState.Succeeded, succeeded.state)
        assertEquals("job_demo", succeeded.jobId)

        gates[1].complete(
            AiCallResult.Failure(
                AiFailure.Api(
                    409,
                    AiErrorInfo(AiErrorCodes.TerminalState, "任务已结束", false, "req_terminal"),
                ),
            ),
        )
        val late = second.await().requireFailure() as AiFailure.Api
        assertEquals(409, late.status)
        val afterLate = journal.recordsFor(demoScope).single()
        assertEquals("key-1", afterLate.idempotencyKey)
        assertEquals(AiOperationState.Succeeded, afterLate.state)
        assertEquals("job_demo", afterLate.jobId)

        api.onCreate = { _, _, _, _ -> AiCallResult.Success(examples.status) }
        assertTrue(repository.createJob("op-dup", examples.create) is AiCallResult.Success)
        assertEquals("key-1", api.createCalls.last().idempotencyKey)
    }

    @Test
    fun createAndRetryReturnLatestTrustedStatusWhenServerRespondsStale() = runTest {
        loginAccount("demo")
        api.onStatus = { _, _, _ -> AiCallResult.Success(examples.statusV2) }
        api.onResult = { _, _, _ -> AiCallResult.Success(examples.resultV2) }
        val v2 = repository.syncJob("job_demo").requireSuccess()
        assertEquals(12L, v2.status.revision)
        assertEquals(2L, v2.resultVersion)

        api.onCreate = { _, _, _, _ -> AiCallResult.Success(examples.status) }
        val created = repository.createJob("op-stale-create", examples.create).requireSuccess()
        assertEquals(12L, created.revision)
        assertEquals(2L, created.resultVersion)
        assertEquals(12L, repository.jobSnapshot("job_demo")!!.status.revision)

        api.onRetry = { _, _, _, _ -> AiCallResult.Success(examples.status) }
        val retried = repository.retryJob("job_demo").requireSuccess()
        assertEquals(12L, retried.revision)
        assertEquals(2L, retried.resultVersion)
        val snapshot = repository.jobSnapshot("job_demo")!!
        assertEquals(12L, snapshot.status.revision)
        assertEquals(2L, snapshot.resultVersion)
        assertEquals("h1", snapshot.result?.highlights?.single()?.id)
    }

    @Test
    fun sameKeyFailureBeforeSuccessStillRecordsSucceededAndReusesKey() = runTest {
        loginAccount("demo")
        val gates = mutableListOf<CompletableDeferred<AiCallResult<AiJobStatus>>>()
        api.onCreate = { _, _, _, _ ->
            val gate = CompletableDeferred<AiCallResult<AiJobStatus>>()
            gates += gate
            gate.await()
        }
        val first = async { repository.createJob("op-same", examples.create) }
        awaitUntil { api.createCalls.size == 1 }
        val second = async { repository.createJob("op-same", examples.create) }
        awaitUntil { api.createCalls.size == 2 }
        assertEquals(setOf("key-1"), api.createCalls.map { it.idempotencyKey }.toSet())

        gates[0].complete(
            AiCallResult.Failure(
                AiFailure.Api(
                    409,
                    AiErrorInfo(AiErrorCodes.TerminalState, "任务已结束", false, "req_terminal"),
                ),
            ),
        )
        assertEquals(409, (first.await().requireFailure() as AiFailure.Api).status)
        val afterFailure = journal.recordsFor(demoScope).single()
        assertEquals("key-1", afterFailure.idempotencyKey)
        assertEquals(AiOperationState.Pending, afterFailure.state)

        gates[1].complete(AiCallResult.Success(examples.status))
        assertTrue(second.await() is AiCallResult.Success)
        val succeeded = journal.recordsFor(demoScope).single()
        assertEquals("key-1", succeeded.idempotencyKey)
        assertEquals(AiOperationState.Succeeded, succeeded.state)
        assertEquals("job_demo", succeeded.jobId)

        // 成功后再次执行相同操作仍安全复用原键。
        api.onCreate = { _, _, _, _ -> AiCallResult.Success(examples.status) }
        assertTrue(repository.createJob("op-same", examples.create) is AiCallResult.Success)
        assertEquals("key-1", api.createCalls.last().idempotencyKey)
        assertEquals("key-1", journal.recordsFor(demoScope).single().idempotencyKey)
    }

    @Test
    fun idempotencyConflictDoesNotDiscardOriginalKeyAndBlocksNewKey() = runTest {
        loginAccount("demo")
        api.onCreate = { _, _, _, _ ->
            AiCallResult.Failure(
                AiFailure.Api(
                    409,
                    AiErrorInfo(AiErrorCodes.IdempotencyConflict, "请求内容已改变", false, "req_conflict"),
                ),
            )
        }
        val first = repository.createJob("op-conflict", examples.create)
        assertEquals(AiErrorCodes.IdempotencyConflict, (first.requireFailure() as AiFailure.Api).error.code)
        val record = journal.recordsFor(demoScope).single()
        assertEquals("key-1", record.idempotencyKey)
        assertEquals(AiOperationState.Pending, record.state)

        assertEquals(
            AiErrorCodes.IdempotencyConflict,
            (repository.createJob("op-conflict", examples.create).requireFailure() as AiFailure.Api).error.code,
        )
        assertEquals(listOf("key-1", "key-1"), api.createCalls.map { it.idempotencyKey })

        api.onCreate = { _, _, _, _ -> AiCallResult.Success(examples.status) }
        assertTrue(repository.createJob("op-conflict", examples.create) is AiCallResult.Success)
        assertEquals("key-1", api.createCalls.last().idempotencyKey)
        assertEquals(AiOperationState.Succeeded, journal.recordsFor(demoScope).single().state)
    }

    @Test
    fun uncertainFailurePreventsSameKeyDefinitiveFailureFromDiscardingRecord() = runTest {
        loginAccount("demo")
        val gates = mutableListOf<CompletableDeferred<AiCallResult<AiJobStatus>>>()
        api.onCreate = { _, _, _, _ ->
            val gate = CompletableDeferred<AiCallResult<AiJobStatus>>()
            gates += gate
            gate.await()
        }
        val first = async { repository.createJob("op-uncertain", examples.create) }
        awaitUntil { api.createCalls.size == 1 }
        val second = async { repository.createJob("op-uncertain", examples.create) }
        awaitUntil { api.createCalls.size == 2 }

        gates[0].complete(AiCallResult.Failure(AiFailure.Network("超时")))
        assertTrue(first.await().requireFailure() is AiFailure.Network)
        gates[1].complete(
            AiCallResult.Failure(
                AiFailure.Api(
                    409,
                    AiErrorInfo(AiErrorCodes.TerminalState, "任务已结束", false, "req_terminal"),
                ),
            ),
        )
        assertTrue(second.await().requireFailure() is AiFailure.Api)
        val record = journal.recordsFor(demoScope).single()
        assertEquals("key-1", record.idempotencyKey)
        assertEquals(AiOperationState.Pending, record.state)
    }

    @Test
    fun accountSwitchDuringJournalWritePreventsOldAccountRemoteRequest() = runTest {
        val inner = InMemoryAiOperationJournal()
        val gated = GatedJournal(inner)
        val gate = CompletableDeferred<Unit>()
        gated.casGate = gate
        gated.gatePredicate = { _, replacement -> replacement?.state == AiOperationState.Pending }
        val gatedRepository = newRepository(gated)
        assertTrue(gatedRepository.login(AiTestFixtures.server, "demo", "pw") is AiCallResult.Success)

        val pending = async { gatedRepository.createJob("op-gated", examples.create) }
        withTimeout(2000) { gated.casEntered.await() }
        val bob = gatedRepository.login(AiTestFixtures.server, "bob", "pw")
        assertTrue(bob is AiCallResult.Success)
        gate.complete(Unit)

        assertEquals(AiFailure.SessionChanged, pending.await().requireFailure())
        assertTrue(api.createCalls.isEmpty())
        assertEquals("token-bob", credentials.load()?.accessToken)
        assertEquals(bobScope, (gatedRepository.session.value as AiSessionState.Active).scope)
    }

    @Test
    fun logoutDuringJournalWritePreventsOldAccountRemoteRequest() = runTest {
        val inner = InMemoryAiOperationJournal()
        val gated = GatedJournal(inner)
        val gate = CompletableDeferred<Unit>()
        gated.casGate = gate
        gated.gatePredicate = { _, replacement -> replacement?.state == AiOperationState.Pending }
        val gatedRepository = newRepository(gated)
        assertTrue(gatedRepository.login(AiTestFixtures.server, "demo", "pw") is AiCallResult.Success)

        val pending = async { gatedRepository.createJob("op-gated", examples.create) }
        withTimeout(2000) { gated.casEntered.await() }
        assertTrue(gatedRepository.logout() is AiCallResult.Success)
        gate.complete(Unit)

        assertEquals(AiFailure.SessionChanged, pending.await().requireFailure())
        assertTrue(api.createCalls.isEmpty())
        assertEquals(AiSessionState.LoggedOut, gatedRepository.session.value)
        assertNull(credentials.load())
    }

    @Test
    fun statusMergeInterleavedWithJournalWriteReturnsLatestRevisionForCreate() = runTest {
        val inner = InMemoryAiOperationJournal()
        val gated = GatedJournal(inner)
        val gate = CompletableDeferred<Unit>()
        gated.casGate = gate
        gated.gatePredicate = { _, replacement -> replacement?.state == AiOperationState.Succeeded }
        val gatedRepository = newRepository(gated)
        assertTrue(gatedRepository.login(AiTestFixtures.server, "demo", "pw") is AiCallResult.Success)

        val pendingCreate = async { gatedRepository.createJob("op-interleave", examples.create) }
        withTimeout(2000) { gated.casEntered.await() }

        api.onStatus = { _, _, _ -> AiCallResult.Success(examples.statusV2) }
        api.onResult = { _, _, _ -> AiCallResult.Success(examples.resultV2) }
        val synced = gatedRepository.syncJob("job_demo").requireSuccess()
        assertEquals(12L, synced.status.revision)
        assertEquals(2L, synced.resultVersion)

        gate.complete(Unit)
        val created = pendingCreate.await().requireSuccess()
        assertEquals(12L, created.revision)
        assertEquals(2L, created.resultVersion)
        assertEquals(12L, gatedRepository.jobSnapshot("job_demo")!!.status.revision)
        assertEquals(AiOperationState.Succeeded, inner.recordsFor(demoScope).single().state)
    }

    @Test
    fun statusMergeInterleavedWithJournalWriteReturnsLatestRevisionForRetry() = runTest {
        val inner = InMemoryAiOperationJournal()
        val gated = GatedJournal(inner)
        val gate = CompletableDeferred<Unit>()
        gated.casGate = gate
        gated.gatePredicate = { _, replacement -> replacement?.state == AiOperationState.Succeeded }
        val gatedRepository = newRepository(gated)
        assertTrue(gatedRepository.login(AiTestFixtures.server, "demo", "pw") is AiCallResult.Success)

        api.onRetry = { _, _, _, _ -> AiCallResult.Success(examples.status) }
        val pendingRetry = async { gatedRepository.retryJob("job_demo") }
        withTimeout(2000) { gated.casEntered.await() }

        api.onStatus = { _, _, _ -> AiCallResult.Success(examples.statusV2) }
        api.onResult = { _, _, _ -> AiCallResult.Success(examples.resultV2) }
        val synced = gatedRepository.syncJob("job_demo").requireSuccess()
        assertEquals(12L, synced.status.revision)
        assertEquals(2L, synced.resultVersion)

        gate.complete(Unit)
        val retried = pendingRetry.await().requireSuccess()
        assertEquals(12L, retried.revision)
        assertEquals(2L, retried.resultVersion)
        assertEquals(12L, gatedRepository.jobSnapshot("job_demo")!!.status.revision)
        assertEquals(AiOperationState.Succeeded, inner.recordsFor(demoScope).single().state)
    }

    private suspend fun awaitUntil(condition: () -> Boolean) {
        withTimeout(2000) {
            while (!condition()) yield()
        }
    }

    private fun <T> AiCallResult<T>.requireSuccess(): T = (this as AiCallResult.Success).value

    private fun <T> AiCallResult<T>.requireFailure(): AiFailure = (this as AiCallResult.Failure).failure

    private class GatedJournal(private val delegate: AiOperationJournal) : AiOperationJournal {
        var gatePredicate: (AiOperationRecord?, AiOperationRecord?) -> Boolean = { _, _ -> false }
        val casEntered = CompletableDeferred<Unit>()
        var casGate: CompletableDeferred<Unit>? = null

        override suspend fun load(scope: AiAccountScope, journalKey: String): AiJournalLoadResult =
            delegate.load(scope, journalKey)

        override suspend fun compareAndSet(
            scope: AiAccountScope,
            journalKey: String,
            expected: AiOperationRecord?,
            replacement: AiOperationRecord?,
        ): Boolean {
            if (gatePredicate(expected, replacement)) {
                casEntered.complete(Unit)
                casGate?.await()
            }
            return delegate.compareAndSet(scope, journalKey, expected, replacement)
        }
    }
}
