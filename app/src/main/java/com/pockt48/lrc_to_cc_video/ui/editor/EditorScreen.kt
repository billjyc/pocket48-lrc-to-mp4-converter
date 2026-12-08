package com.pockt48.lrc_to_cc_video.ui.editor

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorScreen(
    model: EditorViewModel,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state by model.uiState.collectAsStateWithLifecycle()
    var askedNotifications by rememberSaveable { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.onEvent(EditorUiEvent.ImportFile(uri.toString()))
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Notifications, it))
    }
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.onEvent(EditorUiEvent.PermissionReturned(ExportPermission.Storage, it))
    }
    LaunchedEffect(model) {
        model.permissions.collect { permission ->
            when (permission) {
                ExportPermission.Storage -> storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                ExportPermission.Notifications -> {
                    askedNotifications = true
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    EditorContent(
        state = state,
        onEvent = model::onEvent,
        onPick = { picker.launch(arrayOf("*/*")) },
        onGenerate = {
            val permission = when {
                Build.VERSION.SDK_INT == 28 && context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ->
                    ExportPermission.Storage
                Build.VERSION.SDK_INT >= 33 && !askedNotifications &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ->
                    ExportPermission.Notifications
                else -> null
            }
            model.onEvent(EditorUiEvent.Generate(permission))
        },
        createPreview = createPreview,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorContent(
    state: EditorUiState,
    onEvent: (EditorUiEvent) -> Unit,
    onPick: () -> Unit,
    onGenerate: () -> Unit,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val document = state.document
    val style = state.style
    val export = state.export
    val working = export as? ExportState.Working
    val timeline = state.timeline
    val duration = state.durationMs
    var showStyle by rememberSaveable { mutableStateOf(false) }
    var showErrors by remember(document) { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("直播弹幕视频", style = MaterialTheme.typography.headlineMedium)
        Section {
            Text("导入留言", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = state.address,
                onValueChange = { onEvent(EditorUiEvent.AddressChanged(it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("LRC 文件链接") },
                placeholder = { Text("https://…/comments.lrc") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                enabled = state.canImport,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onEvent(EditorUiEvent.ImportLink) },
                    enabled = state.canImport && state.address.isNotBlank(),
                ) { Text("读取链接") }
                OutlinedButton(
                    onClick = onPick,
                    enabled = state.canImport,
                ) { Text("选择本地 LRC") }
            }
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.importError?.let { ErrorText(it) }
            if (document != null) {
                Text("${state.sourceName} · ${document.comments.size} 条留言")
                document.comments.lastOrNull()?.let { Text("末条留言 ${timestamp(it.timeMs)}") }
                if (document.errors.isNotEmpty()) {
                    TextButton(onClick = { showErrors = true }) {
                        Text("查看 ${document.errors.size} 行解析错误")
                    }
                }
            }
        }

        if (state.ready) {
            Section {
                val change = { style: VideoStyle -> onEvent(EditorUiEvent.StyleChanged(style)) }
                TextButton(onClick = { showStyle = !showStyle }) {
                    Text(if (showStyle) "收起视频样式" else "设置视频样式")
                }
                if (showStyle) {
                    Choices("背景", listOf("绿幕" to VideoStyle.GREEN, "蓝幕" to VideoStyle.BLUE), style.background) {
                        change(style.copy(background = it))
                    }
                    if (style.background == VideoStyle.GREEN && style.nickname == VideoStyle().nickname) {
                        Text("黄绿色昵称可能被剪映的绿幕抠图去掉。可调整昵称颜色，或使用蓝幕。")
                    }
                    Choices("分辨率", VideoSize.entries.map { it.toString() to it }, style.size) {
                        change(style.copy(size = it))
                    }
                    Choices("滚动时长", listOf("0.15 秒" to 150, "0.25 秒" to 250, "0.5 秒" to 500), style.animationMs) {
                        change(style.copy(animationMs = it))
                    }
                    NumberSlider("显示条数", style.visible, 3..8, " 条") { change(style.copy(visible = it)) }
                    NumberSlider("字号", style.font, 18..40, " px") { change(style.copy(font = it)) }
                    NumberSlider("最小行高", style.row, 34..100, " px") { change(style.copy(row = it)) }
                    Text("长留言会自动换行；超出单条可用高度时以省略号结束。")
                    if (style.visible * style.row + 18 > 480) {
                        Text("留言区高度有限，超出画布的旧留言会从顶部裁剪。")
                    }
                    OutlinedTextField(
                        state.nicknameInput,
                        { onEvent(EditorUiEvent.NicknameChanged(it)) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("昵称颜色（#RRGGBB）") },
                        isError = state.nicknameError,
                        singleLine = true,
                    )
                    OutlinedTextField(
                        state.offsetInput,
                        { onEvent(EditorUiEvent.OffsetChanged(it)) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("时间偏移（秒）") },
                        supportingText = { Text("负数提前，移到起点之前的留言从 0 秒开始") },
                        isError = state.offsetError,
                        singleLine = true,
                    )
                    OutlinedTextField(
                        state.durationInput,
                        { onEvent(EditorUiEvent.DurationChanged(it)) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("总时长（秒，可留空）") },
                        supportingText = { Text("留空时在最后一条留言后再保留 3 秒") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = state.durationError,
                        singleLine = true,
                    )
                }
                state.settingsError?.let { ErrorText(it) }
            }
        }

        if (timeline.isNotEmpty()) {
            Section {
                Text("预览", style = MaterialTheme.typography.titleMedium)
                VideoPreview(timeline, style, duration, createPreview)
                Text("预计输出 ${timestamp(duration)} · 30 FPS · 无音频")
                if (timeline.last().timeMs >= duration) Text("超出总时长的留言不会出现在视频里。")
                if (!state.formValid) ErrorText("请修正颜色或时间字段后再生成。")
                if (working == null) {
                    Button(
                        enabled = state.canExport,
                        onClick = {
                            actionError = null
                            onGenerate()
                        },
                    ) { Text("生成 MP4 并保存相册") }
                }
            }
        }

        if (export != ExportState.Idle || actionError != null || state.exportError != null) {
            Section {
                when (val state = export) {
                    is ExportState.Working -> {
                        Text(when {
                            state.cancelling -> "正在取消…"
                            state.saving -> "正在保存到相册…"
                            else -> "正在生成视频 · ${state.progress}%"
                        })
                        LinearProgressIndicator(progress = { state.progress / 100f }, Modifier.fillMaxWidth())
                        OutlinedButton(
                            enabled = !state.cancelling,
                            onClick = { onEvent(EditorUiEvent.CancelExport(state.id)) },
                        ) { Text("取消生成") }
                    }
                    is ExportState.Saved -> {
                        Text("已保存到相册")
                        Text(state.filename)
                        OutlinedButton(onClick = {
                            val uri = android.net.Uri.parse(state.uri)
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "video/mp4"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                clipData = ClipData.newUri(context.contentResolver, state.filename, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            try {
                                context.startActivity(Intent.createChooser(share, "分享弹幕视频"))
                            } catch (error: Exception) {
                                actionError = error.localizedMessage ?: "无法打开系统分享"
                            }
                        }) { Text("系统分享") }
                    }
                    is ExportState.Failed -> ErrorText(state.message)
                    is ExportState.Cancelled -> Text("已取消生成")
                    is ExportState.Interrupted -> Text("上一次导出已中断，请重新导入并生成。")
                    ExportState.Idle -> Unit
                }
                state.exportError?.let { ErrorText(it) }
                actionError?.let { ErrorText(it) }
            }
        }
    }
    if (showErrors && document != null) {
        AlertDialog(
            onDismissRequest = { showErrors = false },
            title = { Text("解析错误") },
            text = {
                androidx.compose.foundation.lazy.LazyColumn {
                    items(document.errors.size) { index ->
                        val error = document.errors[index]
                        Text("第 ${error.line} 行 · ${error.reason}", Modifier.padding(vertical = 4.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showErrors = false }) { Text("关闭") } },
        )
    }
}

@Composable
private fun Section(content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(label: String, choices: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    Text(label)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((title, value) in choices) {
            FilterChip(selected == value, { onSelect(value) }, label = { Text(title) })
        }
    }
}

@Composable
private fun NumberSlider(label: String, value: Int, range: IntRange, unit: String, change: (Int) -> Unit) {
    Text("$label · $value$unit")
    Slider(value.toFloat(), { change(it.roundToInt()) }, valueRange = range.first.toFloat()..range.last.toFloat())
}

@Composable
private fun ErrorText(text: String) = Text(text, color = MaterialTheme.colorScheme.error)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoPreview(
    timeline: List<Comment>,
    style: VideoStyle,
    duration: Long,
    createPreview: (List<Comment>, VideoStyle) -> PreviewPainter,
) {
    val renderer = remember(timeline, style, createPreview) { createPreview(timeline, style) }
    var time by remember(timeline, duration) {
        mutableFloatStateOf((timeline.first().timeMs - 350).coerceIn(0L, duration).toFloat())
    }
    var playing by remember(timeline, duration) { mutableStateOf(false) }
    var mock by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(playing, timeline, duration) {
        if (playing) {
            val start = withFrameNanos { it }
            val from = time
            while (playing) {
                withFrameNanos { now ->
                    time = (from + (now - start) / 1_000_000f).coerceAtMost(duration.toFloat())
                    if (time >= duration) playing = false
                }
            }
        }
    }
    val width = style.size.width
    val height = style.size.height
    Canvas(Modifier.fillMaxWidth().aspectRatio(width.toFloat() / height)) {
        val canvas = drawContext.canvas.nativeCanvas
        canvas.save()
        canvas.scale(size.width / width, size.height / height)
        renderer.draw(canvas, (time * 1000).roundToLong(), mock)
        canvas.restore()
    }
    Text(timestamp(time.roundToLong()))
    Slider(
        value = time,
        onValueChange = { value -> playing = false; time = value },
        valueRange = 0f..duration.toFloat(),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            if (!playing && time >= duration) time = 0f
            playing = !playing
        }) { Text(if (playing) "暂停" else "播放") }
        FilterChip(mock, { mock = !mock }, label = { Text("模拟抠图") })
    }
}

internal fun interface PreviewPainter {
    fun draw(canvas: android.graphics.Canvas, timeUs: Long, mock: Boolean)
}

private fun timestamp(ms: Long): String = String.format(
    Locale.ROOT, "%02d:%02d:%02d.%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000,
)
