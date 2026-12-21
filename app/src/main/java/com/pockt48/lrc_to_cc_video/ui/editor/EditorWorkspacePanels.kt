package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.formatByteSize
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.DanmuStyleEditor
import com.pockt48.lrc_to_cc_video.ui.components.DanmuStyleSection
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSecondaryTabs
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing

internal enum class StyleTab(@param:StringRes val label: Int) {
    Presets(R.string.workbench_style_presets),
    Font(R.string.workbench_style_font),
    Color(R.string.workbench_style_color),
    Scroll(R.string.workbench_style_scroll),
}

internal enum class ClipTab(@param:StringRes val label: Int) {
    Range(R.string.workbench_export_range),
    Sync(R.string.workbench_time_sync),
}

@Composable
internal fun StylePanelContent(
    state: EditorUiState,
    onEvent: (EditorUiEvent) -> Unit,
    onSaveTemplate: () -> Unit,
    onApplyDefaults: () -> Unit,
    onSaveDefaults: (() -> Unit)?,
    onReset: () -> Unit,
) {
    var styleTab by rememberSaveable { mutableStateOf(StyleTab.Presets) }
    WorkspaceSecondaryTabs(StyleTab.entries, styleTab, { stringResource(it.label) }, { styleTab = it })
    key(state.importRevision) {
        if (styleTab == StyleTab.Scroll) {
            CommentLayoutControls(state.styleFields, onEvent)
        } else {
            DanmuStyleEditor(
                style = state.style.text,
                onStyleChange = { onEvent(EditorUiEvent.TextStyleChanged(it)) },
                enabled = state.ready,
                section = when (styleTab) {
                    StyleTab.Presets -> DanmuStyleSection.Presets
                    StyleTab.Font -> DanmuStyleSection.Font
                    StyleTab.Color -> DanmuStyleSection.Color
                    StyleTab.Scroll -> DanmuStyleSection.Font
                },
            )
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text(
        stringResource(R.string.workbench_project_section),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.testTag("style-project-section"),
    )
    Column(Modifier.fillMaxWidth().testTag("project-actions-section"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ToolRow(stringResource(R.string.workbench_save_template), onClick = onSaveTemplate)
        ToolRow(stringResource(R.string.style_apply_defaults), onClick = onApplyDefaults)
        if (onSaveDefaults != null) {
            ToolRow(stringResource(R.string.style_make_default), onClick = onSaveDefaults)
        }
        ToolRow(stringResource(R.string.style_restore_project), onClick = onReset)
    }
}

@Composable
internal fun CanvasPanelContent(
    state: EditorUiState,
    outputChoices: WorkspaceOutput?,
    onEvent: (EditorUiEvent) -> Unit,
    onTemplate: (TemplateEditorAction) -> Unit,
    onLibrary: () -> Unit,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
    onEditCommentRegion: () -> Unit,
    onFullscreen: () -> Unit,
) {
    val style = state.style
    val videoAvailable = state.video?.available == true
    CanvasRatioControls(state, outputChoices, onEvent)
    if (videoAvailable) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SectionTitle(stringResource(R.string.video_fit_title))
        VideoRegionWarning(style) { onRestoreFullFrame(style, onEvent) }
        Choices(
            R.string.video_fit_title,
            listOf(VideoFitMode.Fit, VideoFitMode.Crop),
            style.videoFitMode,
            {
                stringResource(if (it == VideoFitMode.Fit) R.string.video_fit_contain else R.string.video_fit_cover)
            },
            showLabel = false,
        ) { onEvent(EditorUiEvent.StyleChanged(style.copy(videoFitMode = it))) }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = { onRestoreFullFrame(style, onEvent) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.canvas_fit_reset))
            }
        }
        Button(
            onClick = onFullscreen,
            modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.action).testTag("canvas-fullscreen-adjust"),
            shape = MaterialTheme.shapes.medium,
        ) { Text(stringResource(R.string.canvas_fullscreen_adjust)) }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    SectionTitle(stringResource(R.string.canvas_background_section))
    BackgroundControls(style, onSolid = { onEvent(EditorUiEvent.SolidBackgroundChanged(it)) },
        onTemplate = onTemplate, onLibrary = onLibrary, loadImage = loadImage)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    SectionTitle(stringResource(R.string.canvas_layout_section))
    ToolRow(stringResource(R.string.workbench_region), onClick = onEditCommentRegion)
    WorkspaceMessageHint(stringResource(R.string.workbench_region_hint))
}

@Composable
internal fun ClipsPanelContent(
    state: EditorUiState,
    playback: EditorPlayback,
    onEvent: (EditorUiEvent) -> Unit,
    onViewAi: () -> Unit,
    onPreviewClip: (com.pockt48.lrc_to_cc_video.domain.model.ProjectClip) -> Unit = {},
) {
    var clipTab by rememberSaveable { mutableStateOf(ClipTab.Range) }
    ClipsListSection(state, onViewAi, onPreviewClip)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text(
        stringResource(R.string.clips_time_settings),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.testTag("clips-time-settings"),
    )
    WorkspaceSecondaryTabs(ClipTab.entries, clipTab, { stringResource(it.label) }, { clipTab = it })
    when (clipTab) {
        ClipTab.Range -> ExportRangeControls(state, playback) {
            onEvent(EditorUiEvent.ExportRangeChanged(it))
        }
        ClipTab.Sync -> TimeSyncControls(state, onEvent, playback)
    }
}

@Composable
private fun ClipsListSection(
    state: EditorUiState,
    onViewAi: () -> Unit,
    onPreviewClip: (com.pockt48.lrc_to_cc_video.domain.model.ProjectClip) -> Unit,
) {
    val clips = state.clips
    Column(Modifier.fillMaxWidth().testTag("clips-list"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (clips.isEmpty()) stringResource(R.string.clips_title)
                else stringResource(R.string.clips_count, clips.size),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (clips.isNotEmpty()) {
                Text(
                    stringResource(R.string.clips_selected_count, clips.count { it.selected }),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (clips.isEmpty()) {
            Surface(
                Modifier.fillMaxWidth().testTag("clips-empty"),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.clips_empty_title), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.clips_empty_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            OutlinedButton(
                onClick = onViewAi,
                modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.touch),
                shape = MaterialTheme.shapes.medium,
            ) { Text(stringResource(R.string.clips_view_ai)) }
        } else {
            clips.forEachIndexed { index, clip ->
                val locateDescription = stringResource(R.string.clips_locate, clip.title)
                Surface(
                    Modifier.fillMaxWidth().testTag("clip.${clip.id}.row"),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier.size(28.dp).clip(CircleShape)
                                .background(
                                    if (clip.selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (clip.selected) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                clip.title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${formatTimelineTime(clip.range.startUs)} – ${formatTimelineTime(clip.range.endUs ?: 0L)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (clip.recommendationRef != null) {
                            Text(
                                "AI",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        TextButton(
                            onClick = { onPreviewClip(clip) },
                            enabled = state.ready,
                            modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)
                                .testTag("clip.${clip.id}.locate")
                                .semantics {
                                    contentDescription = locateDescription
                                },
                        ) {
                            WorkspaceGlyph(
                                Glyph.Play,
                                null,
                                Modifier.size(20.dp),
                                MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun WorkspaceMessageHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
