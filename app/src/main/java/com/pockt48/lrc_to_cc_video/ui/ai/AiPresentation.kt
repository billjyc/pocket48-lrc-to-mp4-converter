package com.pockt48.lrc_to_cc_video.ui.ai

import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightCategories
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.model.formatByteSize
import java.util.Locale

internal enum class AiStepStatus { Pending, Active, Done, Failed, Skipped, Cancelled }

internal data class AiStepUi(
    val number: Int,
    val title: String,
    val detail: String,
    val status: AiStepStatus,
)

internal object AiLabels {
    fun category(key: String): String = when (key) {
        AiHighlightCategory.Humor.wireValue -> "搞笑"
        AiHighlightCategory.Singing.wireValue -> "演唱"
        AiHighlightCategory.Interaction.wireValue -> "互动"
        AiHighlightCategory.Opinion.wireValue -> "观点"
        AiHighlightCategory.Announcement.wireValue -> "公告"
        AiHighlightCategory.Emotion.wireValue -> "情绪"
        AiHighlightCategories.Other -> "其他"
        else -> "其他"
    }

    fun budget(budget: AiReviewBudget): String = when (budget) {
        AiReviewBudget.Compact -> "精选"
        AiReviewBudget.Standard -> "标准"
        AiReviewBudget.Extended -> "丰富"
    }

    fun uploadStage(stage: AiAudioUploadStage): String = when (stage) {
        AiAudioUploadStage.Extracting -> "提取完整音轨"
        AiAudioUploadStage.Hashing -> "计算文件摘要"
        AiAudioUploadStage.Declaring -> "申请上传授权"
        AiAudioUploadStage.Uploading -> "直传私有 OSS"
        AiAudioUploadStage.Verifying -> "服务端核验"
        AiAudioUploadStage.CreatingJob -> "创建分析任务"
    }

    fun cloudPhase(phase: AiCloudPhase): String = when (phase) {
        AiCloudPhase.Transcribing -> "语音识别"
        AiCloudPhase.Summarizing -> "内容总结"
        AiCloudPhase.Highlighting -> "高光分析"
        AiCloudPhase.Syncing -> "结果同步"
    }

    fun jobState(state: AiJobState): String = when (state) {
        AiJobState.Queued -> "排队中"
        AiJobState.Transcribing -> "语音识别"
        AiJobState.Normalizing -> "整理识别结果"
        AiJobState.Summarizing -> "生成总结"
        AiJobState.Highlighting -> "提取高光"
        AiJobState.Completed -> "已完成"
        AiJobState.Failed -> "分析失败"
        AiJobState.PartialFailed -> "部分完成"
        AiJobState.Cancelling -> "取消中"
        AiJobState.Cancelled -> "已取消"
    }

    fun moduleState(state: AiModuleState): String = when (state) {
        AiModuleState.Pending -> "等待处理"
        AiModuleState.Running -> "处理中"
        AiModuleState.Completed -> "已完成"
        AiModuleState.Failed -> "失败"
        AiModuleState.Skipped -> "已跳过"
        AiModuleState.Cancelled -> "已取消"
    }
}

internal object AiFormat {
    /** 紧凑时间：mm:ss 或 h:mm:ss，用于原片定位展示。 */
    fun time(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSeconds = safe / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        else String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    fun range(startMs: Long, endMs: Long): String = "${time(startMs)}–${time(endMs)}"

    fun seconds(ms: Long): String {
        val total = ms.coerceAtLeast(0L) / 1000
        val minutes = total / 60
        val seconds = total % 60
        return if (minutes > 0) "${minutes} 分 ${seconds} 秒" else "${seconds} 秒"
    }

    fun bytes(value: Long): String = formatByteSize(value)
}

internal object AiSteps {
    private val uploadStages = listOf(
        AiAudioUploadStage.Extracting,
        AiAudioUploadStage.Hashing,
        AiAudioUploadStage.Declaring,
        AiAudioUploadStage.Uploading,
        AiAudioUploadStage.Verifying,
        AiAudioUploadStage.CreatingJob,
    )

    fun upload(task: AiUploadTaskState?): List<AiStepUi> {
        if (task == null) {
            return uploadStages.mapIndexed { index, stage ->
                AiStepUi(index + 1, AiLabels.uploadStage(stage), "", AiStepStatus.Pending)
            }
        }
        val currentIndex = when (task) {
            is AiUploadTaskState.Working -> uploadStages.indexOf(task.stage)
            is AiUploadTaskState.Failed -> task.stage?.let(uploadStages::indexOf) ?: -1
            is AiUploadTaskState.Interrupted -> uploadStages.indexOf(task.stage)
            is AiUploadTaskState.Cancelled -> -1
            else -> uploadStages.size
        }
        return uploadStages.mapIndexed { index, stage ->
            val status = when (task) {
                is AiUploadTaskState.Working -> when {
                    index < currentIndex -> AiStepStatus.Done
                    index == currentIndex -> AiStepStatus.Active
                    else -> AiStepStatus.Pending
                }
                is AiUploadTaskState.Completed -> AiStepStatus.Done
                is AiUploadTaskState.Failed -> when {
                    index < currentIndex -> AiStepStatus.Done
                    index == currentIndex -> AiStepStatus.Failed
                    else -> AiStepStatus.Pending
                }
                is AiUploadTaskState.Cancelled -> when {
                    index < currentIndex -> AiStepStatus.Done
                    index == currentIndex -> AiStepStatus.Cancelled
                    else -> AiStepStatus.Pending
                }
                is AiUploadTaskState.Interrupted -> when {
                    index < currentIndex -> AiStepStatus.Done
                    index == currentIndex -> AiStepStatus.Failed
                    else -> AiStepStatus.Pending
                }
            }
            val detail = when {
                task is AiUploadTaskState.Working && task.stage == AiAudioUploadStage.Uploading &&
                    index == currentIndex -> {
                    val total = task.totalBytes
                    if (total != null && total > 0) {
                        "${AiFormat.bytes(task.processedBytes)} / ${AiFormat.bytes(total)}"
                    } else {
                        AiFormat.bytes(task.processedBytes)
                    }
                }
                task is AiUploadTaskState.Failed && index == currentIndex -> task.error.message
                task is AiUploadTaskState.Cancelled && index == currentIndex -> "已取消本地上传"
                task is AiUploadTaskState.Interrupted && index == currentIndex -> "任务中断，可恢复原任务"
                status == AiStepStatus.Done -> "已完成"
                status == AiStepStatus.Active -> "处理中"
                status == AiStepStatus.Cancelled -> "已取消"
                else -> ""
            }
            AiStepUi(index + 1, AiLabels.uploadStage(stage), detail, status)
        }
    }

    fun fakeCloud(simulation: AiFakeCloudSimulation): List<AiStepUi> {
        val phases = simulation.phases
        val steps = mutableListOf<AiStepUi>()
        steps += AiStepUi(1, "音频上传与核验", "已完成", AiStepStatus.Done)
        phases.forEachIndexed { index, phase ->
            val status = when {
                index < simulation.currentIndex -> AiStepStatus.Done
                index == simulation.currentIndex -> AiStepStatus.Active
                else -> AiStepStatus.Pending
            }
            val detail = when (status) {
                AiStepStatus.Active -> "模拟处理中"
                AiStepStatus.Done -> "已完成"
                else -> "等待处理"
            }
            steps += AiStepUi(index + 2, AiLabels.cloudPhase(phase), detail, status)
        }
        return steps
    }

    fun job(status: AiJobStatus?, previousFailure: String? = null): List<AiStepUi> {
        if (status == null) return emptyList()
        val steps = mutableListOf<AiStepUi>()
        steps += AiStepUi(1, "音频上传与核验", "已完成", AiStepStatus.Done)
        val modules = status.modules
        steps += AiStepUi(2, "语音识别", detailFor(modules.transcript), stepFor(modules.transcript, status.status, AiCloudPhase.Transcribing))
        steps += AiStepUi(3, "内容总结", detailFor(modules.summary), stepFor(modules.summary, status.status, AiCloudPhase.Summarizing))
        steps += AiStepUi(
            4,
            "提取高光",
            detailFor(modules.highlights, previousFailure),
            stepFor(modules.highlights, status.status, AiCloudPhase.Highlighting),
        )
        val terminal = status.status.isTerminal
        steps += AiStepUi(
            5,
            "同步分析结果",
            if (terminal) "已完成" else "等待可用版本",
            if (terminal) AiStepStatus.Done else AiStepStatus.Active,
        )
        return steps
    }

    private fun detailFor(state: AiModuleState, failure: String? = null): String = when (state) {
        AiModuleState.Failed -> failure ?: "处理失败"
        AiModuleState.Skipped -> "未请求"
        AiModuleState.Cancelled -> "已取消"
        AiModuleState.Completed -> "已完成"
        AiModuleState.Running -> "模型正在处理"
        AiModuleState.Pending -> "等待处理"
    }

    private fun stepFor(state: AiModuleState, jobState: AiJobState, phase: AiCloudPhase): AiStepStatus = when (state) {
        AiModuleState.Completed -> AiStepStatus.Done
        AiModuleState.Failed -> AiStepStatus.Failed
        AiModuleState.Skipped -> AiStepStatus.Skipped
        AiModuleState.Cancelled -> AiStepStatus.Cancelled
        AiModuleState.Running -> AiStepStatus.Active
        AiModuleState.Pending -> when {
            jobState == AiJobState.Queued -> AiStepStatus.Pending
            phase == AiCloudPhase.Transcribing && jobState == AiJobState.Transcribing -> AiStepStatus.Active
            phase == AiCloudPhase.Summarizing && jobState == AiJobState.Summarizing -> AiStepStatus.Active
            phase == AiCloudPhase.Highlighting && jobState == AiJobState.Highlighting -> AiStepStatus.Active
            else -> AiStepStatus.Pending
        }
    }
}

internal object AiHomePresentation {
    /** 首页任务卡摘要；未登录返回 null（展示登录入口而不是旧账号缓存）。 */
    fun taskSummary(state: AiWorkspaceUiState): String? {
        if (state.activeScope == null) return null
        return when (val upload = state.job.uploadTask) {
            is AiUploadTaskState.Working -> "正在处理音频"
            is AiUploadTaskState.Interrupted -> when {
                upload.needsVerification -> "提交结果未知 · 待核验"
                upload.recoverable -> "上传已中断 · 可恢复"
                else -> "上传已中断"
            }
            is AiUploadTaskState.Failed -> when {
                upload.needsVerification || upload.error.code == "create_pending_verification" ->
                    "提交结果未知 · 待核验"
                upload.retryable -> "上传失败 · 可重试恢复"
                else -> "上传失败"
            }
            is AiUploadTaskState.Cancelled -> "已取消上传"
            else -> when {
                state.job.offline && state.job.result != null -> "离线缓存"
                state.job.status?.status == AiJobState.PartialFailed -> partialStatusLabel(state.job.status)
                state.job.status?.status == AiJobState.Failed -> "分析失败"
                state.job.status?.status == AiJobState.Cancelled -> "已取消"
                state.job.status?.status == AiJobState.Completed -> "分析已完成"
                state.job.fakeSimulation != null -> "正在分析"
                state.job.snapshot != null && state.job.result != null -> "已有分析结果"
                upload is AiUploadTaskState.Completed -> "任务已完成 · 待恢复同步"
                state.job.jobId != null -> if (upload == null) "任务待恢复同步" else "正在分析"
                state.source.asset != null -> "待确认素材"
                else -> null
            }
        }
    }

    fun taskTitle(state: AiWorkspaceUiState): String =
        state.source.asset?.metadata?.displayName ?: "直播回放"

    /** 部分失败按实际失败模块与是否可重试映射，避免把不可重试失败显示为「待重试」。 */
    fun partialStatusLabel(status: AiJobStatus?): String {
        val modules = status?.modules ?: return "部分完成"
        val retryable = status.error?.retryable == true
        return when {
            modules.summary == AiModuleState.Failed && modules.highlights == AiModuleState.Failed ->
                "部分完成 · 总结与高光失败"
            modules.summary == AiModuleState.Failed -> "部分完成 · 总结失败"
            modules.highlights == AiModuleState.Failed ->
                if (retryable) "部分完成 · 高光待重试" else "部分完成 · 高光未完成"
            modules.transcript == AiModuleState.Failed -> "部分完成 · 语音识别失败"
            else -> "部分完成"
        }
    }

    fun resumeScreen(state: AiWorkspaceUiState): AiScreen {
        if (!state.serviceEnabled) return AiScreen.Blocked
        val session = state.session
        if (session is com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState.Expired && state.hasJobState) {
            return AiScreen.Expired
        }
        if (session !is com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState.Active) {
            return AiScreen.Login
        }
        val status = state.job.status?.status
        // 同服务同账号（会话切换时任务状态已清空）的终态完整结果只读查看不依赖能力；新建与重排仍受门禁。
        val cachedTerminalResult = state.job.result != null && status?.isTerminal == true
        if (!state.gate.canAnalyze && !cachedTerminalResult) return AiScreen.Blocked
        val upload = state.job.uploadTask
        return when {
            upload != null && upload !is AiUploadTaskState.Completed -> AiScreen.Transfer
            status == AiJobState.PartialFailed || status == AiJobState.Failed || status == AiJobState.Cancelled ->
                AiScreen.Partial
            status == AiJobState.Completed || (state.job.result != null && status?.isTerminal == true) ->
                AiScreen.Results
            state.job.jobId != null || state.job.fakeSimulation != null -> AiScreen.Running
            state.source.asset != null -> AiScreen.Source
            else -> AiScreen.Login
        }
    }
}

/** 部分失败提示文案：按真实失败模块与 retryable 区分是否可重试或重试高光。 */
internal object AiFailureText {
    fun partialNotice(errorMessage: String?, completedSummary: Boolean, retryable: Boolean): String = when {
        completedSummary && errorMessage != null && retryable ->
            "$errorMessage；已生成的总结不受影响，可重试失败模块或查看现有结果。"
        completedSummary && errorMessage != null ->
            "$errorMessage；已生成的总结不受影响，可查看现有结果。"
        else -> errorMessage ?: "部分模块未完成，已保留可用内容。"
    }

    fun highlightsUnavailable(retryable: Boolean, errorMessage: String?): String {
        val lead = if (retryable) {
            "总结仍可查看，待高光重试完成后更新。"
        } else {
            "总结仍可查看，本次未生成高光结果。"
        }
        return lead + (errorMessage?.let { "原因：$it" } ?: "")
    }
}

/** 服务端 warning code 的面向用户文案；未知 code 不直接展示内部标识。 */
internal object AiWarningText {
    private val known = mapOf(
        "asr_may_be_inaccurate" to "语音识别结果可能不准确，请以原片为准",
        "no_speech_detected" to "未识别到语音",
        "channel_0_only" to "仅分析了第一个声道",
        "no_candidates" to "没有符合条件的候选高光",
        "review_budget_too_small" to "当前审核时长档位过小",
        "below_threshold" to "候选片段评分未达到推荐阈值",
        "no_semantic_events" to "未发现可推荐的内容事件",
        "highlights_truncated" to "候选高光已按上限截取",
    )

    fun describe(code: String): String? {
        known[code]?.let { return it }
        val prefix = code.substringBefore(':')
        val count = code.substringAfter(':', "").toIntOrNull()
        return when (prefix) {
            "danmaku_outside" -> count?.let { "有 $it 条弹幕超出原片范围，已忽略" }
            "dropped_segments" -> count?.let { "有 $it 段语音因格式问题未纳入分析" }
            else -> null
        }
    }

    fun summary(codes: List<String>): String? {
        if (codes.isEmpty()) return null
        val texts = codes.mapNotNull(::describe).distinct()
        val unknown = codes.size - codes.count { describe(it) != null }
        val parts = if (unknown > 0) texts + "另有 $unknown 条服务提示" else texts
        return parts.joinToString("；")
    }
}
