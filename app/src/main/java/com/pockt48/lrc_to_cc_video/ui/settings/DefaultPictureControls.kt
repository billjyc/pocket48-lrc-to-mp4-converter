package com.pockt48.lrc_to_cc_video.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.ProjectFrameRate
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.ui.components.CustomSizeDialog
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSecondaryTabs
import com.pockt48.lrc_to_cc_video.ui.components.backgroundLabel
import com.pockt48.lrc_to_cc_video.ui.editor.AspectChoices
import com.pockt48.lrc_to_cc_video.ui.editor.BackgroundOptions
import com.pockt48.lrc_to_cc_video.ui.editor.CanvasChoice
import com.pockt48.lrc_to_cc_video.ui.editor.MediaInfoRow

@Composable
internal fun pictureDescription(defaults: ProjectDefaults): String {
    val summary = defaultPictureSummary(defaults)
    return listOfNotNull(
        backgroundLabel(defaults.background), summary.aspectLabel, summary.resolutionLabel, summary.customSizeLabel,
    ).joinToString(" · ")
}

private enum class PictureTab(val title: Int) {
    Ratio(R.string.canvas_ratio), Background(R.string.canvas_background),
}

@Composable
internal fun DefaultPictureControls(
    defaults: ProjectDefaults,
    enabled: Boolean,
    change: ((ProjectDefaults) -> ProjectDefaults) -> Unit,
) {
    val size = defaults.size
    val preset = size as? VideoSize
    var tab by rememberSaveable { mutableStateOf(PictureTab.Ratio) }
    var custom by rememberSaveable { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                val w = minOf(92.dp, 86.dp * size.ratio)
                Box(
                    Modifier.size(w, w / size.ratio).background(Color(defaults.background), MaterialTheme.shapes.small)
                        .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${size.aspectLabel} · ${backgroundLabel(defaults.background)}", style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.phase8_picture_current_size, size.toString()),
                    Modifier.testTag("settings-current-picture-size"), style = MaterialTheme.typography.bodyMedium,
                )
                Text(stringResource(R.string.defaults_scope), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            WorkspaceSecondaryTabs(PictureTab.entries, tab, { stringResource(it.title) }, { tab = it })
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (tab == PictureTab.Background) {
                    BackgroundOptions(defaults.newStyle(), enabled = enabled) { color -> change { it.copy(background = color) } }
                } else {
                    AspectChoices(size.aspectLabel, enabled, includeWide = true) { aspect ->
                        change { it.copy(size = (preset ?: VideoSize.LANDSCAPE_MEDIUM).withAspect(aspect)) }
                    }
                    if (preset != null) {
                        Text(stringResource(R.string.editor_resolution), style = MaterialTheme.typography.titleSmall)
                        MediaInfoRow(Modifier.selectableGroup()) {
                            preset.aspect.sizes.forEach { value ->
                                CanvasChoice(value.toString(), value == preset, enabled) { change { it.copy(size = value) } }
                            }
                        }
                    }
                    TextButton(onClick = { custom = true }, enabled = enabled) {
                        Text(stringResource(R.string.studio_custom_size, size.toString()))
                    }
                }
            }
        }
    }
    if (custom) CustomSizeDialog(size, { custom = false }) { value ->
        change { it.copy(size = value) }
        custom = false
    }
    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.phase8_picture_export_info), style = MaterialTheme.typography.titleSmall)
        MediaInfoRow {
            Text(stringResource(R.string.phase8_fixed_format), style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.settings_danmu_audio), style = MaterialTheme.typography.labelLarge)
        }
        WorkspaceMessage(stringResource(R.string.phase8_project_frame_rate_value, ProjectFrameRate.DEFAULT_FPS))
    }
}
