package com.pockt48.lrc_to_cc_video.di

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.MainActivity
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
import com.pockt48.lrc_to_cc_video.ui.editor.EditorViewModel
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertEquals(RegistryVersion(1, "1fab1b8ed39effb6b2cec84190970fda44848464a04186c4fc3671283d58b212"), snapshot.version)
        assertEquals("正式内置 Registry 应仅含已批准记录", 4, snapshot.records.size)
        val approvedDevices = setOf(
            DeviceIdentity("vivo", "V2463A", 37),
            DeviceIdentity("HUAWEI", "NOH-AN00", 31),
        )
        assertTrue(
            "正式 Registry 不得包含黄金向量或未审核记录",
            snapshot.records.all {
                it.device in approvedDevices && it.spec == OutputSpec(1280, 720, 30)
            },
        )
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

    /**
     * EditorViewModel 由真实 Hilt 容器注入，并使用容器内同一单例能力协调器与正式依赖：
     * 通过 ViewModel 发布结果中的 requestToken 与容器单例协调器的当前代际一致来证明共享同一协调体系。
     */
    @Test
    fun editorViewModelUsesRealHiltContainerCapabilityDependencies() {
        val entry = entryPoint()
        val coordinator = entry.capabilityQueryCoordinator()
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            var created: EditorViewModel? = null
            scenario.onActivity { activity ->
                created = ViewModelProvider(
                    activity,
                    activity.defaultViewModelProviderFactory,
                )[EditorViewModel::class.java]
            }
            val model = checkNotNull(created) { "未能通过 Hilt ViewModel 工厂获取 EditorViewModel" }

            val deadline = SystemClock.uptimeMillis() + 15_000
            var stable = 0
            while (SystemClock.uptimeMillis() < deadline) {
                val capability = model.uiState.value.capability
                if (!capability.loading && capability.policy != null &&
                    capability.requestToken == coordinator.currentToken()
                ) {
                    stable++
                    if (stable >= 2) break
                } else {
                    stable = 0
                }
                Thread.sleep(50)
            }

            val state = model.uiState.value
            val capability = state.capability
            assertFalse("真实设备能力解析应在超时前完成", capability.loading)
            assertNotNull("真实 Hilt 注入应完成策略解析", capability.policy)
            assertNotNull("环境采集应返回结果", capability.environment)
            assertEquals(state.outputSpec, capability.spec)
            assertEquals(state.projectId, capability.projectId)
            assertTrue("ViewModel 应发布有效的自身请求令牌", capability.requestToken > 0L)
            assertTrue(
                "EditorViewModel 发布的能力结果必须使用容器内消费者自身有效令牌",
                coordinator.isCurrent(capability.requestToken),
            )
            Log.i(
                "B02BHilt",
                "editorViewModel capability ok spec=${capability.spec} token=${capability.requestToken} " +
                    "declaration=${capability.declaration} policy=${capability.policy}",
            )
        }
    }
}
