package com.pockt48.lrc_to_cc_video.data.replay

import com.pockt48.lrc_to_cc_video.domain.model.ReplaySegment
import java.io.File

/**
 * 断点续传复用判定：只有索引、当前播放列表来源身份（URL 指纹 + media sequence）、
 * 长度、SHA-256 与 TS 结构全部确认一致时才允许复用已有分片。
 * 任何一项无法确认都返回 false，由调用方仅重新下载当前分片并生成新的权威证明。
 */
internal object ReplaySegmentReuse {
    fun canReuse(
        file: File,
        segment: ReplaySegment,
        proof: ReplaySegmentProof?,
    ): Boolean {
        if (proof == null) return false
        if (proof.index != segment.index) return false
        if (!ReplaySegmentIdentity.matchesSource(proof, segment)) return false
        return ReplaySegmentInspector.matchesProof(file, proof)
    }
}
