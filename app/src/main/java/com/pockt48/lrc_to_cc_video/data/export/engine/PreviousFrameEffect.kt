package com.pockt48.lrc_to_cc_video.data.export.engine

import android.content.Context
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameCache
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/**
 * 保持前驱帧的 SDR 重采样效果，必须紧跟两槽 [FrameCache]，避免预读停滞输入。
 *
 * 合成器对副流只取「最近一帧」，源 PTS 跳变或空洞之后会提前换帧。本效果把 item 起点
 * 预滚得到的前驱帧按输出网格重复，只有输出 tick 到达后继帧时间才换帧，
 * 因此首帧与非关键帧起点都显示预期前驱（Phase 10.4 G3/G8）。
 */
@UnstableApi
internal class PreviousFrameEffect(
    private val preRollUs: Long,
    private val durationUs: Long,
    private val frameRateFps: Int,
) : GlEffect {
    init {
        require(preRollUs >= 0)
        require(durationUs > 0)
        require(frameRateFps > 0)
    }

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        require(!useHdr) { "暂不支持 HDR/HLG" }
        return HoldProgram(FrameCache(2).toGlShaderProgram(context, false))
    }

    private class Frame(val provider: GlObjectsProvider, val texture: GlTextureInfo, val ptsUs: Long)

    private inner class HoldProgram(private val copy: GlShaderProgram) : GlShaderProgram by copy {
        private lateinit var upstream: GlShaderProgram.InputListener
        private var current: Frame? = null
        private var next: Frame? = null
        private var slots = 0
        private var index = 0L
        private var ended = false
        private var signalled = false

        override fun setInputListener(inputListener: GlShaderProgram.InputListener) {
            upstream = inputListener
            copy.setInputListener(object : GlShaderProgram.InputListener {
                override fun onReadyToAcceptInputFrame() {
                    slots++
                    drain()
                }
            })
            upstream.onReadyToAcceptInputFrame()
        }

        override fun queueInputFrame(provider: GlObjectsProvider, texture: GlTextureInfo, ptsUs: Long) {
            check(!ended && next == null)
            val frame = Frame(provider, texture, ptsUs - preRollUs)
            val previous = current
            if (previous == null) {
                current = frame
                upstream.onReadyToAcceptInputFrame()
            } else {
                check(frame.ptsUs >= previous.ptsUs) { "源 PTS 未排序：${frame.ptsUs} < ${previous.ptsUs}" }
                next = frame
                drain()
            }
        }

        private fun drain() {
            while (current != null && (next != null || ended)) {
                val frame = checkNotNull(current)
                val limitUs = minOf(next?.ptsUs ?: durationUs, durationUs)
                val outputUs = index * 1_000_000 / frameRateFps
                if (outputUs < limitUs) {
                    if (slots == 0) return
                    slots--
                    index++
                    copy.queueInputFrame(frame.provider, frame.texture, outputUs)
                } else {
                    current = next
                    next = null
                    upstream.onInputFrameProcessed(frame.texture)
                    if (!ended) upstream.onReadyToAcceptInputFrame()
                }
            }
            if (ended && current == null && !signalled) {
                signalled = true
                copy.signalEndOfCurrentInputStream()
            }
        }

        override fun signalEndOfCurrentInputStream() {
            ended = true
            drain()
        }

        override fun flush() {
            current = null
            next = null
            ended = false
            signalled = false
            slots = 0
            index = 0
            copy.flush()
            upstream.onFlush()
            upstream.onReadyToAcceptInputFrame()
        }
    }
}
