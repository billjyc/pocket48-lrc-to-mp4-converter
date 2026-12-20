package com.pockt48.lrc_to_cc_video.data.video

import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.lrc.Lrc
import com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStore
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import com.pockt48.lrc_to_cc_video.ui.editor.videoRangeConflict
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * G3/G4/#124 时长差异与兼容性回归：含 edit list 的 MP4 在 `MediaMetadataRetriever` 中可能返回
 * 媒体时长（mdhd = 2.2s），而容器展示时长为 mvhd（1.7s）。元数据读取必须以展示时长
 * 作为可编辑/可导出边界，并兼容旧素材记录、旧指纹、原片重新关联、重复导入与旧草稿。
 */
@RunWith(AndroidJUnit4::class)
class Mp4PresentationDurationDeviceTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val testAssets = InstrumentationRegistry.getInstrumentation().context.assets
    private val directory = File(target.cacheDir, "mp4-duration-test-${UUID.randomUUID()}")
    private val context = object : ContextWrapper(target) {
        override fun getNoBackupFilesDir() = directory
    }
    private val reader = VideoMetadataReader(context)
    private val fixtureDir = File(target.filesDir, "g104")
    private val inserted = mutableListOf<Uri>()

    private fun store() = VideoAssetStore(context, reader, VideoAssetFiles(context))

    @After
    fun cleanUp() {
        inserted.forEach { uri -> runCatching { target.contentResolver.delete(uri, null, null) } }
        inserted.clear()
        directory.deleteRecursively()
    }

    @Test
    fun editListFixtureUsesPresentationDurationFromMovieHeader() = runBlocking {
        val file = fixture("editlist_trim.mp4")
        val metadata = reader.readFile(file)
        Log.i(TAG, "editlist durationUs=${metadata.durationUs} fingerprintDurationUs=${metadata.fingerprintDurationUs} frameRate=${metadata.frameRate}")
        // 夹具 mvhd=1.700s，mdhd 视频=2.2s / 音频≈2.223s；必须读取展示时长。
        assertEquals(1_700_000L, metadata.durationUs)
        // 指纹时长保留修正前读取结果；若设备原本就能正确读取展示时长，两者相等也是合法结果。
        assertTrue(
            "指纹时长不应短于展示时长：${metadata.fingerprintDurationUs}",
            metadata.fingerprintDurationUs >= metadata.durationUs,
        )
    }

    @Test
    fun normalFixtureWithoutEditListKeepsContainerDuration() = runBlocking {
        val file = fixture("drift_30s.mp4")
        val metadata = reader.readFile(file)
        Log.i(TAG, "normal durationUs=${metadata.durationUs} fingerprintDurationUs=${metadata.fingerprintDurationUs} frameRate=${metadata.frameRate}")
        assertTrue("正常 MP4 展示时长不应异常缩小：${metadata.durationUs}", metadata.durationUs in 29_900_000..30_100_000)
        // 已正确读取展示时长的设备上 fingerprintDurationUs == durationUs，不得强制要求更大。
        assertTrue(
            "指纹时长不应短于展示时长：${metadata.fingerprintDurationUs}",
            metadata.fingerprintDurationUs >= metadata.durationUs,
        )
    }

    @Test
    fun legacyRegistryRecordIsCorrectedAndOldDraftStaysWithinPlayableBoundary() = runBlocking {
        val file = fixture("editlist_trim.mp4")
        val fresh = reader.readFile(file)
        assertEquals(1_700_000L, fresh.durationUs)
        val legacyDurationUs = maxOf(fresh.fingerprintDurationUs, 2_200_000L)
        val legacyMetadata = fresh.copy(
            durationUs = legacyDurationUs,
            fingerprintDurationUs = legacyDurationUs,
        )
        val id = UUID.randomUUID().toString()
        val legacyFingerprint = fingerprintOf(fresh, legacyDurationUs)
        writeLegacyRegistry(
            listOf(
                legacyAssetJson(
                    id,
                    legacyFingerprint,
                    legacyMetadata,
                    VideoAssetAccess.File(file.absolutePath),
                    sourceId = "replay:legacy",
                ),
            ),
        )

        val verified = checkNotNull(store().verify(id)) { "旧素材记录应可读取" }
        assertEquals(id, verified.id)
        assertEquals("旧素材指纹必须保持不变", legacyFingerprint, verified.fingerprint)
        assertEquals("旧记录 durationUs 应按 mvhd 切到展示时长边界", 1_700_000L, verified.metadata.durationUs)
        assertEquals("fingerprintDurationUs 应保留旧记录值", legacyDurationUs, verified.metadata.fingerprintDurationUs)

        // 回写后旧值仍完整序列化：fingerprintDurationUs=旧时长，durationUs=展示时长。
        val persisted = readRegistryAsset(id)
        assertEquals(1_700_000L, persisted.getJSONObject("metadata").getLong("durationUs"))
        assertEquals(
            legacyDurationUs,
            persisted.getJSONObject("metadata").getLong("fingerprintDurationUs"),
        )
        assertEquals(legacyFingerprint, persisted.getString("fingerprint"))

        // 新实例再次读取（序列化/反序列化往返）结果稳定，不重复改写。
        val reread = checkNotNull(store().verify(id))
        assertEquals(verified.metadata, reread.metadata)
        assertEquals(verified.fingerprint, reread.fingerprint)
        // 旧回放素材按来源复用时也应用同一展示时长纠正。
        val reused = checkNotNull(store().findReusableBySourceId("replay:legacy"))
        assertEquals(id, reused.id)
        assertEquals(1_700_000L, reused.metadata.durationUs)
        assertEquals(legacyFingerprint, reused.fingerprint)
        // 导出取租约路径同样返回纠正后的展示时长边界。
        val lease = checkNotNull(store().lease(id))
        assertEquals(1_700_000L, lease.asset.metadata.durationUs)
        assertEquals(legacyFingerprint, lease.asset.fingerprint)
        lease.release()

        // 旧草稿仅引用素材 ID；加载后保留草稿 ID、素材 ID、原指纹、样式与既有编辑区间。
        val draftStore = ProjectDraftStore(context, BackgroundImageFiles(context), Dispatchers.Default)
        val raw = "[00:01.000]Viewer\tReady"
        val draftId = UUID.randomUUID().toString()
        val draft = ProjectDraft(
            id = draftId,
            imported = ImportedComments("旧草稿", Lrc.parse(raw), raw),
            style = VideoStyle(),
            exportRange = ExportRange(0, legacyDurationUs),
            videoSourceId = id,
        )
        draftStore.replace(draft)
        val restored = checkNotNull(
            ProjectDraftStore(context, BackgroundImageFiles(context), Dispatchers.Default).restore(),
        ) { "旧草稿应可正常加载" }
        assertEquals(draftId, restored.id)
        assertEquals(id, restored.videoSourceId)
        assertEquals(ExportRange(0, legacyDurationUs), restored.exportRange)
        assertEquals(draft.style, restored.style)

        // 旧草稿区间越过修正后的可播放边界时，编辑/导出解析必须拒绝，不能继续越界导出。
        val asset = checkNotNull(store().verify(id))
        assertTrue(videoRangeConflict(restored.exportRange, asset.metadata.durationUs))
        assertNull(restored.exportRange.resolve(asset.metadata.durationUs, VideoStyle.FPS))
        assertEquals(
            1_600_000L,
            ExportRange(0, 1_600_000L).resolve(asset.metadata.durationUs, VideoStyle.FPS)?.endUs,
        )
        assertEquals(
            1_700_000L,
            ExportRange().resolve(asset.metadata.durationUs, VideoStyle.FPS)?.endUs,
        )
    }

    @Test
    fun legacyRecordWithEqualFingerprintAndPresentationDurationIsPreserved() = runBlocking {
        val file = fixture("editlist_trim.mp4")
        val fresh = reader.readFile(file)
        val equalDurationUs = 1_700_000L
        val metadata = fresh.copy(
            durationUs = equalDurationUs,
            fingerprintDurationUs = equalDurationUs,
        )
        val id = UUID.randomUUID().toString()
        val fingerprint = fingerprintOf(fresh, equalDurationUs)
        writeLegacyRegistry(
            listOf(legacyAssetJson(id, fingerprint, metadata, VideoAssetAccess.File(file.absolutePath))),
        )

        // 代表原本就能正确读取展示时长的设备：旧记录 durationUs 已等于 mvhd，
        // fingerprintDurationUs 回退值相等是合法结果，不得强制要求更大或误改写。
        val verified = checkNotNull(store().verify(id))
        assertEquals(equalDurationUs, verified.metadata.durationUs)
        assertEquals(equalDurationUs, verified.metadata.fingerprintDurationUs)
        assertEquals(fingerprint, verified.fingerprint)
    }

    @Test
    fun legacyFingerprintStillRelinksAndRepeatedImportsStayStable() = runBlocking {
        val uri = insertFixture("editlist_trim.mp4")
        val fresh = reader.read(uri)
        assertEquals(1_700_000L, fresh.durationUs)
        val legacyDurationUs = fresh.fingerprintDurationUs
        val legacyMetadata = fresh.copy(
            durationUs = legacyDurationUs,
            fingerprintDurationUs = legacyDurationUs,
        )
        val id = UUID.randomUUID().toString()
        val legacyFingerprint = fingerprintOf(fresh, legacyDurationUs)
        writeLegacyRegistry(
            listOf(legacyAssetJson(id, legacyFingerprint, legacyMetadata, VideoAssetAccess.Uri(uri.toString()))),
        )

        val store = store()
        val verified = checkNotNull(store.verify(id))
        assertEquals(legacyFingerprint, verified.fingerprint)
        assertEquals(1_700_000L, verified.metadata.durationUs)
        assertEquals(legacyDurationUs, verified.metadata.fingerprintDurationUs)

        // 用旧指纹重新关联原片必须成功，素材 ID/指纹不变，版本递增。
        val relinked = store.relink(id, uri.toString(), legacyFingerprint)
        assertEquals(id, relinked.id)
        assertEquals(legacyFingerprint, relinked.fingerprint)
        assertEquals(2, relinked.version)
        assertEquals(1_700_000L, relinked.metadata.durationUs)

        // 重复导入同一素材：展示时长与指纹稳定，不因重复导入漂移。
        val first = store.import(uri.toString())
        val second = store.import(uri.toString())
        assertEquals(1_700_000L, first.metadata.durationUs)
        assertEquals(1_700_000L, second.metadata.durationUs)
        assertEquals(first.fingerprint, second.fingerprint)
        assertEquals(first.metadata.fingerprintDurationUs, second.metadata.fingerprintDurationUs)

        // 新格式元数据（durationUs != fingerprintDurationUs）经新实例反序列化保持一致。
        val reread = checkNotNull(store().verify(first.id))
        assertEquals(first.metadata, reread.metadata)
        assertEquals(first.fingerprint, reread.fingerprint)
        assertEquals(1_700_000L, reread.metadata.durationUs)
        assertEquals(fresh.fingerprintDurationUs, reread.metadata.fingerprintDurationUs)
    }

    @Test
    fun nonMp4UnreadableHeaderOrMissingMovieHeaderKeepOriginalDuration() = runBlocking {
        val base = reader.readFile(fixture("editlist_trim.mp4")).copy(
            durationUs = 5_000_000L,
            fingerprintDurationUs = 5_000_000L,
        )
        val nonMp4 = File(directory, "not-a-video.bin").apply {
            parentFile?.mkdirs()
            writeBytes("not a video container".toByteArray())
        }
        val truncated = File(directory, "truncated.mp4").apply { writeBytes(byteArrayOf(0, 0, 0, 1)) }
        val noMovieHeader = File(directory, "no-mvhd.mp4").apply {
            // 仅含合法 ftyp box，没有 moov/mvhd。
            val payload = "isom".toByteArray()
            val size = payload.size + 8
            writeBytes(
                byteArrayOf(
                    (size ushr 24).toByte(), (size ushr 16).toByte(), (size ushr 8).toByte(), size.toByte(),
                    'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
                ) + payload,
            )
        }
        val missingPath = File(directory, "missing.mp4").absolutePath
        val cases = listOf(
            "non-mp4" to nonMp4.absolutePath,
            "truncated" to truncated.absolutePath,
            "no-mvhd" to noMovieHeader.absolutePath,
        )
        val records = mutableListOf<JSONObject>()
        val ids = mutableMapOf<String, String>()
        for ((label, path) in cases) {
            val id = UUID.randomUUID().toString()
            val metadata = base.copy(displayName = File(path).name, durationUs = 5_000_000L, fingerprintDurationUs = 5_000_000L)
            val fingerprint = fingerprintOf(metadata, 5_000_000L)
            ids[label] = id
            records += legacyAssetJson(id, fingerprint, metadata, VideoAssetAccess.File(path))
        }
        val missingId = UUID.randomUUID().toString()
        val missingMetadata = base.copy(displayName = "missing.mp4", durationUs = 5_000_000L, fingerprintDurationUs = 5_000_000L)
        records += legacyAssetJson(
            missingId,
            fingerprintOf(missingMetadata, 5_000_000L),
            missingMetadata,
            VideoAssetAccess.File(missingPath),
        )
        writeLegacyRegistry(records)

        val store = store()
        for ((label, id) in ids) {
            val verified = checkNotNull(store.verify(id)) { "$label 记录应仍可读取" }
            assertEquals("$label 应保留原有 durationUs 回退", 5_000_000L, verified.metadata.durationUs)
            assertEquals("$label 应保留原有 fingerprintDurationUs", 5_000_000L, verified.metadata.fingerprintDurationUs)
        }
        val missing = checkNotNull(store.verify(missingId))
        assertEquals(VideoAssetAccess.Unavailable, missing.access)
        assertEquals(5_000_000L, missing.metadata.durationUs)
    }

    private fun fingerprintOf(metadata: VideoMetadata, durationUs: Long): String = VideoFingerprint.of(
        displayName = metadata.displayName,
        sizeBytes = metadata.sizeBytes,
        modifiedMs = metadata.modifiedMs,
        durationUs = durationUs,
        displayWidth = metadata.displayWidth,
        displayHeight = metadata.displayHeight,
    )

    private fun legacyAssetJson(
        id: String,
        fingerprint: String,
        metadata: VideoMetadata,
        access: VideoAssetAccess,
        version: Int = 1,
        sourceId: String = "",
    ): JSONObject = JSONObject()
        .put("id", id)
        .put("fingerprint", fingerprint)
        .put("version", version)
        .put("sourceId", sourceId)
        .put("access", JSONObject().apply {
            when (access) {
                is VideoAssetAccess.Uri -> put("type", "uri").put("uri", access.uri)
                is VideoAssetAccess.File -> put("type", "file").put("path", access.path)
                VideoAssetAccess.Unavailable -> put("type", "unavailable")
            }
        })
        .put("metadata", JSONObject().apply {
            // 旧记录没有 fingerprintDurationUs 字段，验证反序列化回退与懒纠正。
            put("displayName", metadata.displayName)
            put("durationUs", metadata.durationUs)
            put("rotation", metadata.rotationDegrees)
            put("displayWidth", metadata.displayWidth)
            put("displayHeight", metadata.displayHeight)
            put("frameRate", metadata.frameRate?.toDouble() ?: -1.0)
            put("containerMime", metadata.containerMime)
            put("videoMime", metadata.videoMime)
            put("audioMime", metadata.audioMime)
            put("hasAudio", metadata.hasAudio)
            put("sizeBytes", metadata.sizeBytes)
            put("hdr", metadata.hdr)
            put("seekable", metadata.seekable)
            put("modifiedMs", metadata.modifiedMs)
        })

    private fun writeLegacyRegistry(assets: List<JSONObject>) {
        val file = File(directory, "video-assets/assets.json")
        file.parentFile?.mkdirs()
        val array = JSONArray().apply { assets.forEach(::put) }
        file.writeText(JSONObject().put("version", 1).put("assets", array).toString())
    }

    private fun readRegistryAsset(id: String): JSONObject {
        val file = File(directory, "video-assets/assets.json")
        val assets = JSONObject(file.readText()).getJSONArray("assets")
        for (index in 0 until assets.length()) {
            val item = assets.getJSONObject(index)
            if (item.getString("id") == id) return item
        }
        error("找不到素材记录 $id")
    }

    private fun fixture(name: String): File {
        val file = File(fixtureDir, name)
        if (!file.isFile) {
            fixtureDir.mkdirs()
            testAssets.open(name).use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
        }
        check(file.isFile) { "缺少夹具 ${file.absolutePath}" }
        return file
    }

    private fun insertFixture(name: String): Uri {
        val bytes = testAssets.open(name).use { it.readBytes() }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "muke-$name")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/muke-video-test")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = target.contentResolver
        val uri = checkNotNull(resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)) {
            "无法在 MediaStore 中创建测试视频"
        }
        resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw IOException("无法写入测试视频")
        resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        inserted += uri
        return uri
    }

    private companion object {
        const val TAG = "Mp4DurationDevice"
    }
}
