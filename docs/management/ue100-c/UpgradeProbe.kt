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
import com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStore
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetFiles
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetStore
import com.pockt48.lrc_to_cc_video.data.video.VideoMetadataReader
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewLoad
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class UpgradeProbe {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val root = context.noBackupFilesDir
    private val scope = AiAccountScope.of(checkNotNull(AiServiceAddress.parse("https://example.invalid")), "fixture")
    private val job = "ue100c-job"
    private val images = BackgroundImageFiles(context)
    private val drafts = ProjectDraftStore(context, images, Dispatchers.Default)
    private val templates = CustomTemplateStore(context, images)
    private val videos = VideoAssetStore(context, VideoMetadataReader(context), VideoAssetFiles(context))
    private val snapshots = FileAiSnapshotStore(File(root, "ai/snapshots"))
    private val reviews = FileAiHighlightReviewStore(File(root, "ai/reviews"), Dispatchers.IO)
    private val marker = File(root, "ue100c-marker")
    private val adjusted = AiTimeRange(500, 1500)

    private fun copyFixture(out: java.io.OutputStream) {
        out.use { stream ->
            instrumentation.context.assets.open("video/drift_30s.mp4").use { it.copyTo(stream) }
        }
    }

    @Test
    fun seed() = runBlocking {
        check(context.packageName.endsWith(".ue100c") && !marker.exists())
        val media = File(context.cacheDir, "sample.mp4")
        copyFixture(media.outputStream())
        val asset = videos.adopt(media, "UE100C.mp4", "replay:777777")
        val raw = "[00:01.250]观众\t你好"
        val id = UUID.randomUUID().toString()
        val style = VideoStyle(offsetMs = 500)
        drafts.replace(ProjectDraft(id, ImportedComments("升级样例", Lrc.parse(raw), raw), style,
            videoSourceId = asset.id, frameRateFps = 60, exportRange = ExportRange(500000, 2500000)))
        images.prepareDrafts()
        val image = BackgroundImage("draft-${UUID.randomUUID()}", 100, 80)
        val file = File(root, "background-images/${image.id}")
        file.parentFile!!.mkdirs()
        file.outputStream().use {
            android.graphics.Bitmap.createBitmap(100, 80, android.graphics.Bitmap.Config.ARGB_8888)
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        templates.save(null, "升级模板", style.copy(customBackground = CustomBackground(image)))
        val source = AiSourceIdentity(asset.id, asset.fingerprint, 30000)
        val done = AiModuleState.Completed
        val status = AiJobStatus(1, job, AiJobState.Completed, 1, 1, 100, AiModules(done, done, done), emptyList(), null)
        snapshots.save(scope, AiJobSnapshot(job, status, source, null, 0, true, 1000))
        check(snapshots.load(scope, job)?.status?.status == AiJobState.Completed)
        reviews.save(scope, job, source, listOf(AiHighlightReview("h1", AiTimeRange(0, 2000), adjusted,
            AiReviewStatus.Adopted, 1, 1000)))
        val uri = checkNotNull(context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put("_display_name", "直播弹幕-20261221-205300-000-$id.mp4")
                put("relative_path", "Movies/UE100C/")
                put("mime_type", "video/mp4")
                put("is_pending", 1)
            }))
        copyFixture(checkNotNull(context.contentResolver.openOutputStream(uri)))
        check(context.contentResolver.update(uri, ContentValues().apply { put("is_pending", 0) }, null, null) == 1)
        val gallery = MediaStoreVideos(context)
        withTimeout(10000) {
            while (gallery.list().none { it.uri == uri.toString() }) delay(200)
        }
        marker.writeText(listOf(id, asset.id, uri.toString()).joinToString("\n"))
    }

    @Test
    fun verify() = runBlocking {
        check(context.packageName.endsWith(".ue100c"))
        val (id, assetId, uri) = marker.readLines()
        val draft = checkNotNull(drafts.restore())
        check(draft.id == id && draft.style.offsetMs == 500 && draft.frameRateFps == 60)
        check(draft.exportRange == ExportRange(500000, 2500000) && draft.imported.document.comments.size == 1)
        check(draft.videoSourceId == assetId && videos.verify(assetId)?.available == true)
        check(videos.findReusableBySourceId("replay:777777")?.id == assetId)
        check(templates.list().single().name == "升级模板")
        check(snapshots.load(scope, job)?.status?.status == AiJobState.Completed)
        check(snapshots.load(scope.copy(account = "other"), job) == null)
        check((reviews.load(scope, job) as AiHighlightReviewLoad.Found).reviews.single().edited == adjusted)
        check(MediaStoreVideos(context).list().any { it.uri == uri })
    }
}
