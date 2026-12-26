package com.pockt48.lrc_to_cc_video.data.ai.contract

import com.pockt48.lrc_to_cc_video.domain.model.SpeechCue

internal data class CaptionPage(val version: Int, val nextAfter: Int, val cues: List<SpeechCue>)

internal fun decodeCaptionPage(body: String, jobId: String, after: Int): CaptionPage {
    val obj = AiJson.parseObject(body)
    AiJson.checkKeys(obj, setOf("job_id", "version", "next_after", "cues"))
    val version = AiJson.int(obj, "version")
    val next = AiJson.int(obj, "next_after")
    if (AiJson.string(obj, "job_id") != jobId || version <= 0 ||
        (next != -1 && next !in (after + 1)..99999)
    ) throw AiContractException("字幕任务或游标不一致")
    val items = AiJson.array(obj, "cues")
    if (items.length() == 0) throw AiContractException("字幕为空")
    val cues = List(items.length()) { index ->
        val item = items.optJSONObject(index) ?: throw AiContractException("字幕格式无效")
        AiJson.checkKeys(item, setOf("start_ms", "end_ms", "text"))
        val start = AiJson.long(item, "start_ms")
        val end = AiJson.long(item, "end_ms")
        val text = AiJson.string(item, "text")
        if (start < 0 || end <= start || end > 18_000_000 || text.isBlank() || text.length > 6000) {
            throw AiContractException("字幕时间或文字无效")
        }
        SpeechCue(start, end, text)
    }
    return CaptionPage(version, next, cues)
}
