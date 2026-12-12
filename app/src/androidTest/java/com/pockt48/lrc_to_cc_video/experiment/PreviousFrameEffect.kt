package com.pockt48.lrc_to_cc_video.experiment

import android.content.Context
import android.util.Log
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameCache
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/** Test-only SDR resampler. Precede with a two-slot FrameCache so lookahead cannot stall input. */
@UnstableApi
internal class PreviousFrameEffect(
    private val preRollUs: Long,
    private val durationUs: Long,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        require(!useHdr)
        return HoldProgram(FrameCache(2).toGlShaderProgram(context, false))
    }

    private class Frame(val provider: GlObjectsProvider, val texture: GlTextureInfo, val ptsUs: Long)

    private inner class HoldProgram(private val copy: GlShaderProgram) : GlShaderProgram by copy {
        private lateinit var upstream: GlShaderProgram.InputListener
        private var current: Frame? = null
        private var next: Frame? = null
        private var slots = 0
        private var received = 0L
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
            if (received++ < 12) Log.d("Gate104", "source #$received ptsUs=$ptsUs")
            val previous = current
            if (previous == null) {
                Log.i("Gate104", "first video ptsUs=$ptsUs preRollUs=$preRollUs")
                current = frame
                upstream.onReadyToAcceptInputFrame()
            } else {
                check(frame.ptsUs >= previous.ptsUs)
                next = frame
                drain()
            }
        }

        private fun drain() {
            while (current != null && (next != null || ended)) {
                val frame = checkNotNull(current)
                val limitUs = minOf(next?.ptsUs ?: durationUs, durationUs)
                val outputUs = index * 1_000_000 / 30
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
                Log.i("Gate104", "hold emitted=$index")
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
            received = 0
            copy.flush()
            upstream.onFlush()
            upstream.onReadyToAcceptInputFrame()
        }
    }
}
