package com.pockt48.lrc_to_cc_video.data.capability

import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.util.UnstableApi
import com.pockt48.lrc_to_cc_video.data.export.engine.CompositionPipelineVersion
import com.pockt48.lrc_to_cc_video.data.export.hardwareAcceleratedOrNull
import com.pockt48.lrc_to_cc_video.data.export.scanAvcSurfaceEncoders
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Android 环境采集实现。
 * - DeviceIdentity：Build.MANUFACTURER / MODEL / SDK_INT。
 * - 环境指纹：Build.FINGERPRINT、实际 Media3 版本、[CompositionPipelineVersion.CURRENT]、AVC Surface 编码器身份集合。
 * - 编码器枚举/属性查询失败或 API < 29 无法判定硬件属性 → 环境不完整（Incomplete），不猜测、不复用 VERIFIED。
 */
@OptIn(markerClass = [UnstableApi::class])
@Singleton
internal class AndroidEnvironmentCollector @Inject constructor(
    @param:Named("capability") private val dispatcher: CoroutineDispatcher,
) : DeviceEnvironmentCollector {

    override suspend fun collect(): DeviceEnvironmentCollection = withContext(dispatcher) {
        val device = DeviceIdentity(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            androidApi = Build.VERSION.SDK_INT,
        )
        val hardwareKnown = AndroidApiCompatibility.canDetermineHardwareAcceleration(Build.VERSION.SDK_INT)
        val scan = scanAvcSurfaceEncoders()
        var incomplete = !hardwareKnown || scan.enumerationFailed || scan.failedCodecNames.isNotEmpty()
        val encoders = mutableListOf<EncoderIdentity>()
        if (hardwareKnown && !scan.enumerationFailed) {
            for (encoder in scan.encoders) {
                val hardware = encoder.hardwareAcceleratedOrNull()
                if (hardware == null) {
                    incomplete = true
                    continue
                }
                encoders += EncoderIdentity(encoder.info.name, hardware)
            }
        }
        val resolution = EnvironmentResolutionEvaluator.evaluate(
            EnvironmentScan(
                buildFingerprint = Build.FINGERPRINT.takeUnless { it.isBlank() },
                encoders = encoders,
                media3Version = MediaLibraryInfo.VERSION,
                pipelineVersion = CompositionPipelineVersion.CURRENT,
                incomplete = incomplete,
            ),
        )
        DeviceEnvironmentCollection(device, resolution)
    }
}
