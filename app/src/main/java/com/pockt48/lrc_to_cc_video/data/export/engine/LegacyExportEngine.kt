package com.pockt48.lrc_to_cc_video.data.export.engine

import com.pockt48.lrc_to_cc_video.data.export.ExportEncoderCapture
import com.pockt48.lrc_to_cc_video.data.export.ExportEncoderControl
import com.pockt48.lrc_to_cc_video.data.export.Mp4Exporter
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import java.io.File
import javax.inject.Inject

/** 现有自研管线，行为与 Phase 9 完全一致；本引擎不自带 Media3 编码器捕获。 */
internal class LegacyExportEngine @Inject constructor() : ExportEngine {
    override suspend fun encode(
        file: File,
        plan: ExportPlan,
        images: BackgroundImageFiles?,
        encoderControl: ExportEncoderControl,
        onProgress: (Int) -> Unit,
    ): ExportEncoderCapture {
        Mp4Exporter.encode(file, plan, images, onProgress)
        // 自研 MediaCodec 管线不暴露 Media3 Codec.getName()，实际编码器身份按“未捕获”如实记录。
        // 路径 A（已验证编码器核验）在 Legacy 引擎下会因此 Fail Closed，不会错误放行。
        return ExportEncoderCapture(
            taskId = encoderControl.taskId,
            requestedCodecName = encoderControl.expectedCodecName,
            capturedVideoCodecName = null,
            capturedAudioCodecName = null,
            captureSource = "legacy MediaCodec (no Codec.getName() capture)",
        )
    }
}
