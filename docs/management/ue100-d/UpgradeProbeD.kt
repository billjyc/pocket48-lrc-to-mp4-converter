package com.pockt48.lrc_to_cc_video

import android.content.ContentValues
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiHighlightReviewStore
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiSnapshotStore
import com.pockt48.lrc_to_cc_video.data.export.MediaStoreVideos
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.lrc.Lrc
import com.pockt48.lrc_to_cc_video.data.settings.CustomTemplateStore
import com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftRecordRules
import com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStore
import com.pockt48.lrc_to_cc_video.data.settings.RecentImportStore
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetFiles
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetStore
import com.pockt48.lrc_to_cc_video.data.video.VideoMetadataReader
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProvenance
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummary
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummaryChapter
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewLoad
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.CorruptProjectException
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import com.pockt48.lrc_to_cc_video.domain.repository.UnsupportedProjectVersionException
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Test

/**
 * UE100-D 升级探针（仅用于 `.ue100d` 隔离包）：
 * seed 在旧版 APK 上写入合成数据；verify 在新版 APK 覆盖安装后逐项核对 M1–M3。
 * 不读写真实用户数据；不调用任何 AI 云端接口。
 */
class UpgradeProbe {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val root = context.noBackupFilesDir
    private val images = BackgroundImageFiles(context)
    private val recent = RecentImportStore(context)
    private val drafts = ProjectDraftStore(context, images, Dispatchers.Default, recent)
    private val templates = CustomTemplateStore(context, images)
    private val videos = VideoAssetStore(context, VideoMetadataReader(context), VideoAssetFiles(context))
    private val snapshots = FileAiSnapshotStore(File(root, "ai/snapshots"))
    private val reviews = FileAiHighlightReviewStore(File(root, "ai/reviews"), Dispatchers.IO)
    private val marker = File(root, "ue100d-marker")
    private val scope = AiAccountScope.of(checkNotNull(AiServiceAddress.parse("https://example.invalid")), "alice")
    private val otherScope = scope.copy(account = "bob")
    private val job = "ue100d-job"
    private val adjusted = AiTimeRange(500, 1500)
    private val rejectedRange = AiTimeRange(3_000, 6_000)
    private val replayLink = "https://h5.48.cn/2019appshare/memberLiveShare/?id=900000000000000001"
    private val otherLink = "https://h5.48.cn/2019appshare/memberLiveShare/?id=900000000000000002"

    private fun copyFixture(out: java.io.OutputStream, assetName: String) {
        out.use { stream ->
            instrumentation.context.assets.open(assetName).use { it.copyTo(stream) }
        }
    }

    private fun createBackground(id: String): BackgroundImage {
        images.prepareDrafts()
        val image = BackgroundImage(id, 100, 80)
        val file = File(root, "background-images/${image.id}")
        file.parentFile!!.mkdirs()
        file.outputStream().use {
            android.graphics.Bitmap.createBitmap(100, 80, android.graphics.Bitmap.Config.ARGB_8888)
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        return image
    }

    @Test
    fun seed() = runBlocking {
        check(context.packageName.endsWith(".ue100d") && !marker.exists())
        val assetA = videos.adopt(File(context.cacheDir, "ue100d-a.mp4").also { file ->
            copyFixture(file.outputStream(), "video/drift_30s.mp4")
        }, "UE100D-A.mp4", "replay:ue100d-a")
        val assetB = videos.adopt(File(context.cacheDir, "ue100d-b.mp4").also { file ->
            copyFixture(file.outputStream(), "video/region_marks.mp4")
        }, "UE100D-B.mp4", "local:ue100d-b")
        val idA = UUID.randomUUID().toString()
        val idB = UUID.randomUUID().toString()
        val idC = UUID.randomUUID().toString()
        val idD = UUID.randomUUID().toString()
        val rawA = "[00:01.250]观众\t你好\n[00:02.500]观众\t再见"
        val image = createBackground("draft-${UUID.randomUUID()}")
        val styleA = VideoStyle(offsetMs = 500, customBackground = CustomBackground(image))

        // 先写入 B、C、D，再写入 A 作为活跃项目：A/B/C/D 均保留在活跃/归档清单。
        drafts.replace(
            ProjectDraft(
                id = idB,
                imported = ImportedComments("本地视频B", Lrc.parse(""), ""),
                style = VideoStyle(offsetMs = -200, size = VideoSize.PORTRAIT_MEDIUM),
                source = CommentSource.VideoProject(idB),
                frameRateFps = 30,
                exportRange = ExportRange(0, 1_500_000),
                videoSourceId = assetB.id,
                previewPositionUs = 120_000,
            ),
        )
        drafts.replace(
            ProjectDraft(
                id = idC,
                imported = ImportedComments("同名项目", Lrc.parse("[00:01.000]观众\tC"), "[00:01.000]观众\tC"),
                style = VideoStyle(offsetMs = 10),
                source = CommentSource.File("content://ue100d-c"),
                frameRateFps = 30,
            ),
        )
        drafts.replace(
            ProjectDraft(
                id = idD,
                imported = ImportedComments("同名项目", Lrc.parse("[00:01.000]观众\tD"), "[00:01.000]观众\tD"),
                style = VideoStyle(offsetMs = 20),
                source = CommentSource.File("content://ue100d-d"),
                frameRateFps = 30,
            ),
        )
        drafts.replace(
            ProjectDraft(
                id = idA,
                imported = ImportedComments("升级样例A", Lrc.parse(rawA), rawA),
                style = styleA,
                source = CommentSource.Link(replayLink),
                frameRateFps = 60,
                exportRange = ExportRange(500_000, 2_500_000),
                videoSourceId = assetA.id,
                previewPositionUs = 842_000,
            ),
        )

        // 模板与旧独立 AI 任务（完整离线结果 + 两条已调整/已拒绝审核片段）。
        templates.save(null, "升级模板", styleA)
        val source = AiSourceIdentity(assetA.id, assetA.fingerprint, 30_000)
        val modules = AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Completed)
        val result = AiAnalysisResult(
            schemaVersion = 1,
            jobId = job,
            resultVersion = 2,
            sourceId = assetA.id,
            sourceFingerprint = assetA.fingerprint,
            durationMs = 30_000,
            timeBase = "source_video_ms",
            summary = AiSummary("升级总结", listOf(AiSummaryChapter(0, 10_000, "章节一", "说明一"))),
            highlights = listOf(
                AiHighlight("h1", 0, 2_000, "高光一", "singing", 90, "理由一", emptyList(), emptyList(), null, false),
                AiHighlight("h2", 3_000, 6_000, "高光二", "humor", 80, "理由二", emptyList(), emptyList(), null, false),
            ),
            modules = modules,
            warnings = emptyList(),
            provenance = AiProvenance("asr-fixture", "llm-fixture", "p1"),
        )
        val status = AiJobStatus(1, job, AiJobState.Completed, 2, 2, 100, modules, emptyList(), null)
        snapshots.save(scope, AiJobSnapshot(job, status, source, result, 2, false, 2_000))
        reviews.save(
            scope,
            job,
            source,
            listOf(
                AiHighlightReview("h1", AiTimeRange(0, 2_000), adjusted, AiReviewStatus.Adopted, 2, 2_000),
                AiHighlightReview("h2", rejectedRange, null, AiReviewStatus.Rejected, 2, 2_100),
            ),
        )

        // 旧版命名规则的历史作品。
        val uri = checkNotNull(
            context.contentResolver.insert(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                ContentValues().apply {
                    put("_display_name", "直播弹幕-20261221-205300-000-$idA.mp4")
                    put("relative_path", "Movies/UE100D/")
                    put("mime_type", "video/mp4")
                    put("is_pending", 1)
                },
            ),
        )
        copyFixture(checkNotNull(context.contentResolver.openOutputStream(uri)), "video/drift_30s.mp4")
        check(context.contentResolver.update(uri, ContentValues().apply { put("is_pending", 0) }, null, null) == 1)
        val gallery = MediaStoreVideos(context)
        withTimeout(10_000) {
            while (gallery.list().none { it.uri == uri.toString() }) delay(200)
        }

        // 最近项目索引：包含 A/B/C/D，后续升级修复后不得产生重复 ID。
        val baseTime = 1_900_000_000_000L
        recent.remember(RecentImport("升级样例A", CommentSource.Link(replayLink), projectId = idA), baseTime + 4_000)
        recent.remember(RecentImport("本地视频B", CommentSource.VideoProject(idB), projectId = idB), baseTime + 3_000)
        recent.remember(RecentImport("同名项目", CommentSource.File("content://ue100d-c"), projectId = idC), baseTime + 2_000)
        recent.remember(RecentImport("同名项目", CommentSource.File("content://ue100d-d"), projectId = idD), baseTime + 1_000)

        // M2：旧无 ID v1 归档清单（文件名使用确定性派生 ID）、损坏 JSON、未知高版本。
        val projectDir = File(root, "active-project")
        val styleJson = JSONObject(File(projectDir, "project.json").readText(Charsets.UTF_8)).getJSONObject("style")
        val legacyId = UUID.randomUUID().toString()
        val legacyRecord = JSONObject()
            .put("version", 1)
            .put("name", "旧无ID")
            .put("sourceType", "file")
            .put("source", "content://ue100d-legacy")
            .put("sourceFile", "$legacyId.lrc")
            .put("style", JSONObject(styleJson.toString()))
        val derivedLegacyId = ProjectDraftRecordRules.resolvedId(legacyRecord)
        File(projectDir, "$legacyId.lrc").writeText("[00:02.000]观众\t旧项目", Charsets.UTF_8)
        File(projectDir, "$derivedLegacyId.json").writeText(legacyRecord.toString(), Charsets.UTF_8)
        val corruptId = UUID.randomUUID().toString()
        File(projectDir, "$corruptId.json").writeText("{broken json", Charsets.UTF_8)
        val futureId = UUID.randomUUID().toString()
        val future = JSONObject()
            .put("version", 99)
            .put("id", futureId)
            .put("name", "高版本项目")
            .put("style", JSONObject(styleJson.toString()))
        File(projectDir, "$futureId.json").writeText(future.toString(), Charsets.UTF_8)

        marker.writeText(
            listOf(
                idA, idB, idC, idD, assetA.id, assetB.id, derivedLegacyId, corruptId, futureId,
                uri.toString(), otherLink,
            ).joinToString("\n"),
        )
    }

    @Test
    fun verify() = runBlocking {
        check(context.packageName.endsWith(".ue100d"))
        val lines = marker.readLines()
        val idA = lines[0]
        val idB = lines[1]
        val idC = lines[2]
        val idD = lines[3]
        val assetA = lines[4]
        val assetB = lines[5]
        val legacyId = lines[6]
        val corruptId = lines[7]
        val futureId = lines[8]
        val uri = lines[9]

        // M1：活跃项目 A 的样式/背景/60 FPS/偏移/区间/位置/留言/视频完整保留。
        val a = checkNotNull(drafts.restore())
        check(a.id == idA)
        check(a.style.offsetMs == 500 && a.frameRateFps == 60)
        check(a.exportRange == ExportRange(500_000, 2_500_000))
        check(a.previewPositionUs == 842_000L)
        check(a.imported.document.comments.size == 2)
        val background = checkNotNull(a.style.customBackground)
        check(images.exists(background.image))
        check(a.videoSourceId == assetA && videos.verify(assetA)?.available == true)
        check(videos.findReusableBySourceId("replay:ue100d-a")?.id == assetA)

        // M1：A → B → A 切换，数据独立；重启后（下次进程再次 verify）保持一致。
        val b = checkNotNull(drafts.open(idB))
        check(b.id == idB && b.source == CommentSource.VideoProject(idB))
        check(b.style.offsetMs == -200 && b.frameRateFps == 30)
        check(b.exportRange == ExportRange(0, 1_500_000) && b.previewPositionUs == 120_000L)
        check(b.imported.document.comments.isEmpty())
        check(b.videoSourceId == assetB && videos.verify(assetB)?.available == true)
        val aAgain = checkNotNull(drafts.open(idA))
        check(aAgain.id == idA && aAgain.style.offsetMs == 500 && aAgain.frameRateFps == 60)
        check(aAgain.exportRange == ExportRange(500_000, 2_500_000) && aAgain.previewPositionUs == 842_000L)
        check(aAgain.videoSourceId == assetA && aAgain.source == CommentSource.Link(replayLink))

        // M2：同名不同来源不合并；旧无 ID 派生稳定 ID；损坏与高版本隔离且不影响其他项目。
        val c = checkNotNull(drafts.open(idC))
        val d = checkNotNull(drafts.open(idD))
        check(c.id == idC && d.id == idD && c.id != d.id)
        check(c.imported.name == "同名项目" && d.imported.name == "同名项目")
        check(c.style.offsetMs == 10 && d.style.offsetMs == 20)
        val legacy = checkNotNull(drafts.open(legacyId))
        check(legacy.id == legacyId && legacy.imported.name == "旧无ID")
        check(legacy.imported.document.comments.single().message == "旧项目")
        check(drafts.open(legacyId)?.id == legacyId)
        val corruptError = runCatching { drafts.open(corruptId) }.exceptionOrNull()
        if (corruptError != null) {
            check(corruptError is CorruptProjectException) { "corrupt project should be isolated: $corruptError" }
        } else {
            // 已隔离过的损坏清单原路径不再存在，再次打开应安全返回缺失而不是崩溃或覆盖其他项目。
            check(drafts.open(corruptId) == null)
        }
        val quarantined = File(root, "active-project/corrupt").listFiles()
            .orEmpty().any { it.isFile && it.length() > 0 }
        check(quarantined) { "损坏清单应隔离保留副本" }
        val futureFile = File(root, "active-project/$futureId.json")
        val futureBefore = futureFile.readBytes()
        val futureError = runCatching { drafts.open(futureId) }.exceptionOrNull()
        check(futureError is UnsupportedProjectVersionException) { "future project should be read-only: $futureError" }
        check(futureBefore.contentEquals(futureFile.readBytes()))
        // 重新激活 A，保证反复强停重启验证时活跃项目保持一致。
        check(drafts.open(idA)?.id == idA)

        // 索引修复后最近项目无重复 ID，A/B/C/D 均可定位。
        drafts.repairIndex()
        val recentEntries = recent.list()
        val ids = recentEntries.mapNotNull { it.projectId }
        check(ids.size == ids.distinct().size) { "最近项目存在重复 ID: $ids" }
        check(ids.containsAll(listOf(idA, idB, idC, idD))) { "最近项目缺少已建项目: $ids" }

        // 模板与历史作品。
        check(templates.list().single().name == "升级模板")
        check(MediaStoreVideos(context).list().any { it.uri == uri })

        // M3：旧独立 AI 任务完整离线结果、审核顺序与调整保持；账号隔离且读取不触发改写/创建。
        val snapshotFiles = File(root, "ai/snapshots").walkTopDown().filter { it.isFile }.associate { it.path to it.readBytes() }
        val reviewFiles = File(root, "ai/reviews").walkTopDown().filter { it.isFile }.associate { it.path to it.readBytes() }
        val snapshot = checkNotNull(snapshots.load(scope, job))
        check(snapshot.status.status == AiJobState.Completed && snapshot.status.resultVersion == 2L)
        check(snapshot.result?.summary?.overview == "升级总结")
        check(snapshot.result?.summary?.chapters?.single()?.title == "章节一")
        check(snapshot.result?.highlights?.map { it.id } == listOf("h1", "h2"))
        val loadedReviews = checkNotNull(reviews.load(scope, job) as? AiHighlightReviewLoad.Found).reviews
        check(loadedReviews.map { it.highlightId } == listOf("h1", "h2"))
        check(loadedReviews[0].status == AiReviewStatus.Adopted && loadedReviews[0].edited == adjusted)
        check(loadedReviews[1].status == AiReviewStatus.Rejected && loadedReviews[1].edited == null)
        check(loadedReviews[1].original == rejectedRange)
        check(snapshots.load(otherScope, job) == null)
        check(reviews.load(otherScope, job) is AiHighlightReviewLoad.Missing)
        // 甲重新登录/再次读取仍恢复原结果，且文件字节完全未变（无重写、无新上传/任务记录）。
        check(snapshots.load(scope, job) == snapshot)
        check(reviews.load(scope, job) == AiHighlightReviewLoad.Found(
            AiSourceIdentity(assetA, snapshot.source!!.sourceFingerprint, 30_000),
            loadedReviews,
            null,
        ))
        val snapshotAfter = File(root, "ai/snapshots").walkTopDown().filter { it.isFile }.associate { it.path to it.readBytes() }
        val reviewAfter = File(root, "ai/reviews").walkTopDown().filter { it.isFile }.associate { it.path to it.readBytes() }
        check(snapshotFiles.keys == snapshotAfter.keys && snapshotFiles.all { (path, bytes) -> bytes.contentEquals(snapshotAfter[path]) })
        check(reviewFiles.keys == reviewAfter.keys && reviewFiles.all { (path, bytes) -> bytes.contentEquals(reviewAfter[path]) })
    }
}
