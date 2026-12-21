package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord
import com.pockt48.lrc_to_cc_video.domain.ai.AiJobSnapshotRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.StoredAiCredentials
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiCredentialStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiJournalLoadResult
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiOperationJournal
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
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
    private val revisions = MutableStateFlow(0L)
    override val changes: Flow<Unit> = revisions.drop(1).map { }

    override suspend fun load(scope: AiAccountScope, jobId: String): AiJobSnapshot? = mutex.withLock {
        snapshots[scope.key() to jobId]
    }

    override suspend fun save(scope: AiAccountScope, snapshot: AiJobSnapshot) {
        mutex.withLock {
            val key = scope.key() to snapshot.jobId
            if (!AiJobSnapshotRules.acceptsSnapshotWrite(snapshots[key], snapshot)) return@withLock
            snapshots[key] = snapshot
            // 与文件存储一致：写入成功后再发出变更通知。
            revisions.value = revisions.value + 1L
        }
    }

    override suspend fun listReadOnly(scope: AiAccountScope): com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotListResult =
        mutex.withLock {
            com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotListResult(
                snapshots = snapshots.filterKeys { it.first == scope.key() }.values.toList(),
            )
        }

    /** 测试/场景重置用：清空全部账号快照。 */
    suspend fun clear() {
        mutex.withLock { snapshots.clear() }
    }
}

internal class InMemoryAiOperationJournal : AiOperationJournal {
    private val mutex = Mutex()
    private val records = HashMap<Pair<String, String>, AiOperationRecord>()

    override suspend fun load(scope: AiAccountScope, journalKey: String): AiJournalLoadResult = mutex.withLock {
        val record = records[scope.key() to journalKey]
        if (record == null) AiJournalLoadResult.Missing else AiJournalLoadResult.Found(record)
    }

    override suspend fun compareAndSet(
        scope: AiAccountScope,
        journalKey: String,
        expected: AiOperationRecord?,
        replacement: AiOperationRecord?,
    ): Boolean = mutex.withLock {
        val key = scope.key() to journalKey
        val current = records[key]
        if (current != expected) return@withLock false
        if (replacement == null) {
            records.remove(key)
        } else {
            records[key] = replacement
        }
        true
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
