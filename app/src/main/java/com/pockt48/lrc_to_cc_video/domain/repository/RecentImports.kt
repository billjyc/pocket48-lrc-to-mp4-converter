package com.pockt48.lrc_to_cc_video.domain.repository

internal data class RecentImport(val name: String, val source: CommentSource)

internal interface RecentImports {
    suspend fun list(): List<RecentImport>
    suspend fun remember(entry: RecentImport): List<RecentImport>
}
