package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.CustomTemplates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CustomTemplateViewModelTest {
    @Test
    fun saveAsNewKeepsTheOriginalTemplateAndEditsTheCopyAfterwards() = exercise { model, repository ->
        model.onEvent(CustomTemplateEvent.Refresh)
        advanceUntilIdle()
        model.onEvent(CustomTemplateEvent.Open(ORIGINAL_ID, use = false))
        advanceUntilIdle()
        model.onEvent(CustomTemplateEvent.RegionChanged(NormalizedRect(0.1f, 0.1f, 0.5f, 0.5f)))
        model.onEvent(CustomTemplateEvent.Save("副本", asNew = true))
        advanceUntilIdle()

        assertEquals(listOf<String?>(null), repository.savedIds)
        val original = repository.templates.single { it.id == ORIGINAL_ID }
        assertEquals("原模板", original.name)
        assertEquals(NormalizedRect.Default, original.background.region)
        val copy = repository.templates.single { it.id != ORIGINAL_ID }
        assertEquals("副本", copy.name)
        assertEquals(copy.id, model.uiState.value.editingId)

        // 另存后再次普通保存写回副本，不再覆盖原模板。
        model.onEvent(CustomTemplateEvent.Save("副本2"))
        advanceUntilIdle()
        assertEquals(listOf(null, copy.id), repository.savedIds)
        assertEquals("原模板", repository.templates.single { it.id == ORIGINAL_ID }.name)
    }

    @Test
    fun saveAndSaveAsReopenPersistedConfigurations() = exercise { model, _ ->
        model.onEvent(CustomTemplateEvent.Refresh)
        advanceUntilIdle()
        model.onEvent(CustomTemplateEvent.Open(ORIGINAL_ID, use = false))
        advanceUntilIdle()
        val editedRegion = NormalizedRect(0.2f, 0.25f, 0.7f, 0.75f)
        model.onEvent(CustomTemplateEvent.RegionChanged(editedRegion))
        model.onEvent(CustomTemplateEvent.TimingChanged("1.5", "9"))
        advanceUntilIdle()
        model.onEvent(CustomTemplateEvent.Save("保存后"))
        advanceUntilIdle()

        // 重新打开原模板：保存的选区与时间仍在。
        model.onEvent(CustomTemplateEvent.Refresh)
        advanceUntilIdle()
        model.onEvent(CustomTemplateEvent.Open(ORIGINAL_ID, use = false))
        advanceUntilIdle()
        val reopened = model.uiState.value
        assertEquals("保存后", reopened.background?.name)
        assertEquals(editedRegion, reopened.background?.region)
        assertEquals(1_500, reopened.style.offsetMs)
        assertEquals(9_000, reopened.style.durationMs)

        // 修改后另存为：原模板不变，副本保存新的配置。
        val copyRegion = NormalizedRect(0.05f, 0.05f, 0.45f, 0.45f)
        model.onEvent(CustomTemplateEvent.RegionChanged(copyRegion))
        model.onEvent(CustomTemplateEvent.TimingChanged("0.5", "12"))
        advanceUntilIdle()
        model.onEvent(CustomTemplateEvent.Save("副本", asNew = true))
        advanceUntilIdle()
        val copyId = checkNotNull(model.uiState.value.editingId)
        assertNotEquals(ORIGINAL_ID, copyId)

        model.onEvent(CustomTemplateEvent.Refresh)
        advanceUntilIdle()
        model.onEvent(CustomTemplateEvent.Open(ORIGINAL_ID, use = false))
        advanceUntilIdle()
        val originalReopened = model.uiState.value
        assertEquals("保存后", originalReopened.background?.name)
        assertEquals(editedRegion, originalReopened.background?.region)
        assertEquals(1_500, originalReopened.style.offsetMs)
        assertEquals(9_000, originalReopened.style.durationMs)

        model.onEvent(CustomTemplateEvent.Open(copyId, use = false))
        advanceUntilIdle()
        val copyReopened = model.uiState.value
        assertEquals("副本", copyReopened.background?.name)
        assertEquals(copyRegion, copyReopened.background?.region)
        assertEquals(500, copyReopened.style.offsetMs)
        assertEquals(12_000, copyReopened.style.durationMs)
    }

    @Test
    fun applyTemplateCarriesExplicitTimingChoiceAndQuickUseKeepsProjectTiming() = exercise { model, _ ->
        model.onEvent(CustomTemplateEvent.Refresh)
        advanceUntilIdle()
        model.onEvent(CustomTemplateEvent.Open(ORIGINAL_ID, use = false))
        advanceUntilIdle()

        model.onEvent(CustomTemplateEvent.Apply(applyTiming = true))
        advanceUntilIdle()
        assertNotEquals(null, model.uiState.value.appliedStyle)
        assertEquals(true, model.uiState.value.appliedTiming)

        model.onEvent(CustomTemplateEvent.ConsumeApplied)
        assertEquals(null, model.uiState.value.appliedStyle)
        assertEquals(false, model.uiState.value.appliedTiming)

        // 模板库快速应用（Open use=true）始终保留项目时间。
        model.onEvent(CustomTemplateEvent.Open(ORIGINAL_ID, use = true))
        advanceUntilIdle()
        assertNotEquals(null, model.uiState.value.appliedStyle)
        assertEquals(false, model.uiState.value.appliedTiming)
    }

    @Test
    fun plainSaveOverwritesTheEditedTemplate() = exercise { model, repository ->
        model.onEvent(CustomTemplateEvent.Refresh)
        advanceUntilIdle()
        model.onEvent(CustomTemplateEvent.Open(ORIGINAL_ID, use = false))
        advanceUntilIdle()
        model.onEvent(CustomTemplateEvent.Save("改名"))
        advanceUntilIdle()
        assertEquals(listOf<String?>(ORIGINAL_ID), repository.savedIds)
        assertEquals(1, repository.templates.size)
        assertNotEquals("原模板", repository.templates.single().name)
    }

    private fun exercise(block: suspend TestScope.(CustomTemplateViewModel, FakeTemplates) -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repository = FakeTemplates()
            block(CustomTemplateViewModel(repository, dispatcher), repository)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeTemplates : CustomTemplates {
        private val image = BackgroundImage("template-image", 1280, 720)
        var templates = listOf(
            CustomVideoTemplate(ORIGINAL_ID, "原模板",
                VideoStyle(customBackground = CustomBackground(image, name = "原模板")), 1L, 1L),
        )
        val savedIds = mutableListOf<String?>()
        private var next = 0

        override suspend fun list() = templates
        override suspend fun importImage(uri: String) = image
        override suspend fun open(id: String, use: Boolean) = templates.single { it.id == id }.style
        override suspend fun save(id: String?, name: String, style: VideoStyle): CustomVideoTemplate {
            savedIds += id
            val entry = CustomVideoTemplate(id ?: "copy-${next++}", name,
                style.copy(customBackground = style.customBackground?.copy(name = name)), 2L, 2L)
            templates = templates.filterNot { it.id == entry.id } + entry
            return entry
        }
        override suspend fun markUsed(id: String) = Unit
        override suspend fun rename(id: String, name: String) = Unit
        override suspend fun duplicate(id: String, name: String) = Unit
        override suspend fun delete(id: String) = Unit
        override suspend fun discardDraft(image: BackgroundImage) = Unit
        override suspend fun supportsOutput(size: VideoFrameSize) = true
        override suspend fun supportedOutputs(sizes: List<VideoFrameSize>) = sizes.toSet()
        override suspend fun outputSizes(image: BackgroundImage) = emptyList<VideoFrameSize>()
    }

    private companion object {
        const val ORIGINAL_ID = "original"
    }
}
