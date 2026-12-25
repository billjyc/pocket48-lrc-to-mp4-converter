package com.pockt48.lrc_to_cc_video.data.video

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.AtomicFile
import android.util.Log
import android.util.Size
import androidx.core.net.toUri
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import com.pockt48.lrc_to_cc_video.domain.repository.VideoRelinkMismatchException
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 素材登记表：AtomicFile JSON 持久化 + 缩略图/副本目录。
 * 草稿只保存 [VideoAsset.id] 引用，相册原文件不做任何修改。
 */
@Singleton
internal class VideoAssetStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val reader: VideoMetadataReader,
    private val files: VideoAssetFiles,
) : VideoAssets {
    private val registry = AtomicFile(File(context.noBackupFilesDir, "video-assets/assets.json"))

    /** 租约未归还时记账的待删副本，进程死亡后由 [drainPendingLocked] 补删。 */
    private val pendingDeletes = AtomicFile(File(context.noBackupFilesDir, "video-assets/pending-delete.json"))
    private val leases = mutableMapOf<String, Int>()
    private var drainedPending = false
    private val mutex = Mutex()

    init {
        registry.baseFile.parentFile?.mkdirs()
        pendingDeletes.baseFile.parentFile?.mkdirs()
    }

    override suspend fun replayFingerprint(asset: VideoAsset, displayName: String): String? =
        withContext(Dispatchers.IO) {
            val uri = (asset.access as? VideoAssetAccess.Uri)?.uri?.toUri() ?: return@withContext null
            val metadata = asset.metadata
            if (metadata.sizeBytes <= 0 || displayName.isBlank()) return@withContext null
            // Picker 隐藏 DATE_MODIFIED，且代理文件的 mtime 可能是缓存创建时间。
            // 无拍摄时间的下载回放会由相册将原修改时间映射到 DATE_TAKEN。
            val time = metadata.modifiedMs.takeIf { it > 0 } ?: pickerTimestamp(uri)
                ?: return@withContext null
            fingerprint(metadata.copy(displayName = displayName, modifiedMs = time))
        }

    private fun pickerTimestamp(uri: Uri): Long? {
        if (uri.pathSegments.firstOrNull() != "picker") return null
        val column = MediaStore.Video.Media.DATE_TAKEN
        return try {
            context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(column)
                if (index < 0 || !cursor.moveToFirst()) null else cursor.getLong(index).takeIf { it > 0 }
            }
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: android.database.SQLException) {
            null
        }
    }

    override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
        withContext(Dispatchers.IO) {
            onProgress(ImportVideoProgress.Inspecting)
            val id = UUID.randomUUID().toString()
            val (metadata, access) = inspect(id, uri, onProgress)
            val asset = VideoAsset(id, fingerprint(metadata), access, metadata)
            register(asset)
            writeThumbnail(asset)
            asset
        }

    override suspend fun reauthorize(
        id: String,
        uri: String,
        onProgress: (ImportVideoProgress) -> Unit,
    ): VideoAsset = relink(id, uri, expectedFingerprint = null, onProgress = onProgress)

    override suspend fun relink(
        id: String,
        uri: String,
        expectedFingerprint: String?,
        onProgress: (ImportVideoProgress) -> Unit,
    ): VideoAsset = withContext(Dispatchers.IO) {
        onProgress(ImportVideoProgress.Inspecting)
        val existing = mutex.withLock { read().firstOrNull { it.id == id } }
            ?: throw IOException("视频素材不存在，请重新导入")
        // 先用临时素材 ID 探测，避免错片在指纹校验失败前覆盖旧副本或登记表。
        val probeId = "relink-${UUID.randomUUID()}"
        val (metadata, access) = inspect(probeId, uri, onProgress)
        val newFingerprint = fingerprint(metadata)
        if (expectedFingerprint != null && newFingerprint != expectedFingerprint) {
            if (access is VideoAssetAccess.File) files.deleteCopy(probeId)
            throw VideoRelinkMismatchException("原片指纹不匹配，无法恢复关联；已保留原关联与编辑内容")
        }
        val finalAccess = when (access) {
            is VideoAssetAccess.File -> {
                val probe = files.copyFile(probeId)
                val target = files.copyFile(id)
                try {
                    if (!probe.renameTo(target)) {
                        probe.copyTo(target, overwrite = true)
                        if (!probe.delete()) Log.w(TAG, "Could not delete relink probe copy")
                    }
                } catch (error: Throwable) {
                    files.deleteCopy(probeId)
                    throw error
                }
                VideoAssetAccess.File(target.absolutePath)
            }
            else -> access
        }
        val switchedToUri = existing.access is VideoAssetAccess.File && finalAccess is VideoAssetAccess.Uri
        val asset = VideoAsset(
            id = id,
            fingerprint = newFingerprint,
            access = finalAccess,
            metadata = metadata,
            version = existing.version + 1,
        )
        register(asset)
        // 从私有副本切换回 URI 引用时清理旧副本；租约未归还则推迟，避免打断运行中的合成。
        if (switchedToUri) {
            val inUse = mutex.withLock {
                val leased = leases.containsKey(id)
                if (leased) writePending(readPending() + id)
                leased
            }
            if (!inUse) files.deleteCopy(id)
        }
        writeThumbnail(asset)
        asset
    }

    override suspend fun verify(id: String): VideoAsset? = withContext(Dispatchers.IO) {
        val asset = mutex.withLock { read().firstOrNull { it.id == id } } ?: return@withContext null
        if (!readable(asset)) return@withContext asset.copy(access = VideoAssetAccess.Unavailable)
        correctedPresentationDuration(asset) ?: asset
    }

    override suspend fun findReusableBySourceId(sourceId: String): VideoAsset? = withContext(Dispatchers.IO) {
        val candidates = mutex.withLock {
            drainPendingLocked()
            read().filter { it.sourceId == sourceId }
        }
        val reusable = candidates.sortedByDescending { it.version }.firstOrNull(::readable) ?: return@withContext null
        correctedPresentationDuration(reusable) ?: reusable
    }

    override suspend fun lease(id: String): VideoLease? = withContext(Dispatchers.IO) {
        val stored = mutex.withLock {
            drainPendingLocked()
            read().firstOrNull { it.id == id }
        } ?: return@withContext null
        if (!readable(stored)) {
            return@withContext VideoLease(stored.copy(access = VideoAssetAccess.Unavailable)) {}
        }
        val asset = correctedPresentationDuration(stored) ?: stored
        mutex.withLock { leases[id] = (leases[id] ?: 0) + 1 }
        VideoLease(asset) { releaseLease(id) }
    }

    /**
     * Issue #124 兼容：旧版导入的 MP4 记录可能仍以 MediaMetadataRetriever 的媒体时长（mdhd）
     * 作为 durationUs，且缺少 fingerprintDurationUs。这里仅按容器展示时长（mvhd）纠正可编辑/
     * 可导出边界并回写登记表，保留素材 ID、原指纹、version、access 及草稿数据；
     * fingerprintDurationUs 沿用旧记录值，确保旧草稿原片重新关联与重复导入的指纹不变。
     */
    private suspend fun correctedPresentationDuration(asset: VideoAsset): VideoAsset? {
        val metadata = asset.metadata
        val presentationUs = when (val access = asset.access) {
            is VideoAssetAccess.Uri -> Mp4PresentationDuration.read(context, access.uri.toUri(), null)
            is VideoAssetAccess.File -> Mp4PresentationDuration.read(
                context,
                Uri.fromFile(File(access.path)),
                access.path,
            )
            VideoAssetAccess.Unavailable -> null
        } ?: return null
        if (presentationUs <= 0 || presentationUs >= metadata.durationUs) return null
        val corrected = asset.copy(metadata = metadata.copy(durationUs = presentationUs))
        return mutex.withLock {
            val records = read()
            val current = records.firstOrNull { it.id == asset.id } ?: return@withLock null
            if (current != asset) return@withLock null
            write(records.map { if (it.id == asset.id) corrected else it })
            corrected
        }
    }

    override suspend fun adopt(file: File, displayName: String, sourceId: String): VideoAsset =
        withContext(Dispatchers.IO) {
            if (!file.isFile || file.length() <= 0L) throw IOException("待登记的下载文件不存在或为空")
            files.ensureCopiesDirectory()
            val id = UUID.randomUUID().toString()
            val target = files.copyFile(id)
            try {
                if (!file.renameTo(target)) {
                    // 跨文件系统时退化为复制；两条路径都在应用私有目录内，正常走 rename。
                    file.copyTo(target, overwrite = true)
                    if (!file.delete()) Log.w(TAG, "Could not delete the adopted source file")
                }
                val metadata = reader.readFile(target).copy(
                    displayName = displayName,
                    sizeBytes = target.length(),
                    modifiedMs = target.lastModified(),
                )
                val version = mutex.withLock { read().count { it.sourceId == sourceId } + 1 }
                val asset = VideoAsset(
                    id = id,
                    fingerprint = fingerprint(metadata),
                    access = VideoAssetAccess.File(target.absolutePath),
                    metadata = metadata,
                    version = version,
                    sourceId = sourceId,
                )
                register(asset)
                writeThumbnail(asset)
                asset
            } catch (error: Throwable) {
                if (!target.delete()) Log.w(TAG, "Could not roll back the adopted copy")
                throw error
            }
        }

    override suspend fun adoptUri(uri: String, displayName: String, sourceId: String): VideoAsset =
        withContext(Dispatchers.IO) {
            val metadata = reader.read(Uri.parse(uri)).copy(displayName = displayName)
            val id = UUID.randomUUID().toString()
            val version = mutex.withLock { read().count { it.sourceId == sourceId } + 1 }
            val asset = VideoAsset(
                id = id,
                fingerprint = fingerprint(metadata),
                access = VideoAssetAccess.Uri(uri),
                metadata = metadata,
                version = version,
                sourceId = sourceId,
            )
            register(asset)
            writeThumbnail(asset)
            asset
        }

    override suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        val removed = mutex.withLock {
            drainPendingLocked()
            val records = read()
            val target = records.firstOrNull { it.id == id } ?: return@withLock null
            write(records.filterNot { it.id == id })
            if (leases.containsKey(id)) {
                // 导出仍在读这份副本，先记账，租约归还时再删。
                writePending(readPending() + id)
                null
            } else {
                target
            }
        }
        if (removed != null) deleteFiles(id)
    }

    override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = withContext(Dispatchers.IO) {
        files.readThumbnail(id, maxSidePx) ?: run {
            val asset = mutex.withLock { read().firstOrNull { it.id == id } } ?: return@withContext null
            if (!asset.available) return@withContext null
            writeThumbnail(asset)
            files.readThumbnail(id, maxSidePx)
        }
    }

    private suspend fun inspect(
        id: String,
        uri: String,
        onProgress: (ImportVideoProgress) -> Unit,
    ): Pair<VideoMetadata, VideoAssetAccess> {
        val parsed = Uri.parse(uri)
        val metadata = reader.read(parsed)
        val persistent = requestPersistentAccess(parsed)
        val access = if (metadata.seekable && persistent) {
            VideoAssetAccess.Uri(uri)
        } else {
            onProgress(ImportVideoProgress.Copying(0, metadata.sizeBytes))
            val copy = files.copy(parsed, id, metadata.sizeBytes) { copied, total ->
                onProgress(ImportVideoProgress.Copying(copied, total))
            }
            VideoAssetAccess.File(copy.absolutePath)
        }
        return metadata to access
    }

    /** 优先 URI 引用；仅当无法持久授权时考虑复制，判定顺序见设计文档 §3.2。 */
    private fun requestPersistentAccess(uri: Uri): Boolean {
        val resolver = context.contentResolver
        if (resolver.persistedUriPermissions.any { it.isReadPermission && it.uri == uri }) return true
        val persisted = try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        } catch (error: SecurityException) {
            false
        }
        if (persisted) return true
        // Photo Picker 与 MediaStore 授予长期 URI，无需额外持久授权即可跨重启访问。
        return uri.authority?.contains("media") == true
    }

    private fun canRead(uri: Uri): Boolean = try {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
    } catch (error: Exception) {
        false
    }

    private fun readable(asset: VideoAsset): Boolean = when (val access = asset.access) {
        is VideoAssetAccess.Uri -> canRead(Uri.parse(access.uri))
        is VideoAssetAccess.File -> File(access.path).isFile
        VideoAssetAccess.Unavailable -> false
    }

    private fun deleteFiles(id: String) {
        files.deleteCopy(id)
        files.deleteThumbnail(id)
    }

    private suspend fun releaseLease(id: String) = withContext(Dispatchers.IO) {
        val shouldDelete = mutex.withLock {
            val remaining = (leases[id] ?: 0) - 1
            if (remaining > 0) {
                leases[id] = remaining
                false
            } else {
                leases.remove(id)
                val queued = readPending()
                if (id in queued) {
                    writePending(queued - id)
                    true
                } else {
                    false
                }
            }
        }
        if (shouldDelete) deleteFiles(id)
    }

    /**
     * 补做进程死亡时未完成的副本清理。仍被租用或仍在登记表里的 id 保留。
     * 由首个持锁的读写操作触发，避免在构造函数里做磁盘 IO。
     */
    private fun drainPendingLocked() {
        if (drainedPending) return
        drainedPending = true
        val queued = readPending()
        if (queued.isEmpty()) return
        val registered = read().mapTo(mutableSetOf()) { it.id }
        val keep = queued.filter { it in registered || leases.containsKey(it) }.toSet()
        (queued - keep).forEach(::deleteFiles)
        if (keep.size != queued.size) writePending(keep)
    }

    private fun readPending(): Set<String> = try {
        val root = JSONObject(pendingDeletes.openRead().bufferedReader().use { it.readText() })
        val array = root.optJSONArray("ids") ?: JSONArray()
        buildSet { for (index in 0 until array.length()) add(array.getString(index)) }
    } catch (error: FileNotFoundException) {
        if (pendingDeletes.baseFile.exists()) throw error else emptySet()
    } catch (error: org.json.JSONException) {
        Log.w(TAG, "Could not parse the pending delete list", error)
        emptySet()
    }

    private fun writePending(ids: Set<String>) {
        val root = JSONObject().put("version", 1).put("ids", JSONArray().apply { ids.forEach(::put) })
        val stream = pendingDeletes.startWrite()
        try {
            stream.write(root.toString().toByteArray(Charsets.UTF_8))
            pendingDeletes.finishWrite(stream)
        } catch (error: Throwable) {
            pendingDeletes.failWrite(stream)
            throw error
        }
    }

    private fun fingerprint(metadata: VideoMetadata) = VideoFingerprint.of(
        displayName = metadata.displayName,
        sizeBytes = metadata.sizeBytes,
        modifiedMs = metadata.modifiedMs,
        durationUs = metadata.fingerprintDurationUs,
        displayWidth = metadata.displayWidth,
        displayHeight = metadata.displayHeight,
    )

    private fun writeThumbnail(asset: VideoAsset) {
        val source = when (val access = asset.access) {
            is VideoAssetAccess.Uri -> Uri.parse(access.uri)
            is VideoAssetAccess.File -> Uri.fromFile(File(access.path))
            VideoAssetAccess.Unavailable -> return
        }
        val bitmap = extractThumbnail(source, asset.metadata) ?: return
        try {
            files.writeThumbnail(asset.id, bitmap)
        } catch (error: Exception) {
            Log.w(TAG, "Could not persist the video thumbnail", error)
        } finally {
            bitmap.recycle()
        }
    }

    /** 有界缩略图：最长边 ≤ 320px，不读整片到内存。 */
    private fun extractThumbnail(uri: Uri, metadata: VideoMetadata): Bitmap? {
        val (width, height) = thumbnailSize(metadata.displayWidth, metadata.displayHeight)
        val frame = try {
            val retriever = MediaMetadataRetriever()
            try {
                if (uri.scheme == "file") retriever.setDataSource(uri.path)
                else retriever.setDataSource(context, uri)
                val timeUs = minOf(metadata.durationUs / 3, 1_000_000L)
                retriever.getScaledFrameAtTime(
                    timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, width, height,
                )
            } finally {
                runCatching { retriever.release() }
            }
        } catch (error: Exception) {
            Log.w(TAG, "Could not extract the video thumbnail", error)
            null
        }
        if (frame != null) return frame
        if (Build.VERSION.SDK_INT < 29 || uri.scheme == "file") return null
        return runCatching {
            context.contentResolver.loadThumbnail(uri, Size(width, height), null)
        }.getOrNull()
    }

    private fun thumbnailSize(width: Int, height: Int): Pair<Int, Int> {
        val longest = maxOf(width, height, 1)
        val scale = MAX_THUMBNAIL_SIDE.toFloat() / longest
        return (width * scale).toInt().coerceAtLeast(1) to (height * scale).toInt().coerceAtLeast(1)
    }

    private suspend fun register(asset: VideoAsset) {
        mutex.withLock {
            val records = read().filterNot { it.id == asset.id }
            write(records + asset)
        }
    }

    private fun read(): List<VideoAsset> = try {
        val root = JSONObject(registry.openRead().bufferedReader().use { it.readText() })
        check(root.optInt("version", 1) == 1) { "不支持的视频素材登记版本" }
        val array = root.optJSONArray("assets") ?: JSONArray()
        List(array.length()) { index -> decode(array.getJSONObject(index)) }
    } catch (error: FileNotFoundException) {
        if (registry.baseFile.exists()) throw error else emptyList()
    } catch (error: org.json.JSONException) {
        Log.w(TAG, "Could not parse the video registry", error)
        emptyList()
    }

    private fun write(assets: List<VideoAsset>) {
        val root = JSONObject().put("version", 1).put("assets", JSONArray().apply {
            assets.forEach { put(encode(it)) }
        })
        val stream = registry.startWrite()
        try {
            stream.write(root.toString().toByteArray(Charsets.UTF_8))
            registry.finishWrite(stream)
        } catch (error: Throwable) {
            registry.failWrite(stream)
            throw error
        }
    }

    private fun encode(asset: VideoAsset) = JSONObject()
        .put("id", asset.id)
        .put("fingerprint", asset.fingerprint)
        .put("version", asset.version)
        .put("sourceId", asset.sourceId ?: "")
        .put("access", JSONObject().apply {
            when (val access = asset.access) {
                is VideoAssetAccess.Uri -> put("type", "uri").put("uri", access.uri)
                is VideoAssetAccess.File -> put("type", "file").put("path", access.path)
                VideoAssetAccess.Unavailable -> put("type", "unavailable")
            }
        })
        .put("metadata", JSONObject().apply {
            val metadata = asset.metadata
            put("displayName", metadata.displayName)
            put("durationUs", metadata.durationUs)
            put("fingerprintDurationUs", metadata.fingerprintDurationUs)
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

    private fun decode(value: JSONObject): VideoAsset {
        val accessValue = value.optJSONObject("access")
        val access = when (accessValue?.optString("type")) {
            "uri" -> VideoAssetAccess.Uri(accessValue.optString("uri"))
            "file" -> VideoAssetAccess.File(accessValue.optString("path"))
            else -> VideoAssetAccess.Unavailable
        }
        val metadata = value.getJSONObject("metadata")
        return VideoAsset(
            id = value.getString("id"),
            fingerprint = value.optString("fingerprint"),
            access = access,
            metadata = VideoMetadata(
                displayName = metadata.optString("displayName"),
                durationUs = metadata.optLong("durationUs"),
                rotationDegrees = metadata.optInt("rotation"),
                displayWidth = metadata.optInt("displayWidth"),
                displayHeight = metadata.optInt("displayHeight"),
                frameRate = metadata.optDouble("frameRate", -1.0).takeIf { it > 0 }?.toFloat(),
                containerMime = metadata.optString("containerMime").ifBlank { null },
                videoMime = metadata.optString("videoMime").ifBlank { null },
                audioMime = metadata.optString("audioMime").ifBlank { null },
                hasAudio = metadata.optBoolean("hasAudio"),
                sizeBytes = metadata.optLong("sizeBytes"),
                hdr = metadata.optBoolean("hdr"),
                seekable = metadata.optBoolean("seekable", true),
                modifiedMs = metadata.optLong("modifiedMs"),
                fingerprintDurationUs = metadata.optLong("fingerprintDurationUs", metadata.optLong("durationUs")),
            ),
            version = value.optInt("version", 1),
            sourceId = value.optString("sourceId").takeUnless(String::isEmpty),
        )
    }

    private companion object {
        const val TAG = "VideoAssetStore"
        const val MAX_THUMBNAIL_SIDE = 320
    }
}
