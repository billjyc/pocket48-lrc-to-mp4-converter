package com.pockt48.lrc_to_cc_video.data.settings

import android.content.ContextWrapper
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
