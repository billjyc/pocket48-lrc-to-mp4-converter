package com.pockt48.lrc_to_cc_video.data.replay

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.pockt48.lrc_to_cc_video.data.export.GalleryPublisher
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 回放下载产物发布：移动到「设置 → 存储管理」配置的 `Movies/<folder>` 公共相册目录，
 * 素材登记直接引用 MediaStore content URI，不再在私有目录保留第二份 GB 级副本。
 * Android 9 无存储写权限时退回原有私有素材登记，避免下载链路因权限未授权而失败。
 */
@Singleton
internal class PublicStorageReplayPublisher @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val gallery: GalleryPublisher,
    private val preferences: AppPreferencesRepository,
    private val assets: VideoAssets,
) : ReplayDownloadPublisher {
    override suspend fun publish(file: File, displayName: String, sourceId: String): VideoAsset {
        if (Build.VERSION.SDK_INT < 29 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "无存储写权限，回放视频保留在私有素材目录")
            return assets.adopt(file, displayName, sourceId)
        }
        val folder = preferences.exportFolder()
        val filename = gallery.resolveUniqueName("${sanitizeFileName(displayName)}.mp4", folder)
        val uri = gallery.publishFile(file, filename, folder)
        return try {
            assets.adoptUri(uri.toString(), displayName, sourceId)
        } catch (error: Throwable) {
            gallery.deletePublished(uri)
            throw error
        }
    }

    internal companion object {
        private const val TAG = "ReplayPublisher"
        private val INVALID_CHARS = charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')

        /** 生成可作为相册文件名的标题：去掉非法字符与控制字符，保留可读中文/字母。 */
        fun sanitizeFileName(displayName: String): String =
            displayName.trim()
                .map { char ->
                    if (char.isISOControl() || char in INVALID_CHARS) '_' else char
                }
                .joinToString("")
                .trim('.', ' ')
                .ifBlank { "回放" }
    }
}
