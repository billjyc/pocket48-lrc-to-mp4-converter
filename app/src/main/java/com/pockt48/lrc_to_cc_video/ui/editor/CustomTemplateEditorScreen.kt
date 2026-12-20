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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.font.FontWeight
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceChoiceChip
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceFooter
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSecondaryTabs
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.components.Choices
import com.pockt48.lrc_to_cc_video.ui.components.VideoDimensions
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceWidth
import com.pockt48.lrc_to_cc_video.ui.theme.ViewerMatte
import java.util.Locale
import kotlinx.coroutines.CancellationException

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
    var otherSizes by rememberSaveable { mutableStateOf(false) }
    var styleExpanded by rememberSaveable { mutableStateOf(false) }
    var nameDialog by rememberSaveable { mutableStateOf(false) }
    var saveAsNew by rememberSaveable { mutableStateOf(false) }
    var confirmApply by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(initialAction, state.working) {
        if (!state.working) when (initialAction) {
            TemplateEditorAction.Region -> Unit
            TemplateEditorAction.Pick -> {
                onActionHandled()
                onPick()
            }
            TemplateEditorAction.Save -> {
                nameDialog = state.canApply
                onActionHandled()
            }
        }
    }
    val position = androidx.compose.runtime.key("templatePositionUs") {
        rememberSaveable(background?.image?.id) { mutableLongStateOf(-1) }
    }
    val back = {
        if (mode == TemplateCanvasMode.Preview) {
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
            TextButton(onClick = { saveAsNew = false; nameDialog = true }, enabled = state.canApply,
                modifier = Modifier.testTag("template-save")) {
                Text(stringResource(R.string.workspace_save_action), fontWeight = FontWeight.SemiBold)
            }
            Box {
                IconButton(onClick = { saveMenu = true }, enabled = !state.working) {
                    WorkspaceGlyph(Glyph.More, stringResource(R.string.workspace_more_actions))
                }
                DropdownMenu(saveMenu, onDismissRequest = { saveMenu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.template_save)) }, enabled = state.canApply,
                        onClick = { saveMenu = false; saveAsNew = false; nameDialog = true })
                    if (state.editingId != null) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.ux05_template_save_as)) },
                            enabled = state.canApply, modifier = Modifier.testTag("template-save-as"),
                            onClick = { saveMenu = false; saveAsNew = true; nameDialog = true })
                    }
                }
            }
        },
        bottomBar = {
            WorkspaceFooter {
                OutlinedButton(onClick = { confirmApply = true }, enabled = state.canApply,
                    modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.action).testTag("template-apply"),
                    shape = MaterialTheme.shapes.medium) {
                    Text(stringResource(R.string.template_apply_action))
                }
            }
        },
    ) { padding ->
        WorkspaceWidth(Modifier.padding(padding).imePadding()) { inset ->
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = inset)) {
                val wide = maxWidth >= 620.dp
                val layout = if (wide && background != null && mode != TemplateCanvasMode.Preview) {
                    TemplateLayout.SideBySide
                } else TemplateLayout.Stacked
                val canvas: @Composable (Modifier) -> Unit = { modifier ->
                    if (background != null && !state.imageMissing) {
                        if (mode == TemplateCanvasMode.Preview) {
                            val displayTimeline = previewTimeline.ifEmpty { samplePreview }
                            VideoPreview(displayTimeline, state.style, state.style.duration(displayTimeline),
                                createPreview, position, modifier.fillMaxWidth(), editor.effectiveFrameRateFps)
                        } else {
                            val loaded by rememberTemplateBitmap(background.image, 1920, loadImage)
                            Box(modifier.fillMaxWidth().height(if (wide) 410.dp else 300.dp)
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
                    if (background != null && !state.imageMissing && !state.working) {
                        WorkspaceSecondaryTabs(TemplateEditorTab.entries, tab, { stringResource(it.label) }, {
                            tab = it
                            mode = when {
                                it == TemplateEditorTab.Preview -> TemplateCanvasMode.Preview
                                mode == TemplateCanvasMode.Preview -> TemplateCanvasMode.Region
                                else -> mode
                            }
                        })
                    }
                }
                val controls: @Composable (Modifier) -> Unit = { modifier ->
                    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.working) WorkspaceMessage(stringResource(R.string.template_working))
                        state.error?.let { WorkspaceMessage(it, error = true) }
                        state.savedName?.let { WorkspaceMessage(stringResource(R.string.template_saved, it)) }
                        if (state.imageMissing) WorkspaceMessage(stringResource(R.string.template_missing), error = true)
                        if (background == null) WorkspaceMessage(stringResource(R.string.template_pick_hint))
                        if (mode == TemplateCanvasMode.Preview && previewTimeline.isEmpty()) {
                            WorkspaceMessage(
                                stringResource(R.string.template_no_lrc),
                                Modifier.testTag("template-sample-preview"),
                            )
                        }
                        val editable = background != null && !state.imageMissing && !state.working
                        if (layout == TemplateLayout.SideBySide) tabsRow()
                        if (background == null || state.imageMissing || tab == TemplateEditorTab.Region) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = onPick, enabled = !state.working,
                                    modifier = Modifier.heightIn(min = WorkspaceSpacing.touch)) {
                                    Text(stringResource(if (background == null) R.string.template_choose_image else R.string.template_replace_image))
                                }
                                if (editable) {
                                    WorkspaceChoiceChip(mode == TemplateCanvasMode.Region, true,
                                        { mode = TemplateCanvasMode.Region }, { Text(stringResource(R.string.template_region_mode)) })
                                    WorkspaceChoiceChip(mode == TemplateCanvasMode.Browse, true,
                                        { mode = TemplateCanvasMode.Browse }, { Text(stringResource(R.string.template_pan)) })
                                    TextButton(onClick = { resetZoom++ }) { Text(stringResource(R.string.template_reset_zoom)) }
                                    TextButton(onClick = { onEvent(CustomTemplateEvent.RegionChanged(NormalizedRect.Default)) }) {
                                        Text(stringResource(R.string.template_reset_region))
                                    }
                                    TextButton(onClick = {
                                        onEvent(CustomTemplateEvent.ClearAdjustmentError)
                                        precision = true
                                    }) { Text(stringResource(R.string.template_precision)) }
                                }
                            }
                            if (editable) WorkspaceMessage(stringResource(if (mode == TemplateCanvasMode.Browse) R.string.template_pan_hint
                                else R.string.template_selection_hint))
                        }
                        if (editable && tab == TemplateEditorTab.Spec) {
                            if (showOutputSettings) {
                                if (state.sizes.isNotEmpty()) {
                                    Choices(R.string.template_output_size, state.sizes, state.style.size, { it.toString() }) {
                                        onEvent(CustomTemplateEvent.StyleChanged(state.style.copy(size = it)))
                                    }
                                } else {
                                    WorkspaceMessage(stringResource(R.string.template_no_size))
                                }
                                if (state.sizes.isNotEmpty()) {
                                    WorkspaceChoiceChip(otherSizes, true, { otherSizes = !otherSizes },
                                        { Text(stringResource(R.string.template_other_sizes)) })
                                }
                                if (otherSizes || state.sizes.isEmpty()) {
                                    VideoDimensions(state.style.size) {
                                        onEvent(CustomTemplateEvent.StyleChanged(state.style.copy(size = it)))
                                    }
                                }
                            }
                            WorkspaceMessage(stringResource(R.string.template_fit_hint))
                            WorkspaceChoiceChip(styleExpanded, true, { styleExpanded = !styleExpanded },
                                { Text(stringResource(R.string.studio_text_motion)) })
                            if (styleExpanded) TemplateStyleControls(state, onEvent)
                        }
                    }
                }
                if (layout == TemplateLayout.SideBySide) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        canvas(Modifier.weight(1f))
                        controls(Modifier.weight(1f).verticalScroll(rememberScrollState()))
                    }
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        tabsRow()
                        canvas(Modifier)
                        controls(Modifier)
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
    if (nameDialog) {
        val initialName = if (saveAsNew) stringResource(R.string.template_copy_name, background?.name.orEmpty())
            else background?.name.orEmpty()
        TemplateNameDialog(if (saveAsNew) R.string.ux05_template_save_as else R.string.template_save, initialName,
            { nameDialog = false }) {
            onEvent(CustomTemplateEvent.Save(it, asNew = saveAsNew))
            nameDialog = false
        }
    }
    if (confirmApply) {
        // D2：默认每次打开都不勾选；取消不提交任何配置。
        var applyTiming by rememberSaveable { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { confirmApply = false },
            title = { Text(stringResource(R.string.template_apply)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.small)) {
                    Text(stringResource(R.string.style_template_apply_scope))
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.touch)
                            .toggleable(value = applyTiming, role = Role.Checkbox, onValueChange = { applyTiming = it })
                            .testTag("template-apply-timing"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = applyTiming, onCheckedChange = null)
                        Text(
                            stringResource(R.string.style_template_apply_timing),
                            Modifier.padding(start = WorkspaceSpacing.small),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = {
                confirmApply = false
                onEvent(CustomTemplateEvent.Apply(applyTiming))
            }, modifier = Modifier.testTag("template-apply-confirm")) {
                Text(stringResource(R.string.template_apply))
            } },
            dismissButton = { TextButton(onClick = { confirmApply = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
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

@Composable
private fun TemplateStyleControls(state: CustomTemplateUiState, onEvent: (CustomTemplateEvent) -> Unit) {
    val style = state.style
    val region = state.background?.let { it.image.fit(style.size).project(it.region) }
    CommentTextControls(style, (region?.height ?: 0) < (style.row * style.visible + 18) * style.scale, {
        onEvent(CustomTemplateEvent.StyleChanged(it))
    })
    TimingField(state.offsetInput, R.string.editor_offset, R.string.editor_offset_hint, state.offsetError) {
        onEvent(CustomTemplateEvent.TimingChanged(it, state.durationInput))
    }
    TimingField(state.durationInput, R.string.editor_duration, R.string.editor_duration_hint, state.durationError) {
        onEvent(CustomTemplateEvent.TimingChanged(state.offsetInput, it))
    }
}

internal enum class TemplateEditorAction { Region, Pick, Save }

private enum class TemplateCanvasMode { Region, Browse, Preview }

private enum class TemplateEditorTab(@param:androidx.annotation.StringRes val label: Int) {
    Region(R.string.template_tab_region), Spec(R.string.template_tab_spec), Preview(R.string.template_tab_preview),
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
