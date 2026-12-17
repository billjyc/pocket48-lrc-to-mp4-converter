package com.pockt48.lrc_to_cc_video.domain.ai.repository

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionProgress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiExtractedAudio
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import java.io.File

/** 本地音轨提取契约：读取已登记 VideoAsset 的压缩 AAC 音轨并无重编码封装为 M4A。 */
internal interface AiAudioExtractor {
    suspend fun extract(
        asset: VideoAsset,
        targetFile: File,
        onProgress: (AiAudioExtractionProgress) -> Unit = {},
    ): AiExtractedAudio
}
