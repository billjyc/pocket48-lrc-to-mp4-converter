package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.lrc.Lrc
import com.pockt48.lrc_to_cc_video.data.settings.CustomTemplateStore
import com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStore
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import com.pockt48.lrc_to_cc_video.upgradeContext
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 在独立测试包内跨版本运行。旧版 seed，新版 verify，再次启动进程 reopen。 */
@RunWith(AndroidJUnit4::class)
class EditorReleaseAcceptanceTest {
    private val projectId = "71fa8220-c60d-42c6-b962-4c02e1567188"
    private val clips = listOf(
        ProjectClip("manual", "开场", ExportRange(200_000, 1_400_000)),
        ProjectClip(
            "reviewed", "收尾", ExportRange(2_000_000, 3_300_000), selected = false,
            recommendationRef = "offline-ref", sourceResultVersion = 2,
        ),
    )

    @Test fun seed() = runBlocking {
        val context = upgradeContext("seed", "editor")
        val files = BackgroundImageFiles(context)
        files.prepareDrafts()
        val image = BackgroundImage("draft-${UUID.randomUUID()}", 120, 80)
        val file = File(context.noBackupFilesDir, "background-images/${image.id}")
        file.parentFile?.mkdirs()
        val bitmap = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.CYAN)
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
        val style = VideoStyle(
            size = VideoSize.PORTRAIT_LARGE, row = 68, visible = 6, durationMs = 8_000,
            offsetMs = -750, videoKeepAudio = false, customBackground = CustomBackground(image),
        )
        val store = CustomTemplateStore(context, files)
        val old = store.save(null, "旧图", style)
        val raw = "[00:01.000]观众\t第一条\n[00:05.000]观众\t第二条"
        val drafts = ProjectDraftStore(context, files, Dispatchers.Default)
        drafts.replace(ProjectDraft(
            id = projectId, imported = ImportedComments("跨版本测试", Lrc.parse(raw), raw),
            source = CommentSource.File("content://test/legacy"),
            style = style.copy(offsetMs = 250, videoKeepAudio = true),
            clips = clips, activeClipId = "manual", frameRateFps = 25,
            previewPositionUs = 900_000L, exportRange = ExportRange(100_000, 5_800_000),
        ))
        store.discardDraft(image)
        val owned = checkNotNull(drafts.restore()?.style?.customBackground).image
        File(context.noBackupFilesDir, "identities").writeText(
            listOf(old.id, checkNotNull(old.style.customBackground).image.id, owned.id).joinToString("\n"),
        )
    }

    @Test fun verify() = checkSaved("verify")
    @Test fun reopen() = checkSaved("reopen")

    private fun checkSaved(phase: String) = runBlocking {
        val context = upgradeContext(phase, "editor")
        val (templateId, pictureId, ownedId) = File(context.noBackupFilesDir, "identities").readLines()
        assertNotEquals(pictureId, ownedId)
        val files = BackgroundImageFiles(context)
        files.prepareDrafts()
        val drafts = ProjectDraftStore(context, files, Dispatchers.Default)
        val project = checkNotNull(drafts.restore())
        assertEquals(projectId, project.id)
        assertEquals(CommentSource.File("content://test/legacy"), project.source)
        assertEquals(2, project.imported.document.comments.size)
        assertEquals(25, project.frameRateFps)
        assertEquals(900_000L, project.previewPositionUs)
        assertEquals(ExportRange(100_000, 5_800_000), project.exportRange)
        assertEquals(clips, project.clips)
        assertEquals("manual", project.activeClipId)
        assertEquals(250, project.style.offsetMs)
        assertTrue(project.style.videoKeepAudio)
        assertEquals(6, project.style.visible)
        assertEquals(68, project.style.row)
        val owned = checkNotNull(project.style.customBackground).image
        assertEquals(ownedId, owned.id)
        assertTrue(files.exists(owned))
        val store = CustomTemplateStore(context, files)
        val legacy = store.list().single { it.id == templateId }
        assertEquals(pictureId, legacy.style.customBackground?.image?.id)
        assertFalse(legacy.missingImage)
        assertEquals(-750, legacy.style.offsetMs)
        assertEquals(8_000, legacy.style.durationMs)
        assertFalse(legacy.style.videoKeepAudio)
        val trial = store.open(templateId, use = true)
        val draft = checkNotNull(trial.customBackground).image
        assertNotEquals(pictureId, draft.id)
        assertEquals(VideoSize.PORTRAIT_LARGE, trial.size)
        store.discardDraft(draft)
        assertFalse(files.exists(draft))
        if (phase == "verify") {
            assertEquals(1, store.list().size)
            store.save(null, "新版纯色", VideoStyle(background = VideoStyle.BLUE))
        }
        val entries = store.list()
        assertEquals(2, entries.size)
        val solid = entries.single { it.name == "新版纯色" }
        assertEquals(VideoStyle.BLUE, solid.style.background)
        assertEquals(null, solid.style.customBackground)
        assertEquals(4, solid.style.visible)
        assertEquals(34, solid.style.row)
        assertEquals(project, drafts.restore())
    }
}
