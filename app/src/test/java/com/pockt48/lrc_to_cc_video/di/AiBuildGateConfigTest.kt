package com.pockt48.lrc_to_cc_video.di

import com.pockt48.lrc_to_cc_video.BuildConfig
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 构建配置门禁：Release 固定关闭 Fake 且生产门禁默认关闭；Debug 默认连接生产环境。 */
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
        assertEquals(
            "Debug 的 `aiDebugProduction` 属性默认值必须为 true",
            "true",
            Regex("""gradleProperty\("aiDebugProduction"\)\.orNull \?: "([^"]+)"""")
                .find(config)?.groupValues?.get(1),
        )
        val debugBlock = config.substringAfter("debug {").substringBefore("release {")
        assertTrue(
            debugBlock.contains("buildConfigField(\"boolean\", \"AI_USE_FAKE\", \"\${!aiDebugProductionEnabled}\")"),
        )
        assertTrue(
            debugBlock.contains("buildConfigField(\"boolean\", \"AI_PRODUCTION_ENABLED\", \"\$aiDebugProductionEnabled\")"),
        )
        // 默认 Debug / Release 不设置主机锁，也不读取 aiInt 属性。
        assertFalse(debugBlock.contains("aiInt"))
    }

    @Test
    fun aiIntBuildIsIsolatedFromDebugAndReleaseAndGatedByExplicitProperties() {
        val candidates = listOf(File("app/build.gradle.kts"), File("../app/build.gradle.kts"))
        val config = candidates.first { it.isFile }.readText(Charsets.UTF_8)
        val block = config.substringAfter("create(\"aiInt\")").substringBefore("compileOptions")
        assertTrue(block.contains("applicationIdSuffix = \".aiint\""))
        assertTrue(block.contains("buildConfigField(\"boolean\", \"AI_USE_FAKE\", \"false\")"))
        assertTrue(block.contains("buildConfigField(\"boolean\", \"AI_PRODUCTION_ENABLED\", \"\$aiIntProductionEnabled\")"))
        // 真实调用需要显式属性且必须同时给出测试服务主机；默认关闭。
        assertEquals(
            "false",
            Regex("""gradleProperty\("aiIntProductionEnabled"\)\.orNull \?: "([^"]+)"""")
                .find(config)?.groupValues?.get(1),
        )
        assertTrue(config.contains("aiIntServerHost.isNotEmpty()"))
        // 默认 Debug / Release 不设置主机锁，也不读取 aiInt 属性。
        val releaseBlock = config.substringAfter("release {").substringBefore("optimization")
        assertFalse(releaseBlock.contains("aiInt"))
        val debugBlock = config.substringAfter("debug {").substringBefore("release {")
        assertFalse(debugBlock.contains("aiInt"))
        assertEquals("", BuildConfig.AI_ALLOWED_HOST)
    }

    @Test
    fun debugTestVariantDefaultsToProductionBackend() {
        assertFalse(BuildConfig.AI_USE_FAKE)
        assertTrue(BuildConfig.AI_PRODUCTION_ENABLED)
        assertEquals(AiBackend.Production, aiBackendFor(BuildConfig.AI_USE_FAKE, BuildConfig.AI_PRODUCTION_ENABLED))
    }
}
