package com.pockt48.lrc_to_cc_video

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.graphics.withSave
import com.pockt48.lrc_to_cc_video.data.export.BackgroundComposition
import com.pockt48.lrc_to_cc_video.data.export.SpeechRenderer
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.ui.editor.CustomTemplateViewModel
import javax.inject.Inject
import kotlinx.coroutines.sync.withLock
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockt48.lrc_to_cc_video.data.export.CommentRenderer
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceViewModel
import com.pockt48.lrc_to_cc_video.ui.editor.EditorScreen
import com.pockt48.lrc_to_cc_video.ui.editor.EditorViewModel
import com.pockt48.lrc_to_cc_video.ui.editor.PreviewFrame
import com.pockt48.lrc_to_cc_video.ui.editor.PreviewPainter
import com.pockt48.lrc_to_cc_video.ui.gallery.GalleryViewModel
import com.pockt48.lrc_to_cc_video.ui.settings.AppSettingsViewModel
import com.pockt48.lrc_to_cc_video.ui.settings.STYLE_SAMPLE_SIZE
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model by viewModels<EditorViewModel>()
    private val templates by viewModels<CustomTemplateViewModel>()
    @Inject internal lateinit var images: BackgroundImageFiles
    @Inject internal lateinit var videos: com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
    @Inject internal lateinit var videoPlayer: com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayer
    @Inject internal lateinit var exportForeground: com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession
    private val gallery by viewModels<GalleryViewModel>()
    private val appSettings by viewModels<AppSettingsViewModel>()
    private val aiWorkspace by viewModels<AiWorkspaceViewModel>()
    private val taskCenter by viewModels<com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterViewModel>()
    private var screenReceiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> exportForeground.onScreenState(false, keyguardLocked())
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT ->
                    exportForeground.onScreenState(screenInteractive(), keyguardLocked())
            }
        }
    }

    private fun keyguardLocked(): Boolean =
        getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    private fun screenInteractive(): Boolean =
        getSystemService(PowerManager::class.java)?.isInteractive != false

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_LrcToCcVideo)
        super.onCreate(savedInstanceState)
        exportForeground.attachHost()
        exportForeground.onScreenState(screenInteractive(), keyguardLocked())
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        screenReceiverRegistered = true
        enableEdgeToEdge()
        val versionName = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        setContent {
            val settings by appSettings.uiState.collectAsStateWithLifecycle()
            val dark = when (settings.appearance) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            LaunchedEffect(dark) {
                val statusBar = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                val navigationBar = SystemBarStyle.auto(0xe6ffffff.toInt(), 0x801b1b1b.toInt()) { dark }
                enableEdgeToEdge(statusBar, navigationBar)
            }
            LrcToCcVideoTheme(darkTheme = dark) {
                EditorScreen(model, gallery, appSettings, versionName, ::createPreview, templates, images::preview,
                    videos::thumbnail, ::createStyleSample, videoPlayer = videoPlayer, aiWorkspace = aiWorkspace,
                    taskCenter = taskCenter,
                    onExportProgressSurfaceVisible = { exportForeground.setProgressUiReady(it) })
            }
        }
    }

    override fun onStart() {
        super.onStart()
        exportForeground.onScreenState(screenInteractive(), keyguardLocked())
    }

    override fun onResume() {
        super.onResume()
        exportForeground.onActivityResumed(windowFocused = hasWindowFocus())
    }

    override fun onPause() {
        exportForeground.onActivityPaused()
        super.onPause()
    }

    override fun onStop() {
        exportForeground.onActivityStopped(isChangingConfigurations)
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        exportForeground.onWindowFocusChanged(hasFocus)
    }

    override fun onDestroy() {
        exportForeground.onActivityDestroyed(isChangingConfigurations)
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
        // 宿主销毁时释放播放器、解码器与音频焦点资源；配置变更重建时保留单例，避免新页面黑屏。
        if (!isChangingConfigurations) videoPlayer.release()
        super.onDestroy()
    }

    private val previewImages = PreviewImageCache()

    private inner class PreviewImageCache {
        private val mutex = kotlinx.coroutines.sync.Mutex()
        private var key: Pair<String, Int>? = null
        private var bitmap: android.graphics.Bitmap? = null

        suspend fun load(image: com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage, maxSide: Int): android.graphics.Bitmap =
            mutex.withLock {
                val limit = if (maxSide <= 1280) 1280 else 1920
                val requested = image.id to limit
                val existing = bitmap
                if (key == requested && existing != null) existing else images.preview(image, limit).also {
                    key = requested
                    bitmap = it
                }
            }
    }

    private val unavailableBackground = object : PreviewFrame {
        override fun draw(canvas: android.graphics.Canvas, mock: Boolean) {
            canvas.drawColor(Color.BLACK)
        }
    }

    private fun createPreview(timeline: List<Comment>, style: VideoStyle): PreviewPainter {
        val speech = style.speech?.let { SpeechRenderer(style) }
        val picture = style.customBackground
        val composition = picture?.let { BackgroundComposition(it, style.size) }
        val region = style.renderCommentBounds
        val renderer = if (region.width > 0 && region.height > 0) CommentRenderer(timeline, style, region.width, region.height)
            else null
        var image: android.graphics.Bitmap? = null
        var previousUs = -1L
        var cached: PreviewFrame? = null
        return object : PreviewPainter {
            override suspend fun prepare(timeUs: Long): PreviewFrame = prepare(timeUs, style.text)

            override suspend fun prepare(timeUs: Long, text: DanmuTextStyle): PreviewFrame {
                if (cached === unavailableBackground) return unavailableBackground
                val textChanged = renderer?.updateText(text) == true
                if (picture != null && image == null) {
                    image = try {
                        previewImages.load(picture.image, maxOf(style.size.width, style.size.height))
                    } catch (error: kotlinx.coroutines.CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        android.util.Log.w("MainActivity", "Could not load preview background", error)
                        return unavailableBackground.also { cached = it }
                    }
                }
                val backgroundImage = image
                val lastPreview = cached
                val frame = if (!textChanged && lastPreview != null &&
                    style.speech?.at(previousUs) === style.speech?.at(timeUs) &&
                    renderer?.needsRedraw(previousUs, timeUs) != true
                ) {
                    lastPreview
                } else {
                    val caption = speech?.prepare(timeUs)
                    val rows = renderer?.prepare(timeUs).orEmpty()
                    object : PreviewFrame {
                        override fun draw(canvas: android.graphics.Canvas, mock: Boolean) {
                            drawBackground(canvas, mock)
                            drawComments(canvas)
                        }

                        override fun drawBackground(canvas: android.graphics.Canvas, mock: Boolean) {
                            if (composition != null && backgroundImage != null) {
                                composition.drawBackground(canvas, backgroundImage)
                            } else if (mock) {
                                CommentRenderer.drawMockBackground(canvas, style.size.width, style.size.height)
                            } else {
                                canvas.drawColor(style.background)
                            }
                        }

                        override fun drawComments(canvas: android.graphics.Canvas) {
                            canvas.withSave {
                                translate(region.left.toFloat(), region.top.toFloat())
                                renderer?.drawPrepared(this, rows, CommentRenderer.TRANSPARENT)
                            }
                            caption?.draw(canvas)
                        }
                    }.also { cached = it }
                }
                previousUs = timeUs
                return frame
            }
        }
    }

    private fun createStyleSample(timeline: List<Comment>, style: VideoStyle): PreviewPainter {
        val renderer = CommentRenderer(timeline, style, STYLE_SAMPLE_SIZE.width, STYLE_SAMPLE_SIZE.height)
        return object : PreviewPainter {
            override suspend fun prepare(timeUs: Long): PreviewFrame = prepare(timeUs, style.text)

            override suspend fun prepare(timeUs: Long, text: DanmuTextStyle): PreviewFrame {
                renderer.updateText(text)
                val rows = renderer.prepare(timeUs)
                return object : PreviewFrame {
                    override fun draw(canvas: android.graphics.Canvas, mock: Boolean) {
                        renderer.drawPrepared(canvas, rows, CommentRenderer.TRANSPARENT)
                    }
                }
            }
        }
    }
}
