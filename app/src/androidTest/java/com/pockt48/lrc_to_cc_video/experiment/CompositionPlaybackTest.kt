package com.pockt48.lrc_to_cc_video.experiment

import android.graphics.ImageFormat
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.replay.Mp4Probe
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegRemuxer
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

@UnstableApi
class CompositionPlaybackTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "g104")
    private val args = InstrumentationRegistry.getArguments()

    @Test
    fun prepareLongReplay() {
        assumeTrue(args.getString("long104") == "yes")
        val target = File(dir, "long.mp4")
        check(!target.exists())
        runBlocking {
            FfmpegRemuxer(FfmpegEngine(), Mp4Probe()).remux(File(dir, "long.ts"), target) {}
        }
        check(target.length() > 0)
    }

    @Test
    fun rendersBeforeAndAfterSeek() {
        val id = args.getString("play104")
        assumeTrue(id != null)
        require(id!!.matches(Regex("[a-zA-Z0-9_]+")))
        val input = File(dir, "$id-result.mp4")
        require(input.isFile)
        val thread = HandlerThread("Playback104").apply { start() }
        val handler = Handler(thread.looper)
        val done = CountDownLatch(1)
        val error = AtomicReference<Exception>()
        var player: ExoPlayer? = null
        val reader = ImageReader.newInstance(1280, 720, ImageFormat.PRIVATE, 3)
        reader.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, handler)
        try {
            handler.post {
                try {
                    val exo = ExoPlayer.Builder(context).setLooper(thread.looper).build()
                    player = exo
                    exo.volume = 0f
                    exo.setVideoSurface(reader.surface)
                    exo.addListener(object : Player.Listener {
                        private var targetMs = -1L

                        override fun onRenderedFirstFrame() {
                            Log.i("Gate104", "$id rendered positionMs=${exo.currentPosition}")
                            if (targetMs < 0) {
                                targetMs = exo.duration / 2
                                exo.seekTo(targetMs)
                            } else if (targetMs > 0 && exo.currentPosition >= targetMs - 50) {
                                done.countDown()
                            }
                        }

                        override fun onPlayerError(exception: PlaybackException) {
                            error.set(exception)
                            done.countDown()
                        }
                    })
                    exo.setMediaItem(MediaItem.fromUri(Uri.fromFile(input)))
                    exo.prepare()
                    exo.play()
                } catch (e: Exception) {
                    error.set(e)
                    done.countDown()
                }
            }
            check(done.await(15, TimeUnit.SECONDS)) { "No frame after seek" }
            error.get()?.let { throw it }
        } finally {
            handler.post {
                player?.release()
                reader.close()
                thread.quitSafely()
            }
            thread.join(5000)
            check(!thread.isAlive)
        }
    }
}
