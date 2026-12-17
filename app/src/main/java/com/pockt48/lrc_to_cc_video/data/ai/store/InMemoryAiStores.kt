package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.StoredAiCredentials
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiCredentialStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiOperationJournal
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 内存实现：供 Fake Repository 与 JVM 单测使用，按账号范围隔离。 */
internal class InMemoryAiCredentialStore : AiCredentialStore {
    private val mutex = Mutex()
    private var stored: StoredAiCredentials? = null

    override suspend fun load(): StoredAiCredentials? = mutex.withLock { stored }

    override suspend fun save(credentials: StoredAiCredentials) {
        mutex.withLock { stored = credentials }
    }

    override suspend fun clear() {
        mutex.withLock { stored = null }
    }
}

internal class InMemoryAiSnapshotStore : AiSnapshotStore {
    private val mutex = Mutex()
    private val snapshots = HashMap<Pair<String, String>, AiJobSnapshot>()

    override suspend fun load(scope: AiAccountScope, jobId: String): AiJobSnapshot? = mutex.withLock {
        snapshots[scope.key() to jobId]
    }

    override suspend fun save(scope: AiAccountScope, snapshot: AiJobSnapshot) {
        mutex.withLock { snapshots[scope.key() to snapshot.jobId] = snapshot }
    }

    /** 测试/场景重置用：清空全部账号快照。 */
    suspend fun clear() {
        mutex.withLock { snapshots.clear() }
    }
}

internal class InMemoryAiOperationJournal : AiOperationJournal {
    private val mutex = Mutex()
    private val records = HashMap<Pair<String, String>, AiOperationRecord>()

    override suspend fun load(scope: AiAccountScope, journalKey: String): AiOperationRecord? = mutex.withLock {
        records[scope.key() to journalKey]
    }

    override suspend fun save(scope: AiAccountScope, journalKey: String, record: AiOperationRecord) {
        mutex.withLock { records[scope.key() to journalKey] = record }
    }

    override suspend fun remove(scope: AiAccountScope, journalKey: String) {
        mutex.withLock { records.remove(scope.key() to journalKey) }
    }

    /** 测试观察用：读取某账号范围全部操作记录。 */
    suspend fun recordsFor(scope: AiAccountScope): List<AiOperationRecord> = mutex.withLock {
        records.filterKeys { it.first == scope.key() }.values.toList()
    }

    /** 场景重置用：清空全部账号操作记录。 */
    suspend fun clear() {
        mutex.withLock { records.clear() }
    }
}

internal fun AiAccountScope.key(): String = "${server.baseUrl}\n$account"
