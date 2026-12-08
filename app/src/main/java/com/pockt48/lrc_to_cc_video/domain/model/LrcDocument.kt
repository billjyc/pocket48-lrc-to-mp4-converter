package com.pockt48.lrc_to_cc_video.domain.model

internal data class Comment(val timeMs: Long, val nickname: String, val message: String)
internal data class LineError(val line: Int, val reason: String)
internal data class LrcDocument(val comments: List<Comment>, val errors: List<LineError>)
