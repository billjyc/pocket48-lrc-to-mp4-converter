package com.pockt48.lrc_to_cc_video.domain.ai

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuSnapshot
import com.pockt48.lrc_to_cc_video.domain.model.Comment

/**
 * 把当前项目的留言转换为 AI 分析可提交的不可变弹幕快照。
 *
 * 留言保留 LRC 原始时间与顺序，`offsetMs` 取项目时间偏移，由 [AiDanmakuRules.calibrate]
 * 在原片绝对毫秒时间上统一应用一次偏移，避免与编辑器时间线重复偏移。
 */
internal fun buildProjectDanmakuSnapshot(comments: List<Comment>, offsetMs: Int): AiDanmakuSnapshot =
    AiDanmakuSnapshot(
        label = "本项目弹幕（${comments.size} 条）",
        danmaku = AiDanmaku.Inline(
            offsetMs = offsetMs.toLong(),
            items = comments.mapIndexed { index, comment ->
                AiDanmakuItem(
                    id = "c$index",
                    timeMs = comment.timeMs,
                    nickname = comment.nickname,
                    text = comment.message,
                )
            },
        ),
    )
