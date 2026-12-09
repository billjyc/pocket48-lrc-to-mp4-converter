package com.pockt48.lrc_to_cc_video.ui.gallery

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo

internal fun openVideo(context: Context, video: GalleryVideo, share: Boolean): Boolean {
    val uri = Uri.parse(video.uri)
    val action = if (share) Intent(Intent.ACTION_SEND).apply {
        type = "video/mp4"
        putExtra(Intent.EXTRA_STREAM, uri)
    } else Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, "video/mp4") }
    action.clipData = ClipData.newUri(context.contentResolver, video.name, uri)
    action.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return try {
        if (share) {
            val title = context.getString(R.string.editor_share_title, context.getString(R.string.app_name))
            context.startActivity(Intent.createChooser(action, title))
        } else {
            context.startActivity(action)
        }
        true
    } catch (error: ActivityNotFoundException) {
        Log.w("GalleryActions", "No app can handle the exported video", error)
        false
    } catch (error: SecurityException) {
        Log.w("GalleryActions", "Unable to grant video access", error)
        false
    }
}
