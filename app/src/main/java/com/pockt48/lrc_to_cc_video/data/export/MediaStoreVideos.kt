package com.pockt48.lrc_to_cc_video.data.export

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore.Video.Media
import android.util.Size
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.pockt48.lrc_to_cc_video.data.settings.workspacePreferences
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal class MediaStoreVideos @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : GalleryVideos {
    private val resolver get() = context.contentResolver
    private val collection = Media.EXTERNAL_CONTENT_URI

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
            resolver.openFileDescriptor(item, "r")?.use { video.takeUnless { _ -> it.statSize == 0L } }
        } catch (_: FileNotFoundException) {
            null
        }
    }

    override suspend fun list(): List<GalleryVideo> = withContext(Dispatchers.IO) {
        val hidden = context.workspacePreferences.data.first()[hiddenVideos].orEmpty()
        val (where, arguments) = exportSelection()
        checkNotNull(resolver.query(collection, columns() + Media._ID, where, arguments, "${Media.DATE_ADDED} DESC, ${Media._ID} DESC")) {
            "无法读取相册记录"
        }.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(Media._ID)
            buildList {
                while (cursor.moveToNext()) {
                    cursor.video(ContentUris.withAppendedId(collection, cursor.getLong(idColumn)))
                        .takeIf { it.uri !in hidden && filenamePattern.matches(it.name) }?.let(::add)
                }
            }
        }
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
        }.use { it.moveToFirst() && filenamePattern.matches(it.getString(0)) }
        signature && resolver.delete(item, where, arguments) == 1
    }

    override suspend fun thumbnail(uri: String): ByteArray? = withContext(Dispatchers.IO) {
        val item = Uri.parse(uri)
        val thumbnail = if (Build.VERSION.SDK_INT >= 29) {
            resolver.loadThumbnail(item, Size(360, 135), null)
        } else {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, item)
                retriever.getScaledFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 360, 135)
            } finally {
                retriever.release()
            }
        }
        thumbnail?.let { bitmap ->
            try {
                ByteArrayOutputStream().use { output ->
                    if (bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)) output.toByteArray() else null
                }
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun columns() = arrayOf(
        Media.DISPLAY_NAME, Media.DURATION, Media.SIZE, Media.WIDTH, Media.HEIGHT, Media.DATE_ADDED,
        if (Build.VERSION.SDK_INT >= 29) Media.RELATIVE_PATH else Media.DATA,
    )

    private fun Cursor.video(uri: Uri): GalleryVideo = GalleryVideo(
        uri = uri.toString(),
        name = getString(0),
        durationMs = getLong(1),
        sizeBytes = getLong(2),
        width = getInt(3),
        height = getInt(4),
        createdAtMs = getLong(5) * 1_000,
        folder = getString(6).orEmpty().let { if (Build.VERSION.SDK_INT >= 29) it.trimEnd('/') else it.substringBeforeLast('/') },
    )

    @Suppress("DEPRECATION")
    private fun exportSelection(): Pair<String, Array<String>> = if (Build.VERSION.SDK_INT >= 29) {
        "${Media.RELATIVE_PATH} = ? AND ${Media.OWNER_PACKAGE_NAME} = ? AND ${Media.IS_PENDING} = 0 AND ${Media.SIZE} > 0" to
            arrayOf("${Environment.DIRECTORY_MOVIES}/直播弹幕/", context.packageName)
    } else {
        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "直播弹幕")
        "${Media.DATA} LIKE ? AND ${Media.SIZE} > 0" to arrayOf("${folder.absolutePath}/直播弹幕-%.mp4")
    }

    private companion object {
        val hiddenVideos = stringSetPreferencesKey("hidden_video_uris")
        val filenamePattern = Regex("直播弹幕-\\d{8}-\\d{6}-\\d{3}-[0-9a-fA-F-]{36}\\.mp4")
    }
}
