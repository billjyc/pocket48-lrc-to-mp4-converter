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
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspacePrimaryButton
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

private val regionSaver = listSaver<NormalizedRect, Float>(
    save = { listOf(it.left, it.top, it.right, it.bottom) },
    restore = { NormalizedRect.fromEdges(it[0], it[1], it[2], it[3]) },
)

@Composable
internal fun SolidRegionScreen(style: VideoStyle, onBack: () -> Unit, onApply: (NormalizedRect) -> Unit) {
    var region by rememberSaveable(style.solidRegion, stateSaver = regionSaver) { mutableStateOf(style.solidRegion) }
    var resetZoom by rememberSaveable { mutableStateOf(0) }
    BackHandler(onBack = onBack)
    WorkspaceScaffold(
        title = stringResource(R.string.workbench_region),
        onBack = onBack,
        bottomBar = {
            WorkspaceFooter {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { region = NormalizedRect.Full; resetZoom++ }) {
                        Text(stringResource(R.string.workbench_region_full))
                    }
                    WorkspacePrimaryButton(stringResource(R.string.studio_apply), { onApply(region) }, Modifier.weight(1f))
                }
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.padding(padding)) {
            val frameHeight = (maxHeight * .66f).coerceIn(144.dp, 500.dp)
            WorkspaceWidth { inset ->
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(horizontal = inset, vertical = WorkspaceSpacing.medium),
                    verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
                ) {
                    WorkspaceMessage(stringResource(R.string.workbench_region_hint))
                    RegionCanvas(
                        sourceWidth = style.size.width,
                        sourceHeight = style.size.height,
                        bitmap = null,
                        background = Color(style.background),
                        region = region,
                        description = stringResource(R.string.workbench_region_canvas),
                        onRegion = { region = it },
                        modifier = Modifier.fillMaxWidth().height(frameHeight).background(ViewerMatte),
                        resetZoom = resetZoom,
                    )
                }
            }
        }
    }
}
