package com.pockt48.lrc_to_cc_video.di

import com.pockt48.lrc_to_cc_video.BuildConfig
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 构建配置门禁：Release 固定关闭 Fake，正式服务门禁默认关闭且需显式属性开启。 */
class AiBuildGateConfigTest {
    @Test
    fun releaseBuildConfigDisablesFakeAndDefaultsProductionGateOff() {
        val candidates = listOf(File("app/build.gradle.kts"), File("../app/build.gradle.kts"))
        val config = candidates.first { it.isFile }.readText(Charsets.UTF_8)
        assertEquals(
            "Release 的 `aiProductionEnabled` 属性默认值必须为 false",
            "false",
            Regex("""gradleProperty\("aiProductionEnabled"\)\.orNull \?: "([^"]+)"""")
                .find(config)?.groupValues?.get(1),
        )
        val releaseBlock = config.substringAfter("release {").substringBefore("optimization")
        assertTrue(
            releaseBlock.contains("buildConfigField(\"boolean\", \"AI_USE_FAKE\", \"false\")"),
        )
        assertTrue(
            releaseBlock.contains("buildConfigField(\"boolean\", \"AI_PRODUCTION_ENABLED\", \"\$aiProductionEnabled\")"),
        )
        assertTrue(
            config.contains("buildConfigField(\"boolean\", \"AI_USE_FAKE\", \"true\")"),
        )
    }

    @Test
    fun debugTestVariantUsesFakeWithProductionGateOffByDefault() {
        assertTrue(BuildConfig.AI_USE_FAKE)
        assertFalse(BuildConfig.AI_PRODUCTION_ENABLED)
        assertEquals(AiBackend.Fake, aiBackendFor(BuildConfig.AI_USE_FAKE, BuildConfig.AI_PRODUCTION_ENABLED))
    }
}
