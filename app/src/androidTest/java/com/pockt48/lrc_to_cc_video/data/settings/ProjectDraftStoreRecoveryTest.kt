package com.pockt48.lrc_to_cc_video.data.settings

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.lrc.Lrc
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.CorruptProjectException
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditRepository
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditResult
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraftMutation
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectStorageException
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImportRules
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImports
import com.pockt48.lrc_to_cc_video.domain.repository.UnsupportedProjectVersionException
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * #107 M1–M3 数据验收：旧版项目升级、同名不同来源、无 ID 绑定、损坏/未知版本隔离、
 * 三阶段迁移中断重试、tombstone、条件提交与索引去重。
 */
@RunWith(AndroidJUnit4::class)
class ProjectDraftStoreRecoveryTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    private fun testEnv(): Triple<File, ContextWrapper, BackgroundImageFiles> {
        val directory = File(target.cacheDir, "ue100-recovery-${UUID.randomUUID()}")
        val context = object : ContextWrapper(target) {
            override fun getNoBackupFilesDir() = directory
        }
        val images = BackgroundImageFiles(context)
        images.prepareDrafts()
        return Triple(directory, context, images)
    }

    private fun rawLrc(text: String = "[00:01.000]观众\t你好"): ImportedComments =
        ImportedComments("样例", Lrc.parse(text), text)

    private fun createBackground(directory: File, id: String): BackgroundImage {
        val file = File(directory, "background-images/$id")
        checkNotNull(file.parentFile).mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
        return BackgroundImage(id, 100, 80)
    }

    private fun projectDir(directory: File) = File(directory, "active-project")

    private fun activeManifest(directory: File) = File(projectDir(directory), "project.json")

    private fun archiveFile(directory: File, id: String) = File(projectDir(directory), "$id.json")

    private fun readJson(file: File): JSONObject = JSONObject(file.readText(Charsets.UTF_8))

    private fun writeJson(file: File, json: JSONObject) {
        file.parentFile?.mkdirs()
        file.writeText(json.toString(), Charsets.UTF_8)
    }

    /** 模拟旧版 v1 清单：去掉 v2 字段并保留旧文件格式。 */
    private fun downgradeToV1(file: File): JSONObject {
        val legacy = readJson(file).apply {
            put("version", 1)
            remove("revision")
            remove("clips")
            remove("activeClipId")
        }
        writeJson(file, legacy)
        return legacy
    }

    @Test
    fun m1LegacyProjectsStayIndependentAcrossSwitchingAndProcessRestart() = runBlocking {
        val (directory, _, images) = testEnv()
        try {
            val recent = FakeRecent()
            val store = ProjectDraftStore(directoryContext(directory), images, Dispatchers.Default, recent)
            val aId = UUID.randomUUID().toString()
            val bId = UUID.randomUUID().toString()
            val background = createBackground(directory, "draft-a1")
            val aRange = ExportRange(1_000_000L, 5_000_000L, keepContext = false)
            val styleA = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                offsetMs = 500,
                customBackground = CustomBackground(background),
            )
            val draftA = ProjectDraft(
                id = aId,
                imported = rawLrc(),
                style = styleA,
                source = CommentSource.Link("https://h5.48.cn/?id=123456"),
                frameRateFps = 60,
                exportRange = aRange,
                videoSourceId = null,
                clips = emptyList(),
            )
            store.replace(draftA)
            store.updatePosition(aId, 842_000L)
            store.updateExportMode(aId, ExportMode.PureDanmu)

            val draftB = ProjectDraft(
                id = bId,
                imported = ImportedComments("本地视频", Lrc.parse(""), ""),
                style = VideoStyle(offsetMs = -200, size = VideoSize.PORTRAIT_MEDIUM),
                source = CommentSource.VideoProject(bId),
                frameRateFps = 30,
                exportRange = ExportRange(),
                videoSourceId = "asset-b",
            )
            store.replace(draftB)
            store.updatePosition(bId, 123_000L)

            // 两份清单都退回旧版 v1，模拟升级前已存在的数据。
            downgradeToV1(archiveFile(directory, aId))
            downgradeToV1(activeManifest(directory))

            val upgraded = ProjectDraftStore(directoryContext(directory), BackgroundImageFiles(directoryContext(directory)), Dispatchers.Default, recent)
            assertEquals(bId, upgraded.restore()?.id)
            upgraded.open(aId)
            upgraded.updatePosition(aId, 842_500L)
            upgraded.open(bId)
            upgraded.updatePosition(bId, 123_500L)
            val reopenedA = checkNotNull(upgraded.open(aId))

            // A 的字段完整保留，B 未被串改。
            assertEquals(842_500L, reopenedA.previewPositionUs)
            assertEquals(500, reopenedA.style.offsetMs)
            assertEquals(VideoSize.LANDSCAPE_MEDIUM, reopenedA.style.size)
            assertEquals(aRange, reopenedA.exportRange)
            assertEquals(60, reopenedA.frameRateFps)
            assertEquals(ExportMode.PureDanmu, reopenedA.exportMode)
            assertNotNull(reopenedA.style.customBackground)
            assertTrue("背景副本应保留", images.exists(checkNotNull(reopenedA.style.customBackground).image))
            val reopenedB = checkNotNull(upgraded.open(bId))
            assertEquals("asset-b", reopenedB.videoSourceId)
            assertEquals(-200, reopenedB.style.offsetMs)
            assertEquals(123_500L, reopenedB.previewPositionUs)

            // 切回 A 后杀进程重开：新实例恢复最后活跃的 A，B 归档可独立读取。
            checkNotNull(upgraded.open(aId))
            val restarted = ProjectDraftStore(directoryContext(directory), BackgroundImageFiles(directoryContext(directory)), Dispatchers.Default, recent)
            val restored = checkNotNull(restarted.restore())
            assertEquals(aId, restored.id)
            assertEquals(842_500L, restored.previewPositionUs)
            assertEquals(500, restored.style.offsetMs)
            assertEquals(aRange, restored.exportRange)
            val restoredB = checkNotNull(restarted.open(bId))
            assertEquals(bId, restoredB.id)
            assertEquals("asset-b", restoredB.videoSourceId)
            assertEquals(-200, restoredB.style.offsetMs)
            assertEquals(123_500L, restoredB.previewPositionUs)

            // 首次成功写入完成 v1→v2 升级并保留 v1 备份与迁移日志。
            assertEquals(2, readJson(activeManifest(directory)).getInt("version"))
            assertTrue(File(projectDir(directory), "backups/$aId.v1.json").isFile)
            assertTrue(File(projectDir(directory), "migrations/$aId.json").isFile)

            // 索引修复后最近项目 ID 唯一、无重复。
            restarted.repairIndex()
            val ids = recent.all.mapNotNull { it.projectId }
            assertEquals(2, recent.all.size)
            assertEquals(ids.toSet().size, ids.size)
            assertEquals(setOf(aId, bId), ids.toSet())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun m2SameNameDifferentSourcesLegacyWithoutIdAndIndexBinding() = runBlocking {
        val (directory, _, images) = testEnv()
        try {
            val recent = FakeRecent()
            val store = ProjectDraftStore(directoryContext(directory), images, Dispatchers.Default, recent)
            val first = UUID.randomUUID().toString()
            val second = UUID.randomUUID().toString()
            store.replace(ProjectDraft(first, rawLrc(), VideoStyle(), source = CommentSource.File("content://a"), frameRateFps = 30))
            store.replace(ProjectDraft(second, rawLrc(), VideoStyle(), source = CommentSource.File("content://b"), frameRateFps = 30))
            assertEquals(first, store.open(first)?.id)
            assertEquals(second, store.open(second)?.id)
            assertEquals("样例", store.open(first)?.imported?.name)
            assertEquals("样例", store.open(second)?.imported?.name)

            // 旧无 ID 清单：派生稳定 ID 并通过唯一来源绑定旧最近记录。
            val legacyFileId = UUID.randomUUID().toString()
            val legacy = JSONObject()
                .put("version", 1)
                .put("name", "旧无ID")
                .put("sourceType", "file")
                .put("source", "content://legacy")
                .put("sourceFile", "$legacyFileId.lrc")
                .put("style", readJson(activeManifest(directory)).getJSONObject("style"))
            File(projectDir(directory), "$legacyFileId.lrc").writeText("[00:02.000]观众\t旧项目", Charsets.UTF_8)
            writeJson(activeManifest(directory), legacy)
            // 同名但不同来源的另一份归档不得参与绑定。
            val sameNameOtherSource = UUID.randomUUID().toString()
            val other = JSONObject(legacy.toString()).apply {
                put("id", sameNameOtherSource)
                put("source", "content://legacy-other")
                put("sourceFile", "$sameNameOtherSource.lrc")
            }
            val otherLrc = File(projectDir(directory), "$sameNameOtherSource.lrc")
            otherLrc.writeText("[00:03.000]观众\t其他", Charsets.UTF_8)
            writeJson(archiveFile(directory, sameNameOtherSource), other)

            recent.seed(listOf(RecentImport("旧无ID", CommentSource.File("content://legacy"), lastEditedAt = 10L)))
            val restored = checkNotNull(ProjectDraftStore(directoryContext(directory), images, Dispatchers.Default, recent).restore())
            val derivedId = restored.id
            assertTrue(derivedId.isNotBlank())
            assertTrue(derivedId != sameNameOtherSource)
            val storeWithRecent = ProjectDraftStore(directoryContext(directory), images, Dispatchers.Default, recent)
            storeWithRecent.repairIndex()
            val bound = recent.all.first { it.source == CommentSource.File("content://legacy") }
            assertEquals(derivedId, bound.projectId)
            assertEquals(1, recent.all.count { it.projectId == derivedId })
            // 同名不同来源保持两个不同项目。
            assertEquals(1, recent.all.count { it.projectId == sameNameOtherSource })
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun m2CorruptAndHigherVersionAreIsolatedWhileOtherProjectsStayOpenable() = runBlocking {
        val (directory, _, images) = testEnv()
        try {
            val recent = FakeRecent()
            val store = ProjectDraftStore(directoryContext(directory), images, Dispatchers.Default, recent)
            val goodArchiveId = UUID.randomUUID().toString()
            store.replace(ProjectDraft(goodArchiveId, rawLrc(), VideoStyle(), source = CommentSource.File("content://good")))
            val activeId = UUID.randomUUID().toString()
            store.replace(ProjectDraft(activeId, rawLrc(), VideoStyle(), source = CommentSource.File("content://active")))
            assertTrue(archiveFile(directory, goodArchiveId).isFile)
            val goodTemplate = readJson(archiveFile(directory, goodArchiveId))

            // 活跃清单损坏：隔离保留，随后其他归档项目仍可打开。
            activeManifest(directory).writeText("{broken json", Charsets.UTF_8)
            val error = runCatching {
                ProjectDraftStore(directoryContext(directory), images, Dispatchers.Default, recent).restore()
            }.exceptionOrNull()
            assertTrue("expected CorruptProjectException, was $error", error is CorruptProjectException)
            val corruptFiles = File(projectDir(directory), "corrupt").listFiles().orEmpty()
            assertTrue("损坏清单应隔离保留", corruptFiles.any { it.isFile && it.length() > 0 })
            val reopened = ProjectDraftStore(directoryContext(directory), images, Dispatchers.Default, recent)
            assertEquals(goodArchiveId, reopened.open(goodArchiveId)?.id)

            // 未知高版本：保持只读原文件并提示升级，不影响其他项目。
            val futureId = UUID.randomUUID().toString()
            val future = JSONObject(goodTemplate.toString()).apply {
                put("id", futureId)
                put("version", 99)
            }
            val futureFile = archiveFile(directory, futureId)
            writeJson(futureFile, future)
            val before = futureFile.readBytes()
            val versionError = runCatching { reopened.open(futureId) }.exceptionOrNull()
            assertTrue("expected UnsupportedProjectVersionException, was $versionError", versionError is UnsupportedProjectVersionException)
            assertTrue("高版本文件不得被改写", before.contentEquals(futureFile.readBytes()))
            assertEquals(goodArchiveId, reopened.open(goodArchiveId)?.id)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun mergeGateLegacyCanRetryAfterTornJournal() = runBlocking {
        for (torn in listOf(false, true)) {
            val (dir, context, images) = testEnv()
            try {
                val id = UUID.randomUUID().toString()
                val store = ProjectDraftStore(context, images, Dispatchers.Default)
                store.replace(ProjectDraft(id, rawLrc(), VideoStyle(row = 34)))
                downgradeToV1(activeManifest(dir))
                if (torn) {
                    val file = journalFile(dir, id)
                    check(file.parentFile!!.mkdirs() || file.parentFile!!.isDirectory)
                    file.writeText("{")
                }
                val attempts = (1..2).map {
                    val afterRestart = ProjectDraftStore(context, images, Dispatchers.Default)
                    afterRestart.repairIndex()
                    val draft = checkNotNull(afterRestart.restore())
                    val outcome = afterRestart.commit(id, draft.revision) { it.copy(style = it.style.copy(row = 57)) }
                    val restoredRow = checkNotNull(afterRestart.restore()).style.row
                    val result = when (outcome) {
                        is ProjectEditResult.StorageFailure -> outcome.cause.message
                        is ProjectEditResult.Applied -> "ok"
                        else -> "unexpected"
                    }
                    "$result row=$restoredRow"
                }
                assertEquals("torn=$torn", listOf("ok row=57", "ok row=57"), attempts)
                assertEquals("indexed", readJson(journalFile(dir, id)).getString("stage"))
                assertEquals(1, readJson(File(projectDir(dir), "backups/$id.v1.json")).getInt("version"))
                val isolated = File(projectDir(dir), "corrupt").listFiles().orEmpty()
                assertEquals(if (torn) listOf("{") else emptyList<String>(), isolated.map { it.readText() })
            } finally {
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun legacySaveQuarantinesIncompleteJournalOrPendingManifest() = runBlocking {
        val id = UUID.randomUUID().toString()
        val header = JSONObject().put("version", 1).put("projectId", id).put("target", "manifest")
        val damaged = listOf(
            JSONObject(),
            header,
            JSONObject(header.toString()).put("stage", "prepared").put("pendingManifest", "{}"),
        )
        for (journal in damaged) {
            val (directory, context, images) = testEnv()
            try {
                val store = ProjectDraftStore(context, images, Dispatchers.Default)
                store.replace(ProjectDraft(id, rawLrc(), VideoStyle(row = 34)))
                val legacy = downgradeToV1(activeManifest(directory))
                val file = journalFile(directory, id)
                writeJson(file, journal)
                store.repairIndex()
                assertEquals(34, store.restore()?.style?.row)
                val result = store.commit(id, 0L) { it.copy(style = it.style.copy(row = 57)) }
                assertTrue("journal=$journal", result is ProjectEditResult.Applied)
                val restarted = ProjectDraftStore(context, images, Dispatchers.Default)
                assertEquals(57, restarted.restore()?.style?.row)
                assertEquals("indexed", readJson(file).getString("stage"))
                val isolated = File(projectDir(directory), "corrupt").listFiles().orEmpty().single()
                assertEquals(journal.toString(), isolated.readText())
                assertEquals(legacy.toString(), File(projectDir(directory), "backups/$id.v1.json").readText())
            } finally {
                directory.deleteRecursively()
            }
        }
    }

    @Test
    fun legacySaveRejectsUnknownOrMismatchedPendingManifestEvenWithMissingFields() = runBlocking {
        val (directory, context, images) = testEnv()
        try {
            val id = UUID.randomUUID().toString()
            val store = ProjectDraftStore(context, images, Dispatchers.Default)
            store.replace(ProjectDraft(id, rawLrc(), VideoStyle(row = 34)))
            val legacy = downgradeToV1(activeManifest(directory))
            val file = journalFile(directory, id)
            for (pending in listOf(
                JSONObject().put("version", 99),
                JSONObject().put("version", 0),
                JSONObject().put("id", UUID.randomUUID().toString()),
            )) {
                writeJournal(directory, id, "prepared", "manifest", pending)
                val before = file.readText()
                store.repairIndex()
                val result = store.commit(id, 0L) { it.copy(style = it.style.copy(row = 57)) }
                assertTrue("pending=$pending", result is ProjectEditResult.StorageFailure)
                assertEquals(before, file.readText())
                assertEquals(legacy.toString(), activeManifest(directory).readText())
                assertTrue(File(projectDir(directory), "corrupt").listFiles().isNullOrEmpty())
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun legacySaveRebuildsOnlyBrokenBackupAndPreservesOriginalBytes() = runBlocking {
        for (broken in listOf("", "{", "{}")) {
            val (directory, context, images) = testEnv()
            try {
                val id = UUID.randomUUID().toString()
                val store = ProjectDraftStore(context, images, Dispatchers.Default)
                store.replace(ProjectDraft(id, rawLrc(), VideoStyle(row = 34)))
                val legacy = downgradeToV1(activeManifest(directory))
                val backup = File(projectDir(directory), "backups/$id.v1.json")
                check(backup.parentFile!!.mkdirs())
                backup.writeText(broken)
                val result = store.commit(id, 0L) { it.copy(style = it.style.copy(row = 57)) }
                assertTrue(result is ProjectEditResult.Applied)
                assertEquals(57, store.restore()?.style?.row)
                assertEquals(legacy.toString(), backup.readText())
                val isolated = File(projectDir(directory), "corrupt").listFiles().orEmpty().single()
                assertEquals(broken, isolated.readText())
            } finally {
                directory.deleteRecursively()
            }
        }
    }

    @Test
    fun unreadableSizeInSameProjectBackupOrPreparedJournalDoesNotBlockSaving() = runBlocking {
        for (inBackup in listOf(true, false)) {
            val (directory, context, images) = testEnv()
            try {
                val id = UUID.randomUUID().toString()
                val store = ProjectDraftStore(context, images, Dispatchers.Default)
                store.replace(ProjectDraft(id, rawLrc(), VideoStyle(row = 34)))
                val legacy = downgradeToV1(activeManifest(directory))
                val broken = JSONObject(legacy.toString())
                broken.getJSONObject("style").put("size", "")
                val backup = File(projectDir(directory), "backups/$id.v1.json")
                val original = if (inBackup) {
                    check(backup.parentFile!!.mkdirs())
                    writeJson(backup, broken)
                    backup.readText()
                } else {
                    writeJournal(directory, id, "prepared", "manifest", ProjectDraftRecordRules.upgradeToV2(broken))
                    journalFile(directory, id).readText()
                }
                store.repairIndex()
                assertEquals(34, store.restore()?.style?.row)
                val result = store.commit(id, 0L) { it.copy(style = it.style.copy(row = 57)) }
                assertTrue(result is ProjectEditResult.Applied)
                assertEquals(legacy.toString(), backup.readText())
                assertEquals(original, File(projectDir(directory), "corrupt").listFiles().orEmpty().single().readText())
                assertEquals(57, ProjectDraftStore(context, images, Dispatchers.Default).restore()?.style?.row)
            } finally {
                directory.deleteRecursively()
            }
        }
    }

    @Test
    fun legacySaveProtectsForeignAndFutureBackupsAndKeepsValidAtomicBackup() = runBlocking {
        val (directory, context, images) = testEnv()
        try {
            val id = UUID.randomUUID().toString()
            val store = ProjectDraftStore(context, images, Dispatchers.Default)
            store.replace(ProjectDraft(id, rawLrc(), VideoStyle(row = 34)))
            val legacy = downgradeToV1(activeManifest(directory))
            val backup = File(projectDir(directory), "backups/$id.v1.json")
            for (protectedBackup in listOf(
                JSONObject().put("version", 99),
                JSONObject(legacy.toString()).put("id", UUID.randomUUID().toString()),
            )) {
                writeJson(backup, protectedBackup)
                val result = store.commit(id, 0L) { it.copy(style = it.style.copy(row = 57)) }
                assertTrue(result is ProjectEditResult.StorageFailure)
                assertEquals(protectedBackup.toString(), backup.readText())
                assertEquals(legacy.toString(), activeManifest(directory).readText())
                assertFalse(journalFile(directory, id).exists())
            }
            val original = JSONObject(legacy.toString()).put("name", "首次备份")
            writeJson(File("${backup.path}.bak"), original)
            backup.writeText("{")
            val saved = store.commit(id, 0L) { it.copy(style = it.style.copy(row = 57)) }
            assertTrue(saved is ProjectEditResult.Applied)
            assertEquals(original.toString(), backup.readText())
            assertTrue(File(projectDir(directory), "corrupt").listFiles().isNullOrEmpty())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun preparedJournalBackupReplaysWithMissingOrTornBaseFile() = runBlocking {
        for (tornBase in listOf(false, true)) {
            val (directory, context, images) = testEnv()
            try {
                val id = UUID.randomUUID().toString()
                val store = ProjectDraftStore(context, images, Dispatchers.Default)
                store.replace(ProjectDraft(id, rawLrc(), VideoStyle()))
                val legacy = downgradeToV1(activeManifest(directory))
                val pending = ProjectDraftRecordRules.upgradeToV2(legacy).put("name", "已恢复")
                writeJournal(directory, id, "prepared", "manifest", pending)
                val file = journalFile(directory, id)
                val backup = File("${file.path}.bak")
                check(file.renameTo(backup))
                if (tornBase) file.writeText("{")

                val restarted = ProjectDraftStore(context, images, Dispatchers.Default)
                assertEquals("已恢复", restarted.restore()?.imported?.name)
                restarted.repairIndex()
                assertEquals("已恢复", restarted.restore()?.imported?.name)
                assertEquals("indexed", readJson(file).getString("stage"))
                assertFalse(backup.exists())
                assertTrue(File(projectDir(directory), "corrupt").listFiles().isNullOrEmpty())
            } finally {
                directory.deleteRecursively()
            }
        }
    }

    @Test
    fun legacySavePreservesFutureAndMismatchedJournalsEvenIfOnlyBackupExists() = runBlocking {
        val (directory, context, images) = testEnv()
        try {
            val id = UUID.randomUUID().toString()
            val store = ProjectDraftStore(context, images, Dispatchers.Default)
            store.replace(ProjectDraft(id, rawLrc(), VideoStyle(row = 34)))
            val legacy = downgradeToV1(activeManifest(directory))
            val file = journalFile(directory, id)
            val otherId = UUID.randomUUID().toString()
            for (future in listOf(false, true)) {
                writeJournal(directory, id, "prepared", "manifest", ProjectDraftRecordRules.upgradeToV2(legacy))
                val journal = readJson(file)
                if (future) journal.put("version", 2) else journal.put("projectId", otherId)
                writeJson(file, journal)
                check(file.renameTo(File("${file.path}.bak")))
                val result = store.commit(id, 0L) { it.copy(style = it.style.copy(row = 57)) }
                assertTrue(result is ProjectEditResult.StorageFailure)
                store.repairIndex()
                assertEquals(journal.toString(), file.readText())
                assertEquals(legacy.toString(), activeManifest(directory).readText())
                assertEquals(34, store.restore()?.style?.row)
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun preparedWithoutNameCannotOverwriteReadableLegacyOnReplay() = runBlocking {
        val (directory, context, images) = testEnv()
        try {
            val id = UUID.randomUUID().toString()
            val store = ProjectDraftStore(context, images, Dispatchers.Default)
            store.replace(ProjectDraft(id, rawLrc(), VideoStyle(row = 34)))
            val legacy = downgradeToV1(activeManifest(directory))
            val pending = ProjectDraftRecordRules.upgradeToV2(legacy).apply { remove("name") }
            writeJournal(directory, id, "prepared", "manifest", pending)
            val journal = journalFile(directory, id).readText()
            val restarted = ProjectDraftStore(context, images, Dispatchers.Default)
            assertEquals("样例", restarted.restore()?.imported?.name)
            restarted.repairIndex()
            assertEquals(legacy.toString(), activeManifest(directory).readText())
            assertEquals(journal, journalFile(directory, id).readText())
            val result = restarted.commit(id, 0L) { it.copy(style = it.style.copy(row = 57)) }
            assertTrue(result is ProjectEditResult.Applied)
            assertEquals(57, restarted.restore()?.style?.row)
            val isolated = File(projectDir(directory), "corrupt").listFiles().orEmpty().single()
            assertEquals(journal, isolated.readText())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun preparedWithMissingFileCannotReplaceReadableLegacyDraft() = runBlocking {
        for (missingSource in listOf(true, false)) {
            val (directory, context, images) = testEnv()
            try {
                val store = ProjectDraftStore(context, images, Dispatchers.Default)
                val id = UUID.randomUUID().toString()
                val style = VideoStyle(customBackground = CustomBackground(createBackground(directory, "draft-a1")))
                store.replace(ProjectDraft(id, rawLrc(), style))
                val legacy = downgradeToV1(activeManifest(directory))
                val original = checkNotNull(store.read(id))
                val pending = ProjectDraftRecordRules.upgradeToV2(legacy)
                if (missingSource) pending.put("sourceFile", "${UUID.randomUUID()}.lrc")
                else pending.getJSONObject("style").getJSONObject("picture").put("image", "project-${UUID.randomUUID()}")
                writeJournal(directory, id, "prepared", "manifest", pending)
                repeat(2) {
                    store.repairIndex()
                    assertEquals(legacy.toString(), readJson(activeManifest(directory)).toString())
                    assertEquals(original.style, checkNotNull(store.restore()).style)
                    assertEquals(original.imported.sourceText, checkNotNull(store.read(id)).imported.sourceText)
                }
            } finally {
                directory.deleteRecursively()
            }
        }
    }

    @Test
    fun failedConditionalCommitIsNotAppliedByRestart() = runBlocking {
        val (directory, context, images) = testEnv()
        try {
            val store = ProjectDraftStore(context, images, Dispatchers.Default)
            val id = UUID.randomUUID().toString()
            store.replace(ProjectDraft(id, rawLrc(), VideoStyle(row = 34)))
            val manifest = activeManifest(directory)
            downgradeToV1(manifest)
            // 阻断 AtomicFile 的新清单写入，仍允许写备份、迁移日志和项目图片。
            val root = projectDir(directory)
            val blocker = File(manifest.path + ".new")
            val legacyAtomicFile = android.os.Build.VERSION.SDK_INT < 30
            try {
                if (legacyAtomicFile) {
                    // 旧系统把原文件改名为 .bak 后直接写原路径。仅对本测试的临时目录禁止改名和覆盖。
                    for (name in listOf("backups", "migrations")) {
                        val folder = File(root, name)
                        check(folder.isDirectory || folder.mkdir())
                    }
                    check(manifest.setReadOnly())
                    check(root.setReadOnly())
                } else {
                    check(blocker.mkdir())
                    File(blocker, "occupied").writeText("test")
                }
                val result = store.commit(id, 0L) { it.copy(style = it.style.copy(row = 57)) }
                assertTrue(result is ProjectEditResult.StorageFailure)
                assertEquals("prepared", readJson(journalFile(directory, id)).getString("stage"))
            } finally {
                if (legacyAtomicFile) {
                    check(root.setWritable(true))
                    check(manifest.setWritable(true))
                } else {
                    check(blocker.deleteRecursively())
                }
            }
            val reopened = ProjectDraftStore(context, images, Dispatchers.Default)
            repeat(2) {
                reopened.repairIndex()
                val restored = checkNotNull(reopened.restore())
                assertEquals(34, restored.style.row)
                assertEquals(0L, restored.revision)
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun m2InterruptedMigrationReplaysEachStageIdempotently() = runBlocking {
        val (directory, _, images) = testEnv()
        try {
            val recent = FakeRecent()
            val store = ProjectDraftStore(directoryContext(directory), images, Dispatchers.Default, recent)
            val id = UUID.randomUUID().toString()
            store.replace(ProjectDraft(id, rawLrc(), VideoStyle(offsetMs = 100), source = CommentSource.File("content://a"), frameRateFps = 60))
            store.updatePosition(id, 500_000L)
            val v1 = downgradeToV1(activeManifest(directory))
            val pending = ProjectDraftRecordRules.upgradeToV2(v1).apply {
                put("revision", 1L)
                put("name", "迁移后")
            }
            writeJournal(directory, id, "prepared", "manifest", pending)
            // 首次读取也必须看到重放后的内容，不能依赖后台修复先完成。
            assertEquals("迁移后", checkNotNull(store.restore()).imported.name)
            // 阶段一：已写 prepared，尚未提交清单；重试两次幂等。
            store.repairIndex()
            store.repairIndex()
            val committed = readJson(activeManifest(directory))
            assertEquals(2, committed.getInt("version"))
            assertEquals("迁移后", committed.getString("name"))
            assertEquals("indexed", readJson(journalFile(directory, id)).getString("stage"))
            assertEquals(1, recent.all.count { it.projectId == id })

            // 阶段二：清单已提交、索引未写入。
            val secondId = UUID.randomUUID().toString()
            store.replace(ProjectDraft(secondId, rawLrc(), VideoStyle(), source = CommentSource.File("content://b")))
            val secondV2 = readJson(activeManifest(directory))
            store.delete(secondId)
            writeJson(archiveFile(directory, secondId), secondV2.apply { put("id", secondId) })
            File(projectDir(directory), "tombstones/$secondId.json").delete()
            writeJournal(directory, secondId, "manifestCommitted", "archive", null)
            store.repairIndex()
            store.repairIndex()
            assertEquals("indexed", readJson(journalFile(directory, secondId)).getString("stage"))
            assertEquals(1, recent.all.count { it.projectId == secondId })

            // 真实写入在索引更新时失败：重试后仅修复未完成步骤且不产生重复项目。
            val thirdId = UUID.randomUUID().toString()
            store.replace(ProjectDraft(thirdId, rawLrc(), VideoStyle(offsetMs = 10), source = CommentSource.File("content://c")))
            store.updatePosition(thirdId, 100_000L)
            downgradeToV1(activeManifest(directory))
            val brokenRecent = FakeRecent().apply { failReconcileTimes = 1 }
            val failingStore = ProjectDraftStore(directoryContext(directory), images, Dispatchers.Default, brokenRecent)
            val writeResult = runCatching { failingStore.updatePosition(thirdId, 200_000L) }
            assertTrue("索引写入失败应抛出，留待重试", writeResult.isFailure)
            assertEquals("manifestCommitted", readJson(journalFile(directory, thirdId)).getString("stage"))
            assertEquals(2, readJson(activeManifest(directory)).getInt("version"))
            failingStore.repairIndex()
            failingStore.repairIndex()
            assertEquals("indexed", readJson(journalFile(directory, thirdId)).getString("stage"))
            assertEquals(1, brokenRecent.all.count { it.projectId == thirdId })
            assertEquals(200_000L, failingStore.restore()?.previewPositionUs)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun v1BackgroundCommitSurvivesIndexFailureAndReopensAfterRepair() = runBlocking {
        val (directory, context, images) = testEnv()
        try {
            val recent = FakeRecent()
            val store = ProjectDraftStore(context, images, Dispatchers.Default, recent)
            val id = UUID.randomUUID().toString()
            val oldStyle = VideoStyle(customBackground = CustomBackground(createBackground(directory, "draft-a1")))
            store.replace(ProjectDraft(id, rawLrc(), oldStyle, source = CommentSource.File("content://legacy")))
            val legacy = downgradeToV1(activeManifest(directory))
            val oldId = legacy.getJSONObject("style").getJSONObject("picture").getString("image")

            val candidate = BackgroundImage("draft-b2", 4, 4)
            val bitmap = Bitmap.createBitmap(candidate.width, candidate.height, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(Color.BLUE)
                images.path(candidate).outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
            // 清单提交前失败仍须报告错误，并允许原候选在相同 revision 上重试。
            val blocker = File(projectDir(directory), "migrations").apply { writeText("blocked") }
            val applyCandidate = ProjectDraftMutation { latest ->
                latest.copy(style = latest.style.copy(customBackground = CustomBackground(candidate)))
            }
            val failed = store.commit(id, expectedRevision = 0L, mutation = applyCandidate)
            assertTrue(failed is ProjectEditResult.StorageFailure)
            assertEquals(legacy.toString(), readJson(activeManifest(directory)).toString())
            assertTrue(images.exists(candidate))
            check(blocker.delete())

            recent.failReconcileTimes = 1
            val result = store.commit(id, expectedRevision = 0L, mutation = applyCandidate)
            val committed = (result as ProjectEditResult.Applied).snapshot
            assertEquals(1L, committed.revision)
            assertEquals("manifestCommitted", readJson(journalFile(directory, id)).getString("stage"))
            assertEquals(0, recent.failReconcileTimes)
            assertTrue(recent.all.isEmpty())
            assertEquals(committed.style, checkNotNull(store.read(id)).style)
            assertEquals(committed.revision, readJson(activeManifest(directory)).getLong("revision"))

            // 退出试用后临时图可释放，继续编辑应使用已提交的项目副本和修订号。
            images.delete(candidate.id)
            val committedImage = checkNotNull(committed.style.customBackground).image
            assertTrue(images.exists(committedImage))
            val next = store.commit(id, committed.revision) { latest ->
                latest.copy(style = latest.style.copy(offsetMs = 200))
            }
            val continued = (next as ProjectEditResult.Applied).snapshot
            assertEquals(2L, continued.revision)
            assertEquals(committed.style.copy(offsetMs = 200), continued.style)
            assertEquals("manifestCommitted", readJson(journalFile(directory, id)).getString("stage"))

            // 进程重启后临时图片会被清理，清单必须引用已提交的项目副本。
            val restartedImages = BackgroundImageFiles(context).apply { prepareDrafts() }
            val restarted = ProjectDraftStore(context, restartedImages, Dispatchers.Default, recent)
            restarted.repairIndex()
            assertEquals("indexed", readJson(journalFile(directory, id)).getString("stage"))
            assertEquals(id, recent.all.single().projectId)
            val reopened = checkNotNull(restarted.open(id))
            assertEquals(continued.revision, reopened.revision)
            assertEquals(continued.style, reopened.style)
            val image = checkNotNull(reopened.style.customBackground).image
            assertEquals(committedImage, image)
            assertTrue(image.id.startsWith("project-") && image.id != oldId)
            assertTrue("v1 备份仍需原图", File(directory, "background-images/$oldId").isFile)
            val decoded = restartedImages.decode(image, maxSide = 4)
            try {
                assertEquals(Color.BLUE, decoded.getPixel(0, 0))
            } finally {
                decoded.recycle()
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun v1ReplaceDiscardsUnpublishedFilesButKeepsNewSourceAfterIndexFailure() = runBlocking {
        val (directory, context, images) = testEnv()
        try {
            val recent = FakeRecent()
            val store = ProjectDraftStore(context, images, Dispatchers.Default, recent)
            val id = UUID.randomUUID().toString()
            val original = ProjectDraft(id, rawLrc(), VideoStyle(), source = CommentSource.File("content://legacy"))
            store.replace(original)
            val legacy = downgradeToV1(activeManifest(directory))
            val oldSource = File(projectDir(directory), legacy.getString("sourceFile"))
            val candidate = createBackground(directory, "draft-c3")
            val replacement = original.copy(
                imported = rawLrc("[00:02.000]观众\t新弹幕"),
                style = VideoStyle(customBackground = CustomBackground(candidate)),
            )

            // 在 prepared 写入前中断，此时仅保留原 LRC 和调用方持有的候选图。
            val blocker = File(projectDir(directory), "migrations").apply { writeText("blocked") }
            val failure = runCatching { store.replace(replacement) }.exceptionOrNull()
            assertTrue(failure is ProjectStorageException)
            assertEquals(listOf(oldSource), projectDir(directory).listFiles()?.filter { it.extension == "lrc" })
            assertEquals(listOf(images.path(candidate)), File(directory, "background-images").listFiles()?.toList())
            assertEquals(original.imported.sourceText, store.restore()?.imported?.sourceText)

            check(blocker.delete())
            recent.failReconcileTimes = 1
            assertTrue(runCatching { store.replace(replacement) }.isFailure)
            assertEquals("manifestCommitted", readJson(journalFile(directory, id)).getString("stage"))
            val restarted = ProjectDraftStore(context, images, Dispatchers.Default, recent)
            restarted.repairIndex()
            val reopened = checkNotNull(restarted.open(id))
            assertEquals(replacement.imported.sourceText, reopened.imported.sourceText)
            assertTrue(images.exists(checkNotNull(reopened.style.customBackground).image))
            assertEquals(original.imported.sourceText, oldSource.readText())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun laterReplacementsKeepOnlyFilesStillNeededByV1BackupOrCurrentDraft() = runBlocking {
        val (directory, context, images) = testEnv()
        try {
            val store = ProjectDraftStore(context, images, Dispatchers.Default)
            val id = UUID.randomUUID().toString()
            val originalImage = createBackground(directory, "template-a1")
            val style = VideoStyle(customBackground = CustomBackground(originalImage))
            val original = ProjectDraft(id, rawLrc(), style, source = CommentSource.File("content://legacy"))
            store.replace(original)
            val legacy = downgradeToV1(activeManifest(directory))
            val backupSource = File(projectDir(directory), legacy.getString("sourceFile"))
            val backupImage = checkNotNull(store.restore()?.style?.customBackground).image
            store.updatePosition(id, 100_000L)

            val nextImage = createBackground(directory, "draft-b2")
            store.replace(original.copy(style = style.copy(customBackground = CustomBackground(nextImage))))
            val intermediate = readJson(activeManifest(directory))
            val intermediateSource = File(projectDir(directory), intermediate.getString("sourceFile"))
            val intermediateImage = checkNotNull(store.restore()?.style?.customBackground).image
            store.replace(original.copy(style = VideoStyle()))

            assertTrue(images.exists(backupImage))
            assertEquals(original.imported.sourceText, backupSource.readText())
            assertFalse(images.exists(intermediateImage))
            assertFalse(intermediateSource.exists())
            assertNull(checkNotNull(store.restore()).style.customBackground)

            store.delete(id)
            assertTrue("模板原图归模板库所有", images.exists(originalImage))
            assertTrue("候选原图归调用方所有", images.exists(nextImage))
            assertFalse("删除项目后不应残留 v1 备份的 LRC", backupSource.exists())
            assertFalse("删除项目后不应残留 v1 备份的项目图", images.exists(backupImage))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun deletingV1BackupPreservesFilesReferencedByAnotherProject() = runBlocking {
        val (directory, context, images) = testEnv()
        try {
            val store = ProjectDraftStore(context, images, Dispatchers.Default)
            val id = UUID.randomUUID().toString()
            val otherId = UUID.randomUUID().toString()
            val style = VideoStyle(customBackground = CustomBackground(createBackground(directory, "draft-a1")))
            val original = ProjectDraft(id, rawLrc(), style, source = CommentSource.File("content://legacy"))
            store.replace(original)
            val legacy = downgradeToV1(activeManifest(directory))
            val sharedImage = checkNotNull(store.restore()?.style?.customBackground).image
            // 历史归档仍指向相同的项目图片和弹幕文件。
            writeJson(archiveFile(directory, otherId), legacy.put("id", otherId))
            store.replace(original.copy(style = VideoStyle()))
            store.delete(id)

            val other = checkNotNull(store.open(otherId))
            assertEquals(sharedImage, other.style.customBackground?.image)
            assertEquals(original.imported.sourceText, other.imported.sourceText)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun retryBeforeReplayDiscardsFilesOwnedOnlyBySupersededPreparedJournal() = runBlocking {
        checkPreparedRetry(shared = false)
    }

    @Test
    fun retryBeforeReplayKeepsFilesUsedByAnotherPreparedJournal() = runBlocking {
        checkPreparedRetry(shared = true)
    }

    private suspend fun checkPreparedRetry(shared: Boolean) {
        val (directory, context, images) = testEnv()
        try {
            val store = ProjectDraftStore(context, images, Dispatchers.Default)
            val id = UUID.randomUUID().toString()
            val style = VideoStyle(customBackground = CustomBackground(createBackground(directory, "draft-a1")))
            val original = ProjectDraft(id, rawLrc(), style, source = CommentSource.File("content://legacy"))
            store.replace(original)
            val legacy = downgradeToV1(activeManifest(directory))
            val originalImage = checkNotNull(store.read(id)?.style?.customBackground).image
            val originalSource = File(projectDir(directory), legacy.getString("sourceFile"))

            // 前一次替换已写入 prepared，但清单写入失败，当前仍是 v1。
            val source = File(projectDir(directory), "${UUID.randomUUID()}.lrc")
            source.writeText("[00:02.000]观众\t待重放")
            val image = createBackground(directory, "project-${UUID.randomUUID()}")
            val pending = ProjectDraftRecordRules.upgradeToV2(legacy).apply {
                put("sourceFile", source.name)
                getJSONObject("style").getJSONObject("picture").put("image", image.id)
            }
            writeJournal(directory, id, "prepared", "manifest", pending)
            val otherId = UUID.randomUUID().toString()
            if (shared) {
                writeJournal(directory, otherId, "prepared", "archive", pending.put("id", otherId))
            }

            // 不启动修复，直接在同一实例重试替换。
            val candidate = createBackground(directory, "draft-b2")
            val replacement = original.copy(
                imported = rawLrc("[00:03.000]观众\t新内容"),
                style = style.copy(customBackground = CustomBackground(candidate)),
            )
            store.replace(replacement)
            assertEquals("indexed", readJson(journalFile(directory, id)).getString("stage"))
            assertEquals(shared, source.isFile)
            assertEquals(shared, images.exists(image))
            assertTrue(images.exists(originalImage))
            assertEquals(original.imported.sourceText, originalSource.readText())
            assertTrue(images.exists(candidate))
            store.repairIndex()
            val current = checkNotNull(store.restore())
            assertEquals(id, current.id)
            assertEquals(replacement.imported.sourceText, current.imported.sourceText)
            assertTrue(images.exists(checkNotNull(current.style.customBackground).image))
            if (shared) {
                val other = checkNotNull(store.read(otherId))
                assertEquals(source.readText(), other.imported.sourceText)
                assertEquals(image, other.style.customBackground?.image)
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun stalePreparedMigrationDoesNotRollBackNewerActiveDraft() = runBlocking {
        checkStalePreparedMigration(switchProject = false)
    }

    @Test
    fun stalePreparedMigrationDoesNotOverwriteAnotherActiveProjectOrNewerArchive() = runBlocking {
        checkStalePreparedMigration(switchProject = true)
    }

    private suspend fun checkStalePreparedMigration(switchProject: Boolean) {
        val (directory, context, images) = testEnv()
        try {
            val recent = FakeRecent()
            val store = ProjectDraftStore(context, images, Dispatchers.Default, recent)
            val id = UUID.randomUUID().toString()
            store.replace(ProjectDraft(id, rawLrc(), VideoStyle(), source = CommentSource.File("content://legacy")))
            downgradeToV1(activeManifest(directory))
            val imageB = createBackground(directory, "draft-b2")
            store.updateStyle(id, VideoStyle(customBackground = CustomBackground(imageB)))
            // B 的清单已写入，进程却在写 manifestCommitted 前中断，日志仍处于 prepared。
            val pending = readJson(activeManifest(directory))
            writeJournal(directory, id, "prepared", "manifest", pending)
            val imageC = createBackground(directory, "draft-c3")
            store.updateStyle(id, VideoStyle(customBackground = CustomBackground(imageC)))
            val latest = checkNotNull(store.read(id))
            assertTrue(latest.revision > pending.getLong("revision"))

            val activeId = if (switchProject) UUID.randomUUID().toString() else id
            if (switchProject) {
                store.replace(ProjectDraft(activeId, rawLrc(), VideoStyle(), source = CommentSource.File("content://other")))
            }
            val restarted = ProjectDraftStore(context, images, Dispatchers.Default, recent)
            restarted.repairIndex()
            restarted.repairIndex()
            assertEquals(activeId, readJson(activeManifest(directory)).getString("id"))
            val target = if (switchProject) archiveFile(directory, id) else activeManifest(directory)
            assertEquals(latest.revision, readJson(target).getLong("revision"))
            assertEquals(latest.style.customBackground, checkNotNull(restarted.read(id)).style.customBackground)
            assertEquals(activeId, restarted.restore()?.id)
            assertEquals("indexed", readJson(journalFile(directory, id)).getString("stage"))
            assertEquals(1, recent.all.count { it.projectId == id })
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun ue06ClipCommitPersistsAiMetadataOrderSelectionAndRestoresAfterRestart() = runBlocking {
        val (directory, _, images) = testEnv()
        try {
            val recent = FakeRecent()
            val store = ProjectDraftStore(directoryContext(directory), images, Dispatchers.Default, recent)
            val id = UUID.randomUUID().toString()
            val aiClip = ProjectClip(
                id = "ai-1",
                title = "片段 1",
                range = ExportRange(1_500_000L, 3_500_000L, keepContext = true),
                selected = true,
                assetId = "asset-1",
                fingerprint = "fp-1",
                recommendationRef = "ai:opaque-ref",
                origin = com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin.AiHighlight,
                originalRange = ExportRange(1_000_000L, 4_000_000L, keepContext = true),
                sourceResultVersion = 3L,
            )
            val manual = ProjectClip(
                id = "manual-1",
                title = "手动片段",
                range = ExportRange(5_000_000L, 6_000_000L, keepContext = false),
                selected = false,
                assetId = "asset-1",
                fingerprint = "fp-1",
            )
            store.replace(
                ProjectDraft(
                    id = id,
                    imported = rawLrc(),
                    style = VideoStyle(),
                    source = CommentSource.File("content://a"),
                    clips = listOf(aiClip, manual),
                    activeClipId = "ai-1",
                    revision = 0L,
                ),
            )

            // 手调 AI 片段区间不会覆盖原推荐区间；重排与选择推进 revision。
            val edited = store.commit(id, expectedRevision = 0L, mutation = ProjectDraftMutation { latest ->
                latest.copy(
                    clips = ProjectClipRules.editedClip(
                        latest.clips.first { it.id == "ai-1" },
                        "本地改名",
                        ExportRange(1_800_000L, 3_200_000L, keepContext = true),
                    ).let { changed -> latest.clips.map { if (it.id == "ai-1") changed else it } },
                )
            })
            assertTrue(edited is ProjectEditResult.Applied)
            val reordered = store.commit(
                id,
                expectedRevision = (edited as ProjectEditResult.Applied).snapshot.revision,
                mutation = ProjectDraftMutation { latest ->
                    latest.copy(
                        clips = ProjectClipRules.moveClip(latest.clips, "manual-1", "ai-1", placeAfter = false),
                        activeClipId = "manual-1",
                    )
                },
            )
            assertTrue(reordered is ProjectEditResult.Applied)
            val latest = (reordered as ProjectEditResult.Applied).snapshot
            val selected = store.commit(id, expectedRevision = latest.revision, mutation = ProjectDraftMutation { current ->
                current.copy(clips = ProjectClipRules.withSelection(current.clips, "manual-1", true))
            })
            assertTrue(selected is ProjectEditResult.Applied)

            // 模拟进程重启/重新打开：新 Store 实例从同一目录恢复片段的顺序、选择、来源与原推荐区间。
            val reopened = ProjectDraftStore(directoryContext(directory), images, Dispatchers.Default, recent)
            val restored = checkNotNull(reopened.read(id))
            assertEquals(listOf("manual-1", "ai-1"), restored.clips.map { it.id })
            assertEquals(listOf(true, true), restored.clips.map { it.selected })
            assertEquals("manual-1", restored.activeClipId)
            val restoredAi = restored.clips.first { it.id == "ai-1" }
            assertEquals("本地改名", restoredAi.title)
            assertEquals(1_800_000L, restoredAi.range.startUs)
            assertEquals(3_200_000L, restoredAi.range.endUs)
            assertEquals(com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin.AiHighlight, restoredAi.origin)
            assertEquals(ExportRange(1_000_000L, 4_000_000L, keepContext = true), restoredAi.originalRange)
            assertEquals(3L, restoredAi.sourceResultVersion)
            assertEquals("ai:opaque-ref", restoredAi.recommendationRef)
            val restoredManual = restored.clips.first { it.id == "manual-1" }
            assertEquals(com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin.Manual, restoredManual.origin)
            assertFalse(restoredManual.range.keepContext)
            // JSON 中不写入 AI 标题或云端总结。
            val raw = activeManifest(directory).readText(Charsets.UTF_8)
            assertFalse(raw.contains("jobId"))
            assertFalse(raw.contains("summary"))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun m2TombstonePreventsDeletedProjectResurrectionAndConditionalCommitWorks() = runBlocking {
        val (directory, _, images) = testEnv()
        try {
            val recent = FakeRecent()
            val store = ProjectDraftStore(directoryContext(directory), images, Dispatchers.Default, recent)
            val id = UUID.randomUUID().toString()
            val clip = ProjectClip(
                id = "clip-1",
                title = "片段 1",
                range = ExportRange(1_000_000L, 3_000_000L),
                selected = true,
                assetId = "asset-1",
                fingerprint = "fp-1",
            )
            store.replace(
                ProjectDraft(
                    id,
                    rawLrc(),
                    VideoStyle(),
                    source = CommentSource.File("content://a"),
                    clips = listOf(clip),
                    revision = 0L,
                ),
            )
            val initial = checkNotNull(store.read(id))
            assertEquals(1, initial.clips.size)

            // 条件提交：版本一致成功并推进 revision。
            val applied = store.commit(id, expectedRevision = 0L, mutation = { latest ->
                latest.copy(clips = latest.clips.map { it.copy(selected = false) })
            })
            assertTrue(applied is ProjectEditResult.Applied)
            val after = (applied as ProjectEditResult.Applied).snapshot
            assertEquals(1L, after.revision)
            assertFalse(after.clips.single().selected)

            // 版本冲突且目标片段未变化时可重放一次；删除/重排不允许重放。
            val replay = store.commit(id, expectedRevision = 0L, mutation = ProjectDraftMutation { latest ->
                latest.copy(activeClipId = "clip-1")
            })
            assertTrue(replay is ProjectEditResult.Conflict)
            val stale = store.commit(id, expectedRevision = 0L, mutation = object : ProjectDraftMutation {
                override fun apply(latest: com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft) =
                    latest.copy(clips = latest.clips + clip.copy(id = "clip-2"))
                override fun canReplayOnConflict(latest: com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft) =
                    ProjectDraftRecordRules.clipUnchanged(latest.clips, clip)
            })
            // 目标片段已在上一次提交中被修改（selected=false），不允许重放。
            assertTrue(stale is ProjectEditResult.Conflict)
            val replayed = store.commit(id, expectedRevision = 0L, mutation = object : ProjectDraftMutation {
                override fun apply(latest: com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft) =
                    latest.copy(activeClipId = "clip-1")
                override fun canReplayOnConflict(latest: com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft) =
                    ProjectDraftRecordRules.clipUnchanged(latest.clips, clip.copy(selected = false))
            })
            assertTrue(replayed is ProjectEditResult.Applied)
            assertEquals(2L, (replayed as ProjectEditResult.Applied).snapshot.revision)

            // 删除：写 tombstone、移除索引和归档；陈旧归档/替换请求不能复活项目。
            store.delete(id)
            assertTrue(File(projectDir(directory), "tombstones/$id.json").isFile)
            assertNull(store.open(id))
            assertTrue(recent.all.none { it.projectId == id })
            val staleArchive = JSONObject()
                .put("version", 2)
                .put("id", id)
                .put("revision", 0L)
                .put("name", "ghost")
                .put("sourceType", "file")
                .put("source", "content://a")
                .put("sourceFile", "${UUID.randomUUID()}.lrc")
                .put("clips", JSONArray())
            writeJson(archiveFile(directory, id), staleArchive)
            store.repairIndex()
            assertFalse(archiveFile(directory, id).exists())
            assertTrue(recent.all.none { it.projectId == id })
            val resurrect = runCatching { store.replace(ProjectDraft(id, rawLrc(), VideoStyle(), source = CommentSource.File("content://a"))) }
            assertTrue("tombstone 后不得重新写入同 ID 项目", resurrect.isFailure)
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun directoryContext(directory: File): ContextWrapper {
        val base = target
        return object : ContextWrapper(base) {
            override fun getNoBackupFilesDir() = directory
        }
    }

    private fun journalFile(directory: File, id: String) =
        File(projectDir(directory), "migrations/$id.json")

    private fun writeJournal(directory: File, id: String, stage: String, target: String, pending: JSONObject?) {
        val json = JSONObject()
            .put("version", 1)
            .put("projectId", id)
            .put("stage", stage)
            .put("target", target)
        pending?.let { json.put("pendingManifest", it.toString()) }
        writeJson(journalFile(directory, id), json)
    }

    private class FakeRecent : RecentImports {
        private var entries = listOf<RecentImport>()
        var failReconcileTimes = 0
        val all: List<RecentImport> get() = entries

        fun seed(values: List<RecentImport>) {
            entries = RecentImportRules.ordered(values)
        }

        override suspend fun list(): List<RecentImport> = RecentImportRules.ordered(entries)

        override suspend fun remember(entry: RecentImport, editedAt: Long): List<RecentImport> {
            entries = RecentImportRules.remember(entries, entry, editedAt)
            return list()
        }

        override suspend fun touch(source: CommentSource, editedAt: Long, aspectLabel: String?): List<RecentImport> {
            entries = RecentImportRules.touch(entries, source, editedAt, aspectLabel)
            return list()
        }

        override suspend fun rename(source: CommentSource, name: String): List<RecentImport> {
            entries = entries.map { if (it.source == source) it.copy(customName = name) else it }
            return list()
        }

        override suspend fun remove(source: CommentSource): List<RecentImport> {
            entries = entries.filterNot { it.source == source }
            return list()
        }

        override suspend fun reconcile(entry: RecentImport, editedAt: Long): List<RecentImport> {
            if (failReconcileTimes > 0) {
                failReconcileTimes -= 1
                error("模拟索引写入中断")
            }
            entries = RecentImportRules.reconcile(entries, entry, editedAt)
            return list()
        }

        override suspend fun removeByProjectId(projectId: String): List<RecentImport> {
            entries = entries.filterNot { it.projectId == projectId }
            return list()
        }
    }
}
