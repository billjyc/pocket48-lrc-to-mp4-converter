package com.pockt48.lrc_to_cc_video.data.capability

import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 真机 smoke test：仅验证环境采集与声明能力查询的实际行为与日志证据。
 * 不是 Bootstrap，不执行编码，不生成 VERIFIED 记录。
 */
@RunWith(AndroidJUnit4::class)
class AndroidCapabilitySmokeTest {

    @Test
    fun collectsEnvironmentAndQueriesDeclaration() = runBlocking {
        val collector = AndroidEnvironmentCollector(Dispatchers.IO)
        val query = AndroidDeclarationCapabilityQuery(Dispatchers.IO)

        val collection = collector.collect()
        val resolution = collection.resolution
        val spec720p30 = OutputSpec(1280, 720, 30)
        val spec1080p30 = OutputSpec(1920, 1080, 30)
        val result720 = query.query(spec720p30)
        val result1080 = query.query(spec1080p30)

        val encoders = when (resolution) {
            is EnvironmentResolution.Ready -> resolution.fingerprint.avcEncoders
            else -> emptyList()
        }
        val summary = buildString {
            append("device=${collection.device.manufacturer}/${collection.device.model} ")
            append("api=${collection.device.androidApi} ")
            append("resolution=$resolution ")
            append("encoders=$encoders ")
            append("720p30=$result720 1080p30=$result1080 ")
            append("media3=${androidx.media3.common.MediaLibraryInfo.VERSION} ")
            append("buildFingerprint=${Build.FINGERPRINT} ")
        }
        Log.i("B02ASmoke", summary)
        println(summary)

        assertEquals(Build.VERSION.SDK_INT, collection.device.androidApi)
        when (resolution) {
            is EnvironmentResolution.Ready -> {
                assertTrue(resolution.fingerprint.avcEncoders.isNotEmpty())
                assertTrue(resolution.fingerprint.pipelineVersion > 0)
                assertTrue(
                    resolution.fingerprint.buildFingerprint != null || resolution.fingerprint.media3Version != null,
                )
            }
            EnvironmentResolution.Incomplete -> Unit
            EnvironmentResolution.Pending -> error("采集器不应返回 Pending")
        }
        assertValidQueryResult(result720)
        assertValidQueryResult(result1080)
    }

    private fun assertValidQueryResult(result: CapabilityQueryResult) {
        when (result) {
            is CapabilityQueryResult.Supported -> assertTrue(result.encoders.isNotEmpty())
            CapabilityQueryResult.Unsupported,
            CapabilityQueryResult.QueryFailed,
            CapabilityQueryResult.NotQueried,
            -> Unit
        }
    }
}
