package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

private val videoRegionSaver = listSaver<NormalizedRect, Float>(
    save = { listOf(it.left, it.top, it.right, it.bottom) },
    // 视频区域允许局部越界，重建时不能按严格画布内解析，否则会退回全画布。
    restore = { NormalizedRect.fromEdges(it[0], it[1], it[2], it[3], allowOverflow = true) },
)

/** 视频展示区域编辑：视频区域（蓝框）可编辑，弹幕区域（绿框）仅作对齐参考。 */
@Composable
internal fun VideoRegionScreen(
    style: VideoStyle,
    onBack: () -> Unit,
    onApply: (NormalizedRect, VideoFitMode) -> Unit,
) {
    var region by rememberSaveable(style.videoRegion, stateSaver = videoRegionSaver) {
        mutableStateOf(style.videoRegion)
    }
    var fitMode by rememberSaveable(style.videoFitMode) { mutableStateOf(style.videoFitMode) }
    var resetZoom by rememberSaveable { mutableStateOf(0) }
    BackHandler(onBack = onBack)
    WorkspaceScaffold(
        title = stringResource(R.string.video_region_entry),
        onBack = onBack,
        bottomBar = {
            WorkspaceFooter {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { region = NormalizedRect.Full; resetZoom++ }) {
                        Text(stringResource(R.string.workbench_region_full))
                    }
                    WorkspacePrimaryButton(
                        stringResource(R.string.studio_apply),
                        { onApply(region, fitMode) },
                        Modifier.weight(1f),
                    )
                }
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.padding(padding)) {
            val frameHeight = (maxHeight * .62f).coerceIn(144.dp, 500.dp)
            WorkspaceWidth { inset ->
                Column(
                    Modifier.verticalScroll(rememberScrollState())
                        .padding(horizontal = inset, vertical = WorkspaceSpacing.medium),
                    verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
                ) {
                    WorkspaceMessage(stringResource(R.string.video_region_hint))
                    RegionCanvas(
                        sourceWidth = style.size.width,
                        sourceHeight = style.size.height,
                        bitmap = null,
                        background = Color.Black,
                        region = region,
                        description = stringResource(R.string.video_region_canvas),
                        onRegion = { region = it },
                        modifier = Modifier.fillMaxWidth().height(frameHeight).background(ViewerMatte),
                        resetZoom = resetZoom,
                        accent = videoRegionAccent,
                        guide = style.commentRegion,
                    )
                    Choices(
                        R.string.video_region_fit_title,
                        listOf(VideoFitMode.Fit, VideoFitMode.Crop),
                        fitMode,
                        {
                            stringResource(
                                if (it == VideoFitMode.Fit) R.string.video_fit_contain else R.string.video_fit_cover,
                            )
                        },
                    ) { fitMode = it }
                }
            }
        }
    }
}
