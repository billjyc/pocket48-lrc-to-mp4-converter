package com.pockt48.lrc_to_cc_video.ui

import android.content.Context
import android.graphics.Bitmap
import java.io.File

/** 保存 UX-05 验收测试渲染的夹具截图，测试后通过 adb 归档到 docs/optimization/ux-05。 */
internal object Ux05EvidenceFiles {
    private const val DIRECTORY = "ux05-visual-evidence"

    fun write(context: Context, name: String, bitmap: Bitmap) {
        val directory = File(context.filesDir, DIRECTORY).apply { mkdirs() }
        File(directory, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
