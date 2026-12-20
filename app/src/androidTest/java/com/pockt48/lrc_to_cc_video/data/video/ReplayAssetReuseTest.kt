package com.pockt48.lrc_to_cc_video.data.video

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** 共享素材索引：同一回放来源的下载素材可按来源复用，移除或文件失效后不再返回。 */
@RunWith(AndroidJUnit4::class)
class ReplayAssetReuseTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = VideoAssetStore(context, VideoMetadataReader(context), VideoAssetFiles(context))
    private val created = mutableListOf<String>()

    @After
    fun cleanUp(): Unit = runBlocking {
        created.forEach { store.remove(it) }
        created.clear()
    }

    private fun copyFixture(suffix: String): File {
        val file = File(context.cacheDir, "reuse-$suffix-${UUID.randomUUID()}.mp4")
        InstrumentationRegistry.getInstrumentation().context.assets.open("video/region_marks.mp4").use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
        return file
    }

    @Test
    fun newestReadableAssetForSourceIsReusedAndRemovalInvalidatesIt() = runBlocking {
        val sourceId = "replay:${UUID.randomUUID()}"
        val first = store.adopt(copyFixture("first"), "回放", sourceId).also { created += it.id }
        assertEquals(first.id, store.findReusableBySourceId(sourceId)?.id)

        val second = store.adopt(copyFixture("second"), "回放", sourceId).also { created += it.id }
        assertEquals(2, second.version)
        assertEquals("同来源优先复用最新可读版本", second.id, store.findReusableBySourceId(sourceId)?.id)

        store.remove(second.id)
        created.remove(second.id)
        assertEquals("最新版本失效时回退到仍可读旧版本", first.id, store.findReusableBySourceId(sourceId)?.id)

        store.remove(first.id)
        created.remove(first.id)
        assertNull("素材全部移除后不得继续复用", store.findReusableBySourceId(sourceId))
    }
}
