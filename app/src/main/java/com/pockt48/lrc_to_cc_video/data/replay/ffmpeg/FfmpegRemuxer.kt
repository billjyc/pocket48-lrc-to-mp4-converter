package com.pockt48.lrc_to_cc_video.data.replay.ffmpeg

import android.media.MediaFormat
import android.os.StatFs
import android.util.Log
import com.pockt48.lrc_to_cc_video.data.replay.Mp4Probe
import com.pockt48.lrc_to_cc_video.domain.model.RemuxException
import com.pockt48.lrc_to_cc_video.domain.model.RemuxProgress
import com.pockt48.lrc_to_cc_video.domain.model.RemuxResult
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayRemuxer
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Phase 10.2 生产 remux：本地 MPEG-TS → 标准可 seek MP4，FFmpeg stream copy，不重编码。
 *
 * 流程与不变量：
 * 1. 校验源文件、目标目录与磁盘余量（需要约一份源文件的空间）。
 * 2. 用 [Mp4Probe] 读容器信息，拒绝本阶段不支持的编码（只接受 H.264 + AAC）。
 * 3. FFmpeg 写入 `*.partial`，期间上报真实进度，协程取消即中断 FFmpeg。
 * 4. 输出必须通过 [Mp4Probe.verify] 的轨道/帧数/时长校验，才允许改名发布。
 * 5. 任何失败或取消都删除 `*.partial`，不产生「看起来像成品」的半成品。
 *
 * 不负责下载：HLS 分片下载、断点续传与拼接属于下载层，remux 只接受已拼接好的本地文件。
 */
@Singleton
internal class FfmpegRemuxer @Inject constructor(
    private val engine: FfmpegEngine,
    private val probe: Mp4Probe,
) : ReplayRemuxer {

    override val engineName: String = ENGINE_NAME

    override suspend fun remux(
        source: File,
        target: File,
        onProgress: (RemuxProgress) -> Unit,
    ): RemuxResult = withContext(Dispatchers.IO) {
        if (!source.isFile || source.length() <= 0L) {
            throw RemuxException("remux 源文件不存在或为空：${source.name}")
        }
        val parent = requireTargetDirectory(target)
        val partial = File(parent, "${target.name}$PARTIAL_SUFFIX")
        deleteQuietly(partial)
        ensureFreeSpace(parent, source.length())

        onProgress(RemuxProgress.Probing)
        val sourceDescription = probe.describe(source)
        requireSupported(sourceDescription.videoMime, sourceDescription.audioMime)

        val startedAt = System.nanoTime()
        var lastReportedUs = 0L
        onProgress(RemuxProgress.Remuxing(0L, sourceDescription.durationUs))
        try {
            val outcome = engine.execute(
                arguments = FfmpegRemuxCommand.build(source, partial),
                onProgress = { processedUs ->
                    coroutineContext.ensureActive()
                    if (processedUs > lastReportedUs) {
                        lastReportedUs = processedUs
                        onProgress(RemuxProgress.Remuxing(processedUs, sourceDescription.durationUs))
                    }
                },
            )
            if (!outcome.succeeded) {
                throw RemuxException(
                    "FFmpeg remux 失败（returnCode=${outcome.returnCodeValue}）：" +
                        outcome.tailLogs.takeLast(FAILURE_LOG_LINES).joinToString(" | "),
                )
            }

            onProgress(RemuxProgress.Verifying)
            val tracks = probe.verify(
                output = partial,
                source = sourceDescription,
                expectedVideoSamples = outcome.reportedVideoFrames,
                expectedDurationUs = outcome.reportedMediaDurationUs,
            )
            publish(partial, target)
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
            Log.i(
                TAG,
                "remux 完成：${source.name} → ${target.name} " +
                    "输入 ${source.length()} 字节，输出 ${target.length()} 字节，" +
                    "总耗时 ${elapsedMs}ms（FFmpeg 执行 ${outcome.elapsedMs}ms，其余为完整性校验），" +
                    "轨道 ${tracks.joinToString { "${it.mime}:${it.sampleCount}" }}",
            )
            RemuxResult(
                output = target,
                durationUs = tracks.first { it.mime.startsWith("video/") }.durationUs,
                outputBytes = target.length(),
                elapsedMs = elapsedMs,
                tracks = tracks,
            )
        } catch (error: Throwable) {
            Log.e(TAG, "remux 中断：${error::class.java.simpleName}: ${error.message}")
            deleteQuietly(partial)
            throw error
        }
    }

    private fun requireTargetDirectory(target: File): File {
        val parent = target.absoluteFile.parentFile
            ?: throw RemuxException("remux 输出路径无效：${target.name}")
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("无法创建 remux 输出目录：${parent.path}")
        }
        return parent
    }

    /** 磁盘预检：remux 期间源文件与输出文件同时存在，另留 [FREE_SPACE_MARGIN_BYTES] 余量。 */
    private fun ensureFreeSpace(parent: File, sourceBytes: Long) {
        val required = sourceBytes + FREE_SPACE_MARGIN_BYTES
        val available = runCatching { StatFs(parent.absolutePath).availableBytes }.getOrNull() ?: return
        if (available < required) {
            throw RemuxException(
                "磁盘空间不足：需要约 ${required / MEBIBYTE}MB，可用 ${available / MEBIBYTE}MB",
            )
        }
    }

    /** 本阶段只做「原样搬运」，因此只接受已经在 Android 与剪映上确认可用的编码组合。 */
    private fun requireSupported(videoMime: String, audioMime: String?) {
        if (videoMime != MediaFormat.MIMETYPE_VIDEO_AVC) {
            throw RemuxException("暂不支持该视频编码：$videoMime")
        }
        if (audioMime != null && audioMime != MediaFormat.MIMETYPE_AUDIO_AAC) {
            throw RemuxException("暂不支持该音频编码：$audioMime")
        }
    }

    /** 校验通过后原子发布；旧产物存在时先删除，避免改名失败留下两份。 */
    private fun publish(partial: File, target: File) {
        if (target.exists() && !target.delete()) {
            throw RemuxException("无法覆盖旧的 remux 产物：${target.name}")
        }
        if (!partial.renameTo(target)) {
            throw RemuxException("无法发布 remux 产物：${target.name}")
        }
    }

    private fun deleteQuietly(file: File) {
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "临时文件清理失败：${file.name}")
        }
    }

    private companion object {
        const val TAG = "FfmpegRemuxer"
        const val ENGINE_NAME = "ffmpeg-stream-copy"
        const val PARTIAL_SUFFIX = ".partial"
        const val FREE_SPACE_MARGIN_BYTES = 64L * 1024 * 1024
        const val MEBIBYTE = 1024L * 1024
        const val FAILURE_LOG_LINES = 6
    }
}
