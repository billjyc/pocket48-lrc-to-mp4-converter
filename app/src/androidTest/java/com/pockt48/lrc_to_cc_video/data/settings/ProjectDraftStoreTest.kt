package com.pockt48.lrc_to_cc_video.data.settings

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.lrc.Lrc
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoSelection
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraftMutation
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditResult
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

@RunWith(AndroidJUnit4::class)
class ProjectDraftStoreTest {
    @Test
    fun visualCommitReturnsOwnedImageAndFrozenScaleAfterRestart() = runBlocking {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(target.cacheDir, "draft-store-test-${UUID.randomUUID()}")
        val context = object : ContextWrapper(target) {
            override fun getNoBackupFilesDir() = directory
        }
        val images = BackgroundImageFiles(context)
        try {
            images.prepareDrafts()
            val image = BackgroundImage("draft-${UUID.randomUUID()}", 100, 80)
            val photo = File(directory, "background-images/${image.id}")
            checkNotNull(photo.parentFile).mkdirs()
            photo.writeBytes(byteArrayOf(1, 2, 3))
            val raw = "[00:01.250]观众\t你好"
            val imported = ImportedComments("本地稿", Lrc.parse(raw), raw)
            val firstId = UUID.randomUUID().toString()
            val store = ProjectDraftStore(context, images, Dispatchers.Default)
            store.replace(ProjectDraft(firstId, imported, VideoStyle(offsetMs = 750)))
            val old = checkNotNull(store.restore())
            val result = store.commit(firstId, old.revision, ProjectDraftMutation { draft ->
                draft.copy(style = draft.style.copy(customBackground = CustomBackground(image), textScaleByLongEdge = false))
            }) as ProjectEditResult.Applied
            images.delete(image.id)
            val stored = result.snapshot.style
            val owned = checkNotNull(stored.customBackground).image
            assertTrue(owned.id.startsWith("project-"))
            assertTrue(images.exists(owned))
            assertEquals(false, stored.textScaleByLongEdge)
            assertEquals(750, stored.offsetMs)
            assertEquals(stored, ProjectDraftStore(context, images, Dispatchers.Default).restore()?.style)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun restoresAnOwnedBackgroundAndKeepsOlderDraftIndependently() = runBlocking {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(target.cacheDir, "draft-store-test-${UUID.randomUUID()}")
        val context = object : ContextWrapper(target) {
            override fun getNoBackupFilesDir() = directory
        }
        val images = BackgroundImageFiles(context)
        try {
            images.prepareDrafts()
            val image = BackgroundImage("draft-${UUID.randomUUID()}", 100, 80)
            val photo = File(directory, "background-images/${image.id}")
            checkNotNull(photo.parentFile).mkdirs()
            photo.writeBytes(byteArrayOf(1, 2, 3))
            val raw = "[00:01.250]观众\t你好"
            val imported = ImportedComments("本地稿", Lrc.parse(raw), raw)
            val firstId = UUID.randomUUID().toString()
            val secondId = UUID.randomUUID().toString()
            val baseline = VideoStyle(offsetMs = -100)
            val text = DanmuTextStyle(
                nicknameFormat = TextFormat(italic = true), messageFormat = TextFormat(bold = true, underline = true),
            )
            val store = ProjectDraftStore(context, images, Dispatchers.Default)
            val solidRegion = NormalizedRect(.25f, .25f, .75f, .75f)
            // 视频区域允许局部越界：恢复时必须原样保留，不能被严格解析退回全画布。
            val videoRegion = NormalizedRect(.1f, .2f, .9f, .95f).pan(1f, -.4f)
            assertTrue(videoRegion.right > 1f && videoRegion.top < 0f)
            store.replace(ProjectDraft(firstId, imported, VideoStyle(solidRegion = solidRegion)))
            val restoredFirst = checkNotNull(store.restore())
            assertEquals(solidRegion, restoredFirst.style.solidRegion)
            assertEquals(NormalizedRect.Full, restoredFirst.style.videoRegion)
            assertEquals(VideoFitMode.Fit, restoredFirst.style.videoFitMode)
            assertTrue(restoredFirst.style.videoKeepAudio)
            store.replace(ProjectDraft(
                secondId, imported, VideoStyle(text = text, offsetMs = -250, customBackground = CustomBackground(image),
                    videoRegion = videoRegion, videoFitMode = VideoFitMode.Crop, videoKeepAudio = false),
                baseline = baseline,
                exportMode = ExportMode.PureDanmu,
            ))
            store.updateStyle(firstId, VideoStyle(offsetMs = 11))
            val range = ExportRange(750_000, 1_700_000, keepContext = false)
            store.updateStyle(secondId, VideoStyle(text = text, offsetMs = -250, customBackground = CustomBackground(image),
                videoRegion = videoRegion, videoFitMode = VideoFitMode.Crop, videoKeepAudio = false), range)
            store.updatePosition(secondId, 600_321)
            store.updateExportMode(secondId, ExportMode.Composition)
            store.rename(secondId, "周末直播")
            images.delete(image.id)

            val restored = checkNotNull(ProjectDraftStore(context, BackgroundImageFiles(context), Dispatchers.Default).restore())
            assertEquals(secondId, restored.id)
            assertEquals("周末直播", restored.imported.name)
            assertEquals(imported.document, restored.imported.document)
            assertEquals(-250, restored.style.offsetMs)
            assertEquals(baseline, restored.baseline)
            assertEquals(videoRegion, restored.style.videoRegion)
            assertEquals(VideoFitMode.Crop, restored.style.videoFitMode)
            assertFalse(restored.style.videoKeepAudio)
            assertEquals(text, restored.style.text)
            assertEquals(600_321L, restored.previewPositionUs)
            assertEquals(range, restored.exportRange)
            assertEquals(ExportMode.Composition, restored.exportMode)
            assertTrue(images.exists(checkNotNull(restored.style.customBackground).image))

            val manifest = File(directory, "active-project/project.json")
            val legacy = JSONObject(manifest.readText()).apply {
                remove("exportRange")
                remove("positionUs")
                remove("exportMode")
            }
            legacy.getJSONObject("style").apply {
                remove("nicknameFormat"); remove("messageFormat"); remove("solidRegion")
                remove("videoRegion"); remove("videoFit"); remove("videoAudio")
            }
            legacy.getJSONObject("baseline").apply { remove("nicknameFormat"); remove("messageFormat") }
            manifest.writeText(legacy.toString())
            val migrated = checkNotNull(ProjectDraftStore(context, images, Dispatchers.Default).restore())
            assertEquals(ExportRange(), migrated.exportRange)
            assertEquals(600_000L, migrated.previewPositionUs)
            assertNull(migrated.exportMode)
            assertEquals(TextFormat.NicknameDefault, migrated.style.text.nicknameFormat)
            assertEquals(TextFormat(), migrated.style.text.messageFormat)
            assertEquals(NormalizedRect.Full, migrated.style.solidRegion)
            assertEquals(NormalizedRect.Full, migrated.style.videoRegion)
            assertEquals(VideoFitMode.Fit, migrated.style.videoFitMode)
            assertTrue(migrated.style.videoKeepAudio)

            val first = checkNotNull(store.open(firstId))
            assertEquals(11, first.style.offsetMs)
            assertEquals(firstId, store.restore()?.id)
            assertEquals(secondId, store.open(secondId)?.id)
            store.delete(firstId)
            assertNull(store.open(firstId))
            val projectImage = checkNotNull(migrated.style.customBackground).image
            store.delete(secondId)
            assertFalse(manifest.exists())
            assertFalse(File(directory, "active-project").listFiles().orEmpty().any { it.extension == "lrc" })
            assertFalse(images.exists(projectImage))
            assertNull(ProjectDraftStore(context, images, Dispatchers.Default).restore())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun videoBindingSelectionPersistsAcrossRestartAndLegacyDefaultsToAutomatic() = runBlocking {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(target.cacheDir, "draft-binding-test-${UUID.randomUUID()}")
        val context = object : ContextWrapper(target) {
            override fun getNoBackupFilesDir() = directory
        }
        val images = BackgroundImageFiles(context)
        try {
            images.prepareDrafts()
            val raw = "[00:01.250]观众\t你好"
            val imported = ImportedComments("绑定样例", Lrc.parse(raw), raw)
            val id = UUID.randomUUID().toString()
            val store = ProjectDraftStore(context, images, Dispatchers.Default)
            store.replace(ProjectDraft(id, imported, VideoStyle(), videoSourceId = null))
            store.updateVideoBinding(id, "video-manual", VideoSelection.ManualPick)
            // 模拟强停后新进程读取：绑定来源与素材引用一并恢复。
            val restarted = checkNotNull(ProjectDraftStore(context, images, Dispatchers.Default).restore())
            assertEquals("video-manual", restarted.videoSourceId)
            assertEquals(VideoSelection.ManualPick, restarted.videoSelection)

            store.updateVideoBinding(id, null, VideoSelection.Removed)
            val removed = checkNotNull(ProjectDraftStore(context, images, Dispatchers.Default).restore())
            assertNull(removed.videoSourceId)
            assertEquals(VideoSelection.Removed, removed.videoSelection)

            // 旧版空项目允许自动关联，已有底片则保留。
            val manifest = File(directory, "active-project/project.json")
            val legacy = JSONObject(manifest.readText()).apply { remove("videoSelection") }
            manifest.writeText(legacy.toString())
            val migrated = checkNotNull(ProjectDraftStore(context, images, Dispatchers.Default).restore())
            assertEquals(VideoSelection.Automatic, migrated.videoSelection)
            manifest.writeText(legacy.put("video", "legacy-video").toString())
            val preserved = checkNotNull(ProjectDraftStore(context, images, Dispatchers.Default).restore())
            assertEquals(VideoSelection.ManualPick, preserved.videoSelection)
            assertEquals("legacy-video", preserved.videoSourceId)
        } finally {
            directory.deleteRecursively()
        }
    }
}
