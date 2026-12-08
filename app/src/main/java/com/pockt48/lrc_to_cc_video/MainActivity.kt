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
        return PreviewPainter { canvas, timeUs, mock ->
            if (mock) CommentRenderer.drawMockBackground(canvas, style.size.width, style.size.height)
            renderer.draw(canvas, timeUs, if (mock) CommentRenderer.TRANSPARENT else style.background)
        }
    }
}
