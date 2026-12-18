package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiPreferences
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisGuard
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiReanalysisGuardUnreadableException
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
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

        assertFalse(second.clearIfOperation(demo, "job_demo", "other-op"))
        assertEquals(guard, second.load(demo, "job_demo"))
        assertTrue(second.clearIfOperation(demo, "job_demo", "op-unknown"))
        assertNull(FileAiReanalysisGuardStore(root).load(demo, "job_demo"))
    }

    private fun guard(operationId: String, baseVersion: Long = 1L) = AiReanalysisGuard(
        jobId = "job_demo",
        operationId = operationId,
        request = AiReanalysisRequest(baseVersion, AiPreferences(), AiDanmaku.None, false),
        reasonCode = "pending",
    )

    private fun guardFile(root: File): File {
        val directory = File(root, sha256Hex("${demo.server.baseUrl}\ndemo"))
        return directory.listFiles()?.filter { it.name.endsWith(".json") }.orEmpty().single()
    }

    @Test
    fun corruptGuardFileFailsClosedAndIsKeptUntouched() = runTest {
        val root = File(tempFolder.root, "guards")
        val store = FileAiReanalysisGuardStore(root)
        store.save(demo, guard("op-1"))
        val file = guardFile(root)
        file.writeText("{broken", Charsets.UTF_8)
        assertThrows(AiReanalysisGuardUnreadableException::class.java) { runBlocking { store.load(demo, "job_demo") } }
        // 损坏记录不能被条件清除，也不被误删。
        assertThrows(AiReanalysisGuardUnreadableException::class.java) {
            runBlocking { store.clearIfOperation(demo, "job_demo", "op-1") }
        }
        assertEquals("{broken", file.readText(Charsets.UTF_8))
    }

    @Test
    fun structurallyIncompleteOrMismatchedRecordsFailClosed() = runTest {
        val root = File(tempFolder.root, "guards")
        val store = FileAiReanalysisGuardStore(root)
        store.save(demo, guard("op-1"))
        val file = guardFile(root)
        val valid = file.readText(Charsets.UTF_8)
        val broken = listOf(
            valid.replace("\"operation_id\"", "\"operation_idx\""),
            valid.replace("\"review_budget\":\"", "\"review_budget\":\"zzz_"),
            valid.replace("\"danmaku_mode\":\"none\"", "\"danmaku_mode\":\"weird\""),
            valid.replace("\"job_id\":\"job_demo\"", "\"job_id\":\"job_other\""),
            "",
        )
        for (text in broken) {
            file.writeText(text, Charsets.UTF_8)
            assertThrows(AiReanalysisGuardUnreadableException::class.java) {
                runBlocking { store.load(demo, "job_demo") }
            }
        }
    }

    @Test
    fun unreadablePathFailsClosedInsteadOfMissing() = runTest {
        val root = File(tempFolder.root, "guards")
        val store = FileAiReanalysisGuardStore(root)
        store.save(demo, guard("op-1"))
        val file = guardFile(root)
        file.delete()
        assertTrue(file.mkdir())
        assertThrows(AiReanalysisGuardUnreadableException::class.java) { runBlocking { store.load(demo, "job_demo") } }
    }

    @Test
    fun replaceIsAtomicLeavesNoTempFilesAndStaleClearKeepsNewerGuard() = runTest {
        val root = File(tempFolder.root, "guards")
        val store = FileAiReanalysisGuardStore(root)
        store.save(demo, guard("op-1"))
        store.save(demo, guard("op-2", baseVersion = 2L))
        assertEquals("op-2", store.load(demo, "job_demo")?.operationId)
        val directory = guardFile(root).parentFile!!
        assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
        // 旧操作的迟到异步清除不得删除下一次操作的保护记录。
        assertFalse(store.clearIfOperation(demo, "job_demo", "op-1"))
        assertEquals("op-2", store.load(demo, "job_demo")?.operationId)
        assertTrue(store.clearIfOperation(demo, "job_demo", "op-2"))
        assertNull(store.load(demo, "job_demo"))
        assertFalse(store.clearIfOperation(demo, "job_demo", "op-2"))
    }

    @Test
    fun saveOverCorruptRecordReplacesItAtomically() = runTest {
        val root = File(tempFolder.root, "guards")
        val store = FileAiReanalysisGuardStore(root)
        store.save(demo, guard("op-1"))
        guardFile(root).writeText("{broken", Charsets.UTF_8)
        val replacement = guard("op-2", baseVersion = 2L)
        store.save(demo, replacement)
        assertEquals(replacement, store.load(demo, "job_demo"))
    }
}
