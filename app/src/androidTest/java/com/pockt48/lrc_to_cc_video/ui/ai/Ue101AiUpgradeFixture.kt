package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiHighlightReviewStore
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiProjectBindingStore
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiSnapshotStore
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProjectBinding
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewLoad
import com.pockt48.lrc_to_cc_video.upgradeContext
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** 旧 APK 写入并回读，覆盖安装后的新 APK 只读验证。两阶段均不登录或请求服务。 */
@RunWith(AndroidJUnit4::class)
class Ue101AiUpgradeFixture {
    private val server = requireNotNull(AiServiceAddress.parse("https://ue101.invalid"))
    private val scope = AiAccountScope.of(server, "ue101-owner")
    private val result = AiTestStates.resultV2.copy(jobId = "ue101-job", sourceFingerprint = "ue101-fingerprint")
    private val source = AiSourceIdentity.from(result)
    private val snapshot = AiTestStates.snapshotV2.copy(
        jobId = result.jobId,
        status = AiTestStates.statusV2.copy(jobId = result.jobId),
        source = source,
        result = result,
    )
    private val binding = AiProjectBinding(
        operationId = "ue101-operation",
        projectId = "ue101-project",
        assetId = "ue101-asset",
        fingerprint = source.sourceFingerprint,
        taskId = "ue101-task",
        jobId = result.jobId,
        resultVersion = result.resultVersion,
        reviewRef = result.jobId,
        liveId = "ue101-live",
        updatedAtMs = snapshot.updatedAtMs,
    )
    private val highlight = result.highlights.single()
    private val review = AiHighlightReview(
        highlightId = highlight.id,
        original = AiTimeRange(highlight.startMs, highlight.endMs),
        edited = AiTimeRange(11_500L, 40_250L),
        status = AiReviewStatus.Adopted,
        sourceResultVersion = result.resultVersion,
        updatedAtMs = snapshot.updatedAtMs + 1_000L,
        reviewVersion = 3L,
        baseResultVersion = result.resultVersion,
        pendingSync = true,
        pendingRequestId = "ue101-offline-edit",
    )
    private val danmaku = AiTestStates.fakeDa2makuSnapshot.danmaku

    @Test
    fun seed() = runBlocking(Dispatchers.IO) {
        val root = upgradeContext("seed", "ai").noBackupFilesDir
        FileAiSnapshotStore(File(root, "snapshots")).save(scope, snapshot)
        FileAiProjectBindingStore(File(root, "bindings")).save(scope, binding)
        FileAiHighlightReviewStore(File(root, "reviews"), Dispatchers.IO)
            .save(scope, result.jobId, source, listOf(review), danmaku)
        assertPersisted(root)
    }

    @Test
    fun verify() = runBlocking(Dispatchers.IO) {
        assertPersisted(upgradeContext("verify", "ai").noBackupFilesDir)
    }

    private suspend fun assertPersisted(root: File) {
        check(root.isDirectory) { "未找到旧版 AI 升级夹具目录" }
        val snapshots = FileAiSnapshotStore(File(root, "snapshots"))
        val bindings = FileAiProjectBindingStore(File(root, "bindings"))
        val reviews = FileAiHighlightReviewStore(File(root, "reviews"), Dispatchers.IO)
        assertEquals(snapshot, snapshots.load(scope, result.jobId))
        assertEquals(binding, bindings.loadByJob(scope, result.jobId))
        assertEquals(binding, bindings.loadByTask(scope, requireNotNull(binding.taskId)))
        assertEquals(binding, bindings.loadByLive(scope, requireNotNull(binding.liveId)))
        assertEquals(
            AiHighlightReviewLoad.Found(source, listOf(review), danmaku),
            reviews.load(scope, result.jobId),
        )

        val other = AiAccountScope.of(server, "ue101-other")
        assertNull(snapshots.load(other, result.jobId))
        assertNull(bindings.loadByJob(other, result.jobId))
        assertEquals(AiHighlightReviewLoad.Missing, reviews.load(other, result.jobId))
    }
}
