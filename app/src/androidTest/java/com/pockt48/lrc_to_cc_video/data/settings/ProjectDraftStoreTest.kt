package com.pockt48.lrc_to_cc_video.data.settings

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.lrc.Lrc
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProjectDraftStoreTest {
    @Test
    fun restoresAnOwnedBackgroundAndRejectsAStyleUpdateFromAnOlderDraft() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().context
        val images = BackgroundImageFiles(context)
        images.prepareDrafts()
        val image = BackgroundImage("draft-${UUID.randomUUID()}", 100, 80)
        val photo = File(context.noBackupFilesDir, "background-images/${image.id}")
        photo.parentFile?.mkdirs()
        photo.writeBytes(byteArrayOf(1, 2, 3))
        val raw = "[00:01.250]观众\t你好"
        val imported = ImportedComments("本地稿", Lrc.parse(raw), raw)
        val firstId = UUID.randomUUID().toString()
        val secondId = UUID.randomUUID().toString()
        val store = ProjectDraftStore(context, images, Dispatchers.Default)
        store.replace(ProjectDraft(firstId, imported, VideoStyle()))
        store.replace(ProjectDraft(secondId, imported, VideoStyle(offsetMs = -250, customBackground = CustomBackground(image))))
        store.updateStyle(firstId, VideoStyle(offsetMs = 11))
        images.delete(image.id)

        val restored = checkNotNull(ProjectDraftStore(context, BackgroundImageFiles(context), Dispatchers.Default).restore())
        assertEquals(secondId, restored.id)
        assertEquals(imported.document, restored.imported.document)
        assertEquals(-250, restored.style.offsetMs)
        assertTrue(images.exists(checkNotNull(restored.style.customBackground).image))
    }
}
