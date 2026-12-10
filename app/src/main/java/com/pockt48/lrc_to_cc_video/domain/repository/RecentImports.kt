package com.pockt48.lrc_to_cc_video.domain.repository

internal data class RecentImport(val name: String, val source: CommentSource, val customName: String? = null) {
    val displayName get() = customName ?: name
}

internal interface RecentImports {
    suspend fun list(): List<RecentImport>
    suspend fun remember(entry: RecentImport): List<RecentImport>
    suspend fun rename(source: CommentSource, name: String): List<RecentImport>
    suspend fun remove(source: CommentSource): List<RecentImport>
}
