package com.pockt48.lrc_to_cc_video.debug

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * 仅 Debug 构建的受控读取夹具 Provider：用于在真机上真实构造 URI 读取授权变化
 * （SecurityException / FileNotFoundException）与返回前台后的重新校验。
 *
 * 仅由 androidTest 引用，不导出、不进入 Release 包，不修改系统权限或其他应用。
 */
class ReviewPermissionProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String = "video/mp4"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val segment = uri.lastPathSegment.orEmpty()
        if (segment == "missing") throw FileNotFoundException("Review fixture file missing")
        if (!allowed) throw SecurityException("Review fixture URI permission revoked")
        val context = requireNotNull(context)
        val file = File(context.cacheDir, "review-permission-probe.mp4")
        if (!file.exists()) {
            file.outputStream().use { output -> output.write(ByteArray(64)) }
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    companion object {
        /** 由同进程测试切换读取授权状态；测试结束后必须恢复为 true。 */
        @Volatile
        var allowed: Boolean = true
    }
}
