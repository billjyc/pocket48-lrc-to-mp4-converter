package com.pockt48.lrc_to_cc_video.domain.model

/**
 * 从口袋48 分享文案中取出直播链接：整段文案直接粘贴时也能导入。
 * 只负责定位链接，链接是否属于可解析的直播回放仍由后续校验判断。
 */
internal object SharedLink {
    private val liveId = Regex("[0-9]{6,30}")
    private val urlPattern = Regex("""https?://\S+""")

    /** 之后紧跟中文标点或空白时，去掉不属于链接的尾部字符。 */
    private const val Trailing = "，。、；：！？）)】」》…,;:!?"

    fun urlIn(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        if (liveId.matches(trimmed)) {
            return "https://h5.48.cn/2019appshare/memberLiveShare/?id=$trimmed"
        }
        val match = urlPattern.find(trimmed)?.value ?: return null
        // 链接本身是 ASCII；遇到分享文案里的中文正文即视为链接结束。
        val url = match.takeWhile { it.code <= 0x7F }.trimEnd { it in Trailing }
        return url.takeIf { it.length > "https://".length }
    }

    /** 从已规范化的直播回放分享链接中提取 liveId，用于校验 AI 任务与原片来源一致。 */
    fun liveIdInUrl(url: String): String? = liveId.find(url)?.value
}
