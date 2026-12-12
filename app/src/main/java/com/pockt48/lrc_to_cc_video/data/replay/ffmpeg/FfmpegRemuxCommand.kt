package com.pockt48.lrc_to_cc_video.data.replay.ffmpeg

import java.io.File

/**
 * 组装 remux 的 FFmpeg 参数数组。
 *
 * 使用参数数组而不是命令行字符串：FFmpegKit 的 `executeWithArguments` 会把数组直接传给
 * `main`，路径中的空格、中文和特殊字符不会被二次解释，也不需要做转义。
 *
 * 参数取舍：
 * - `-map 0:v:0` / `-map 0:a:0?`：只取第一条视频轨与可选的第一条音频轨；`?` 让无音轨回放
 *   不会因为 `-map` 失败。
 * - `-c copy`：完全不做解码/编码，画质与音频质量原样保留。
 * - `-movflags +faststart`：把 moov 移到文件头，便于剪映等外部工具和流式播放立即读出索引；
 *   代价是封装结束后要重写一遍文件，耗时约为一次全文件复制。
 * - 不指定 `-copyts`：由 mp4 muxer 的默认时间戳归零行为处理非零起点。
 * - 不引入任何 GPL 编码器（本命令不含编码参数）。
 */
internal object FfmpegRemuxCommand {
    fun build(source: File, output: File): List<String> = listOf(
        "-hide_banner",
        "-nostdin",
        "-y",
        "-i",
        source.absolutePath,
        "-map",
        "0:v:0",
        "-map",
        "0:a:0?",
        "-c",
        "copy",
        "-movflags",
        "+faststart",
        "-f",
        "mp4",
        output.absolutePath,
    )
}
