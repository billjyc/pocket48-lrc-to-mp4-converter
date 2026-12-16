package com.pockt48.lrc_to_cc_video.data.settings

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.StyleRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** 旧全局 FPS 仅作为迁移兼容读取：合法值可用，非法值与类型异常安全回落且不崩溃。 */
@RunWith(AndroidJUnit4::class)
class AppPreferencesLegacyFrameRateTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val keyName = "export_frame_rate"
    private val legacy = object : StyleRepository {
        override suspend fun read(): VideoStyle? = null
    }

    private fun store() = AppPreferencesStore(context, legacy)

    private suspend fun cleanup() {
        context.workspacePreferences.edit {
            it.remove(intPreferencesKey(keyName))
            it.remove(stringPreferencesKey(keyName))
        }
    }

    @Test
    fun readsValidHistoricalGlobalFrameRates() = runBlocking {
        try {
            for (fps in listOf(24, 25, 30, 50, 60)) {
                context.workspacePreferences.edit { it[intPreferencesKey(keyName)] = fps }
                assertEquals(fps, store().legacyFrameRateFps())
            }
        } finally {
            cleanup()
        }
    }

    @Test
    fun illegalHistoricalValueReturnsNullWithoutCrash() = runBlocking {
        try {
            for (fps in listOf(0, -1, 29, 31, Int.MAX_VALUE)) {
                context.workspacePreferences.edit { it[intPreferencesKey(keyName)] = fps }
                assertNull(store().legacyFrameRateFps())
                assertEquals(30, store().preferences.first().output.frameRateFps)
            }
        } finally {
            cleanup()
        }
    }

    @Test
    fun typeAbnormalHistoricalValueReturnsNullAndPreferencesStillEmitSafely() = runBlocking {
        try {
            context.workspacePreferences.edit { it[stringPreferencesKey(keyName)] = "25" }
            assertNull(store().legacyFrameRateFps())
            assertEquals(30, store().preferences.first().output.frameRateFps)
        } finally {
            cleanup()
        }
    }
}
