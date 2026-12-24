package com.pockt48.lrc_to_cc_video.data.export.engine

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.transformer.Codec
import java.nio.ByteBuffer

/** 仅用于合并原声的 Android 软件 AAC-LC 编码器。 */
@OptIn(markerClass = [UnstableApi::class])
internal class ConcatenatedAacEncoder(
    private val delegate: Codec,
    format: Format,
) : Codec by delegate {
    private val sampleRate = format.sampleRate
    private val bytesPerFrame = Util.getPcmFrameSize(format.pcmEncoding, format.channelCount)
    private val silence = ByteArray(AacDrain.PACKET_FRAMES * bytesPerFrame)
    private var submitted = 0L
    private var drain: AacDrain? = null
    private var writtenPackets = 0L

    // 两台设备上对比编码前 PCM 和忽略编辑列表的解码结果，实际偏移为 2048 帧。
    // Media3 1.11.1 DefaultCodec 给同一编码器写入 1600，差值会把末尾推到视频之外。
    override fun getOutputFormat(): Format? = delegate.outputFormat?.buildUpon()
        ?.setEncoderDelay(AacDrain.DELAY_FRAMES)
        ?.build()

    override fun queueInputBuffer(inputBuffer: DecoderInputBuffer) {
        val data = checkNotNull(inputBuffer.data)
        if (inputBuffer.isEndOfStream) {
            check(!data.hasRemaining())
            // AudioSampleExporter 在音频图耗尽后每次取得输入缓冲都会递交空 EOS。
            // 老版编码器只输出完整包，先用静音送出真实尾部，最后再转交 EOS。
            val tail = drain ?: AacDrain(submitted).also { drain = it }
            val frames = tail.nextFrames(submitted, data.capacity() / bytesPerFrame)
            if (frames > 0) {
                inputBuffer.clear()
                data.put(silence, 0, frames * bytesPerFrame)
                inputBuffer.flip()
            }
            inputBuffer.timeUs = submitted * 1_000_000L / sampleRate
        } else if (data.limit() < data.capacity()) {
            // AudioSampleExporter 只在音频图耗尽时提交不满的缓冲。先在原缓冲中补齐残包。
            val remaining = data.remaining()
            val missing = AacDrain.align(submitted + remaining / bytesPerFrame) * bytesPerFrame
            val fill = minOf(missing, data.capacity() - data.limit())
            if (fill > 0) {
                val end = data.limit()
                data.limit(end + fill)
                data.duplicate().apply { position(end) }.put(silence, 0, fill)
            }
        }
        submitted += data.remaining() / bytesPerFrame
        delegate.queueInputBuffer(inputBuffer)
    }

    override fun getOutputBuffer(): ByteBuffer? {
        val data = delegate.outputBuffer ?: return null
        val tail = drain ?: return data
        if (writtenPackets < tail.packets) return data
        // 新版编码器会自行排空。仅消费额外的静音包，保留与真实选区相交的最后一包。
        delegate.releaseOutputBuffer(false)
        return null
    }

    override fun releaseOutputBuffer(render: Boolean) {
        delegate.releaseOutputBuffer(render)
        writtenPackets++
    }
}

internal class AacDrain(sourceFrames: Long) {
    val packets = if (sourceFrames == 0L) 0L else (sourceFrames + align(sourceFrames) + DELAY_FRAMES) / PACKET_FRAMES

    fun nextFrames(submitted: Long, capacity: Int): Int =
        minOf(packets * PACKET_FRAMES - submitted, capacity.toLong(), PACKET_FRAMES.toLong()).toInt()

    companion object {
        const val DELAY_FRAMES = 2048
        const val PACKET_FRAMES = 1024

        fun align(frames: Long) = ((PACKET_FRAMES - frames % PACKET_FRAMES) % PACKET_FRAMES).toInt()
    }
}
