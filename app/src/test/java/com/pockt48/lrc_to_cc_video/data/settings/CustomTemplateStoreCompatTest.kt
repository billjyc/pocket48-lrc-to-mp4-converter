package com.pockt48.lrc_to_cc_video.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.visualAspect
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomTemplateStoreCompatTest {
    @Test
    fun legacyTemplateWithoutNewerFieldsKeepsStoredTimingAndUsesSafeDefaults() {
        // 旧版本模板记录：没有 videoRegion / videoFit / videoAudio 及较新的文字格式字段。
        val legacy = legacyRecord()

        val template = decodeTemplate(legacy)

        assertEquals("legacy-template", template.id)
        assertEquals("旧模板", template.name)
        assertEquals(-750, template.style.offsetMs)
        assertEquals(12_000, template.style.durationMs)
        assertEquals(VideoStyle.GREEN, template.style.background)
        assertEquals(NormalizedRect.Full, template.style.videoRegion)
        assertEquals(VideoFitMode.Fit, template.style.videoFitMode)
        assertTrue(template.style.videoKeepAudio)
    }

    private fun legacyRecord() = JSONObject()
            .put("id", "legacy-template")
            .put("name", "旧模板")
            .put("created", 1L)
            .put("updated", 2L)
            .put("image", "template-1")
            .put("imageWidth", 1280)
            .put("imageHeight", 720)
            .put("left", 0.0)
            .put("top", 0.0)
            .put("right", 1.0)
            .put("bottom", 1.0)
            .put("size", "1280x480")
            .put("nickname", VideoStyle.DEFAULT_NICKNAME)
            .put("face", "SansSerif")
            .put("font", 44)
            .put("row", 68)
            .put("visible", 6)
            .put("animation", 250)
            .put("offset", -750)
            .put("duration", 12_000)

    @Test
    fun mixedRecordsSurviveRestart() = runTest {
        val old = legacyRecord().put("future", JSONObject().put("text", "保留")).put("videoAudio", false)
        val storage = MemoryCatalog(old)
        val files = MemoryImages()
        val store = CustomTemplateStore(storage, files)
        val before = storage.raw
        val use = store.open("legacy-template", use = true)
        assertEquals(before, storage.raw)
        assertTrue(checkNotNull(use.customBackground).image.id.startsWith("draft-"))
        assertEquals(-750, use.offsetMs)
        assertFalse(use.videoKeepAudio)
        store.discardDraft(checkNotNull(use.customBackground).image)

        val style = VideoStyle(
            size = VideoFrameSize.Custom(480, 854), background = VideoStyle.BLUE,
            offsetMs = 123, durationMs = 456, videoKeepAudio = false,
            solidRegion = NormalizedRect.Default, textScaleByLongEdge = true,
            videoRegion = NormalizedRect.Default.pan(-.3f, 0f), videoFitMode = VideoFitMode.Crop,
        )
        val solid = store.save(null, "旧模板", style)
        assertNull(solid.background)
        val raw = storage.record(solid.id)
        assertEquals(2, raw.getInt("version"))
        assertEquals("9:16", raw.getString("aspect"))
        for (key in listOf("image", "imageWidth", "imageHeight", "offset", "duration", "videoAudio", "size")) {
            assertFalse(key, raw.has(key))
        }
        store.duplicate(solid.id, "纯色副本")
        val restarted = CustomTemplateStore(storage, files)
        val copy = restarted.list().single { it.name == "纯色副本" }
        assertFalse(copy.missingImage)
        assertNull(copy.background)
        val loaded = restarted.open(copy.id, use = true)
        assertEquals(style.copy(size = loaded.size, offsetMs = 0, durationMs = 0, videoKeepAudio = true), loaded)
        assertEquals("9:16", loaded.size.aspectLabel)
        val image = BackgroundImage("project-2", 100, 100)
        val replaced = restarted.save(copy.id, "图", loaded.copy(customBackground = CustomBackground(image)))
        assertNotEquals(image.id, replaced.background?.image?.id)
        assertEquals(old.toString(), storage.record("legacy-template").toString())
        assertEquals("根字段", JSONObject(storage.raw).getString("future"))
        assertTrue("template-1" in files.ids)
        assertNull(restarted.open(solid.id, use = true).customBackground)
        assertEquals(3, restarted.list().size)
        val picture = checkNotNull(replaced.background).image
        restarted.delete(copy.id)
        assertFalse(picture.id in files.ids)
        assertTrue("project-2" in files.ids)
    }

    @Test
    fun metadataDoesNotUpgradeLegacyAndOnlyOverwriteMigratesItsTarget() = runTest {
        val old = legacyRecord().put("future", "old")
        val catalog = MemoryCatalog(old)
        val previous = catalog.record("legacy-template")
        val files = MemoryImages()
        val store = CustomTemplateStore(catalog, files)
        store.rename("legacy-template", "  改名  ")
        store.markUsed("legacy-template")
        val changed = catalog.record("legacy-template")
        assertEquals("改名", changed.getString("name"))
        assertTrue(changed.getLong("used") > 0L)
        for (key in previous.keys()) if (key !in setOf("name", "updated")) {
            assertEquals(key, previous.get(key).toString(), changed.get(key).toString())
        }
        assertFalse(changed.has("version"))
        store.duplicate("legacy-template", "副本")
        val copy = store.list().single { it.name == "副本" }
        val copyImage = checkNotNull(copy.background).image
        assertNotEquals("template-1", copyImage.id)
        assertTrue(copyImage.id in files.ids)
        assertEquals(2, catalog.record(copy.id).getInt("version"))
        val updated = store.save("legacy-template", "改名", VideoStyle())
        assertEquals(1L, updated.createdAt)
        assertEquals(changed.getLong("used"), updated.lastUsedAt)
        assertFalse("template-1" in files.ids)
        assertTrue(copyImage.id in files.ids)
        assertEquals(2, catalog.record("legacy-template").getInt("version"))
    }

    @Test
    fun failedOverwriteKeepsOldImage() = runTest {
        val catalog = MemoryCatalog(legacyRecord())
        val files = MemoryImages()
        val store = CustomTemplateStore(catalog, files)
        val before = catalog.raw
        val beforeIds = files.ids.toSet()
        catalog.failWrite = true
        val style = VideoStyle(customBackground = CustomBackground(BackgroundImage("project-2", 10, 10)))
        assertTrue(runCatching { store.save("legacy-template", "改", style) }.exceptionOrNull() is IOException)
        assertEquals(before, catalog.raw)
        assertEquals(beforeIds, files.ids)
        assertTrue(runCatching { store.delete("legacy-template") }.exceptionOrNull() is IOException)
        assertEquals(beforeIds, files.ids)
        assertEquals(before, catalog.raw)
    }

    @Test
    fun missingImageAllowsRepairButNeverBecomesASolidTrial() = runTest {
        val files = MemoryImages().apply { ids.remove("template-1") }
        val store = CustomTemplateStore(MemoryCatalog(legacyRecord()), files)
        assertTrue(store.list().single().missingImage)
        assertTrue(runCatching { store.open("legacy-template", use = true) }.exceptionOrNull() is IOException)
        assertEquals("template-1", store.open("legacy-template", use = false).customBackground?.image?.id)
        store.save("legacy-template", "换成纯色", VideoStyle())
        assertFalse(store.list().single().missingImage)
        assertNull(store.open("legacy-template", use = true).customBackground)
    }

    @Test
    fun unreadableReplacementCannotRemoveAUsableTemplatePicture() = runTest {
        val catalog = MemoryCatalog(legacyRecord())
        val files = MemoryImages().apply { corrupt = true }
        val before = catalog.raw
        val ids = files.ids.toSet()
        val store = CustomTemplateStore(catalog, files)
        val bad = VideoStyle(customBackground = CustomBackground(BackgroundImage("project-2", 20, 30)))
        val failure = runCatching { store.save("legacy-template", "新图", bad) }.exceptionOrNull()
        assertTrue(failure is IOException)
        assertEquals(before, catalog.raw)
        assertEquals(ids, files.ids)
    }

    @Test
    fun corruptPictureFailsTrialWithoutLeakingCopiesOrWritingUsage() = runTest {
        val catalog = MemoryCatalog(legacyRecord())
        val files = MemoryImages().apply { corrupt = true }
        val before = catalog.raw
        val ids = files.ids.toSet()
        val store = CustomTemplateStore(catalog, files)
        assertTrue(runCatching { store.open("legacy-template", true) }.exceptionOrNull() is IOException)
        assertEquals(before, catalog.raw)
        assertEquals(ids, files.ids)
        assertTrue(checkNotNull(store.open("legacy-template", false).customBackground).image.id.startsWith("draft-"))
    }

    @Test
    fun invalidRecordsAreNeverSweptAndSharedImagesSurviveDeletion() = runTest {
        val old = legacyRecord()
        val other = legacyRecord().put("id", "other")
        val files = MemoryImages().apply { ids.add("template-9") }
        val unreadable = CustomTemplateStore(MemoryCatalog(old, other.put("version", 33)), files)
        assertTrue(runCatching { unreadable.list() }.isFailure)
        assertTrue("template-9" in files.ids)
        val store = CustomTemplateStore(MemoryCatalog(old, other.put("version", 1)), files)
        store.delete("other")
        assertTrue("template-1" in files.ids)
        assertFalse("template-9" in files.ids)
    }

    @Test
    fun storageReadFailureDoesNotOverwriteDataOrSweepFiles() = runTest {
        val catalog = MemoryCatalog(legacyRecord())
        val before = catalog.raw
        val broken = object : DataStore<Preferences> by catalog {
            override val data = kotlinx.coroutines.flow.flow<Preferences> { throw IOException("read failed") }
        }
        val files = MemoryImages().apply { ids.add("template-9") }
        val store = CustomTemplateStore(broken, files)
        assertTrue(runCatching { store.save(null, "新建", VideoStyle()) }.exceptionOrNull() is IOException)
        assertEquals(before, catalog.raw)
        assertTrue("template-9" in files.ids)
    }

    @Test
    fun checksTrimmedNamesAndKeepsUnusualAspect() = runTest {
        val store = CustomTemplateStore(MemoryCatalog(), MemoryImages())
        for (name in listOf(" ", "字".repeat(81))) {
            assertTrue(runCatching { store.save(null, name, VideoStyle()) }.exceptionOrNull() is IllegalArgumentException)
        }
        val custom = VideoFrameSize.Custom(1118, 766)
        val stored = store.save(null, "  " + "字".repeat(80), VideoStyle(size = custom))
        assertEquals(80, stored.name.length)
        assertEquals(custom.aspectLabel, store.open(stored.id, true).size.aspectLabel)
        // 只有精确的 854×480 特判为 16:9，等比放大的自定义尺寸必须保留 427:240。
        val other = VideoFrameSize.Custom(1708, 960)
        val second = store.save(null, "自定义", VideoStyle(size = other))
        assertEquals(other.visualAspect, store.open(second.id, true).size.visualAspect)
    }

    private class MemoryCatalog(vararg records: JSONObject) : DataStore<Preferences> {
        private val key = stringPreferencesKey("catalog")
        private val initial = JSONObject().put("version", 1).put("templates", JSONArray(records.toList()))
            .put("future", "根字段")
        override val data = MutableStateFlow(preferencesOf(key to initial.toString()))
        var failWrite = false
        val raw get() = checkNotNull(data.value[key])

        fun record(id: String): JSONObject {
            val records = JSONObject(raw).getJSONArray("templates")
            return (0 until records.length()).map { records.getJSONObject(it) }.single { it.getString("id") == id }
        }

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            val next = transform(data.value)
            if (failWrite) throw IOException("disk full")
            data.value = next
            return next
        }
    }

    private class MemoryImages : TemplateImages {
        val ids = mutableSetOf("template-1", "project-2")
        override suspend fun import(uri: String) = error("unused")
        override fun exists(image: BackgroundImage) = image.id in ids
        var corrupt = false
        override fun validate(image: BackgroundImage) {
            if (corrupt) throw IOException("decode failed")
        }
        override suspend fun copy(image: BackgroundImage, id: String): BackgroundImage {
            if (!exists(image)) throw IOException("missing")
            check(ids.add(id))
            return image.copy(id = id)
        }
        override fun delete(id: String) { ids.remove(id) }
        override fun sweep(keep: Set<String>) { ids.removeAll { it.startsWith("template-") && it !in keep } }
    }
}
