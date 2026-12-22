package com.pockt48.lrc_to_cc_video.data.replay.hls

import android.util.Log
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadException
import com.pockt48.lrc_to_cc_video.domain.model.ReplayPlaylist
import com.pockt48.lrc_to_cc_video.domain.model.ReplaySegment
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * HLS 分片下载器。
 *
 * 不变量：
 * - 只接受白名单 host 的分片地址，且必须 HTTPS、443、无凭据。
 * - 每个分片先写 `<index>.ts.part`，写完 fsync 并校验长度后原子改名为 `<index>.ts`；
 *   中途退出只留下可续传的 `.part`。
 * - 已存在的 `<index>.ts` 直接跳过并计入进度，因此进程被杀后重跑不会重复下载。
 * - 有限并发（[CONCURRENCY]）；失败分片按 [MAX_ATTEMPTS] 重试并线性退避。
 * - 任何一个分片最终失败都会取消其余分片并抛错——不做「缺片也继续拼」的静默降级。
 * - 取消会 `Call.cancel()`，阻塞中的网络读写立即返回，而不是等读超时。
 */
internal class ReplaySegmentDownloader(
    private val client: OkHttpClient,
    private val directory: File,
) {
    /**
     * 下载 [playlist] 的全部分片到 [directory]，返回按 index 排序的分片文件。
     *
     * [onProgress] 可能来自多个协程，调用方需自行节流。
     */
    suspend fun download(
        playlist: ReplayPlaylist,
        tracker: SegmentProgressTracker,
        onProgress: (SegmentProgressTracker.Snapshot) -> Unit = {},
        onSegmentReady: suspend (ReplaySegment, File) -> Unit = { _, _ -> },
        reusableExisting: (ReplaySegment, File) -> Boolean = { _, file -> file.isFile && file.length() > 0L },
    ): List<File> = coroutineScope {
        ensureDirectory()
        seedTracker(playlist, tracker)
        onProgress(tracker.snapshot())
        val semaphore = Semaphore(CONCURRENCY)
        // 用 async + awaitAll 而不是 launch + 共享数组：前者结构上就无法在分片写完前返回，
        // 也不会出现「读到尚未写入的 null」或需要 checkNotNull 兜底的中间态。
        // awaitAll 保持入参顺序，返回值与 segments 的 index 一一对应。
        playlist.segments
            .map { segment ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        fetchSegment(segment, tracker, onProgress, onSegmentReady, reusableExisting)
                    }
                }
            }
            .awaitAll()
    }

    /** 已存在的分片计入起始进度，续传时进度不会从 0 重新开始。 */
    private fun seedTracker(playlist: ReplayPlaylist, tracker: SegmentProgressTracker) {
        var bytes = 0L
        var durationMs = 0L
        var count = 0
        playlist.segments.forEach { segment ->
            val file = File(directory, "${segment.index}.ts")
            if (file.isFile && file.length() > 0L) {
                bytes += file.length()
                durationMs += segment.durationMs
                count++
            }
        }
        if (count > 0) tracker.seed(bytes, durationMs, count)
    }

    private suspend fun fetchSegment(
        segment: ReplaySegment,
        tracker: SegmentProgressTracker,
        onProgress: (SegmentProgressTracker.Snapshot) -> Unit,
        onSegmentReady: suspend (ReplaySegment, File) -> Unit,
        reusableExisting: (ReplaySegment, File) -> Boolean,
    ): File {
        val target = File(directory, "${segment.index}.ts")
        if (target.isFile && target.length() > 0L) {
            if (reusableExisting(segment, target)) return target
            // 无权威完整性证据或摘要不一致的旧分片：保守地仅重新下载当前任务该分片。
            target.delete()
        }
        val partial = File(directory, "${segment.index}.ts.part")
        var lastError: Exception? = null
        for (attempt in 1..MAX_ATTEMPTS) {
            coroutineContext.ensureActive()
            try {
                downloadOnce(segment, partial, tracker, onProgress)
                if (partial.length() <= 0L) throw IOException("分片 ${segment.index} 内容为空")
                if (!partial.renameTo(target)) throw IOException("无法保存分片 ${segment.index}")
                onSegmentReady(segment, target)
                tracker.segmentCompleted(segment.durationMs)
                onProgress(tracker.snapshot())
                return target
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastError = error
                Log.w(TAG, "分片 ${segment.index} 第 $attempt 次下载失败：${error.message}")
                if (attempt < MAX_ATTEMPTS) delay(RETRY_BACKOFF_MS * attempt)
            }
        }
        throw ReplayDownloadException(
            "分片 ${segment.index} 下载失败：${lastError?.message ?: "未知错误"}",
            lastError,
        )
    }

    private suspend fun downloadOnce(
        segment: ReplaySegment,
        partial: File,
        tracker: SegmentProgressTracker,
        onProgress: (SegmentProgressTracker.Snapshot) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val url = segment.url.requireAllowedUrl()
        val existing = if (partial.isFile) partial.length() else 0L
        val request = Request.Builder()
            .url(url)
            .apply { if (existing > 0L) header("Range", "bytes=$existing-") }
            .build()
        val call = client.newCall(request)
        val response: Response = try {
            call.awaitResponse()
        } catch (error: IOException) {
            // 续传请求本身失败：保留 `.part`，下次仍可续传。
            throw error
        }
        response.use { result ->
            if (!result.isSuccessful) {
                if (existing > 0L && result.code == 416) {
                    partial.delete()
                    throw IOException("分片 ${segment.index} 续传范围无效，已重置")
                }
                throw IOException("分片 ${segment.index} 下载失败（HTTP ${result.code}）")
            }
            val append = existing > 0L && result.code == 206
            if (existing > 0L && !append) {
                // 服务端不支持 Range：丢掉半截文件从头下载，避免拼出损坏分片。
                partial.delete()
            }
            val body = result.body ?: throw IOException("分片 ${segment.index} 响应为空")
            val sink = FileOutputStream(partial, append)
            try {
                sink.use { output ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    body.byteStream().use { source ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = source.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            tracker.addBytes(read.toLong())
                            onProgress(tracker.snapshot())
                        }
                    }
                    output.fd.sync()
                }
            } catch (error: Throwable) {
                runCatching { partial.delete() }
                throw error
            }
        }
    }

    private fun ensureDirectory() {
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("无法创建回放下载目录")
        }
    }

    private fun String.requireAllowedUrl(): okhttp3.HttpUrl {
        val url = toHttpUrlOrNull() ?: throw ReplayDownloadException("回放分片地址无效：$this")
        if (!url.isHttps || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty()) {
            throw ReplayDownloadException("回放分片地址不安全：$this")
        }
        if (url.host !in ALLOWED_HOSTS) throw ReplayDownloadException("回放分片来自未授权的域名：${url.host}")
        return url
    }

    private companion object {
        const val TAG = "ReplaySegments"

        /** 并发分片数：兼顾吞吐与 CDN 限流。 */
        const val CONCURRENCY = 3
        const val MAX_ATTEMPTS = 3
        const val RETRY_BACKOFF_MS = 800L
        const val BUFFER_BYTES = 64 * 1024

        /** 回放媒体 host 白名单，与 §2.1 实测及 [com.pockt48.lrc_to_cc_video.data.lrc.Pocket48Replay] 一致。 */
        val ALLOWED_HOSTS = setOf("idol-vod.48.cn")
    }
}
