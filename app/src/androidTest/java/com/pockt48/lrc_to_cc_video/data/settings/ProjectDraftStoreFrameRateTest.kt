package com.pockt48.lrc_to_cc_video.data.settings

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.lrc.Lrc
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.FrameRateFieldState
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 真机草稿持久化：项目级 frameRateFps 独立读写、历史兼容、非法字段容错与非 FPS 更新保留。 */
@RunWith(AndroidJUnit4::class)
class ProjectDraftStoreFrameRateTest {

    private fun imported(name: String = "本地稿"): ImportedComments {
        val raw = "[00:01.250]观众\t你好"
        return ImportedComments(name, Lrc.parse(raw), raw)
    }

    private fun withStore(block: suspend (ProjectDraftStore, File) -> Unit) {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(target.cacheDir, "draft-fps-test-${UUID.randomUUID()}")
        val context = object : ContextWrapper(target) {
            override fun getNoBackupFilesDir() = directory
        }
        val images = BackgroundImageFiles(context)
        try {
            images.prepareDrafts()
            runBlocking {
                block(ProjectDraftStore(context, images, Dispatchers.Default), directory)
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun manifestOf(directory: File) = File(directory, "active-project/project.json")

    @Test
    fun frameRateRoundTripsAndUpdatesIndependently() = withStore { store, directory ->
        val id = UUID.randomUUID().toString()
        store.replace(ProjectDraft(id, imported(), VideoStyle(), frameRateFps = 60))

        assertEquals(60, store.restore()?.frameRateFps)

        store.updateFrameRate(id, 25)
        assertEquals(25, store.restore()?.frameRateFps)

        store.updateFrameRate(id, null)
        assertNull(store.restore()?.frameRateFps)
        assertFalse(JSONObject(manifestOf(directory).readText()).has("frameRateFps"))
    }

    @Test
    fun legacyDraftWithoutFrameRateRestoresNullWithoutWritingDefault() = withStore { store, directory ->
        val id = UUID.randomUUID().toString()
        store.replace(ProjectDraft(id, imported(), VideoStyle()))

        val manifest = JSONObject(manifestOf(directory).readText())
        assertFalse(manifest.has("frameRateFps"))
        assertNull(store.restore()?.frameRateFps)
        assertFalse(JSONObject(manifestOf(directory).readText()).has("frameRateFps"))
    }

    @Test
    fun nonFrameRateUpdatesPreserveSavedProjectFrameRate() = withStore { store, directory ->
        val id = UUID.randomUUID().toString()
        store.replace(ProjectDraft(id, imported(), VideoStyle(offsetMs = 100), frameRateFps = 60))

        val style = VideoStyle(offsetMs = -250)
        val range = ExportRange(750_000, 1_700_000, keepContext = false)
        store.updateStyle(id, style, range)
        store.updateVideo(id, "video-ref-1")
        store.updateExportMode(id, ExportMode.PureDanmu)
        store.updatePosition(id, 600_321)
        store.rename(id, "周末直播")

        val restored = checkNotNull(store.restore())
        assertEquals(60, restored.frameRateFps)
        assertEquals(style, restored.style)
        assertEquals(range, restored.exportRange)
        assertEquals("video-ref-1", restored.videoSourceId)
        assertEquals(ExportMode.PureDanmu, restored.exportMode)
        assertEquals(600_321L, restored.previewPositionUs)
        assertEquals("周末直播", restored.imported.name)
        assertEquals(60, JSONObject(manifestOf(directory).readText()).getInt("frameRateFps"))
    }

    @Test
    fun invalidFrameRateFieldDoesNotBreakOtherDraftFields() = withStore { store, directory ->
        val id = UUID.randomUUID().toString()
        val style = VideoStyle(offsetMs = -500)
        val range = ExportRange(500_000, 1_500_000, keepContext = false)
        store.replace(ProjectDraft(id, imported("旧项目"), style, exportRange = range, frameRateFps = 60))
        store.updateExportMode(id, ExportMode.PureDanmu)
        store.updatePosition(id, 222_000)
        val validManifest = JSONObject(manifestOf(directory).readText())

        fun restoreWithFrameRateValue(value: Any?): ProjectDraft? {
            val mutated = JSONObject(validManifest.toString())
            if (value == null) mutated.remove("frameRateFps") else mutated.put("frameRateFps", value)
            manifestOf(directory).writeText(mutated.toString())
            return runBlocking { store.restore() }
        }

        val invalidString = checkNotNull(restoreWithFrameRateValue("30"))
        assertNull(invalidString.frameRateFps)
        assertEquals(FrameRateFieldState.InvalidType, invalidString.frameRateFieldState)
        assertEquals(id, invalidString.id)
        assertEquals("旧项目", invalidString.imported.name)
        assertEquals(style, invalidString.style)
        assertEquals(range, invalidString.exportRange)
        assertEquals(ExportMode.PureDanmu, invalidString.exportMode)
        assertEquals(222_000L, invalidString.previewPositionUs)

        val invalidDecimal = checkNotNull(restoreWithFrameRateValue(30.5))
        assertNull(invalidDecimal.frameRateFps)
        assertEquals(FrameRateFieldState.InvalidType, invalidDecimal.frameRateFieldState)
        assertEquals(style, invalidDecimal.style)
        assertEquals("旧项目", invalidDecimal.imported.name)

        val businessInvalidInteger = checkNotNull(restoreWithFrameRateValue(29))
        assertEquals("合法整数应被第一层解析保留", 29, businessInvalidInteger.frameRateFps)
        assertEquals(FrameRateFieldState.Parsed, businessInvalidInteger.frameRateFieldState)
        assertFalse(businessInvalidInteger.frameRateFps in OutputPresets.FRAME_RATES)
        assertEquals(style, businessInvalidInteger.style)
        assertEquals(ExportMode.PureDanmu, businessInvalidInteger.exportMode)

        val missing = checkNotNull(restoreWithFrameRateValue(null))
        assertNull(missing.frameRateFps)
        assertEquals(FrameRateFieldState.Uninitialized, missing.frameRateFieldState)
        assertEquals(style, missing.style)
        assertEquals(range, missing.exportRange)
    }

    @Test
    fun differentProjectsKeepTheirOwnFrameRateWithoutLeakage() = withStore { store, _ ->
        val firstId = UUID.randomUUID().toString()
        store.replace(ProjectDraft(firstId, imported("项目A"), VideoStyle(size = com.pockt48.lrc_to_cc_video.domain.model.VideoSize.LANDSCAPE_MEDIUM), frameRateFps = 60))
        assertEquals(60, store.restore()?.frameRateFps)

        val secondId = UUID.randomUUID().toString()
        store.replace(ProjectDraft(secondId, imported("项目B"), VideoStyle(), frameRateFps = null))
        val second = checkNotNull(store.restore())
        assertEquals(secondId, second.id)
        assertNull("切换项目不得继承上一项目帧率", second.frameRateFps)

        store.updateFrameRate(secondId, 25)
        assertEquals(25, store.restore()?.frameRateFps)

        val thirdId = UUID.randomUUID().toString()
        store.replace(ProjectDraft(thirdId, imported("项目C"), VideoStyle(), frameRateFps = 50))
        assertEquals(thirdId, store.restore()?.id)
        assertEquals(50, store.restore()?.frameRateFps)
        assertTrue(store.restore()?.frameRateFps in OutputPresets.FRAME_RATES)
        assertEquals(60, store.open(firstId)?.frameRateFps)
        assertEquals(25, store.open(secondId)?.frameRateFps)
        assertEquals(50, store.open(thirdId)?.frameRateFps)
    }
}
