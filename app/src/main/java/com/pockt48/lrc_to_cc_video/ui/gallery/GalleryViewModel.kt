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
import kotlinx.coroutines.launch

internal sealed interface VideoDetails {
    data object Loading : VideoDetails
    data object Missing : VideoDetails
    data object Unavailable : VideoDetails
    data class Ready(val video: GalleryVideo) : VideoDetails
}

internal data class ResultUiState(val uri: String = "", val details: VideoDetails = VideoDetails.Loading)

@HiltViewModel
internal class GalleryViewModel @Inject constructor(private val gallery: GalleryVideos) : ViewModel() {
    private val resultState = MutableStateFlow(ResultUiState())
    val result = resultState.asStateFlow()
    private var detailLoad: Job? = null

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
}
