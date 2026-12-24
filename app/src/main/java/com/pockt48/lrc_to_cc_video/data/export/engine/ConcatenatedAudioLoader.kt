package com.pockt48.lrc_to_cc_video.data.export.engine

import android.content.Context
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ForwardingExtractor
import androidx.media3.extractor.ForwardingExtractorOutput
import androidx.media3.extractor.ForwardingTrackOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.transformer.AssetLoader
import androidx.media3.transformer.Codec
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExoPlayerAssetLoader
import androidx.media3.transformer.SampleConsumer
import com.pockt48.lrc_to_cc_video.domain.model.ConcatenatedSegment

/** 只处理合并原声的独立音轨。视频、图片和其他导出仍走原来的 AssetLoader。 */
@OptIn(markerClass = [UnstableApi::class, ExperimentalApi::class])
internal class ConcatenatedAudioLoader(
    context: Context,
    private val fallback: AssetLoader.Factory,
    decoder: Codec.DecoderFactory,
) : AssetLoader.Factory {
    private val audio = ExoPlayerAssetLoader.Factory(
        context, decoder, Clock.DEFAULT,
        DefaultMediaSourceFactory(context, audioExtractors()).setEnableClippingInMediaPeriod(true),
    )

    override fun createAssetLoader(
        item: EditedMediaItem,
        looper: Looper,
        listener: AssetLoader.Listener,
        settings: AssetLoader.CompositionSettings,
    ): AssetLoader {
        val segment = item.mediaItem.localConfiguration?.tag as? ConcatenatedSegment
            ?: return fallback.createAssetLoader(item, looper, listener, settings)
        // 先多解码边界附近的压缩包，让 AAC 重叠窗和源文件的编码延迟有余量。
        // 多读的部分只存在于解码器，送入合并时间线的仍然是原片段。
        val fromUs = (segment.startUs - DECODE_MARGIN_US).coerceAtLeast(0L)
        val window = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionUs(fromUs)
            .setEndPositionUs(segment.endUs + DECODE_MARGIN_US)
            .build()
        val source = item.mediaItem.buildUpon().setClippingConfiguration(window).build()
        val expanded = EditedMediaItem.Builder(source).setRemoveVideo(true).build()
        return audio.createAssetLoader(expanded, looper, SegmentListener(listener, segment, fromUs), settings)
    }

    private class SegmentListener(
        private val downstream: AssetLoader.Listener,
        private val segment: ConcatenatedSegment,
        private val fromUs: Long,
    ) : AssetLoader.Listener by downstream {
        private lateinit var source: Format
        private var window: ConcatenatedAudioWindow? = null

        // 解码后的实际采样率可能与输入声明不同。等到解码器就绪再按顺序通知下游一次。
        override fun onDurationUs(durationUs: Long) = Unit
        override fun onTrackCount(trackCount: Int) = check(trackCount == 1)

        override fun onTrackAdded(inputFormat: Format, supportedOutputTypes: Int): Boolean {
            source = inputFormat
            return true
        }

        override fun onOutputFormat(format: Format): SampleConsumer? {
            check(format.sampleMimeType == MimeTypes.AUDIO_RAW)
            val selected = window ?: selectWindow(format.sampleRate).also { window = it }
            val consumer = downstream.onOutputFormat(format) ?: return null
            return PcmConsumer(consumer, selected, fromUs, format, source.customData as? AudioEdit)
        }

        private fun selectWindow(rate: Int): ConcatenatedAudioWindow {
            val edit = source.customData as? AudioEdit
            val delay = edit?.delayFrames ?: 0
            val converted = if (source.sampleRate > 0) {
                ((delay.toLong() * rate + source.sampleRate / 2) / source.sampleRate).toInt()
            } else {
                delay
            }
            val selected = ConcatenatedAudioWindow(
                segment.startUs, segment.endUs, segment.outputOffsetUs, rate, converted, edit?.endUs,
                emptyEditsUs = edit?.emptyEditsUs.orEmpty(),
            )
            downstream.onDurationUs(selected.durationUs)
            downstream.onTrackCount(1)
            check(downstream.onTrackAdded(source, AssetLoader.SUPPORTED_OUTPUT_TYPE_DECODED))
            return selected
        }
    }

    /** 每段从 0 开始，前导或中途的时间戳空洞在原位置补齐。背压重试时保留原解码块。 */
    private class PcmConsumer(
        private val consumer: SampleConsumer,
        private val window: ConcatenatedAudioWindow,
        private val fromUs: Long,
        format: Format,
        private val edit: AudioEdit?,
    ) : SampleConsumer {
        private val rate = format.sampleRate
        private val bytesPerFrame = Util.getPcmFrameSize(format.pcmEncoding, format.channelCount)
        private val input = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)
            .apply { ensureSpaceForWrite(1) }
        private val silence by lazy { ByteArray(4096 * bytesPerFrame) }
        private var written = 0L

        override fun getInputBuffer() = input

        override fun queueInputBuffer(): Boolean {
            val output = consumer.inputBuffer ?: return false
            output.clear()
            output.timeUs = written * 1_000_000L / rate
            if (input.isEndOfStream) {
                output.setFlags(C.BUFFER_FLAG_END_OF_STREAM)
                output.flip()
                return consumer.queueInputBuffer()
            }
            val pcm = checkNotNull(input.data)
            val timeUs = fromUs + input.timeUs
            val slice = window.intersect(edit?.sourceTimeUs(timeUs) ?: timeUs, pcm.remaining() / bytesPerFrame, written)
            if (slice.gap > 0) {
                val count = minOf(slice.gap, 4096L).toInt()
                output.ensureSpaceForWrite(count * bytesPerFrame)
                checkNotNull(output.data).put(silence, 0, count * bytesPerFrame)
                output.flip()
                if (consumer.queueInputBuffer()) written += count
                // 同一解码块尚未提交。等下一次可写缓冲再继续，不按空洞长度分配内存。
                return false
            }
            if (slice.count > 0) {
                val selected = pcm.duplicate()
                selected.position(pcm.position() + slice.skip * bytesPerFrame)
                selected.limit(selected.position() + slice.count * bytesPerFrame)
                output.ensureSpaceForWrite(selected.remaining())
                checkNotNull(output.data).put(selected)
                output.flip()
                if (!consumer.queueInputBuffer()) return false
                written += slice.count
            }
            input.clear()
            return true
        }
    }

    private companion object {
        // 预留 4 个 8kHz AAC-LC 包，覆盖 MP4 提取器可折入编码延迟的短编辑。
        const val DECODE_MARGIN_US = 512_000L

        // MP4 提取器保留原始包 PTS，把短编辑列表折入 encoderDelay。非零起点的裁切会清空该字段。
        // 在裁切前留存每条音轨自己的偏移，之后统一按 PCM 采样点扣除，避免首段重复扣除。
        fun audioExtractors() = ExtractorsFactory {
            DefaultExtractorsFactory().createExtractors().map { extractor ->
                object : ForwardingExtractor(extractor) {
                    private val edits = if (extractor is Mp4Extractor) Mp4AudioEdits() else null

                    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int =
                        super.read(edits?.observe(input) ?: input, seekPosition)

                    override fun init(output: ExtractorOutput) {
                        super.init(object : ForwardingExtractorOutput(output) {
                            override fun endTracks() {
                                edits?.finish()
                                super.endTracks()
                            }

                            override fun track(id: Int, type: Int): TrackOutput {
                                val track = super.track(id, type)
                                if (type != C.TRACK_TYPE_AUDIO) return track
                                val timing = edits?.finish()
                                return object : ForwardingTrackOutput(track) {
                                    private var duration: Long? = null
                                    private var preroll: AudioEdit? = null

                                    override fun durationUs(durationUs: Long) {
                                        if (timing != null && durationUs > 0) duration = durationUs
                                        super.durationUs(durationUs)
                                    }

                                    override fun format(format: Format) {
                                        val edit = timing?.get(format.id)
                                        val delay = edit?.delayFrames ?: format.encoderDelay
                                        val selected = AudioEdit(delay, edit?.endUs ?: duration, edit?.emptyEditsUs.orEmpty())
                                        preroll = selected.takeIf {
                                            timing != null && format.hasPrerollSamples &&
                                                format.sampleMimeType == MimeTypes.AUDIO_AAC
                                        }
                                        super.format(format.buildUpon()
                                            .setCustomData(selected)
                                            .setEncoderPadding(0)
                                            .setEncoderDelay(0)
                                            .build())
                                    }

                                    override fun sampleMetadata(
                                        timeUs: Long,
                                        flags: Int,
                                        size: Int,
                                        offset: Int,
                                        cryptoData: TrackOutput.CryptoData?,
                                    ) {
                                        val pts = preroll?.decoderTimeUs(timeUs) ?: timeUs
                                        super.sampleMetadata(pts, flags, size, offset, cryptoData)
                                    }
                                }
                            }
                        })
                    }
                }
            }.toTypedArray()
        }
    }
}
