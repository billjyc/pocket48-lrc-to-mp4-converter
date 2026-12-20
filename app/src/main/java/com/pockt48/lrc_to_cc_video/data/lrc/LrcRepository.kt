package com.pockt48.lrc_to_cc_video.data.lrc

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.pockt48.lrc_to_cc_video.domain.repository.CommentRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.ImportProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Named
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class LrcRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val network: LrcSource,
    @param:Named("cpu") private val cpuDispatcher: CoroutineDispatcher,
) : CommentRepository {
    override suspend fun load(source: CommentSource, onProgress: (ImportProgress) -> Unit): ImportedComments {
        val (name, text) = when (source) {
            is CommentSource.Link -> "直播回放" to network.fetch(source.address) { onProgress(ImportProgress.Reading(it)) }
            is CommentSource.File -> readFile(Uri.parse(source.uri))
            is CommentSource.VideoProject -> error("本地视频项目必须从草稿打开")
        }
        onProgress(ImportProgress.Parsing)
        val document = withContext(cpuDispatcher) { Lrc.parse(text) { ensureActive() } }
        return ImportedComments(name, document, text)
    }

    private suspend fun readFile(uri: Uri): Pair<String, String> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "本地文件"
        val input = requireNotNull(resolver.openInputStream(uri)) { "无法打开所选文件" }
        name to Lrc.readText(input) { ensureActive() }
    }
}
