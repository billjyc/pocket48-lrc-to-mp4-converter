package com.pockt48.lrc_to_cc_video.domain.repository

internal data class RecentImport(
    val name: String,
    val source: CommentSource,
    val customName: String? = null,
    /** 最后一次真实编辑项目配置的时间；旧版本写入的记录没有该字段时为 null。 */
    val lastEditedAt: Long? = null,
    /** 最后一次保存时的画面比例，用于首页副标题；旧记录或未设置时为 null。 */
    val aspectLabel: String? = null,
    /** 口袋48回放的真实标题；无可用信息时为 null，回退到 [name]。 */
    val title: String? = null,
    /** 口袋48回放的主播名称；仅用于首页副标题，不参与命名。 */
    val streamerName: String? = null,
    /** 直播开始时间（毫秒）；仅用于首页展示，不参与弹幕时间轴。 */
    val startedAtMs: Long? = null,
    /** 稳定项目 ID；重复打开最近项目或定位 AI 任务对应项目时复用，旧记录缺省为 null。 */
    val projectId: String? = null,
) {
    val displayName get() = customName ?: title?.takeIf(String::isNotBlank) ?: name
}

internal interface RecentImports {
    suspend fun list(): List<RecentImport>

    /** 登记导入来源；已存在的来源保持原顺序与最后编辑时间，单纯打开不算编辑。 */
    suspend fun remember(entry: RecentImport, editedAt: Long): List<RecentImport>

    /** 项目配置真实写盘后刷新最后编辑时间；同一项目的连续编辑按间隔合并。 */
    suspend fun touch(source: CommentSource, editedAt: Long, aspectLabel: String? = null): List<RecentImport>

    suspend fun rename(source: CommentSource, name: String): List<RecentImport>
    suspend fun remove(source: CommentSource): List<RecentImport>
}

/** 最近项目的排序与合并规则，供存储实现和单元测试共用。 */
internal object RecentImportRules {
    const val Limit = 5

    /** 同一项目在该间隔内的连续编辑只记录一次，避免拖动滑块的中间事件频繁写盘。 */
    const val EditIntervalMs = 60_000L

    /** 最后编辑时间倒序；缺少时间戳的旧记录按原有顺序排在后面。 */
    fun ordered(entries: List<RecentImport>): List<RecentImport> =
        entries.sortedWith(compareByDescending<RecentImport> { it.lastEditedAt ?: Long.MIN_VALUE })

    fun remember(entries: List<RecentImport>, entry: RecentImport, editedAt: Long): List<RecentImport> =
        if (entries.any { it.source == entry.source }) {
            // 旧记录缺少稳定项目 ID 时补写；其余字段与顺序保持不变，打开项目不算编辑。
            if (entry.projectId == null) entries else {
                val index = entries.indexOfFirst { it.source == entry.source }
                if (index < 0 || entries[index].projectId == entry.projectId) entries
                else entries.mapIndexed { i, item ->
                    if (i == index) item.copy(projectId = entry.projectId) else item
                }
            }
        } else {
            (listOf(entry.copy(lastEditedAt = editedAt)) + entries).let(::retainProjects)
        }

    private fun retainProjects(entries: List<RecentImport>): List<RecentImport> =
        entries.filterIndexed { index, entry -> index < Limit || entry.projectId != null }

    fun touch(
        entries: List<RecentImport>,
        source: CommentSource,
        editedAt: Long,
        aspectLabel: String? = null,
    ): List<RecentImport> {
        val entry = entries.firstOrNull { it.source == source } ?: return entries
        val last = entry.lastEditedAt
        val merged = last != null && editedAt >= last && editedAt - last < EditIntervalMs
        if (merged && aspectLabel == entry.aspectLabel) return entries
        // 间隔内只换了比例时不推进编辑时间，避免把纯展示变更当成一次编辑。
        val updated = entry.copy(
            lastEditedAt = if (merged) last else editedAt,
            aspectLabel = aspectLabel ?: entry.aspectLabel,
        )
        return (listOf(updated) + entries.filterNot { it.source == source }).let(::retainProjects)
    }
}
