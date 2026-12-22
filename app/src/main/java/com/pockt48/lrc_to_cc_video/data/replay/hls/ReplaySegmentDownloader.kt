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
 * - 每个分片先写带来源身份（URL 指纹 + media sequence）的 `<index>.<fingerprint>.<seq>.ts.part`，
 *   写完 fsync 并校验长度后原子改名为 `<index>.ts`；身份变化时不会错误续写旧残片。
 * - 已存在的 `<index>.ts` 仅当来源身份、media sequence、长度、SHA-256 与 TS 结构全部通过
 *   [reusableExisting] 校验时复用并计入进度；否则仅删除并重新下载该分片，保留其余已验证分片。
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
        // 仅清理当前任务目录中已不在本次播放列表内的过期分片/残片，不影响其他任务目录。
        val playlistIndexes = playlist.segments.map { it.index }.toSet()
        directory.listFiles { file ->
            file.isFile && (file.name.endsWith(".ts") || file.name.endsWith(".ts.part")) &&
                file.name.substringBefore('.').toIntOrNull() !in playlistIndexes
        }?.forEach { it.delete() }
        // 逐分片做一次复用判定（来源身份 + media sequence + 长度 + SHA-256 + TS 结构），避免重复哈希。
        val reusable = HashMap<Int, Boolean>()
        playlist.segments.forEach { segment ->
            val file = File(directory, "${segment.index}.ts")
            if (file.isFile && file.length() > 0L && reusableExisting(segment, file)) {
                reusable[segment.index] = true
            }
        }
        seedTracker(playlist, tracker, reusable)
        onProgress(tracker.snapshot())
        val semaphore = Semaphore(CONCURRENCY)
        // 用 async + awaitAll 而不是 launch + 共享数组：前者结构上就无法在分片写完前返回，
        // 也不会出现「读到尚未写入的 null」或需要 checkNotNull 兜底的中间态。
        // awaitAll 保持入参顺序，返回值与 segments 的 index 一一对应。
        playlist.segments
            .map { segment ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        fetchSegment(
                            segment = segment,
                            tracker = tracker,
                            onProgress = onProgress,
                            onSegmentReady = onSegmentReady,
                            reused = reusable[segment.index] == true,
                        )
                    }
                }
            }
            .awaitAll()
    }

    /** 仅已确认可复用的分片计入起始进度，续传时进度准确且不会重复计算待重下分片。 */
    private fun seedTracker(
        playlist: ReplayPlaylist,
        tracker: SegmentProgressTracker,
        reusable: Map<Int, Boolean>,
    ) {
        var bytes = 0L
        var durationMs = 0L
        var count = 0
        playlist.segments.forEach { segment ->
            if (reusable[segment.index] == true) {
                val file = File(directory, "${segment.index}.ts")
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
        reused: Boolean,
    ): File {
        val target = File(directory, "${segment.index}.ts")
        if (reused && target.isFile && target.length() > 0L) return target
        if (target.isFile) target.delete()
        val partial = partialFile(segment)
        // 同一 index 下其他来源身份/旧命名方式的残片不得继续续写；只清理当前任务目录内该 index 的残片。
        directory.listFiles { file ->
            file.isFile && file != partial && file.name.startsWith("${segment.index}.") &&
                file.name.endsWith(".ts.part")
        }?.forEach { it.delete() }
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

    /** 残片按来源身份隔离：相同 index 但 URL/media sequence 变化时不会错误续写旧残片。 */
    private fun partialFile(segment: ReplaySegment): File {
        val identity = segment.sourceFingerprint.lowercase().ifEmpty { "nofp" }
        val sequence = segment.mediaSequence?.toString() ?: "na"
        return File(directory, "${segment.index}.$identity.$sequence.ts.part")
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
