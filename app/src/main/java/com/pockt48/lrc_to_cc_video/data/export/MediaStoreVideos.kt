package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore.Video.Media
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileNotFoundException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class MediaStoreVideos @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : GalleryVideos {
    private val resolver get() = context.contentResolver

    override suspend fun find(uri: String): GalleryVideo? = withContext(Dispatchers.IO) {
        val item = Uri.parse(uri)
        val video = checkNotNull(resolver.query(item, columns(), null, null, null)) {
            "无法读取相册记录"
        }.use { cursor ->
            if (cursor.moveToFirst()) cursor.video(item) else null
        } ?: return@withContext null
        try {
            resolver.openFileDescriptor(item, "r")?.use { video }
        } catch (_: FileNotFoundException) {
            null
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
}
