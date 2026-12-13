package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 首页项目行副标题，形如「今天 14:26 · 16:9」。
 * 时间缺失的旧记录只显示比例，两者都没有时返回 null 由调用方回退。
 */
internal object ProjectMetaText {
    fun subtitle(lastEditedAt: Long?, aspectLabel: String?, now: Long): String? {
        val parts = listOfNotNull(lastEditedAt?.let { timeLabel(it, now) }, aspectLabel)
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** 最近项目副标题：优先主播名与直播日期，缺省回退到「编辑时间 · 比例」。 */
    fun entrySubtitle(entry: RecentImport, now: Long): String? {
        val parts = listOfNotNull(
            entry.streamerName?.takeIf(String::isNotBlank),
            entry.startedAtMs?.let { dateLabel(it) },
            entry.aspectLabel,
        )
        if (parts.isNotEmpty()) return parts.joinToString(" · ")
        return subtitle(entry.lastEditedAt, entry.aspectLabel, now)
    }

    private fun dateLabel(at: Long): String =
        SimpleDateFormat("MM-dd", Locale.getDefault()).format(Date(at))

    private fun timeLabel(at: Long, now: Long): String {
        val clock = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))
        return when {
            sameDay(at, now) -> "今天 $clock"
            sameDay(at, yesterdayOf(now)) -> "昨天 $clock"
            else -> "${SimpleDateFormat("MM-dd", Locale.getDefault()).format(Date(at))} $clock"
        }
    }

    private fun sameDay(first: Long, second: Long): Boolean {
        val left = Calendar.getInstance().apply { timeInMillis = first }
        val right = Calendar.getInstance().apply { timeInMillis = second }
        return left.get(Calendar.YEAR) == right.get(Calendar.YEAR) &&
            left.get(Calendar.DAY_OF_YEAR) == right.get(Calendar.DAY_OF_YEAR)
    }

    private fun yesterdayOf(now: Long): Long = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, -1)
    }.timeInMillis
}
