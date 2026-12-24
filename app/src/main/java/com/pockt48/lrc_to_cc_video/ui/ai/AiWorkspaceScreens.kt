package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.ai.AiDanmakuRules
import com.pockt48.lrc_to_cc_video.R
import androidx.compose.ui.res.stringResource
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceScaffold
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import java.util.Locale

@Composable
internal fun AiLoginScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
) {
    val login = state.login
    WorkspaceScaffold(
        title = "连接 AI 服务",
        onBack = { onEvent(AiEvent.Back) },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding).imePadding()) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                Text("登录分析服务", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "使用 pocket48-summarizer 的网站账号。普通创作不需要登录。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = login.serverInput,
                    onValueChange = { onEvent(AiEvent.ServerAddressChanged(it)) },
                    modifier = Modifier.fillMaxWidth().testTag("ai-login-server"),
                    singleLine = true,
                    enabled = !login.submitting,
                    label = { Text("服务器地址") },
                    placeholder = { Text("https://你的服务器域名") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    value = login.username,
                    onValueChange = { onEvent(AiEvent.UsernameChanged(it)) },
                    modifier = Modifier.fillMaxWidth().testTag("ai-login-username"),
                    singleLine = true,
                    enabled = !login.submitting,
                    label = { Text("用户名") },
                    placeholder = { Text("服务端用户名") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    value = login.password,
                    onValueChange = { onEvent(AiEvent.PasswordChanged(it)) },
                    modifier = Modifier.fillMaxWidth().testTag("ai-login-password"),
                    singleLine = true,
                    enabled = !login.submitting,
                    label = { Text("密码") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onEvent(AiEvent.StartLogin) }),
                )
                if (login.error != null) {
                    AiNotice(login.error, tone = AiNoticeTone.Error, title = "无法登录")
                }
                if (state.fakeMode) {
                    AiNotice(
                        text = "Fake 调试环境：登录只校验示例账号，不发送真实网络请求。",
                        tone = AiNoticeTone.Neutral,
                    )
                }
                AiPrimaryButton(
                    "登录",
                    { onEvent(AiEvent.StartLogin) },
                    Modifier.fillMaxWidth(),
                    enabled = !login.submitting && login.serverInput.isNotBlank() &&
                        login.username.isNotBlank() && login.password.isNotEmpty(),
                    loading = login.submitting,
                )
                TextButton(
                    onClick = { onEvent(AiEvent.Back) },
                    modifier = Modifier.heightIn(min = WorkspaceSpacing.touch),
                ) { Text("暂不登录，继续普通创作") }
            }
        }
    }
}

@Composable
internal fun AiSourceScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
    onPickVideo: (AiPickPurpose) -> Unit,
) {
    val source = state.source
    val loading = source.loading
    WorkspaceScaffold(
        title = "确认素材",
        onBack = { onEvent(AiEvent.Back) },
        actions = { if (state.fakeMode) AiFakeBadge() },
        bottomBar = {
            AiBottomBar {
                AiSecondaryButton(
                    "更换素材",
                    { onPickVideo(AiPickPurpose.Source) },
                    Modifier.weight(1f),
                    enabled = loading == null,
                )
                AiPrimaryButton(
                    "下一步",
                    { onEvent(AiEvent.SourceConfirmed) },
                    Modifier.weight(1f),
                    enabled = source.readyForConsent,
                )
            }
        },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                Text("分析这场直播", style = MaterialTheme.typography.headlineSmall)
                if (loading != null) {
                    AiCard(Modifier.testTag("ai-source-loading")) {
                        Text(sourceLoadingTitle(loading), style = MaterialTheme.typography.titleMedium)
                        val detail = sourceLoadingDetail(loading)
                        if (detail != null) {
                            Text(detail, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val progress = sourceLoadingProgress(loading)
                        if (progress == null) {
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                        } else {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                        }
                        val cancellable = loading is AiSourceLoad.ResolvingLink || loading is AiSourceLoad.Downloading
                        if (cancellable) {
                            val cancelling = (loading as? AiSourceLoad.Downloading)?.cancelling == true
                            AiSecondaryButton(
                                when {
                                    cancelling -> "正在取消…"
                                    loading is AiSourceLoad.Downloading -> "取消下载"
                                    else -> "取消解析"
                                },
                                { onEvent(AiEvent.CancelSourceLoad) },
                                Modifier.fillMaxWidth().padding(top = 4.dp).testTag("ai-source-cancel"),
                                enabled = !cancelling,
                            )
                            Text(
                                if (loading is AiSourceLoad.Downloading) {
                                    "返回创作页不会停止回放下载；点击「取消下载」会停止传输并清理未完成临时分片，链接会保留供重试。下载、封装与校验全部完成后才会启用「下一步」。"
                                } else {
                                    "返回创作页会离开当前素材确认；点击「取消解析」可保留链接后重试。"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                source.error?.let { message ->
                    AiNotice(message, tone = AiNoticeTone.Error) {
                        if (source.canRetryLink) {
                            AiSecondaryButton(
                                "重试下载",
                                { onEvent(AiEvent.RetryLinkDownload) },
                                Modifier.testTag("ai-source-retry"),
                            )
                        }
                    }
                }
                val asset = source.asset
                if (asset != null) {
                    AiCard {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
                                Text("▸", style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(asset.metadata.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${AiFormat.time(asset.metadata.durationUs / 1_000)} · " +
                                        "${asset.metadata.displayWidth}×${asset.metadata.displayHeight}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        AiInfoRow("来源", if (source.fromReplay) "已下载回放" else "相册视频")
                        AiInfoRow(
                            "音轨",
                            if (asset.metadata.hasAudio) {
                                val codec = when (asset.metadata.audioMime) {
                                    "audio/mp4a-latm" -> "AAC"
                                    null -> "有音轨"
                                    else -> asset.metadata.audioMime.orEmpty()
                                }
                                codec
                            } else {
                                "无音轨"
                            },
                        )
                        AiInfoRow(
                            "访问方式",
                            when (asset.access) {
                                is VideoAssetAccess.File -> "本地素材副本"
                                is VideoAssetAccess.Uri -> "相册原文件"
                                VideoAssetAccess.Unavailable -> "不可读"
                            },
                        )
                        if (!asset.metadata.hasAudio) {
                            AiNotice(
                                "该视频没有音轨，无法进行 AI 分析。可更换素材，普通弹幕创作不受影响。",
                                tone = AiNoticeTone.Error,
                            )
                        }
                    }
                    AiNotice("原始视频保留在手机。接下来确认是否上传音频。")
                    AiCard {
                        Text("弹幕素材", style = MaterialTheme.typography.titleMedium)
                        val snapshot = state.danmakuSnapshot
                        val text = when {
                            snapshot == null -> "未关联弹幕，可仅分析音频。"
                            snapshot.danmaku.items.isEmpty() -> "没有可用的弹幕条目，可仅分析音频。"
                            else -> "本地存在 ${snapshot.danmaku.items.size} 条${if (state.fakeMode) "（${snapshot.label}）" else ""}弹幕；授权页可选择是否用于分析。"
                        }
                        Text(text, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else if (loading == null && source.error == null) {
                    AiEmptyState(
                        symbol = "▸",
                        title = "还没有可分析的素材",
                        message = "请导入本地视频或粘贴可下载的直播回放链接。",
                    ) {
                        AiPrimaryButton(
                            "导入本地视频",
                            { onPickVideo(AiPickPurpose.Source) },
                            Modifier.fillMaxWidth(),
                        )
                    }
                }
                AiNotice(
                    title = "不会自动开始分析",
                    text = "只有在你明确确认素材与上传授权后，才会提交音频用于分析。",
                )
            }
        }
    }
}

internal fun sourceLoadingTitle(loading: AiSourceLoad): String = when (loading) {
    AiSourceLoad.ResolvingLink -> "正在解析回放链接"
    is AiSourceLoad.Downloading -> when (loading.progress.stage) {
        ReplayDownloadStage.Preparing -> "正在准备回放下载"
        ReplayDownloadStage.Downloading -> "正在下载回放"
        ReplayDownloadStage.Assembling -> "正在合并回放分片"
        ReplayDownloadStage.Remuxing -> "正在封装 MP4"
        ReplayDownloadStage.Verifying -> "正在校验回放文件"
        ReplayDownloadStage.Publishing -> "正在登记素材"
    }
    is AiSourceLoad.Importing -> when (loading.progress) {
        ImportVideoProgress.Inspecting -> "正在读取视频信息"
        is ImportVideoProgress.Copying -> "正在复制本地素材"
    }
}

internal fun sourceLoadingDetail(loading: AiSourceLoad): String? = when (loading) {
    AiSourceLoad.ResolvingLink -> null
    is AiSourceLoad.Downloading -> {
        val progress = loading.progress
        when (progress.stage) {
            ReplayDownloadStage.Preparing -> "正在解析播放列表并检查存储空间"
            ReplayDownloadStage.Downloading -> {
                val downloaded = AiFormat.bytes(progress.downloadedBytes)
                val fraction = progress.fraction
                val total = progress.totalBytes
                if (fraction != null && total != null) {
                    val totalLabel = if (progress.totalBytesEstimated) "约 ${AiFormat.bytes(total)}" else AiFormat.bytes(total)
                    "已下载 $downloaded · 总量 $totalLabel · ${String.format(Locale.US, "%.0f%%", fraction * 100)}"
                } else if (progress.completedSegments > 0) {
                    "已完成 ${progress.completedSegments}/${progress.segmentCount.coerceAtLeast(1)} 个分片 · 已下载 $downloaded · 总量计算中"
                } else if (progress.downloadedBytes > 0L) {
                    "已下载 $downloaded · 总量计算中"
                } else null
            }
            ReplayDownloadStage.Assembling -> "分片下载已完成，正在合并分片…"
            ReplayDownloadStage.Remuxing -> {
                val total = progress.totalMediaUs
                if (total > 0L) {
                    val processed = progress.processedMediaUs.coerceIn(0L, total)
                    "分片下载已完成，正在封装 MP4（已处理 ${AiFormat.time(processed / 1_000)} / ${AiFormat.time(total / 1_000)}）"
                } else {
                    "分片下载已完成，正在封装 MP4…"
                }
            }
            ReplayDownloadStage.Verifying -> "封装已完成，正在校验回放文件（校验通过后才可继续）"
            ReplayDownloadStage.Publishing -> "校验已完成，正在登记本地素材…"
        }
    }
    is AiSourceLoad.Importing -> when (val progress = loading.progress) {
        ImportVideoProgress.Inspecting -> null
        is ImportVideoProgress.Copying ->
            "${AiFormat.bytes(progress.copiedBytes)} / ${AiFormat.bytes(progress.totalBytes)}"
    }
}

internal fun sourceLoadingProgress(loading: AiSourceLoad): Float? = when (loading) {
    AiSourceLoad.ResolvingLink -> null
    is AiSourceLoad.Downloading -> when (loading.progress.stage) {
        // 只有分片传输阶段使用字节进度；封装/校验阶段使用独立状态与不确定进度，避免误显示为 100% 已就绪。
        ReplayDownloadStage.Downloading -> loading.progress.fraction
        else -> null
    }
    is AiSourceLoad.Importing -> when (val progress = loading.progress) {
        ImportVideoProgress.Inspecting -> null
        is ImportVideoProgress.Copying ->
            if (progress.totalBytes > 0) (progress.copiedBytes.toFloat() / progress.totalBytes).coerceIn(0f, 1f) else null
    }
}

internal fun canUploadDanmakuOnConsent(state: AiWorkspaceUiState): Boolean {
    val snapshot = state.danmakuSnapshot ?: return false
    if (snapshot.danmaku.items.isEmpty()) return false
    if (!state.gate.canSubmitInlineDanmaku) return false
    val durationMs = state.source.asset?.metadata?.durationUs?.div(1_000) ?: return false
    return AiDanmakuRules.summarize(snapshot.danmaku, durationMs).submittedCount > 0
}

@Composable
internal fun AiConsentScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
) {
    val consent = state.consent
    val asset = state.source.asset
    val durationMs = asset?.metadata?.durationUs?.div(1_000) ?: 0L
    val danmakuEnabled = canUploadDanmakuOnConsent(state)
    WorkspaceScaffold(
        title = "分析授权",
        onBack = { onEvent(AiEvent.Back) },
        actions = { if (state.fakeMode) AiFakeBadge() },
        bottomBar = {
            AiBottomBar {
                AiSecondaryButton(
                    "取消",
                    { onEvent(AiEvent.Back) },
                    Modifier.weight(1f),
                    enabled = !consent.submitting,
                )
                AiPrimaryButton(
                    "开始分析",
                    { onEvent(AiEvent.ConfirmAnalysis) },
                    Modifier.weight(1f),
                    enabled = consent.agreed && !consent.submitting && state.gate.canAnalyze,
                    loading = consent.submitting,
                )
            }
        },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                Text("确认 AI 分析", style = MaterialTheme.typography.headlineSmall)
                AiCard {
                    Text(
                        asset?.metadata?.displayName ?: "本地素材",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "原片 ${AiFormat.time(durationMs)} · 音频约 ${AiFormat.time(durationMs)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AiInfoRow("音频大小", "提取后计算")
                }
                AiCard {
                    Text("上传范围", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                        Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Column(Modifier.weight(1f)) {
                            Text("音频（分析所需）", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "用于语音识别、直播总结与高光分析。",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    AiCheckboxRow(
                        checked = consent.uploadDanmaku && danmakuEnabled,
                        onCheckedChange = { onEvent(AiEvent.ToggleDanmakuUpload) },
                        title = "同时上传已校准弹幕与昵称",
                        subtitle = if (danmakuEnabled) {
                            if (state.fakeMode) {
                                "可选，默认不勾选 · ${state.danmakuSnapshot?.label.orEmpty()}"
                            } else {
                                "可选，默认不勾选；不同意时仅分析音频。"
                            }
                        } else {
                            when {
                                state.danmakuSnapshot == null || state.danmakuSnapshot.danmaku.items.isEmpty() ->
                                    "未关联可用弹幕，本次仅分析音频。"
                                !state.gate.canSubmitInlineDanmaku ->
                                    "当前服务未开放弹幕提交能力，本次仅分析音频。"
                                else -> "没有落在原片时间范围内的有效弹幕，本次仅分析音频。"
                            }
                        },
                        enabled = danmakuEnabled && !consent.submitting,
                        testTag = "ai-consent-danmaku",
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                        Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text("原始视频不会上传", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "原片留在本机，仅用于后续定位与剪辑。",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                AiNotice(
                    title = "网络与费用",
                    text = "分析可能产生服务端模型费用；费用未确定时不显示价格。仅在本次确认后创建任务，不会自动上传或重复计费。",
                    tone = AiNoticeTone.Warning,
                )
                AiCard {
                    AiCheckboxRow(
                        checked = consent.agreed,
                        onCheckedChange = { onEvent(AiEvent.ToggleAgreement) },
                        title = "我已知晓并同意本次上传与分析",
                        subtitle = "未勾选时不会上传音频，也不会创建分析任务。",
                        enabled = !consent.submitting,
                        testTag = "ai-consent-agree",
                    )
                }
                if (consent.error != null) {
                    AiNotice(consent.error, tone = AiNoticeTone.Error)
                }
            }
        }
    }
    if (consent.showNewAnalysisDialog) {
        AlertDialog(
            onDismissRequest = { onEvent(AiEvent.DismissNewAnalysisDialog) },
            title = { Text("已有相同分析任务") },
            text = { Text("可以复用已有任务结果；只有明确发起新分析才会创建新的分析任务，并可能产生新的服务端费用。") },
            confirmButton = {
                TextButton(onClick = { onEvent(AiEvent.ConfirmNewAnalysis) }) { Text("发起新分析") }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(AiEvent.ReuseExistingAnalysis) }) { Text("复用已有任务") }
            },
        )
    }
}

@Composable
internal fun AiTransferScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
) {
    val task = state.job.uploadTask
    val working = task as? AiUploadTaskState.Working
    val decision = com.pockt48.lrc_to_cc_video.domain.ai.AiRecoveryRules.classify(
        task,
        state.job.request != null,
    )
    val createUnknown = decision.kind == com.pockt48.lrc_to_cc_video.domain.ai.AiRecoveryKind.CreateOutcomeUnknown
    val pendingCreate = decision.kind == com.pockt48.lrc_to_cc_video.domain.ai.AiRecoveryKind.PendingCreate
    val needsConfirmation = decision.requiresExplicitConfirmation
    val verifying = state.job.verifyingOriginal
    val steps = AiSteps.upload(task)
    val progress = working?.let { current ->
        if (current.stage == com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.Uploading) {
            current.totalBytes?.takeIf { it > 0 }?.let { (current.processedBytes.toFloat() / it).coerceIn(0f, 1f) }
        } else null
    }
    WorkspaceScaffold(
        title = "准备音频",
        onBack = { onEvent(AiEvent.Back) },
        actions = { if (state.fakeMode) AiFakeBadge() },
        bottomBar = {
            AiBottomBar {
                if (task is AiUploadTaskState.Working) {
                    AiSecondaryButton(
                        "取消上传",
                        { onEvent(AiEvent.CancelLocalUpload) },
                        Modifier.weight(1f),
                        enabled = !task.cancelling,
                    )
                }
                AiPrimaryButton(
                    "返回创作",
                    { onEvent(AiEvent.LeaveToHome) },
                    Modifier.weight(1f),
                )
            }
        },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                Text(
                    when (task) {
                        is AiUploadTaskState.Cancelled -> "已取消本地上传"
                        is AiUploadTaskState.Failed -> "本地处理失败"
                        is AiUploadTaskState.Completed -> "正在创建分析任务"
                        else -> "正在上传音频"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    "${state.source.asset?.metadata?.displayName ?: "本地素材"} · 本地处理",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AiCard {
                    AiStepList(steps)
                    if (working != null && working.stage == com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage.Uploading) {
                        AiStepProgressBar(progress, Modifier.fillMaxWidth().padding(top = 8.dp))
                        if (progress != null) {
                            Text(
                                "上传进度 ${String.format(Locale.US, "%.0f%%", progress * 100)}",
                                Modifier.padding(top = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (task is AiUploadTaskState.Failed) {
                    AiNotice(
                        title = when {
                            createUnknown -> "AI 提交结果未知"
                            pendingCreate -> stringResource(R.string.d3_ai_pending_create_title)
                            else -> "无法完成本地处理"
                        },
                        text = when {
                            createUnknown -> stringResource(R.string.d3_ai_verify_unknown_body)
                            pendingCreate -> stringResource(R.string.d3_ai_pending_create_body)
                            else -> task.error.message + if (task.retryable) {
                                "。已保留原任务，可恢复原任务继续，不会新建付费任务。"
                            } else {
                                "。该失败不可重试，请返回重新选择素材发起分析。"
                            }
                        },
                        tone = AiNoticeTone.Error,
                    ) { if (decision.hasRecoveryAction) {
                        TextButton(
                            onClick = { onEvent(AiEvent.RetryLocalUpload) },
                            enabled = !verifying,
                            modifier = Modifier.heightIn(min = 48.dp).testTag(
                                if (pendingCreate) "ai-transfer-pending-create" else "ai-transfer-verify-original",
                            ),
                        ) {
                            Text(
                                when {
                                    createUnknown && verifying -> stringResource(R.string.d3_ai_verify_in_progress)
                                    createUnknown -> stringResource(R.string.d3_ai_verify_action)
                                    pendingCreate && verifying ->
                                        stringResource(R.string.d3_ai_pending_create_progress)
                                    pendingCreate -> stringResource(R.string.d3_ai_pending_create_action)
                                    else -> "重试恢复"
                                },
                            )
                        }
                    } }
                }
                if (task is AiUploadTaskState.Interrupted) {
                    AiNotice(
                        title = when {
                            createUnknown -> "AI 提交结果未知"
                            pendingCreate -> stringResource(R.string.d3_ai_pending_create_title)
                            else -> "上传任务已中断"
                        },
                        text = when {
                            createUnknown -> stringResource(R.string.d3_ai_verify_unknown_body)
                            pendingCreate -> stringResource(R.string.d3_ai_pending_create_body)
                            task.recoverable ->
                                "已保留原任务与幂等身份；恢复后将复用原任务继续，不会自动创建新的付费任务。"
                            else -> "任务已中断且当前素材不可用，请返回重新选择素材发起分析。"
                        },
                        tone = if (needsConfirmation) AiNoticeTone.Error else AiNoticeTone.Warning,
                    ) { if (decision.hasRecoveryAction) {
                        TextButton(
                            onClick = { onEvent(AiEvent.RetryLocalUpload) },
                            enabled = !verifying,
                            modifier = Modifier.heightIn(min = 48.dp).testTag(
                                if (pendingCreate) "ai-transfer-pending-create" else "ai-transfer-verify-original",
                            ),
                        ) {
                            Text(
                                when {
                                    createUnknown && verifying -> stringResource(R.string.d3_ai_verify_in_progress)
                                    createUnknown -> stringResource(R.string.d3_ai_verify_action)
                                    pendingCreate && verifying ->
                                        stringResource(R.string.d3_ai_pending_create_progress)
                                    pendingCreate -> stringResource(R.string.d3_ai_pending_create_action)
                                    else -> "恢复上传"
                                },
                            )
                        }
                    } }
                }
                if (task is AiUploadTaskState.Cancelled) {
                    AiNotice(
                        title = "本地上传已取消",
                        text = if (state.job.request != null) {
                            "源视频没有被修改。可重新提交本次分析，或返回创作页。"
                        } else {
                            "原任务已取消且参数未恢复，请返回重新选择素材发起分析。"
                        },
                        tone = AiNoticeTone.Warning,
                    ) { if (state.job.request != null) {
                        TextButton(onClick = { onEvent(AiEvent.RetryLocalUpload) }) { Text("重新提交") }
                    } }
                }
                state.job.actionMessage?.let { message ->
                    AiNotice(message, tone = AiNoticeTone.Error)
                }
                if (state.consent.error != null) {
                    AiNotice(state.consent.error, tone = AiNoticeTone.Error)
                }
                AiNotice("可返回创作页查看任务。只有明确取消才会终止本地操作，离开页面不会取消。")
                if (state.fakeMode) {
                    AiNotice(
                        text = "当前使用 Fake 上传模拟：不会提取真实音频，也不会请求 OSS 或创建真实任务。",
                        tone = AiNoticeTone.Neutral,
                    )
                }
            }
        }
    }
    AiVerifyOriginalDialog(
        visible = state.job.showVerifyOriginalDialog,
        verifying = verifying,
        title = stringResource(
            if (pendingCreate) R.string.d3_ai_pending_create_title else R.string.d3_ai_verify_title,
        ),
        message = stringResource(
            if (pendingCreate) R.string.d3_ai_pending_create_message else R.string.d3_ai_verify_message,
        ),
        confirmLabel = stringResource(
            if (pendingCreate) R.string.d3_ai_pending_create_confirm else R.string.d3_ai_verify_confirm,
        ),
        cancelLabel = stringResource(R.string.d3_ai_verify_cancel),
        onConfirm = { onEvent(AiEvent.ConfirmVerifyOriginalRequest) },
        onDismiss = { onEvent(AiEvent.DismissVerifyOriginalDialog) },
    )
}

@Composable
internal fun AiRunningScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
) {
    val job = state.job
    val simulation = job.fakeSimulation
    val status = job.status
    val steps = if (simulation != null) AiSteps.fakeCloud(simulation) else AiSteps.job(status)
    val title = when (status?.status) {
        AiJobState.Queued -> "任务排队中"
        AiJobState.Transcribing, AiJobState.Normalizing -> "正在识别语音"
        AiJobState.Summarizing -> "正在生成直播总结"
        AiJobState.Cancelling -> "正在取消分析"
        else -> "正在分析直播内容"
    }
    WorkspaceScaffold(
        title = "分析进度",
        onBack = { onEvent(AiEvent.Back) },
        actions = { if (state.fakeMode) AiFakeBadge() },
        bottomBar = {
            AiBottomBar {
                AiSecondaryButton(
                    if (job.cancelling) "正在取消…" else "取消分析",
                    { onEvent(AiEvent.RequestCancelJob) },
                    Modifier.weight(1f),
                    enabled = !job.cancelling && !job.isTerminal && state.gate.canAnalyze,
                )
                AiPrimaryButton(
                    "返回创作",
                    { onEvent(AiEvent.LeaveToHome) },
                    Modifier.weight(1f),
                )
            }
        },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                Text(
                    "${state.source.asset?.metadata?.displayName ?: "直播回放"} · " +
                        AiFormat.time(state.job.result?.durationMs ?: (state.source.asset?.metadata?.durationUs?.div(1_000) ?: 0L)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AiCard {
                    AiStepList(steps)
                    val percent = status?.progress
                    if (percent != null) {
                        LinearProgressIndicator(
                            progress = { percent.coerceIn(0, 100) / 100f },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                        Text(
                            "服务端进度 $percent%",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (simulation != null) {
                    AiNotice(
                        title = "Fake 模拟阶段",
                        text = "当前阶段由本地模拟推进，不代表真实服务端状态；完成后将读取离线样例结果。",
                        tone = AiNoticeTone.Warning,
                    ) {
                        TextButton(
                            onClick = { onEvent(AiEvent.FakeFinishPartial) },
                            modifier = Modifier.testTag("ai-fake-finish"),
                        ) { Text("模拟服务端返回部分失败") }
                    }
                }
                job.actionMessage?.let { message ->
                    AiNotice(message, tone = AiNoticeTone.Error) {
                        TextButton(onClick = { onEvent(AiEvent.SyncJob) }) { Text("重试同步") }
                    }
                }
                if (job.syncError != null && job.actionMessage == null) {
                    AiNotice(job.syncError, tone = AiNoticeTone.Error) {
                        TextButton(onClick = { onEvent(AiEvent.SyncJob) }) { Text("重试同步") }
                    }
                }
                AiNotice(
                    title = "不必停留在此页",
                    text = "返回创作页后可从分析任务继续查看。当前无可用进度百分比；返回首页不等于取消任务。",
                )
                if (state.fakeMode) {
                    AiNotice("当前为 Fake 分析任务，界面状态由本地模拟与离线样例驱动，不调用真实云端模型。")
                }
            }
        }
    }
    if (job.showCancelDialog) {
        AlertDialog(
            onDismissRequest = { onEvent(AiEvent.DismissCancelDialog) },
            title = { Text("取消云端分析？") },
            text = { Text("取消云端任务与停止本地上传不同；已产生的服务端费用可能仍会结算，最终状态以服务端返回为准。") },
            confirmButton = {
                TextButton(onClick = { onEvent(AiEvent.ConfirmCancelJob) }) { Text("确认取消分析") }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(AiEvent.DismissCancelDialog) }) { Text("继续等待") }
            },
        )
    }
}

@Composable
internal fun AiPartialScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
) {
    val job = state.job
    val status = job.status
    val result = job.result
    val terminal = status?.status
    val steps = AiSteps.job(status, status?.error?.message)
    val heading = when (terminal) {
        AiJobState.PartialFailed -> "部分分析已完成"
        AiJobState.Failed -> "分析未完成"
        AiJobState.Cancelled -> "分析已取消"
        else -> "分析结果"
    }
    val canRetry = status?.error?.retryable == true && state.gate.canAnalyze
    WorkspaceScaffold(
        title = "分析进度",
        onBack = { onEvent(AiEvent.Back) },
        actions = { if (state.fakeMode) AiFakeBadge() },
        bottomBar = {
            AiBottomBar {
                if (canRetry) {
                    AiSecondaryButton(
                        if (job.retrying) "正在重试…" else "重试高光",
                        { onEvent(AiEvent.RetryHighlights) },
                        Modifier.weight(1f),
                        enabled = !job.retrying,
                    )
                }
                if (result != null) {
                    AiPrimaryButton(
                        "查看结果",
                        { onEvent(AiEvent.OpenResultsFromPartial) },
                        Modifier.weight(1f),
                    )
                } else {
                    AiPrimaryButton("返回创作", { onEvent(AiEvent.LeaveToHome) }, Modifier.weight(1f))
                }
            }
        },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                Text(heading, style = MaterialTheme.typography.headlineSmall)
                Text(
                    "${state.source.asset?.metadata?.displayName ?: "直播回放"} · 结果版本 ${job.resultVersion}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AiCard { AiStepList(steps) }
                val errorMessage = status?.error?.message
                if (terminal == AiJobState.PartialFailed) {
                    val completedSummary = status.modules.summary == com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState.Completed
                    val retryable = status.error?.retryable == true
                    AiNotice(
                        title = if (completedSummary) "已保留已完成内容" else "部分模块未完成",
                        text = AiFailureText.partialNotice(errorMessage, completedSummary, retryable),
                        tone = AiNoticeTone.Warning,
                    )
                } else if (terminal == AiJobState.Failed || terminal == AiJobState.Cancelled) {
                    AiNotice(
                        title = if (terminal == AiJobState.Cancelled) "任务已取消" else "分析失败",
                        text = errorMessage ?: if (terminal == AiJobState.Cancelled) "云端任务已取消。" else "服务端未能完成本次分析。",
                        tone = if (terminal == AiJobState.Cancelled) AiNoticeTone.Warning else AiNoticeTone.Error,
                    )
                }
                job.actionMessage?.let { AiNotice(it, tone = AiNoticeTone.Error) }
                if (job.syncError != null && job.actionMessage == null) {
                    AiNotice(job.syncError, tone = AiNoticeTone.Error)
                }
                if (result != null) {
                    AiCard {
                        Text("当前可用结果", style = MaterialTheme.typography.titleMedium)
                        val overview = result.summary.overview
                        if (overview.isNotBlank()) {
                            Text(overview, style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            "${result.summary.chapters.size} 个章节 · ${if (job.offline) "离线缓存" else "可离线查看"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    AiNotice("本次没有可展示的分析结果；不会用示例数据代替真实结果。")
                }
                if (state.fakeMode) {
                    AiNotice("当前为 Fake 离线样例：结果来自 phase11-examples，不代表真实直播分析。")
                }
            }
        }
    }
}

@Composable
internal fun AiBlockedScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
    onOpenSettings: () -> Unit,
) {
    WorkspaceScaffold(
        title = "AI 服务不可用",
        onBack = { onEvent(AiEvent.Back) },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                AiEmptyState(
                    symbol = "!",
                    title = if (state.serviceEnabled) "暂时无法启动 AI 分析" else "AI 服务尚未启用",
                    message = if (!state.serviceEnabled) {
                        "当前构建未开启正式 AI 服务；未获得启用授权前不会发起任何真实 AI 网络或付费请求。普通弹幕创作仍可使用。"
                    } else when {
                        state.session is AiSessionState.Active && state.capabilities.capabilities == null ->
                            "服务能力信息不可用，无法确认上传与分析能力是否开放。普通弹幕创作仍可使用。"
                        state.session is AiSessionState.Active && !state.gate.canUpload && !state.gate.canAnalyze ->
                            "服务器未开放上传或分析能力。普通弹幕创作仍可使用。"
                        else -> "服务器未开放 AI 分析所需能力，相关入口已禁用。普通弹幕创作仍可使用。"
                    },
                ) {
                    if (state.serviceEnabled) {
                        AiSecondaryButton("检查服务设置", onOpenSettings, Modifier.fillMaxWidth())
                    }
                    AiPrimaryButton("返回普通创作", { onEvent(AiEvent.Back) }, Modifier.fillMaxWidth())
                }
                AiNotice(
                    if (state.serviceEnabled) {
                        "能力缺失时不会请求高光重排、取消云端任务或上传弹幕；本地创作入口保持独立可用。"
                    } else {
                        "普通创作、草稿、模板与作品不受影响；普通创作不需要登录 AI 服务。"
                    },
                )
            }
        }
    }
}

@Composable
internal fun AiExpiredScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
) {
    val scope = state.session.scopeOrNull
    val hasPending = state.hasJobState
    WorkspaceScaffold(
        title = "会话已失效",
        onBack = { onEvent(AiEvent.Back) },
        actions = { if (state.fakeMode) AiFakeBadge() },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                AiNotice(
                    title = "登录已过期",
                    text = "请使用原账号重新登录，恢复同一任务。切换其他账号后不显示原账号结果。",
                    tone = AiNoticeTone.Warning,
                )
                if (hasPending) {
                    AiCard {
                        Text(
                            state.source.asset?.metadata?.displayName ?: "直播回放",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "已有任务 · 待恢复同步",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "不会自动重新上传音频或创建分析任务。",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (scope != null) {
                    AiNotice(
                        "原账号：${scope.account} · ${scope.server.baseUrl}",
                        tone = AiNoticeTone.Neutral,
                    )
                }
                AiPrimaryButton(
                    "重新登录",
                    { onEvent(AiEvent.OpenLogin) },
                    Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = { onEvent(AiEvent.Back) },
                    modifier = Modifier.heightIn(min = WorkspaceSpacing.touch),
                ) { Text("返回普通创作") }
            }
        }
    }
}

@Composable
internal fun AiRecoveringScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
) {
    val cloud = state.cloud
    val failed = cloud.phase == AiCloudRecoveryPhase.Failed
    WorkspaceScaffold(
        title = "恢复云端分析",
        onBack = { onEvent(AiEvent.Back) },
        actions = { if (state.fakeMode) AiFakeBadge() },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                Text(
                    if (failed) "暂时无法确认云端状态" else "正在检查云端历史分析",
                    style = MaterialTheme.typography.headlineSmall,
                )
                AiCard(Modifier.testTag("ai-recovering-card")) {
                    if (failed) {
                        AiNotice(
                            title = "不会创建新任务",
                            text = cloud.message
                                ?: "网络不可用，无法确认是否已有历史分析；不会因此重复上传或创建任务。",
                            tone = AiNoticeTone.Warning,
                        )
                    } else {
                        Text(
                            cloud.message ?: "正在按当前账号与直播 ID 查询云端历史分析结果。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                    }
                }
                if (failed && cloud.retryable) {
                    AiPrimaryButton(
                        "重试云端查询",
                        { onEvent(AiEvent.RetryCloudHistory) },
                        Modifier.fillMaxWidth().testTag("ai-cloud-retry"),
                    )
                }
                AiSecondaryButton(
                    "返回",
                    { onEvent(AiEvent.Back) },
                    Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun AiReanalysisScreen(
    state: AiWorkspaceUiState,
    onEvent: (AiEvent) -> Unit,
) {
    val reanalysis = state.reanalysis
    val result = state.job.result
    val outcomeLocked = reanalysis.outcomeProtected || reanalysis.proceedConfirmationRequired
    val budgetEnabled = state.gate.canChooseReviewBudget && !reanalysis.submitting &&
        !outcomeLocked && !reanalysis.verifyingOutcome
    val canReuse = canReuseDanmakuOnReanalysis(state)
    val submitEnabled = result != null && !reanalysis.submitting && state.gate.canReanalyzeHighlights &&
        !outcomeLocked && !reanalysis.verifyingOutcome && !reanalysis.authorizationRejected
    WorkspaceScaffold(
        title = "调整高光偏好",
        onBack = { onEvent(AiEvent.Back) },
        actions = { if (state.fakeMode) AiFakeBadge() },
        bottomBar = {
            AiBottomBar {
                AiSecondaryButton(
                    "取消",
                    { onEvent(AiEvent.Back) },
                    Modifier.weight(1f),
                    enabled = !reanalysis.submitting,
                )
                AiPrimaryButton(
                    "重新推荐",
                    { onEvent(AiEvent.SubmitReanalysis) },
                    Modifier.weight(1f).testTag("ai-reanalysis-submit"),
                    enabled = submitEnabled,
                    loading = reanalysis.submitting,
                )
            }
        },
    ) { padding ->
        AiPageWidth(Modifier.fillMaxSize().padding(padding)) { inset ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = inset, vertical = AiPagePadding),
                verticalArrangement = Arrangement.spacedBy(AiCardSpacing),
            ) {
                if (outcomeLocked || reanalysis.verifyingOutcome) {
                    AiNotice(
                        title = "上次重新推荐结果待核验",
                        text = reanalysis.message
                            ?: "远端结果未知，可能已产生费用；已保留原结果与操作记录，请先核验云端结果，暂不能发起新的重新推荐。",
                        tone = AiNoticeTone.Warning,
                    ) {
                        TextButton(
                            onClick = { onEvent(AiEvent.VerifyReanalysisOutcome) },
                            enabled = !reanalysis.verifyingOutcome && !reanalysis.submitting,
                            modifier = Modifier.testTag("ai-reanalysis-verify"),
                        ) { Text(if (reanalysis.verifyingOutcome) "正在核验…" else "核验云端结果") }
                        if (reanalysis.proceedConfirmationRequired) {
                            TextButton(
                                onClick = { onEvent(AiEvent.ConfirmProceedAfterUnknown) },
                                enabled = !reanalysis.verifyingOutcome && !reanalysis.submitting,
                                modifier = Modifier.testTag("ai-reanalysis-confirm-proceed"),
                            ) { Text("确认发起新操作") }
                        }
                    }
                } else {
                    AiNotice(
                        title = "保留当前结果",
                        text = "基于版本 ${result?.resultVersion ?: 0} 修改推荐偏好，不会自动重新分析；新结果成功前旧结果始终保留。",
                    )
                }
                if (!state.gate.canReanalyzeHighlights) {
                    AiNotice(
                        title = "当前授权不支持重新推荐",
                        text = "当前服务或授权策略未开放高光重新推荐，已保留现有分析与审核结果。",
                        tone = AiNoticeTone.Warning,
                        modifier = Modifier.testTag("ai-reanalysis-authorization-unavailable"),
                    )
                }
                AiCard {
                    Text("审核时长", style = MaterialTheme.typography.titleMedium)
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (budget in com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget.entries) {
                            AiChip(
                                label = (if (reanalysis.budget == budget) "✓ " else "") + AiLabels.budget(budget),
                                selected = reanalysis.budget == budget,
                                onClick = { onEvent(AiEvent.SelectBudget(budget)) },
                                enabled = budgetEnabled,
                                modifier = Modifier.testTag("ai-budget-${budget.wireValue}"),
                            )
                        }
                    }
                    Text(
                        "上限：精选 10% · 标准 20% · 丰富 30%；表示审核时长上限，不代表固定候选数量。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!state.gate.canChooseReviewBudget) {
                        Text(
                            "当前服务未开放审核时长档位调整能力，将按标准档位请求。",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                AiCard {
                    Text("偏好类型", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "点击类型更改状态：中性 → 偏好 → 减少 → 中性；同一类别不会同时出现在偏好与减少中。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (category in com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory.entries) {
                            val mark = com.pockt48.lrc_to_cc_video.domain.ai.AiPreferenceRules.markOf(
                                reanalysis.preferences,
                                category,
                            )
                            val prefix = when (mark) {
                                com.pockt48.lrc_to_cc_video.domain.ai.AiPreferenceMark.Prefer -> "＋ "
                                com.pockt48.lrc_to_cc_video.domain.ai.AiPreferenceMark.Avoid -> "－ "
                                com.pockt48.lrc_to_cc_video.domain.ai.AiPreferenceMark.Neutral -> ""
                            }
                            AiChip(
                                label = prefix + AiLabels.category(category.wireValue),
                                selected = mark != com.pockt48.lrc_to_cc_video.domain.ai.AiPreferenceMark.Neutral,
                                onClick = { onEvent(AiEvent.CycleCategory(category)) },
                                enabled = budgetEnabled,
                                modifier = Modifier.testTag("ai-pref-${category.wireValue}"),
                            )
                        }
                    }
                    Text(
                        "＋ 偏好　－ 减少　无标记：中性",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AiCard {
                    Text("弹幕证据", style = MaterialTheme.typography.titleMedium)
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AiChip(
                            label = (if (reanalysis.evidenceMode == com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode.Reuse) "✓ " else "") + "沿用原证据",
                            selected = reanalysis.evidenceMode == com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode.Reuse,
                            onClick = {
                                onEvent(AiEvent.SelectEvidenceMode(com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode.Reuse))
                            },
                            enabled = canReuse && !reanalysis.submitting && !outcomeLocked && !reanalysis.verifyingOutcome,
                            modifier = Modifier.testTag("ai-evidence-reuse"),
                        )
                        AiChip(
                            label = (if (reanalysis.evidenceMode == com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode.None) "✓ " else "") + "不使用弹幕",
                            selected = reanalysis.evidenceMode == com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode.None,
                            onClick = {
                                onEvent(AiEvent.SelectEvidenceMode(com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode.None))
                            },
                            enabled = !reanalysis.submitting && !outcomeLocked && !reanalysis.verifyingOutcome,
                            modifier = Modifier.testTag("ai-evidence-none"),
                        )
                    }
                    if (!canReuse) {
                        Text(
                            "本次分析没有可复用的已提交弹幕证据，只能选择不使用弹幕。",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                AiNotice("先尝试缓存重排，不授权新增付费。如果服务端要求付费，将另行确认；取消确认会保留旧结果。")
                if (reanalysis.error != null) {
                    AiNotice(reanalysis.error, tone = AiNoticeTone.Error)
                }
                if (reanalysis.message != null && !outcomeLocked && !reanalysis.verifyingOutcome) {
                    AiNotice(reanalysis.message, tone = AiNoticeTone.Warning)
                }
                if (state.fakeMode) {
                    AiNotice("当前为 Fake 环境：重新推荐由离线样例驱动，不产生真实费用。")
                }
            }
        }
    }
    if (reanalysis.paidConfirmationVisible) {
        AiPaidScanDialog(
            onConfirm = { onEvent(AiEvent.ConfirmPaidReanalysis) },
            onDismiss = { onEvent(AiEvent.DismissPaidReanalysis) },
        )
    }
}

private fun canReuseDanmakuOnReanalysis(state: AiWorkspaceUiState): Boolean {
    val inline = state.job.request?.danmaku as? AiDanmaku.Inline ?: return false
    val duration = state.job.result?.durationMs ?: return false
    return inline.items.isNotEmpty() && AiDanmakuRules.summarize(inline, duration).hasValidData
}

@Composable
internal fun AiPaidScanDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("需要确认付费扫描") },
        text = {
            Text("服务端要求对本次重新推荐执行付费扫描，可能产生新的模型费用（实际价格以服务端账单为准，客户端不显示未确认的价格）。\n\n取消将保留当前分析结果，不会重复分析。")
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("ai-paid-confirm")) { Text("确认并继续") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("ai-paid-dismiss")) { Text("取消并保留结果") }
        },
    )
}
