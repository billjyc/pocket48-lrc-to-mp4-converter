package com.pockt48.lrc_to_cc_video.ui.editor

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.LineError
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import kotlin.math.roundToInt

private val backgroundOptions = listOf(VideoStyle.GREEN, VideoStyle.BLUE)
private val animationOptions = listOf(150, 250, 500)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ImportSection(
    address: String,
    enabled: Boolean,
    loading: Boolean,
    document: LrcDocument?,
    sourceName: String,
    error: String?,
    onAddress: (String) -> Unit,
    onImportLink: () -> Unit,
    onPick: () -> Unit,
    onShowErrors: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Section(modifier) {
        Text(stringResource(R.string.editor_import), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = address,
            onValueChange = onAddress,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.editor_url)) },
            placeholder = { Text(stringResource(R.string.editor_url_example)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            enabled = enabled,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onImportLink,
                enabled = enabled && address.isNotBlank(),
            ) { Text(stringResource(R.string.editor_read_url)) }
            OutlinedButton(
                onClick = onPick,
                enabled = enabled,
            ) { Text(stringResource(R.string.editor_pick_file)) }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { ErrorText(it) }
        if (document != null) {
            Text(stringResource(R.string.editor_imported, sourceName, document.comments.size))
            document.comments.lastOrNull()?.let { Text(stringResource(R.string.editor_last_comment, timestamp(it.timeMs))) }
            if (document.errors.isNotEmpty()) {
                TextButton(onClick = onShowErrors) {
                    Text(stringResource(R.string.editor_error_count, document.errors.size))
                }
            }
        }
    }
}

@Composable
internal fun StyleSection(
    state: EditorStyleFields,
    onEvent: (EditorUiEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showStyle by rememberSaveable { mutableStateOf(false) }
    Section(modifier) {
        val style = state.style
        val change = { value: VideoStyle -> onEvent(EditorUiEvent.StyleChanged(value)) }
        TextButton(onClick = { showStyle = !showStyle }) {
            Text(stringResource(if (showStyle) R.string.editor_style_hide else R.string.editor_style_show))
        }
        if (showStyle) {
            Choices(R.string.editor_background, backgroundOptions, style.background, {
                stringResource(if (it == VideoStyle.GREEN) R.string.editor_green else R.string.editor_blue)
            }) {
                change(style.copy(background = it))
            }
            if (style.background == VideoStyle.GREEN && style.nickname == VideoStyle.DEFAULT_NICKNAME) {
                Text(stringResource(R.string.editor_green_hint))
            }
            Choices(R.string.editor_resolution, VideoSize.entries, style.size, { it.toString() }) {
                change(style.copy(size = it))
            }
            Choices(R.string.editor_animation, animationOptions, style.animationMs, {
                stringResource(R.string.editor_seconds, (it / 1000.0).toString())
            }) {
                change(style.copy(animationMs = it))
            }
            NumberSlider(R.string.editor_visible, style.visible, 3..8, R.string.editor_value_rows) { change(style.copy(visible = it)) }
            NumberSlider(R.string.editor_font, style.font, 18..40, R.string.editor_value_px) { change(style.copy(font = it)) }
            NumberSlider(R.string.editor_row, style.row, 34..100, R.string.editor_value_px) { change(style.copy(row = it)) }
            Text(stringResource(R.string.editor_wrap_hint))
            if (state.mayCropOldComments) {
                Text(stringResource(R.string.editor_crop_hint))
            }
            OutlinedTextField(
                state.nicknameInput,
                { onEvent(EditorUiEvent.NicknameChanged(it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.editor_nickname)) },
                isError = state.nicknameError,
                singleLine = true,
            )
            OutlinedTextField(
                state.offsetInput,
                { onEvent(EditorUiEvent.OffsetChanged(it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.editor_offset)) },
                supportingText = { Text(stringResource(R.string.editor_offset_hint)) },
                isError = state.offsetError,
                singleLine = true,
            )
            OutlinedTextField(
                state.durationInput,
                { onEvent(EditorUiEvent.DurationChanged(it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.editor_duration)) },
                supportingText = { Text(stringResource(R.string.editor_duration_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = state.durationError,
                singleLine = true,
            )
        }
        state.settingsError?.let { ErrorText(it) }
    }
}

@Composable
internal fun ExportSection(
    export: ExportState,
    exportError: String?,
    actionError: String?,
    onShareError: (String) -> Unit,
    onCancel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.editor_share_title)
    val shareFailure = stringResource(R.string.editor_share_failed)
    if (export != ExportState.Idle || actionError != null || exportError != null) {
        Section(modifier) {
            when (export) {
                is ExportState.Working -> {
                    Text(when {
                        export.cancelling -> stringResource(R.string.editor_cancelling)
                        export.saving -> stringResource(R.string.editor_saving)
                        else -> stringResource(R.string.editor_encoding, export.progress)
                    })
                    LinearProgressIndicator(progress = { export.progress / 100f }, Modifier.fillMaxWidth())
                    OutlinedButton(
                        enabled = !export.cancelling,
                        onClick = { onCancel(export.id) },
                    ) { Text(stringResource(R.string.editor_cancel)) }
                }
                is ExportState.Saved -> {
                    Text(stringResource(R.string.editor_saved))
                    Text(export.filename)
                    OutlinedButton(onClick = {
                        val uri = Uri.parse(export.uri)
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "video/mp4"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            clipData = ClipData.newUri(context.contentResolver, export.filename, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        try {
                            context.startActivity(Intent.createChooser(share, shareTitle))
                        } catch (error: ActivityNotFoundException) {
                            onShareError(error.localizedMessage ?: shareFailure)
                        } catch (error: SecurityException) {
                            onShareError(error.localizedMessage ?: shareFailure)
                        }
                    }) { Text(stringResource(R.string.editor_share)) }
                }
                is ExportState.Failed -> ErrorText(export.message)
                is ExportState.Cancelled -> Text(stringResource(R.string.editor_cancelled))
                is ExportState.Interrupted -> Text(stringResource(R.string.editor_interrupted))
                ExportState.Idle -> Unit
            }
            exportError?.let { ErrorText(it) }
            actionError?.let { ErrorText(it) }
        }
    }
}

@Composable
internal fun ParseErrorsDialog(errors: List<LineError>, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.editor_parse_errors)) },
        text = {
            LazyColumn {
                items(errors, key = { it.line }) { error ->
                    Text(
                        stringResource(R.string.editor_parse_error_row, error.line, error.reason),
                        Modifier.padding(vertical = 4.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.editor_close)) } },
    )
}

@Composable
internal fun Section(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(
    @StringRes label: Int,
    choices: List<T>,
    selected: T,
    title: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    Text(stringResource(label))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (value in choices) {
            FilterChip(selected = selected == value, onClick = { onSelect(value) }, label = { Text(title(value)) })
        }
    }
}

@Composable
private fun NumberSlider(
    @StringRes label: Int,
    value: Int,
    range: IntRange,
    @StringRes format: Int,
    onChange: (Int) -> Unit,
) {
    Text(stringResource(format, stringResource(label), value))
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.roundToInt()) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
    )
}

@Composable
internal fun ErrorText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, color = MaterialTheme.colorScheme.error)
}
