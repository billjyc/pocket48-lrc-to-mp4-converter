package com.pockt48.lrc_to_cc_video.data.export

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore.Video.Media
import android.util.LruCache
import android.util.Size
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pockt48.lrc_to_cc_video.data.settings.workspacePreferences
import com.pockt48.lrc_to_cc_video.domain.model.ExportBackground
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

@Singleton
internal class MediaStoreVideos @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : GalleryVideos {
    private val resolver get() = context.contentResolver
    private val collection = Media.EXTERNAL_CONTENT_URI
    private val thumbnails = object : LruCache<GalleryVideo, ByteArray>(4 * 1024 * 1024) {
        override fun sizeOf(key: GalleryVideo, value: ByteArray) = value.size
    }
    private val thumbnailWork = Mutex()

    override val changes = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) { trySend(Unit) }
        }
        resolver.registerContentObserver(collection, true, observer)
        trySend(Unit)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate()

    override suspend fun find(uri: String): GalleryVideo? = withContext(Dispatchers.IO) {
        val item = Uri.parse(uri)
        val video = checkNotNull(resolver.query(item, columns(), null, null, null)) {
            "无法读取相册记录"
        }.use { cursor ->
            if (cursor.moveToFirst()) cursor.video(item) else null
        } ?: return@withContext null
        try {
            val accessible = resolver.openFileDescriptor(item, "r")?.use { it.statSize != 0L } == true
            if (!accessible) return@withContext null
            val indexed = readCatalog(context.workspacePreferences.data.first()[catalog])
                .find { it.uri == uri && it.sameFile(video) }
            video.copy(
                displayName = indexed?.displayName,
                background = indexed?.background,
                frameRate = readVideoFrameRate(item),
            )
        } catch (_: FileNotFoundException) {
            null
        }
    }

    // AAC 尾帧可能长于视频，平均帧率必须使用视频轨的时长。
    private fun readVideoFrameRate(uri: Uri): Float? {
        val durationUs = runCatching {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, uri, null)
                val track = (0 until extractor.trackCount)
                    .map(extractor::getTrackFormat)
                    .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                track?.takeIf { it.containsKey(MediaFormat.KEY_DURATION) }?.getLong(MediaFormat.KEY_DURATION)
            } finally {
                extractor.release()
            }
        }.getOrNull()

        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val frames = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)
                    ?.toLongOrNull()
                averageVideoFrameRate(frames, durationUs)
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                        ?.toFloatOrNull()?.takeIf { it.isFinite() && it > 0 }
            } finally {
                retriever.release()
            }
        }.getOrNull()
    }

    override suspend fun list(): List<GalleryVideo> = withContext(Dispatchers.IO) {
        val (where, arguments) = exportSelection()
        val current = checkNotNull(resolver.query(collection, columns() + Media._ID, where, arguments,
            "${Media.DATE_ADDED} DESC, ${Media._ID} DESC")) { "无法读取相册记录" }.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(Media._ID)
            buildList {
                while (cursor.moveToNext()) {
                    cursor.video(ContentUris.withAppendedId(collection, cursor.getLong(idColumn)))
                        .takeIf { ManagedExportFileNames.matches(it.name) }?.let(::add)
                }
            }
        }
        var visible = emptyList<GalleryVideo>()
        context.workspacePreferences.edit { prefs ->
            val hidden = prefs[hiddenVideos].orEmpty()
            val previous = readCatalog(prefs[catalog]).associateBy(GalleryVideo::uri)
            val fresh = current.associateBy(GalleryVideo::uri)
            val now = current.map { item ->
                val known = previous[item.uri]?.takeIf { it.sameFile(item) }
                item.copy(displayName = known?.displayName, background = known?.background)
            }
            visible = (now + previous.values.filter { it.uri !in fresh }.map { it.copy(available = false) })
                .filterNot { it.uri in hidden }.sortedByDescending(GalleryVideo::createdAtMs)
            writeCatalog(prefs, visible)
        }
        visible
    }

    suspend fun rememberPublished(saved: ExportState.Saved) {
        val mode = saved.background ?: return
        val video = withContext(Dispatchers.IO) {
            val uri = Uri.parse(saved.uri)
            val (where, arguments) = exportSelection()
            resolver.query(uri, columns(), where, arguments, null)?.use {
                if (it.moveToFirst()) it.video(uri).takeIf { current -> current.name == saved.filename } else null
            }
        } ?: return
        context.workspacePreferences.edit { prefs ->
            if (video.uri in prefs[hiddenVideos].orEmpty()) return@edit
            val recorded = readCatalog(prefs[catalog])
            val current = recorded.find { it.uri == video.uri && it.sameFile(video) } ?: video
            writeCatalog(prefs, recorded.filterNot { it.uri == video.uri } +
                current.copy(background = mode, available = true))
        }
    }

    override suspend fun rename(video: GalleryVideo, displayName: String) {
        val title = displayName.trim()
        require(title.length in 1..80) { "请输入 1–80 个字符的作品名称" }
        context.workspacePreferences.edit { prefs ->
            val records = readCatalog(prefs[catalog])
            check(records.any { it.uri == video.uri && it.sameFile(video) && it.available }) { "视频已不可用" }
            writeCatalog(prefs, records.map {
                if (it.uri == video.uri && it.sameFile(video)) it.copy(displayName = title) else it
            })
        }
    }

    override suspend fun clearThumbnails() {
        thumbnailWork.withLock { thumbnails.evictAll() }
    }

    override suspend fun hide(uri: String) {
        context.workspacePreferences.edit { prefs ->
            prefs[hiddenVideos] = prefs[hiddenVideos].orEmpty() + uri
        }
    }

    override suspend fun delete(uri: String): Boolean = withContext(Dispatchers.IO) {
        val item = Uri.parse(uri)
        val (where, arguments) = exportSelection()
        val signature = checkNotNull(resolver.query(item, arrayOf(Media.DISPLAY_NAME), where, arguments, null)) {
            "无法读取待删除的视频"
        }.use { it.moveToFirst() && ManagedExportFileNames.matches(it.getString(0)) }
        if (!signature || resolver.delete(item, where, arguments) != 1) return@withContext false
        hide(uri)
        true
    }

    override suspend fun thumbnail(video: GalleryVideo): ByteArray? = withContext(Dispatchers.IO) {
        if (!video.available) return@withContext null
        val key = video.copy(displayName = null, frameRate = null, background = null)
        thumbnailWork.withLock {
            thumbnails.get(key)?.let { return@withLock it }
            val uri = Uri.parse(video.uri)
            val scale = 360f / maxOf(video.width, video.height, 360)
            val bitmap = try {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    val width = (video.width * scale).toInt().coerceAtLeast(1)
                    val height = (video.height * scale).toInt().coerceAtLeast(1)
                    retriever.getScaledFrameAtTime(video.durationMs * 400L, MediaMetadataRetriever.OPTION_CLOSEST, width, height)
                } finally {
                    retriever.release()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("MediaStoreVideos", "Could not read a representative frame", error)
                null
            } ?: if (Build.VERSION.SDK_INT >= 29) resolver.loadThumbnail(uri, Size(360, 360), null) else null
            bitmap?.let {
                try {
                    ByteArrayOutputStream().use { output ->
                        if (!it.compress(Bitmap.CompressFormat.JPEG, 85, output)) return@withLock null
                        output.toByteArray().also { bytes -> thumbnails.put(key, bytes) }
                    }
                } finally {
                    it.recycle()
                }
            }
        }
    }

    private fun GalleryVideo.sameFile(other: GalleryVideo) = name == other.name && createdAtMs == other.createdAtMs

    private fun readCatalog(raw: String?): List<GalleryVideo> {
        val records = JSONArray(raw ?: "[]")
        return List(records.length()) { index ->
            val item = records.getJSONObject(index)
            GalleryVideo(item.getString("uri"), item.getString("name"), item.optLong("duration"),
                item.optLong("size"), item.optInt("width"), item.optInt("height"), item.optString("folder"),
                item.optLong("created"), item.optString("title").ifBlank { null },
                item.optBoolean("available", true), item.optLong("modified"),
                background = ExportBackground.entries.firstOrNull { it.name == item.optString("background") })
        }
    }

    private fun writeCatalog(prefs: androidx.datastore.preferences.core.MutablePreferences, videos: List<GalleryVideo>) {
        val entries = JSONArray()
        videos.forEach { item ->
            entries.put(JSONObject().put("uri", item.uri).put("name", item.name)
                .put("duration", item.durationMs).put("size", item.sizeBytes).put("width", item.width)
                .put("height", item.height).put("folder", item.folder).put("created", item.createdAtMs)
                .put("title", item.displayName).put("available", item.available).put("modified", item.modifiedAtMs).put("background", item.background?.name))
        }
        val raw = entries.toString()
        if (prefs[catalog] != raw) prefs[catalog] = raw
    }

    private fun columns() = arrayOf(
        Media.DISPLAY_NAME, Media.DURATION, Media.SIZE, Media.WIDTH, Media.HEIGHT, Media.DATE_ADDED,
        if (Build.VERSION.SDK_INT >= 29) Media.RELATIVE_PATH else Media.DATA,
        Media.DATE_MODIFIED,
    )

    private fun Cursor.video(uri: Uri): GalleryVideo = GalleryVideo(
        uri = uri.toString(),
        name = getString(0),
        durationMs = getLong(1),
        sizeBytes = getLong(2),
        width = getInt(3),
        height = getInt(4),
        createdAtMs = getLong(5) * 1_000,
        modifiedAtMs = getLong(7) * 1_000,
        folder = getString(6).orEmpty().let { if (Build.VERSION.SDK_INT >= 29) it.trimEnd('/') else it.substringBeforeLast('/') },
    )

    @Suppress("DEPRECATION")
    private fun exportSelection(): Pair<String, Array<String>> = if (Build.VERSION.SDK_INT >= 29) {
        "(${Media.RELATIVE_PATH} LIKE ? OR ${Media.RELATIVE_PATH} LIKE ?) AND " +
            "${Media.OWNER_PACKAGE_NAME} = ? AND ${Media.IS_PENDING} = 0 AND ${Media.SIZE} > 0" to
            arrayOf("Movies/%", "DCIM/%", context.packageName)
    } else {
        val arguments = listOf(Environment.DIRECTORY_MOVIES, Environment.DIRECTORY_DCIM).flatMap { root ->
            val path = Environment.getExternalStoragePublicDirectory(root).absolutePath
            listOf("$path/%直播弹幕-%.mp4", "$path/%幕刻_%.mp4", "$path/%___h__m__s-__h__m__s.mp4")
        }
        val matches = arguments.joinToString(" OR ") { "${Media.DATA} LIKE ?" }
        "($matches) AND ${Media.SIZE} > 0" to arguments.toTypedArray()
    }

    private companion object {
        val catalog = stringPreferencesKey("work_catalog_v1")
        val hiddenVideos = stringSetPreferencesKey("hidden_video_uris")
    }
}

/** 作品库仅管理幕刻生成的导出文件：兼容历史命名与项目片段/合并的新命名。 */
internal object ManagedExportFileNames {
    private val pattern = Regex(
        "(?:" +
            "直播弹幕-\\d{8}-\\d{6}-\\d{3}-[0-9a-fA-F-]{36}" +
            "|幕刻_\\d{8}_\\d{6}_\\d{3}_[0-9a-f]{8}" +
            "|[^/]+_\\d{2}h\\d{2}m\\d{2}s-\\d{2}h\\d{2}m\\d{2}s(?:_\\d{1,3})?" +
            "|[^/]+_\\d{2}h\\d{2}m\\d{2}s-\\d{2}h\\d{2}m\\d{2}s(?:_\\d{1,3})?_\\d{13}" +
            "|[^/]+_\\d{2}_[^/]+?(?:_\\d{1,3}|_\\d{13})?" +
            "|[^/]+_合并(?:_\\d{1,3}|_\\d{13})?" +
            ")\\.mp4",
    )

    fun matches(name: String): Boolean = pattern.matches(name)
}

internal fun averageVideoFrameRate(frames: Long?, durationUs: Long?): Float? {
    if (frames == null || frames <= 0 || durationUs == null || durationUs <= 0) return null
    return (frames * 1_000_000.0 / durationUs).toFloat()
}
