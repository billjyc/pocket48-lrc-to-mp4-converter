package com.pockt48.lrc_to_cc_video.ui.editor

import android.graphics.Bitmap
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.visualAspect
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSecondaryTabs
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import kotlinx.coroutines.CancellationException
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomTemplateEditorScreen(
    state: CustomTemplateUiState,
    editor: EditorUiState,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    loadImage: suspend (BackgroundImage, Int) -> Bitmap,
    onEvent: (CustomTemplateEvent) -> Unit,
    onPick: () -> Unit,
    onClose: () -> Unit,
    initialAction: TemplateEditorAction = TemplateEditorAction.Region,
    onActionHandled: () -> Unit = {},
    showOutputSettings: Boolean = true,
) {
    val background = state.background
    var mode by rememberSaveable(background?.image?.id) { mutableStateOf(TemplateCanvasMode.Region) }
    var tab by rememberSaveable(background?.image?.id) { mutableStateOf(TemplateEditorTab.Region) }
    var saveMenu by rememberSaveable { mutableStateOf(false) }
    var resetZoom by rememberSaveable { mutableIntStateOf(0) }
    var precision by rememberSaveable { mutableStateOf(false) }
    var styleExpanded by rememberSaveable { mutableStateOf(false) }
    var nameDialog by rememberSaveable { mutableStateOf(false) }
    var saveAsNew by rememberSaveable { mutableStateOf(false) }
    var overwriteName by rememberSaveable(state.editingId) { mutableStateOf<String?>(null) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(initialAction, state.working) {
        if (!state.working) when (initialAction) {
            TemplateEditorAction.Region -> Unit
            TemplateEditorAction.Pick -> {
                onActionHandled()
                onPick()
            }
            TemplateEditorAction.Save -> {
                nameDialog = state.canSave
                onActionHandled()
            }
        }
    }
    val position = androidx.compose.runtime.key("templatePositionUs") {
        rememberSaveable(background?.image?.id) { mutableLongStateOf(-1) }
    }
    val back = {
        if (styleExpanded) {
            styleExpanded = false
        } else if (mode == TemplateCanvasMode.Preview) {
            mode = TemplateCanvasMode.Region
            tab = TemplateEditorTab.Region
        } else if (!state.working) {
            if (state.dirty) confirmDiscard = true else {
                onEvent(CustomTemplateEvent.Discard)
                onClose()
            }
        }
    }
    BackHandler(onBack = back)
    LaunchedEffect(mode, editor.document, state.style.offsetMs) {
        if (mode == TemplateCanvasMode.Preview) {
            onEvent(CustomTemplateEvent.PreparePreview(editor.document?.comments.orEmpty()))
        }
    }
    val previewTimeline = state.previewTimeline
    val sampleFirst = stringResource(R.string.template_sample_message_first)
    val sampleSecond = stringResource(R.string.template_sample_message_second)
    val sampleThird = stringResource(R.string.template_sample_message_third)
    val samplePreview = remember(sampleFirst, sampleSecond, sampleThird) {
        listOf(
            Comment(0L, "云野z", sampleFirst),
            Comment(900L, "DELULU", sampleSecond),
            Comment(1_800L, "七露", sampleThird),
        )
    }
    WorkspaceScaffold(
        title = stringResource(R.string.template_title),
        onBack = back,
        actions = {
            TextButton(onClick = { saveAsNew = false; nameDialog = true }, enabled = state.canSave,
                modifier = Modifier.testTag("template-save")) {
                Text(stringResource(R.string.workspace_save_action), fontWeight = FontWeight.SemiBold)
            }
            Box {
                IconButton(onClick = { saveMenu = true }, enabled = !state.working) {
                    WorkspaceGlyph(Glyph.More, stringResource(R.string.workspace_more_actions))
                }
                DropdownMenu(saveMenu, onDismissRequest = { saveMenu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.template_save)) }, enabled = state.canSave,
                        onClick = { saveMenu = false; saveAsNew = false; nameDialog = true })
                    if (state.editingId != null) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.ux05_template_save_as)) },
                            enabled = state.canSave, modifier = Modifier.testTag("template-save-as"),
                            onClick = { saveMenu = false; saveAsNew = true; nameDialog = true })
                    }
                }
            }
        },
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding).imePadding()) { inset ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = minOf(inset, 12.dp), vertical = 8.dp)) {
                val wide = maxWidth >= 620.dp
                val layout = if (wide && !state.imageMissing && mode != TemplateCanvasMode.Preview) {
                    TemplateLayout.SideBySide
                } else TemplateLayout.Stacked
                val canvasHeight = if (layout == TemplateLayout.SideBySide) minOf(maxHeight, 460.dp)
                    else (maxHeight * .42f).coerceIn(90.dp, 340.dp).coerceAtMost((maxHeight - 160.dp).coerceAtLeast(60.dp))
                val canvas: @Composable (Modifier) -> Unit = { modifier ->
                    if (!state.imageMissing) {
                        if (styleExpanded) {
                            val frame = rememberMonitorFrame(samplePreview, state.style, createPreview) { 2_400_000L }
                            MonitorCanvas(state.style.size, frame, false, canvasHeight, modifier.fillMaxWidth().height(canvasHeight))
                        } else if (mode == TemplateCanvasMode.Preview) {
                            val displayTimeline = previewTimeline.ifEmpty { samplePreview }
                            VideoPreview(displayTimeline, state.style, state.style.duration(displayTimeline),
                                createPreview, position, modifier.fillMaxWidth(), editor.effectiveFrameRateFps)
                        } else if (background == null) {
                            Box(modifier.fillMaxWidth().height(canvasHeight).background(ViewerMatte)) {
                                RegionCanvas(
                                    state.style.size.width, state.style.size.height, null,
                                    Color(state.style.background), state.style.solidRegion,
                                    stringResource(R.string.ue101_template_canvas),
                                    { onEvent(CustomTemplateEvent.RegionChanged(it)) },
                                    Modifier.matchParentSize(), mode == TemplateCanvasMode.Browse, resetZoom,
                                )
                            }
                        } else {
                            val loaded by rememberTemplateBitmap(background.image, 1920, loadImage)
                            Box(modifier.fillMaxWidth().height(canvasHeight)
                                .background(ViewerMatte), contentAlignment = Alignment.Center) {
                                loaded?.getOrNull()?.let {
                                    TemplateRegionCanvas(background.image, it, background.region,
                                        mode == TemplateCanvasMode.Browse, resetZoom,
                                        { region -> onEvent(CustomTemplateEvent.RegionChanged(region)) },
                                        Modifier.matchParentSize())
                                }
                                if (loaded?.isFailure == true) {
                                    WorkspaceMessage(stringResource(R.string.template_load_failed), error = true)
                                }
                            }
                        }
                    }
                }
                val tabsRow: @Composable () -> Unit = {
                    if (!state.imageMissing) {
                        WorkspaceSecondaryTabs(TemplateEditorTab.entries, tab, { stringResource(it.label) }, {
                            tab = it
                            mode = when {
                                it == TemplateEditorTab.Preview -> TemplateCanvasMode.Preview
                                mode == TemplateCanvasMode.Preview -> TemplateCanvasMode.Region
                                else -> mode
                            }
                        }, enabled = !state.working)
                    }
                }
                val controls: @Composable (Modifier) -> Unit = { modifier ->
                    Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column {
                            if (styleExpanded) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text(stringResource(R.string.studio_text_motion), Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall)
                                    TextButton(onClick = { styleExpanded = false }) {
                                        Text(stringResource(R.string.template_style_done))
                                    }
                                }
                                StyleControls(state.style, state.canSave, showRegionHints = true) {
                                    onEvent(CustomTemplateEvent.StyleChanged(it))
                                }
                            } else {
                                tabsRow()
                                val scroll = key(tab) { rememberScrollState() }
                                Column(
                                    Modifier.fillMaxWidth().verticalScroll(scroll).padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    if (state.working) WorkspaceMessage(stringResource(R.string.template_working))
                                    state.error?.let { WorkspaceMessage(it, error = true) }
                                    state.savedName?.let { WorkspaceMessage(stringResource(R.string.template_saved, it)) }
                                    if (state.imageMissing) WorkspaceMessage(stringResource(R.string.template_missing), error = true)
                                    when (if (state.imageMissing) TemplateEditorTab.Background else tab) {
                                        TemplateEditorTab.Region -> {
                                            val region = state.style.commentRegion
                                            Choices(
                                                R.string.template_tab_region,
                                                listOf(TemplateCanvasMode.Region, TemplateCanvasMode.Browse), mode,
                                                { stringResource(if (it == TemplateCanvasMode.Region) R.string.template_region_mode
                                                    else R.string.template_pan) },
                                                enabled = state.canSave, showLabel = false,
                                            ) { mode = it }
                                            WorkspaceMessage(stringResource(when {
                                                mode == TemplateCanvasMode.Browse -> R.string.template_pan_hint
                                                background == null -> R.string.ue101_template_region_hint
                                                else -> R.string.template_selection_hint
                                            }))
                                            Text(
                                                stringResource(R.string.template_region_percent, (region.width * 100).roundToInt(),
                                                    (region.height * 100).roundToInt()),
                                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                                            )
                                            MediaInfoRow {
                                                if (background != null) {
                                                    CanvasChoice(stringResource(R.string.template_precision), enabled = state.canSave) {
                                                        onEvent(CustomTemplateEvent.ClearAdjustmentError)
                                                        precision = true
                                                    }
                                                }
                                                CanvasChoice(stringResource(R.string.template_reset_region), enabled = state.canSave) {
                                                    onEvent(CustomTemplateEvent.RegionChanged(NormalizedRect.Default))
                                                }
                                                CanvasChoice(stringResource(R.string.template_reset_zoom), enabled = state.canSave) {
                                                    resetZoom++
                                                }
                                            }
                                        }
                                        TemplateEditorTab.Background -> {
                                            BackgroundOptions(state.style, onPick, !state.working) {
                                                onEvent(CustomTemplateEvent.SolidColor(it))
                                            }
                                            if (background != null) WorkspaceMessage(stringResource(R.string.template_fit_hint))
                                        }
                                        TemplateEditorTab.Spec -> {
                                            if (showOutputSettings) {
                                                Text(stringResource(R.string.studio_aspect), style = MaterialTheme.typography.titleSmall)
                                                AspectChoices(state.style.size.visualAspect, enabled = state.canSave) {
                                                    onEvent(CustomTemplateEvent.StyleChanged(state.style.copy(size = it.sizes[1])))
                                                }
                                                WorkspaceMessage(stringResource(R.string.ue101_template_aspect_hint))
                                            }
                                            Surface(
                                                onClick = { styleExpanded = true }, enabled = state.canSave,
                                                shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            ) {
                                                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                    WorkspaceGlyph(Glyph.Type, null, tint = MaterialTheme.colorScheme.primary)
                                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                        Text(stringResource(R.string.studio_text_motion), style = MaterialTheme.typography.titleSmall)
                                                        Text(stringResource(R.string.template_style_summary, state.style.font,
                                                            state.style.visible, state.style.animationMs),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                    WorkspaceGlyph(Glyph.Chevron, null)
                                                }
                                            }
                                        }
                                        TemplateEditorTab.Preview -> Unit
                                    }
                                }
                            }
                        }
                    }
                }
                val frame = Modifier.clip(MaterialTheme.shapes.large)
                if (layout == TemplateLayout.SideBySide) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        canvas(Modifier.weight(1f).then(frame))
                        controls(Modifier.weight(1f).fillMaxHeight())
                    }
                } else if (mode == TemplateCanvasMode.Preview) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        tabsRow()
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            canvas(frame)
                            if (previewTimeline.isEmpty()) {
                                WorkspaceMessage(stringResource(R.string.template_no_lrc), Modifier.testTag("template-sample-preview"))
                            }
                            state.error?.let { WorkspaceMessage(it, error = true) }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        canvas(frame)
                        controls(Modifier.fillMaxWidth().weight(1f, fill = false))
                    }
                }
            }
        }
    }
    if (precision && background != null) {
        RegionPrecisionDialog(state, onClose = { precision = false }, onAdjust = { values, pixels ->
            onEvent(CustomTemplateEvent.Adjust(values, pixels))
        })
    }
    val currentName = state.editingName ?: background?.name.orEmpty()
    if (nameDialog) {
        val initialName = if (saveAsNew) stringResource(R.string.template_copy_name, currentName) else currentName
        TemplateNameDialog(if (saveAsNew) R.string.ux05_template_save_as else R.string.template_save, initialName,
            { nameDialog = false }) {
            nameDialog = false
            if (state.editingId != null && !saveAsNew) overwriteName = it
            else onEvent(CustomTemplateEvent.Save(it, asNew = saveAsNew))
        }
    }
    overwriteName?.let { name ->
        TemplateOverwriteDialog(currentName, onClose = { overwriteName = null }) {
            overwriteName = null
            onEvent(CustomTemplateEvent.Save(name))
        }
    }
    if (confirmDiscard) {
        AlertDialog(onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.template_discard_title)) },
            confirmButton = { TextButton(onClick = {
                confirmDiscard = false
                onEvent(CustomTemplateEvent.Discard)
                onClose()
            }) { Text(stringResource(R.string.template_discard)) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.template_continue)) } })
    }
}

internal enum class TemplateEditorAction { Region, Pick, Save }

private enum class TemplateCanvasMode { Region, Browse, Preview }

private enum class TemplateEditorTab(@param:androidx.annotation.StringRes val label: Int) {
    Region(R.string.template_tab_region), Background(R.string.canvas_background),
    Spec(R.string.template_tab_spec), Preview(R.string.template_tab_preview),
}
private enum class TemplateLayout { SideBySide, Stacked }

@Composable
private fun RegionPrecisionDialog(
    state: CustomTemplateUiState,
    onClose: () -> Unit,
    onAdjust: (List<String>, Boolean) -> Unit,
) {
    val background = checkNotNull(state.background)
    var pixels by rememberSaveable { mutableStateOf(false) }
    val region = background.region
    val fit = background.image.fit(state.style.size)
    val initial = if (pixels) listOf(fit.x(region.left), fit.y(region.top), fit.width * region.width, fit.height * region.height)
        else listOf(region.left * 100, region.top * 100, region.width * 100, region.height * 100)
    var values by rememberSaveable(pixels) { mutableStateOf(ArrayList(initial.map { String.format(Locale.ROOT, "%.4f", it) })) }
    val labels = listOf(R.string.template_field_x, R.string.template_field_y, R.string.template_field_width, R.string.template_field_height)
    LaunchedEffect(state.adjusted) { if (state.adjusted) onClose() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.template_precision)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!pixels, { pixels = false }, label = { Text(stringResource(R.string.muke_region_image_percent)) })
                    FilterChip(pixels, { pixels = true }, label = { Text(stringResource(R.string.template_pixels)) })
                }
                WorkspaceMessage(stringResource(if (pixels) R.string.template_pixel_hint else R.string.template_percent_hint))
                values.forEachIndexed { index, value ->
                    OutlinedTextField(value, { input -> values = ArrayList(values).also { it[index] = input } },
                        modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(labels[index])) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                }
                state.adjustmentError?.let { WorkspaceMessage(it, error = true) }
            }
        },
        confirmButton = { TextButton(onClick = { onAdjust(values, pixels) }) { Text(stringResource(R.string.template_apply)) } },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.template_cancel)) } },
    )
}

@Composable
internal fun TemplateNameDialog(
    title: Int,
    initial: String,
    onClose: () -> Unit,
    nameLabel: Int = R.string.template_name,
    onConfirm: (String) -> Unit,
) {
    var name by rememberSaveable(initial) { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onClose, title = { Text(stringResource(title)) },
        text = {
            OutlinedTextField(name, { name = it }, label = { Text(stringResource(nameLabel)) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.trim().length in 1..80) {
                Text(stringResource(R.string.template_complete))
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.template_cancel)) } })
}

@Composable
internal fun rememberTemplateBitmap(image: BackgroundImage, maxSide: Int, load: suspend (BackgroundImage, Int) -> Bitmap) =
    produceState<Result<Bitmap>?>(null, image, maxSide) {
        value = null
        try {
            value = Result.success(load(image, maxSide))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("CustomTemplateEditor", "Could not load a template image", error)
            value = Result.failure(error)
        }
    }
