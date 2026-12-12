package com.pockt48.lrc_to_cc_video.data.export

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.ExportException
import com.pockt48.lrc_to_cc_video.domain.model.ExportFailureKind
import java.io.IOException

/**
 * 把引擎、相册与文件异常归并为设计 §11 的失败类别。
 *
 * 逐个检查 cause 链，因为引擎与协调器会把底层异常包进 `IllegalStateException`。
 */
@OptIn(markerClass = [UnstableApi::class])
internal fun exportFailureKindOf(error: Throwable): ExportFailureKind {
    var current: Throwable? = error
    val seen = mutableSetOf<Throwable>()
    while (current != null && seen.add(current)) {
        when (current) {
            is ExportException -> return exportFailureKindOf(current.errorCode)
            is SecurityException -> return ExportFailureKind.Permission
            is OutOfMemoryError -> return ExportFailureKind.Internal
            is IOException -> if (isStorageFull(current)) return ExportFailureKind.StorageFull
        }
        current = current.cause
    }
    return ExportFailureKind.Unknown
}

/** Media3 错误码分类。纯函数，便于 JVM 单测。 */
@OptIn(markerClass = [UnstableApi::class])
internal fun exportFailureKindOf(code: Int): ExportFailureKind = when (code) {
    ExportException.ERROR_CODE_IO_FILE_NOT_FOUND,
    ExportException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
    -> ExportFailureKind.AssetMissing

    ExportException.ERROR_CODE_IO_NO_PERMISSION -> ExportFailureKind.Permission

    ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
    ExportException.ERROR_CODE_ENCODING_FAILED,
    ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED,
    ExportException.ERROR_CODE_DECODER_INIT_FAILED,
    ExportException.ERROR_CODE_DECODING_FAILED,
    ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
    ExportException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED,
    ExportException.ERROR_CODE_AUDIO_PROCESSING_FAILED,
    ExportException.ERROR_CODE_MUXING_FAILED,
    ExportException.ERROR_CODE_MUXING_TIMEOUT,
    ExportException.ERROR_CODE_MUXING_APPEND,
    -> ExportFailureKind.Encoder

    else -> ExportFailureKind.Unknown
}

/**
 * 空间不足判定。Java 把 ENOSPC 透出为消息文本而非独立异常类型，
 * 因此按文本匹配；匹配不到时归入 [ExportFailureKind.Unknown] 而不是猜测。
 */
private fun isStorageFull(error: IOException): Boolean {
    val message = error.message ?: return false
    return message.contains("ENOSPC", ignoreCase = true) || message.contains("No space left", ignoreCase = true)
}
