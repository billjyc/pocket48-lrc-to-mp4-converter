package com.pockt48.lrc_to_cc_video.ui.gallery

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface VideoDetails {
    data object Loading : VideoDetails
    data object Missing : VideoDetails
    data object Unavailable : VideoDetails
    data class Ready(val video: GalleryVideo) : VideoDetails
}

internal data class ResultUiState(val uri: String = "", val details: VideoDetails = VideoDetails.Loading)

internal enum class HistoryError { Refresh, Missing, Delete, Rename }

internal data class HistoryUiState(
    val loading: Boolean = true,
    val videos: List<GalleryVideo> = emptyList(),
    val deletingUri: String? = null,
    val error: HistoryError? = null,
)

@HiltViewModel
internal class GalleryViewModel @Inject constructor(private val gallery: GalleryVideos) : ViewModel() {
    private val resultState = MutableStateFlow(ResultUiState())
    val result = resultState.asStateFlow()
    private var detailLoad: Job? = null

    suspend fun observeResult(uri: String) {
        try {
            gallery.changes.collect { load(uri) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("GalleryViewModel", "Could not observe changes to the exported video", error)
            load(uri)
        }
    }

    fun load(uri: String) {
        detailLoad?.cancel()
        if (resultState.value.uri != uri) resultState.value = ResultUiState(uri)
        detailLoad = viewModelScope.launch {
            val details = try {
                gallery.find(uri)?.let(VideoDetails::Ready) ?: VideoDetails.Missing
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("GalleryViewModel", "Could not read exported video", error)
                VideoDetails.Unavailable
            }
            resultState.value = ResultUiState(uri, details)
        }
    }

    private val historyState = MutableStateFlow(HistoryUiState())
    val history = historyState.asStateFlow()
    private var historyLoad: Job? = null

    suspend fun observeHistory() {
        try {
            gallery.changes.collect { refreshHistory() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("GalleryViewModel", "Could not subscribe to gallery changes", error)
            historyState.update { it.copy(loading = false, error = HistoryError.Refresh) }
        }
    }

    fun refreshHistory() {
        historyLoad?.cancel()
        historyLoad = viewModelScope.launch {
            try {
                val videos = gallery.list()
                historyState.update { it.copy(loading = false, videos = videos,
                    error = it.error.takeUnless { error -> error == HistoryError.Refresh }) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("GalleryViewModel", "Could not read export history", error)
                historyState.update { it.copy(loading = false, error = HistoryError.Refresh) }
            }
        }
    }

    fun removeVideo(uri: String, deleteFile: Boolean) {
        if (historyState.value.deletingUri != null) return
        historyState.update { it.copy(deletingUri = uri, error = null) }
        viewModelScope.launch {
            try {
                val removed = if (deleteFile) gallery.delete(uri) else {
                    gallery.hide(uri)
                    true
                }
                historyState.update { current ->
                    current.copy(videos = current.videos.filterNot { it.uri == uri },
                        error = if (removed) null else HistoryError.Missing)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("GalleryViewModel", "Could not delete exported video", error)
                historyState.update { it.copy(error = HistoryError.Delete) }
            } finally {
                historyState.update { it.copy(deletingUri = null) }
                refreshHistory()
            }
        }
    }

    fun rename(video: GalleryVideo, displayName: String) {
        viewModelScope.launch {
            try {
                gallery.rename(video, displayName)
                refreshHistory()
                if (resultState.value.uri == video.uri) load(video.uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("GalleryViewModel", "Could not rename the work", error)
                historyState.update { it.copy(error = HistoryError.Rename) }
            }
        }
    }

    suspend fun clearThumbnails() = gallery.clearThumbnails()

    suspend fun thumbnail(video: GalleryVideo): ByteArray? = try {
        gallery.thumbnail(video)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.w("GalleryViewModel", "Could not load exported video thumbnail", error)
        null
    }
}
