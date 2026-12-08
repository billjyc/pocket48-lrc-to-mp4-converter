package com.pockt48.lrc_to_cc_video

import android.graphics.Color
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
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.editor.EditorScreen
import com.pockt48.lrc_to_cc_video.ui.editor.EditorViewModel
import com.pockt48.lrc_to_cc_video.ui.editor.PreviewFrame
import com.pockt48.lrc_to_cc_video.ui.editor.PreviewPainter
import com.pockt48.lrc_to_cc_video.ui.gallery.GalleryViewModel
import com.pockt48.lrc_to_cc_video.ui.settings.AppSettingsViewModel
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model by viewModels<EditorViewModel>()
    private val gallery by viewModels<GalleryViewModel>()
    private val appSettings by viewModels<AppSettingsViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                EditorScreen(model, gallery, appSettings, versionName, ::createPreview)
            }
        }
    }

    private fun createPreview(timeline: List<Comment>, style: VideoStyle): PreviewPainter {
        val renderer = CommentRenderer(timeline, style)
        var previousUs = -1L
        var cached: PreviewFrame? = null
        return PreviewPainter { timeUs ->
            val lastPreview = cached
            val frame = if (lastPreview != null && !renderer.needsRedraw(previousUs, timeUs)) {
                lastPreview
            } else {
                val rows = renderer.prepare(timeUs)
                PreviewFrame { canvas, mock ->
                    if (mock) CommentRenderer.drawMockBackground(canvas, style.size.width, style.size.height)
                    renderer.drawPrepared(canvas, rows, if (mock) CommentRenderer.TRANSPARENT else style.background)
                }.also { cached = it }
            }
            previousUs = timeUs
            frame
        }
    }
}
