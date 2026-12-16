package com.pockt48.lrc_to_cc_video.di

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.debug.DebugCapabilityEntryPoint
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityResolution
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.model.SpecCategory
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** N05：通过真实 Hilt 容器验证依赖可获取、单例生命周期与共享缓存。 */
@RunWith(AndroidJUnit4::class)
class CapabilityHiltInjectionTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun entryPoint(): DebugCapabilityEntryPoint = EntryPointAccessors.fromApplication(
        context.applicationContext,
        DebugCapabilityEntryPoint::class.java,
    )

    @Test
    fun containerProvidesSingletonCoordinatorFormalRegistryAndSharedCache() = runBlocking {
        val entry1 = entryPoint()
        val entry2 = entryPoint()

        val coordinator1 = entry1.capabilityQueryCoordinator()
        val coordinator2 = entry2.capabilityQueryCoordinator()
        assertSame("协调器必须是 Singleton", coordinator1, coordinator2)

        val source1 = entry1.registryVersionSource()
        val source2 = entry2.registryVersionSource()
        assertSame("Registry 数据源必须是 Singleton", source1, source2)
        val snapshot = source1.currentSnapshot
        assertEquals(RegistryVersion(1, "dc57290c71844032b4fe3dc9ab4c49b1e2d0a1bc32c6c51e464d31f8be9f62e8"), snapshot.version)
        assertTrue("正式空 Registry 不得包含黄金向量或未审核记录", snapshot.records.isEmpty())
        assertEquals(snapshot.version, coordinator1.currentRegistryVersion())

        assertNotNull(entry1.deviceEnvironmentCollector())
        assertNotNull(entry1.declarationCapabilityQuery())

        // 两个消费者拿到同一协调器；第二次解析命中共享缓存，不再触发声明查询。
        val device = DeviceIdentity("TEST", "TEST", 30)
        val encoder = EncoderIdentity("omc.test.encoder", hardwareAccelerated = true)
        val environment = EnvironmentResolution.Ready(
            DeviceEnvironmentFingerprint("fingerprint", listOf(encoder), "1.11.1", 1),
        )
        val spec = OutputSpec(1280, 720, 30)
        var declarationQueries = 0
        suspend fun resolveOn(coordinator: CapabilityQueryCoordinator) = coordinator.resolve(
            device = device,
            environment = environment,
            spec = spec,
            mode = ExportMode.PureDanmu,
            specCategory = SpecCategory.StandardPreset,
            queryDeclaration = {
                declarationQueries++
                CapabilityQueryResult.Supported(listOf(encoder))
            },
            queryDeclarationWithoutEnvironment = { _, _ -> CapabilityQueryResult.NotQueried },
        )

        val first = resolveOn(coordinator1)
        assertTrue(first is CapabilityResolution.Resolved)
        val second = resolveOn(coordinator2)
        assertTrue(second is CapabilityResolution.Resolved)
        assertEquals("多消费者应共享同一协调器缓存", 1, declarationQueries)
        println(
            "hilt capability entry ok coordinatorShared=true registryVersion=${snapshot.version} " +
                "declarationQueries=$declarationQueries",
        )
    }
}
