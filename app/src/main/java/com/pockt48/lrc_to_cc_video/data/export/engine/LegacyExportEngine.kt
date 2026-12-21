package com.pockt48.lrc_to_cc_video.data.export.engine

import com.pockt48.lrc_to_cc_video.data.export.ExportEncoderCapture
import com.pockt48.lrc_to_cc_video.data.export.ExportEncoderControl
import com.pockt48.lrc_to_cc_video.data.export.Mp4Exporter
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import java.io.File
import javax.inject.Inject

/**
 * 现有自研管线，行为与 Phase 9 完全一致。
 *
 * 集中修复 #19：复用 [Mp4Exporter] 已创建的 [android.media.MediaCodec] 实例捕获实际编码器名，
 * 并绑定当前任务 ID；路径 A 额外限定已验证编码器，路径 B 只记录实际身份。
 */
internal open class LegacyExportEngine @Inject constructor() : ExportEngine {
    override suspend fun encode(
        file: File,
        plan: ExportPlan,
        images: BackgroundImageFiles?,
        encoderControl: ExportEncoderControl,
        onProgress: (Int) -> Unit,
    ): ExportEncoderCapture {
        val actualCodecName = Mp4Exporter.encode(
            file,
            plan,
            images,
            encoderControl.expectedCodecName,
            onProgress,
            foregroundGate = encoderControl.foregroundGate,
        )
        return ExportEncoderCapture(
            taskId = encoderControl.taskId,
            requestedCodecName = encoderControl.expectedCodecName,
            capturedVideoCodecName = actualCodecName,
            capturedAudioCodecName = null,
            captureSource = CAPTURE_SOURCE,
        )
    }

    private companion object {
        const val CAPTURE_SOURCE = "legacy MediaCodec instance getName() in Mp4Exporter"
    }
}
