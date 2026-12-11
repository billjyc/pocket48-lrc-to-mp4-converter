package com.pockt48.lrc_to_cc_video.data.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

@Singleton
internal class BackgroundImageFiles @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val directory = File(context.noBackupFilesDir, "background-images")
    private val draftsPrepared by lazy { sweep("draft-", emptySet()) }

    fun prepareDrafts() {
        draftsPrepared
    }

    suspend fun import(uri: String): BackgroundImage = withContext(Dispatchers.IO) {
        prepareDrafts()
        val target = file("draft-${UUID.randomUUID()}")
        val source = Uri.parse(uri)
        require(source.scheme == "content") { "无法读取该图片来源" }
        var success = false
        try {
            val input = context.contentResolver.openInputStream(source) ?: throw IOException("无法打开图片")
            input.use { copy(it, target) }
            val dimensions = IntArray(2)
            val bitmap = decode(target, 1024) { width, height ->
                dimensions[0] = width
                dimensions[1] = height
            }
            bitmap.recycle()
            val image = BackgroundImage(target.name, dimensions[0], dimensions[1])
            success = true
            image
        } catch (error: ImageDecoder.DecodeException) {
            throw IOException("无法解码图片，请选择完整的静态图片", error)
        } catch (error: SecurityException) {
            throw IOException("无法访问所选图片，请重新选择", error)
        } finally {
            if (!success) remove(target)
        }
    }

    suspend fun copy(image: BackgroundImage, id: String): BackgroundImage = withContext(Dispatchers.IO) {
        prepareDrafts()
        val source = file(image.id)
        if (!source.isFile) throw IOException("背景图片已丢失，请重新选择图片")
        val target = file(id)
        source.inputStream().use { copy(it, target) }
        image.copy(id = id)
    }

    suspend fun preview(image: BackgroundImage, maxSide: Int): Bitmap =
        withContext(Dispatchers.IO) { decode(image, maxSide) }

    fun decode(image: BackgroundImage, maxSide: Int): Bitmap = decode(file(image.id), maxSide)

    fun exists(image: BackgroundImage) = file(image.id).isFile

    /** 供渲染引擎以文件方式读取背景图。 */
    fun path(image: BackgroundImage): File = file(image.id)

    fun delete(id: String) = remove(file(id))

    fun sweep(prefix: String, keep: Set<String>) {
        directory.listFiles()?.forEach {
            if (it.name.startsWith(prefix) && it.name !in keep) remove(it)
        }
    }

    private fun decode(target: File, maxSide: Int, onDimensions: (Int, Int) -> Unit = { _, _ -> }): Bitmap {
        if (!target.isFile) throw IOException("背景图片已丢失，请重新选择图片")
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(target)) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            require(!info.isAnimated) { "请选择静态图片" }
            require(width in 1..16_384 && height in 1..16_384 && width.toLong() * height <= 64_000_000) {
                "图片尺寸过大，请选择较小的图片"
            }
            onDimensions(width, height)
            val scale = minOf(1f, maxSide.coerceIn(1, 4096).toFloat() / maxOf(width, height),
                kotlin.math.sqrt(9_000_000.0 / (width.toLong() * height)).toFloat())
            decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }
    }

    private suspend fun copy(input: InputStream, target: File) {
        check(directory.isDirectory || directory.mkdirs() || directory.isDirectory) { "无法创建背景图片目录" }
        val partial = File(directory, "${target.name}.partial")
        val scope = currentCoroutineContext()
        try {
            partial.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    scope.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > 32L * 1024 * 1024) throw IOException("图片超过 32 MB，请选择较小的图片")
                    output.write(buffer, 0, count)
                }
            }
            check(!target.exists() && partial.renameTo(target)) { "无法保存背景图片" }
        } finally {
            remove(partial)
        }
    }

    private fun file(id: String): File {
        require(id.matches(Regex("(draft|template|task|project)-[a-f0-9-]+")))
        return File(directory, id)
    }

    private fun remove(file: File) {
        if (!file.delete() && file.exists()) Log.w("BackgroundImageFiles", "Could not remove ${file.name}")
    }
}
