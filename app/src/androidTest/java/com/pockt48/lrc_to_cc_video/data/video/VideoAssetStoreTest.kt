package com.pockt48.lrc_to_cc_video.data.video

import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.repository.VideoRelinkMismatchException
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 真机验证素材导入链路：真实 MP4 元数据、缩略图有界、URI 引用不复制、
 * 重新授权版本递增、移除清理、以及磁盘预检拦截。
 */
@RunWith(AndroidJUnit4::class)
class VideoAssetStoreTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val directory = File(target.cacheDir, "video-asset-test-${UUID.randomUUID()}")
    private val context = object : ContextWrapper(target) {
        override fun getNoBackupFilesDir() = directory
    }
    private val inserted = mutableListOf<Uri>()
    private val staged = mutableListOf<File>()

    private fun store() = VideoAssetStore(context, VideoMetadataReader(context), VideoAssetFiles(context))

    @After
    fun cleanUp() {
        inserted.forEach { uri -> runCatching { target.contentResolver.delete(uri, null, null) } }
        inserted.clear()
        staged.forEach { file -> runCatching { file.delete() } }
        staged.clear()
        directory.deleteRecursively()
    }

    @Test
    fun readsRealMetadataAndBoundsTheThumbnail() = runBlocking {
        val uri = insert("sample_h264_aac.mp4")
        val asset = store().import(uri.toString())

        val metadata = asset.metadata
        assertTrue(
            "displayName=${metadata.displayName}",
            metadata.displayName.endsWith("sample_h264_aac.mp4"),
        )
        assertEquals(320, metadata.displayWidth)
        assertEquals(240, metadata.displayHeight)
        assertTrue("duration=${metadata.durationUs}", metadata.durationUs in 1_700_000..2_300_000)
        assertEquals("video/avc", metadata.videoMime)
        assertEquals("audio/mp4a-latm", metadata.audioMime)
        assertTrue(metadata.hasAudio)
        assertTrue(metadata.seekable)
        assertFalse(metadata.hdr)
        assertTrue(metadata.supportedForComposition)
        assertTrue("size=${metadata.sizeBytes}", metadata.sizeBytes > 0)
        assertEquals(32, asset.fingerprint.length)

        // MediaStore 长期 URI 且可 seek：只引用，不复制。
        assertTrue("access=${asset.access}", asset.access is VideoAssetAccess.Uri)
        assertFalse(File(directory, "video-assets/${asset.id}.mp4").exists())

        val thumbnail = checkNotNull(store().thumbnail(asset.id, 320)) { "缩略图未生成" }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(thumbnail, 0, thumbnail.size, bounds)
        assertTrue("thumbnail=${bounds.outWidth}x${bounds.outHeight}", maxOf(bounds.outWidth, bounds.outHeight) <= 320)
        assertTrue(bounds.outWidth > 0)
    }

    @Test
    fun reportsMissingAudioTrackForASilentVideo() = runBlocking {
        val uri = insert("sample_no_audio.mp4")
        val metadata = store().import(uri.toString()).metadata

        assertEquals(240, metadata.displayWidth)
        assertEquals(320, metadata.displayHeight)
        assertNull(metadata.audioMime)
        assertFalse(metadata.hasAudio)
        assertTrue(metadata.supportedForComposition)
    }

    @Test
    fun reauthorizeKeepsTheAssetIdAndBumpsTheVersion() = runBlocking {
        val first = insert("sample_h264_aac.mp4")
        val store = store()
        val asset = store.import(first.toString())

        val second = insert("sample_no_audio.mp4")
        val updated = store.reauthorize(asset.id, second.toString())

        assertEquals(asset.id, updated.id)
        assertEquals(2, updated.version)
        assertFalse(updated.metadata.hasAudio)
        assertEquals(updated.id, checkNotNull(store.verify(asset.id)).id)
    }

    @Test
    fun relinkRejectsMismatchedFingerprintAndKeepsOriginalAssetReference() = runBlocking {
        val uri = insert("sample_h264_aac.mp4")
        val wrongUri = insert("sample_no_audio.mp4")
        val store = store()
        val asset = store.import(uri.toString())
        val originalMetadata = asset.metadata

        val mismatch = runCatching {
            store.relink(asset.id, wrongUri.toString(), asset.fingerprint)
        }.exceptionOrNull()

        assertTrue("错片必须被拒绝，实际=$mismatch", mismatch is VideoRelinkMismatchException)
        val unchanged = checkNotNull(store.verify(asset.id))
        assertEquals(asset.fingerprint, unchanged.fingerprint)
        assertEquals(1, unchanged.version)
        assertEquals(originalMetadata, unchanged.metadata)
        assertTrue(unchanged.metadata.hasAudio)

        val restored = store.relink(asset.id, uri.toString(), asset.fingerprint)
        assertEquals(asset.id, restored.id)
        assertEquals(asset.fingerprint, restored.fingerprint)
        assertEquals(2, restored.version)
        assertTrue(restored.available)
    }

    @Test
    fun removingAnAssetDropsTheRegistryEntryAndTheThumbnail() = runBlocking {
        val uri = insert("sample_h264_aac.mp4")
        val store = store()
        val asset = store.import(uri.toString())
        assertTrue(store.thumbnail(asset.id, 320) != null)

        store.remove(asset.id)

        assertNull(store.verify(asset.id))
        assertNull(store.thumbnail(asset.id, 320))
        assertFalse(store.thumbnailFileExists(asset.id))
    }

    @Test
    fun diskPrecheckBlocksTheCopyWithoutLeavingPartials() = runBlocking {
        val uri = insert("sample_h264_aac.mp4")
        val files = VideoAssetFiles(context)
        val id = UUID.randomUUID().toString()
        val error = runCatching {
            files.copy(uri, id, expectedBytes = Long.MAX_VALUE / 2) { _, _ -> }
        }.exceptionOrNull()

        assertTrue("expected IOException, was $error", error is IOException)
        assertTrue(error!!.message.orEmpty().contains("存储空间不足"))
        assertFalse(files.copyFile(id).exists())
        assertEquals(0, File(directory, "video-assets").listFiles()?.count { it.name.endsWith(".partial") } ?: 0)
    }

    @Test
    fun leaseKeepsThePrivateCopyUntilItIsReleased() = runBlocking {
        val store = store()
        val asset = store.adopt(stagedFile("sample_no_audio.mp4"), "adopted.mp4", "replay:test")
        val copy = privateCopy(asset.id)
        assertTrue("adopt 未落地私有副本", copy.isFile)
        assertTrue("access=${asset.access}", asset.access is VideoAssetAccess.File)

        val lease = checkNotNull(store.lease(asset.id)) { "已登记素材应能取到租约" }
        assertTrue("租约应可用", lease.available)
        store.remove(asset.id)

        assertNull("登记表应已移除", store.verify(asset.id))
        assertTrue("租约未归还前私有副本被删掉了", copy.isFile)
        assertTrue("缩略图应在租约归还前保留", thumbnailFile(asset.id).isFile)

        lease.release()

        assertFalse("归还租约后应补删私有副本", copy.exists())
        assertFalse("归还租约后应补删缩略图", thumbnailFile(asset.id).exists())
    }

    @Test
    fun leasingAnUnreadableAssetReportsUnavailableWithoutBlockingRemoval() = runBlocking {
        val store = store()
        val asset = store.adopt(stagedFile("sample_no_audio.mp4"), "adopted.mp4", "replay:test")
        val copy = privateCopy(asset.id)
        assertTrue("清理私有副本失败", copy.delete())

        val lease = checkNotNull(store.lease(asset.id)) { "素材仍在登记表里，租约应存在" }
        assertFalse("私有副本已丢失时租约应标记不可用", lease.available)

        store.remove(asset.id)
        lease.release()

        assertNull(store.verify(asset.id))
        assertFalse("不可用租约不应占用引用计数，移除时应立刻清理缩略图", thumbnailFile(asset.id).exists())
    }

    /**
     * 等价覆盖「租约未归还时进程被杀」：待删记录已落盘，新实例读到登记表时补做清理。
     */
    @Test
    fun pendingDeleteIsDrainedByANewStoreInstance() = runBlocking {
        val first = store()
        val asset = first.adopt(stagedFile("sample_no_audio.mp4"), "adopted.mp4", "replay:test")
        val copy = privateCopy(asset.id)
        checkNotNull(first.lease(asset.id))
        first.remove(asset.id)
        assertTrue("租约期间不应删除私有副本", copy.isFile)

        val revived = store()
        assertNull("租约属于旧进程，新实例不应看到该素材", revived.lease(asset.id))

        assertFalse("重启后未补删待清理的私有副本", copy.exists())
        assertFalse("重启后未补删待清理的缩略图", thumbnailFile(asset.id).exists())
    }

    @Test
    fun copiesIntoPrivateStorageWhenAskedTo() = runBlocking {
        val uri = insert("sample_no_audio.mp4")
        val files = VideoAssetFiles(context)
        val id = UUID.randomUUID().toString()

        val copied = files.copy(uri, id, expectedBytes = 0) { _, _ -> }

        assertTrue(copied.isFile)
        assertTrue("size=${copied.length()}", copied.length() > 0)
        assertTrue(copied.name.endsWith(".mp4"))
    }

    private fun VideoAssetStore.thumbnailFileExists(id: String): Boolean = thumbnailFile(id).exists()

    private fun privateCopy(id: String): File = VideoAssetFiles(context).copyFile(id)

    private fun thumbnailFile(id: String): File = File(directory, "video-thumbs/$id.jpg")

    /** 复制一份测试视频到缓存目录，模拟「回放下载完成」的待登记文件。 */
    private fun stagedFile(name: String): File {
        val file = File(target.cacheDir, "adopt-$name-${UUID.randomUUID()}")
        instrumentation.context.assets.open("video/$name").use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
        staged += file
        return file
    }

    private fun insert(name: String): Uri {
        val bytes = instrumentation.context.assets.open("video/$name").use { it.readBytes() }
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
        resolver.openOutputStream(uri)?.use { it.write(bytes) }
            ?: throw IOException("无法写入测试视频")
        resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        inserted += uri
        return uri
    }
}
