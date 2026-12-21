package com.pockt48.lrc_to_cc_video.data.export

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportSource
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 9.2 导出日志引擎快照持久化回归。
 *
 * 覆盖 `ExportJournal.Record.engine` 的写入/读回，以及旧记录缺字段时回落 `Legacy`。
 */
@RunWith(AndroidJUnit4::class)
class ExportJournalTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val journal = ExportJournal(context)
    private val file = File(context.noBackupFilesDir, "last_export.json")
    private var backup: ByteArray? = null

    @Before
    fun keepExistingRecord() {
        backup = if (file.exists()) file.readBytes() else null
    }

    @After
    fun restoreExistingRecord() {
        journal.clearTask("batch-task-1")
        val saved = backup
        if (saved != null) file.writeBytes(saved) else file.delete()
    }

    @Test
    fun writtenEngineSurvivesRoundTrip() {
        journal.write(ExportJournal.Record("round-trip", "saved", engine = ExportEngineKind.Media3))
        val record = checkNotNull(journal.read())
        assertEquals("round-trip", record.id)
        assertEquals(ExportEngineKind.Media3, record.engine)
    }

    @Test
    fun legacyRecordWithoutEngineFallsBackToLegacy() {
        file.writeText("""{"id":"old","status":"cancelled","uri":"","bytes":0,"message":""}""")
        val record = checkNotNull(journal.read())
        assertEquals(ExportEngineKind.Legacy, record.engine)
    }

    @Test
    fun unknownEngineFallsBackToLegacy() {
        file.writeText("""{"id":"odd","status":"failed","message":"x","engine":"Unreal"}""")
        val record = checkNotNull(journal.read())
        assertEquals(ExportEngineKind.Legacy, record.engine)
    }

    @Test
    fun writtenModeSurvivesRoundTrip() {
        journal.write(
            ExportJournal.Record("mode-round-trip", "saved", engine = ExportEngineKind.Media3,
                mode = ExportMode.Composition),
        )
        val record = checkNotNull(journal.read())
        assertEquals(ExportMode.Composition, record.mode)
    }

    @Test
    fun recordWithoutModeFallsBackToPureDanmu() {
        // 10.4 之前的记录只可能来自纯弹幕路径，不能被误标成合成。
        file.writeText("""{"id":"old","status":"cancelled","engine":"Media3"}""")
        val record = checkNotNull(journal.read())
        assertEquals(ExportMode.PureDanmu, record.mode)
    }

    @Test
    fun unknownModeFallsBackToPureDanmu() {
        file.writeText("""{"id":"odd","status":"failed","message":"x","mode":"FutureMode"}""")
        val record = checkNotNull(journal.read())
        assertEquals(ExportMode.PureDanmu, record.mode)
    }

    @Test
    fun exportSourceIdentitySurvivesRoundTripAndLegacyRecordsDecodeCompatibly() {
        journal.write(
            ExportJournal.Record(
                id = "ai-task-1",
                status = "saved",
                uri = "content://saved/ai.mp4",
                outputName = "ai.mp4",
                source = ExportSource.AiClip("scope-hash", "job-1", "clip-1"),
            ),
        )
        val ai = checkNotNull(journal.read())
        assertEquals(ExportSource.AiClip("scope-hash", "job-1", "clip-1"), ai.source)

        journal.write(
            ExportJournal.Record(
                id = "single-task-1",
                status = "saved",
                outputName = "single.mp4",
                source = ExportSource.Single,
            ),
        )
        assertEquals(ExportSource.Single, checkNotNull(journal.read()).source)

        // 旧版本普通记录（无 sourceKind 且无 batch 标记）兼容为 Single。
        file.writeText("""{"id":"legacy","status":"saved","uri":"content://legacy","bytes":1,"message":"","outputName":"legacy.mp4"}""")
        val legacy = checkNotNull(journal.read())
        assertEquals(ExportSource.Single, legacy.source)

        // 旧批量记录按 batchId/itemId 识别。
        file.writeText(
            """{"id":"legacy-batch","status":"saved","message":"","batchId":"batch-1","itemId":"item-1","projectId":"project-1"}""",
        )
        assertEquals(
            ExportSource.ProjectBatch("batch-1", "item-1", "project-1"),
            checkNotNull(journal.read()).source,
        )
    }

    @Test
    fun batchTaskRecordSurvivesSubsequentNormalExportOverwrite() {
        // 批量任务 A 发布后，普通导出 B 覆盖 last_export.json；任务 A 的关联记录仍可按 ID 核对。
        journal.write(
            ExportJournal.Record(
                id = "batch-task-1",
                status = "saved",
                uri = "content://saved/batch.mp4",
                outputName = "batch.mp4",
                batchId = "batch-1",
                itemId = "c1",
                projectId = "project-1",
            ),
        )
        journal.write(ExportJournal.Record("normal-task-2", "saved", uri = "content://saved/normal.mp4"))
        assertEquals("normal-task-2", journal.read()?.id)
        val batchRecord = checkNotNull(journal.readTask("batch-task-1"))
        assertEquals("batch-1", batchRecord.batchId)
        assertEquals("c1", batchRecord.itemId)
        assertEquals("project-1", batchRecord.projectId)
        assertEquals("content://saved/batch.mp4", batchRecord.uri)
        journal.clearTask("batch-task-1")
        assertEquals(null, journal.readTask("batch-task-1"))
    }

    @Test
    fun readTaskFallsBackToLastJournalWhenIdMatches() {
        journal.write(ExportJournal.Record("plain-task-3", "saved", uri = "content://saved/plain.mp4"))
        assertEquals("plain-task-3", journal.readTask("plain-task-3")?.id)
        assertEquals(null, journal.readTask("missing-task"))
    }
}
