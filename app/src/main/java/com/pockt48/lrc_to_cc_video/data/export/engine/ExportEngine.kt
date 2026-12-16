package com.pockt48.lrc_to_cc_video.data.export.engine

import com.pockt48.lrc_to_cc_video.data.export.ExportEncoderCapture
import com.pockt48.lrc_to_cc_video.data.export.ExportEncoderControl
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import java.io.File

/**
 * 导出管线中「渲染 + 编码 + 封装」的可切换实现。
 * 调用方只依赖本接口；Media3 相关类型不得越过此边界。
 */
internal interface ExportEngine {
    /**
     * 将 [plan] 渲染并编码为 [file]。
     * 实现必须响应协程取消并删除未完成的输出文件。
     *
     * [encoderControl] 携带本任务编码器控制（路径 A 限定已验证编码器 / 路径 B 只记录），
     * 返回实际捕获的编码器身份（无法捕获的实现返回空捕获）。
     */
    suspend fun encode(
        file: File,
        plan: ExportPlan,
        images: BackgroundImageFiles?,
        encoderControl: ExportEncoderControl = ExportEncoderControl(taskId = "", expectedCodecName = null),
        onProgress: (Int) -> Unit,
    ): ExportEncoderCapture
}
