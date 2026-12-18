package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiPreferences
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisGuard
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileAiReanalysisGuardStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val server = requireNotNull(AiServiceAddress.parse("https://api.example.com"))
    private val demo = AiAccountScope.of(server, "demo")
    private val other = AiAccountScope.of(server, "other")

    @Test
    fun guardPersistsAcrossStoreInstancesAndIsScopedByServerAndAccount() = runTest {
        val root = File(tempFolder.root, "guards")
        val guard = AiReanalysisGuard(
            jobId = "job_demo",
            operationId = "op-unknown",
            request = AiReanalysisRequest(
                baseResultVersion = 2L,
                preferences = AiPreferences(
                    reviewBudget = AiReviewBudget.Compact,
                    prefer = listOf(AiHighlightCategory.Singing),
                    avoid = listOf(AiHighlightCategory.Humor),
                ),
                danmaku = AiDanmaku.Reuse,
                allowPaidScan = false,
            ),
            reasonCode = "highlight_outcome_unknown",
            uncertain = true,
        )
        val first = FileAiReanalysisGuardStore(root)
        first.save(demo, guard)

        val second = FileAiReanalysisGuardStore(root)
        assertEquals(guard, second.load(demo, "job_demo"))
        assertNull(second.load(other, "job_demo"))
        assertNull(second.load(demo, "job_other"))

        second.clear(demo, "job_demo")
        assertNull(FileAiReanalysisGuardStore(root).load(demo, "job_demo"))
    }

    @Test
    fun corruptGuardFileIsTreatedAsMissing() = runTest {
        val root = File(tempFolder.root, "guards")
        val store = FileAiReanalysisGuardStore(root)
        store.save(
            demo,
            AiReanalysisGuard(
                jobId = "job_demo",
                operationId = "op-1",
                request = AiReanalysisRequest(1L, AiPreferences(), AiDanmaku.None, false),
                reasonCode = "pending",
            ),
        )
        val directory = File(root, sha256Hex("${demo.server.baseUrl}\ndemo"))
        val files = directory.listFiles()?.filter { it.name.endsWith(".json") }.orEmpty()
        assertEquals(1, files.size)
        files.single().writeText("{broken", Charsets.UTF_8)
        assertNull(store.load(demo, "job_demo"))
        // 仍可覆盖写入新的保护记录。
        val replacement = AiReanalysisGuard(
            jobId = "job_demo",
            operationId = "op-2",
            request = AiReanalysisRequest(2L, AiPreferences(), AiDanmaku.None, false),
            reasonCode = "remote_may_bill",
        )
        store.save(demo, replacement)
        assertNotNull(store.load(demo, "job_demo"))
        assertEquals(replacement, store.load(demo, "job_demo"))
    }
}
