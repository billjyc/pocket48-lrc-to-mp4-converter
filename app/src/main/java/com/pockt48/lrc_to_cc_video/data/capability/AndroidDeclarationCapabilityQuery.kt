package com.pockt48.lrc_to_cc_video.data.capability

import android.os.Build
import android.util.Log
import com.pockt48.lrc_to_cc_video.data.export.hardwareAcceleratedOrNull
import com.pockt48.lrc_to_cc_video.data.export.scanAvcSurfaceEncoders
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Android 声明能力查询适配器：复用 `AvcEncoderCapabilities` 的 MediaCodec 枚举与 `supports` 判断，
 * 把结果投影为四态 [CapabilityQueryResult]。
 *
 * - 耗时 MediaCodec 查询在注入的后台调度器上执行，不阻塞主线程。
 * - API 28 无法可靠取得编码器硬件属性 → QueryFailed（不猜测身份）。
 * - 部分编码器查询失败但存在确切支持证据 → Supported；否则 QueryFailed。
 * - 不做实际编码，也不把 Supported 等同于 VERIFIED。
 */
@Singleton
internal class AndroidDeclarationCapabilityQuery @Inject constructor(
    @param:Named("capability") private val dispatcher: CoroutineDispatcher,
) : DeclarationCapabilityQuery {

    override suspend fun supportsCanvasSize(spec: OutputSpec): Boolean {
        if (AndroidApiCompatibility.canDetermineHardwareAcceleration(Build.VERSION.SDK_INT)) {
            return super.supportsCanvasSize(spec)
        }
        // API 28 缺少硬件身份标记，但仍可检查 Surface 的尺寸对齐和帧率声明。
        return withContext(dispatcher) {
            scanAvcSurfaceEncoders().encoders.any { encoder ->
                try {
                    encoder.supports(spec.width, spec.height, spec.fps)
                } catch (error: RuntimeException) {
                    Log.w("CapabilityQuery", "Could not evaluate canvas size for ${encoder.info.name}", error)
                    false
                }
            }
        }
    }

    override suspend fun query(spec: OutputSpec): CapabilityQueryResult = withContext(dispatcher) {
        if (!AndroidApiCompatibility.canDetermineHardwareAcceleration(Build.VERSION.SDK_INT)) {
            return@withContext CapabilityQueryResult.QueryFailed
        }
        val scan = scanAvcSurfaceEncoders()
        if (scan.enumerationFailed) return@withContext CapabilityQueryResult.QueryFailed

        val observations = mutableListOf<AvcEncoderObservation>()
        val failed = scan.failedCodecNames.toMutableList()
        for (encoder in scan.encoders) {
            val name = encoder.info.name
            val hardware = encoder.hardwareAcceleratedOrNull()
            if (hardware == null) {
                failed += name
                continue
            }
            val supports = try {
                encoder.supports(spec.width, spec.height, spec.fps)
            } catch (error: RuntimeException) {
                Log.w("CapabilityQuery", "Could not evaluate $name", error)
                failed += name
                continue
            }
            observations += AvcEncoderObservation(EncoderIdentity(name, hardware), supports)
        }
        CapabilityQueryEvaluator.evaluate(
            AvcEncoderScan(
                observations = observations,
                failedCodecNames = failed.distinct(),
                enumerationFailed = false,
            ),
        )
    }
}
