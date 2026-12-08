package com.pockt48.lrc_to_cc_video

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.pockt48.lrc_to_cc_video.data.export.CommentRenderer
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.editor.EditorScreen
import com.pockt48.lrc_to_cc_video.ui.editor.EditorViewModel
import com.pockt48.lrc_to_cc_video.ui.editor.PreviewFrame
import com.pockt48.lrc_to_cc_video.ui.editor.PreviewPainter
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model by viewModels<EditorViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LrcToCcVideoTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                    EditorScreen(model, ::createPreview, Modifier.padding(padding))
                }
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
