package com.pockt48.lrc_to_cc_video.data.export

import androidx.media3.transformer.ExportException
import com.pockt48.lrc_to_cc_video.domain.model.ExportFailureKind
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportFailuresTest {
    @Test
    fun missingAssetCodesMapToAssetMissing() {
        assertEquals(ExportFailureKind.AssetMissing, exportFailureKindOf(ExportException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertEquals(
            ExportFailureKind.AssetMissing,
            exportFailureKindOf(ExportException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE),
        )
    }

    @Test
    fun deniedPermissionCodesMapToPermission() {
        assertEquals(ExportFailureKind.Permission, exportFailureKindOf(ExportException.ERROR_CODE_IO_NO_PERMISSION))
    }

    @Test
    fun encoderAndMuxerCodesMapToEncoder() {
        listOf(
            ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
            ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED,
            ExportException.ERROR_CODE_DECODER_INIT_FAILED,
            ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            ExportException.ERROR_CODE_MUXING_FAILED,
            ExportException.ERROR_CODE_MUXING_TIMEOUT,
        ).forEach { code ->
            assertEquals("code=$code", ExportFailureKind.Encoder, exportFailureKindOf(code))
        }
    }

    @Test
    fun unmappedCodesStayUnknown() {
        assertEquals(ExportFailureKind.Unknown, exportFailureKindOf(ExportException.ERROR_CODE_IO_UNSPECIFIED))
        assertEquals(ExportFailureKind.Unknown, exportFailureKindOf(ExportException.ERROR_CODE_UNSPECIFIED))
        assertEquals(ExportFailureKind.Unknown, exportFailureKindOf(-1))
    }

    @Test
    fun securityExceptionMapsToPermission() {
        assertEquals(ExportFailureKind.Permission, exportFailureKindOf(SecurityException("denied")))
    }

    @Test
    fun noSpaceLeftMapsToStorageFull() {
        assertEquals(ExportFailureKind.StorageFull, exportFailureKindOf(IOException("No space left on device")))
        assertEquals(ExportFailureKind.StorageFull, exportFailureKindOf(IOException("write failed: ENOSPC")))
    }

    @Test
    fun plainIOExceptionIsNotGuessedAsStorageFull() {
        assertEquals(ExportFailureKind.Unknown, exportFailureKindOf(IOException("Broken pipe")))
    }

    @Test
    fun wrappedCauseIsInspected() {
        // 引擎与协调器会把底层异常包进 IllegalStateException。
        assertEquals(
            ExportFailureKind.Permission,
            exportFailureKindOf(IllegalStateException("视频生成失败", SecurityException("denied"))),
        )
        assertEquals(
            ExportFailureKind.StorageFull,
            exportFailureKindOf(RuntimeException(IOException("No space left on device"))),
        )
    }

    @Test
    fun cyclicCauseChainTerminates() {
        val first = RuntimeException("first")
        val second = RuntimeException("second", first)
        first.initCause(second)
        assertEquals(ExportFailureKind.Unknown, exportFailureKindOf(first))
    }

    @Test
    fun onlyFormatAndEncoderFailuresAreNotRetryable() {
        assertFalse(ExportFailureKind.UnsupportedFormat.retryable)
        assertFalse(ExportFailureKind.Encoder.retryable)
        listOf(
            ExportFailureKind.StorageFull,
            ExportFailureKind.AssetMissing,
            ExportFailureKind.Permission,
            ExportFailureKind.Timeout,
            ExportFailureKind.Internal,
            ExportFailureKind.Unknown,
        ).forEach { kind -> assertTrue("$kind 应可重试", kind.retryable) }
    }
}
