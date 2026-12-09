package com.pockt48.lrc_to_cc_video.ui.gallery

import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GalleryViewModelTest {
    @Test
    fun resultBecomesUnavailableAfterFileIsRemoved() = exercise { model, gallery ->
        model.load(video.uri)
        advanceUntilIdle()
        assertEquals(VideoDetails.Ready(video), model.result.value.details)

        gallery.delete(video.uri)
        model.load(video.uri)
        advanceUntilIdle()
        assertEquals(VideoDetails.Missing, model.result.value.details)
    }

    @Test
    fun hidingAnEntryLeavesThePublishedVideoAvailable() = exercise { model, _ ->
        model.refreshHistory()
        advanceUntilIdle()
        assertEquals(listOf(video), model.history.value.videos)

        model.removeVideo(video.uri, deleteFile = false)
        advanceUntilIdle()
        assertTrue(model.history.value.videos.isEmpty())

        model.load(video.uri)
        advanceUntilIdle()
        assertEquals(VideoDetails.Ready(video), model.result.value.details)
    }

    private fun exercise(test: suspend TestScope.(GalleryViewModel, FakeGallery) -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val gallery = FakeGallery()
        val model = GalleryViewModel(gallery)
        try {
            test(model, gallery)
        } finally {
            model.viewModelScope.cancel()
            advanceUntilIdle()
            Dispatchers.resetMain()
        }
    }

    private class FakeGallery : GalleryVideos {
        override val changes = flowOf(Unit)
        private var published = true
        private var hidden = false
        override suspend fun list() = if (published && !hidden) listOf(video) else emptyList()
        override suspend fun find(uri: String) = video.takeIf { published && it.uri == uri }
        override suspend fun rename(video: GalleryVideo, displayName: String) = Unit
        override suspend fun clearThumbnails() = Unit
        override suspend fun thumbnail(video: GalleryVideo): ByteArray? = null
        override suspend fun delete(uri: String): Boolean = published.also { published = false }
        override suspend fun hide(uri: String) { hidden = true }
    }

    private companion object {
        val video = GalleryVideo("content://media/test", "video.mp4", 5_000, 1024, 1280, 480, "Movies/直播弹幕", 0)
    }
}
