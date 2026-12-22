package com.pockt48.lrc_to_cc_video.data.task

import android.content.ContentResolver
import androidx.core.net.toUri
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class TaskVideoAccess { Readable, Missing, Denied, Unknown }

internal suspend fun checkTaskVideo(resolver: ContentResolver, uri: String): TaskVideoAccess =
    withContext(Dispatchers.IO) {
        try {
            resolver.openFileDescriptor(uri.toUri(), "r")?.use {
                TaskVideoAccess.Readable
            } ?: TaskVideoAccess.Unknown
        } catch (_: FileNotFoundException) {
            TaskVideoAccess.Missing
        } catch (_: SecurityException) {
            TaskVideoAccess.Denied
        } catch (_: IOException) {
            TaskVideoAccess.Unknown
        } catch (_: IllegalArgumentException) {
            TaskVideoAccess.Unknown
        }
    }
