package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.Immutable
import com.pockt48.lrc_to_cc_video.domain.model.AiClipImport
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDurationPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ProjectFrameRate
import com.pockt48.lrc_to_cc_video.domain.model.OpenTarget
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoAspect
import com.pockt48.lrc_to_cc_video.domain.repository.ImportProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport

/** 项目级帧率在应用层的合法性分类；类型解析与业务合法性严格分离。 */
internal enum class ProjectFrameRateStatus { Uninitialized, Valid, InvalidType, InvalidBusiness }

/** 设计稿 12「恢复关联」底部弹层状态；保留片段、样式与草稿，不覆盖旧引用。 */
internal data class EditorRelinkUi(
    val videoName: String,
    val durationMs: Long? = null,
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val clipCount: Int = 0,
    val error: String? = null,
    val busy: Boolean = false,
)

internal data class ClipFeedback(
    val projectId: String,
    val notice: String? = null,
    val error: String? = null,
)

internal data class ClipUndo(
    val projectId: String,
    val clip: ProjectClip,
    val index: Int,
)

internal data class ClipOperationResult(
    val projectId: String,
    val requestId: String,
    val clipId: String?,
    val success: Boolean,
    val message: String?,
    val duplicateClipId: String? = null,
)

/** D3-06 回放下载中断后的续传能力展示状态；仅 Available 时允许“继续下载”。 */
internal sealed interface ReplayResumeState {
    data object None : ReplayResumeState

    data object Checking : ReplayResumeState

    data object Available : ReplayResumeState

    data class NeedsReparse(val reason: String? = null) : ReplayResumeState
}

internal data class EditorUiState(
    val address: String = "",
    val document: LrcDocument? = null,
    val sourceName: String = "",
    val currentSource: CommentSource? = null,
    val importRevision: Int = 0,
    val restoredPositionUs: Long? = null,
    val exportRange: ExportRange = ExportRange(),
    val output: OutputPreferences = OutputPreferences(),
    val timelineDensity: List<Int> = emptyList(),
    val video: VideoAsset? = null,
    val videoLoading: Boolean = false,
    val videoProgress: ImportVideoProgress? = null,
    val videoError: String? = null,
    val videoRangeConflict: Boolean = false,
    val videoPick: VideoPick? = null,
    /** 当前来源是否为可下载的口袋48回放链接（仅本地判断，不触发网络）。 */
    val replayDownloadable: Boolean = false,
    /** 已解析并持久化的回放信息（P2）；驱动信息卡与下载入口，重开项目不重复解析。 */
    val replayInfo: ReplayMediaSource? = null,
    /** 正在解析回放链接。 */
    val replayResolving: Boolean = false,
    /** 解析成功、等待用户确认的媒体来源；非 null 时展示确认弹窗。 */
    val replaySource: ReplayMediaSource? = null,
    /** 回放下载任务状态。 */
    val replayDownload: ReplayDownloadState = ReplayDownloadState.Idle,
    /** 中断任务的续传校验结果；未校验或不可续传时不展示“继续下载”。 */
    val replayResume: ReplayResumeState = ReplayResumeState.None,
    /** 当前确认弹窗是否为显式“重新解析并下载”，确认后丢弃旧分片而非续传。 */
    val replayRedownload: Boolean = false,
    /** 解析或提交下载的用户可见错误。 */
    val replayError: String? = null,
    val exportMode: ExportMode = ExportMode.defaultFor(video),
    /** 当前活动项目 ID；null 表示尚未创建/恢复项目（能力结果接收与生命周期控制上下文）。 */
    val projectId: String? = null,
    /** 当前草稿实质修改版本号，配合 ProjectEditRepository 条件提交。 */
    val revision: Long = 0L,
    /** 当前项目片段列表；物理顺序即导出顺序。 */
    val clips: List<ProjectClip> = emptyList(),
    val activeClipId: String? = null,
    /** UE-07 批量分别导出队列状态（按当前项目恢复）。 */
    val projectExport: ProjectExportBatch? = null,
    /** 批量导出进度/失败恢复面板是否可见。 */
    val projectExportVisible: Boolean = false,
    /** 统一导出设置校验或提交错误（当前视口可见）。 */
    val projectExportError: String? = null,
    /** 片段操作的就地反馈（按项目隔离，不污染切换后的项目）。 */
    val clipFeedback: ClipFeedback? = null,
    /** 最近一次删除的可撤销记录；切换项目后不再显示或生效。 */
    val clipUndo: ClipUndo? = null,
    /** 只在当前项目的 ViewModel 存活期间跟踪弹窗发起的保存。 */
    val pendingClipSaveRequestId: String? = null,
    /** 针对带 requestId 的片段操作结果，供编辑弹层决定关闭或保留草稿输入重试。 */
    val clipOperationResult: ClipOperationResult? = null,
    /** 素材权限失效或来源不明时展示「恢复关联」弹层（设计稿 12）。 */
    val relink: EditorRelinkUi? = null,
    /** 一次性提示（例如原片关联恢复成功），由界面消费后清空。 */
    val videoNotice: String? = null,
    /** 统一编辑工作台当前功能面板；由项目 ID 隔离并持久化，切换面板保留画布/播放/输入。 */
    val panel: Panel = Panel.Style,
    val canvasTab: CanvasTab = CanvasTab.Background,
    val clipRangeRequest: Long = 0L,
    val trial: TemplateTrial? = null,
    val savingTemplate: Boolean = false,
    val dragStyle: VideoStyle? = null,
    /** 最近一次 OpenTarget 指定的面板，消费后清空。 */
    val pendingPanel: Panel? = null,
    /** 项目级帧率（PD-1）；历史迁移与新建项目均显式落盘，null 仅保留为兼容诊断态。 */
    val frameRateFps: Int? = null,
    /** 草稿帧率字段类型解析失败诊断；true 时不进入有效输出规格，仅保留在未迁移的直接状态构造中。 */
    val frameRateInvalidType: Boolean = false,
    /** 当前输出规格对应的设备能力查询与策略状态。 */
    val capability: EditorCapabilityState = EditorCapabilityState(),
    val loading: Boolean = false,
    val committingImport: Boolean = false,
    val importProgress: ImportProgress? = null,
    val recentImports: List<RecentImport> = emptyList(),
    val updatingProject: Boolean = false,
    val projectActionError: String? = null,
    val linkError: Boolean = false,
    val importError: String? = null,
    val settingsError: String? = null,
    val exportError: String? = null,
    val ready: Boolean = false,
    val style: VideoStyle = VideoStyle(),
    val captions: EditorCaptions? = null,
    val offsetInput: String = "0",
    val durationInput: String = "",
    val offsetError: Boolean = false,
    val durationError: Boolean = false,
    val timeline: List<Comment> = emptyList(),
    val preparingTimeline: Boolean = false,
    val awaitingPermission: Boolean = false,
    val permissionToLaunch: ExportPermission? = null,
    val submitting: Boolean = false,
    val export: ExportState = ExportState.Idle,
) {
    /**
     * 输出时长（导出/预检/区间校验口径）：可用原片存在时自动时长以视频时长为基准，
     * 用户显式设置时长仍然优先；LRC 提前结束不影响基准，超出视频的留言由 [hasCommentsBeyondDuration] 提示。
     */
    val durationMs get() = ProjectDurationPolicy.outputDurationMs(style, timeline, video)
    val durationUs get() = durationMs * 1_000
    val videoDurationMs get() = video?.metadata?.durationUs?.div(1_000)?.takeIf { it > 0 }

    /**
     * 可访问/可定位时长：取输出时长、原片时长与留言有效时长的最大值。
     * 播放、时间轴拖动与定位使用该时长，显式短时长只约束输出，不限制浏览原片尾部。
     */
    val playbackDurationUs get() = ProjectDurationPolicy.accessibleDurationUs(style, timeline, video)
    /** 项目级帧率状态：明确区分尚未初始化、类型非法、业务非法与合法。 */
    val projectFrameRateStatus: ProjectFrameRateStatus
        get() = when {
            frameRateInvalidType -> ProjectFrameRateStatus.InvalidType
            frameRateFps == null -> ProjectFrameRateStatus.Uninitialized
            frameRateFps in OutputPresets.FRAME_RATES -> ProjectFrameRateStatus.Valid
            else -> ProjectFrameRateStatus.InvalidBusiness
        }

    /**
     * 当前项目实际生效帧率：合法项目级帧率优先；未初始化/非法值回落默认 30 FPS，
     * 不再读取历史全局 FPS 作为运行期控制源（历史全局值仅在草稿恢复迁移时使用一次）。
     */
    val effectiveFrameRateFps: Int
        get() = frameRateFps?.takeIf { projectFrameRateStatus == ProjectFrameRateStatus.Valid }
            ?: ProjectFrameRate.DEFAULT_FPS
    /** 当前项目输出规格（分辨率来自样式，帧率来自项目级配置）。 */
    val outputSpec get() = OutputSpec(style.size.width, style.size.height, effectiveFrameRateFps)
    /**
     * 项目帧率是否可授权导出：合法显式 FPS 与未初始化（兼容默认 30）可授权；
     * 类型非法或业务非法的历史 FPS 即使安全回落也不得视为导出许可。
     */
    val frameRateAuthorizedForExport: Boolean
        get() = projectFrameRateStatus == ProjectFrameRateStatus.Valid ||
            projectFrameRateStatus == ProjectFrameRateStatus.Uninitialized

    /** 已解析能力结果必须对应当前项目、规格与模式，避免旧快照短暂放行。 */
    val capabilityAppliesToCurrentState: Boolean
        get() {
            val request = capability.request ?: return false
            return request.projectId == projectId &&
                request.spec == outputSpec &&
                request.mode == effectiveExportMode
        }

    /** 设备诊断快照的历史策略结果，仅供诊断，不控制导出。 */
    val capabilityPermitsExport: Boolean
        get() = frameRateAuthorizedForExport &&
            capabilityAppliesToCurrentState &&
            editorCapabilityPermitsExport(capability)
    val clip get() = exportRange.resolve(durationUs, effectiveFrameRateFps)
    val formValid get() = !offsetError && !durationError
    val exportInProgress get() = export is ExportState.Working || awaitingPermission || submitting ||
        projectExport?.active == true
    /** 新请求在生成任务前失败时，底层仍可能保留上一次成功的成片。 */
    val renderResult get() = (export as? ExportState.Saved)?.takeIf {
        !submitting && !awaitingPermission && exportError == null && projectExportError == null
    }
    val speechTrack get() = captions?.takeIf { it.binding.matches(this) }?.track
    val monitorStyle get() = previewStyle.copy(speech = speechTrack)
    val previewStyle get() = trial?.takeIf { it.project == projectId }?.style ?: dragStyle ?: style
    val canImport get() = ready && !loading && !updatingProject && !exportInProgress

    /** 素材未失效时才允许选择完整合成。 */
    val compositionAvailable get() = video?.available == true
    val exportModeOptions get() = when {
        !compositionAvailable -> listOf(ExportMode.PureDanmu)
        document?.comments?.isEmpty() == true -> listOf(ExportMode.Composition)
        else -> ExportMode.entries.toList()
    }

    /** 素材被移除或失效后不保留已不合法的选择，直接回落纯弹幕。 */
    val effectiveExportMode get() = if (exportMode.allowedFor(video)) exportMode else ExportMode.defaultFor(video)

    val canExport get() = trial == null && ready && !preparingTimeline && (timeline.isNotEmpty() ||
        (document?.comments?.isEmpty() == true && compositionAvailable && effectiveExportMode == ExportMode.Composition)) &&
        formValid && canImport &&
        clip != null
    val hasCommentsBeyondDuration get() = timeline.lastOrNull()?.let { it.timeMs >= durationMs } == true
    val styleFields get() = EditorStyleFields(
        style = style,
        offsetInput = offsetInput,
        durationInput = durationInput,
        offsetError = offsetError,
        durationError = durationError,
        settingsError = settingsError,
    )
}

@Immutable
internal data class EditorStyleFields(
    val style: VideoStyle,
    val offsetInput: String,
    val durationInput: String,
    val offsetError: Boolean,
    val durationError: Boolean,
    val settingsError: String?,
) {
    val mayCropOldComments: Boolean get() {
        val height = style.commentBounds.height
        return (style.visible * style.row + 18) * style.scale > height
    }
}

internal enum class ExportPermission { Notifications, Storage }

/** 视频选择意图：导入新素材、更换，或用新 URI 重新授权。 */
internal enum class VideoPick { Import, Replace, Reauthorize }

internal sealed interface EditorUiEvent {
    data class AddressChanged(val value: String) : EditorUiEvent
    data object ImportLink : EditorUiEvent
    data object CancelImport : EditorUiEvent
    data class ImportRecent(val entry: RecentImport) : EditorUiEvent
    /** 按稳定项目 ID 定位并打开最近项目（例如从已有 AI 任务恢复对应项目）。 */
    data class OpenProject(val projectId: String) : EditorUiEvent
    /** 路由目标：等待编辑器 ready 后消费一次，旋转不重放。 */
    data class OpenProjectTarget(val target: OpenTarget) : EditorUiEvent
    /** 关闭「恢复关联」弹层（稍后处理），保留当前片段与样式。 */
    data object DismissRelink : EditorUiEvent
    /** 重新打开「恢复关联」弹层。 */
    data object RequestRelinkVideo : EditorUiEvent
    /** 切换统一工作台功能面板；只替换操作面板，不重载素材、不重置播放位置。 */
    data class PickPanel(val panel: Panel) : EditorUiEvent
    data class RenameProject(val name: String, val recentSource: CommentSource? = null) : EditorUiEvent
    data object DeleteCurrentProject : EditorUiEvent
    data class DeleteRecentProject(val source: CommentSource) : EditorUiEvent
    data class SetCaptions(val binding: CaptionBinding?) : EditorUiEvent
    data object ResetStyle : EditorUiEvent
    data class SolidBackgroundChanged(val color: Int) : EditorUiEvent
    data class PickCanvasTab(val tab: CanvasTab) : EditorUiEvent
    data object OpenClipRange : EditorUiEvent
    data object OpenClipList : EditorUiEvent
    data class ConsumeClipTarget(val request: Long) : EditorUiEvent
    data class PreselectTemplate(val id: String) : EditorUiEvent
    data class PreviewTemplate(val id: String) : EditorUiEvent
    data class PreviewRatio(val aspect: VideoAspect) : EditorUiEvent
    data class PreviewPicture(val uri: String, val projectId: String) : EditorUiEvent
    data class SelectTrialSize(val size: VideoFrameSize) : EditorUiEvent
    data object ConfirmTrial : EditorUiEvent
    data object CancelTrial : EditorUiEvent
    data class SaveVisualTemplate(val id: String?, val name: String) : EditorUiEvent
    data class StyleChanged(val value: VideoStyle) : EditorUiEvent
    data class TextStyleChanged(val value: DanmuTextStyle) : EditorUiEvent
    data object ApplyDefaultTextStyle : EditorUiEvent
    data class ExportModeChanged(val mode: ExportMode) : EditorUiEvent
    /** 修改当前项目级帧率（业务合法性由 ViewModel 校验；本阶段无新增 UI 入口）。 */
    data class FrameRateChanged(val frameRateFps: Int) : EditorUiEvent
    data class ExportRangeChanged(val value: ExportRange) : EditorUiEvent
    /** 保存新建或编辑后的片段；片段区间与素材归属由 ViewModel 再次校验并条件提交草稿。 */
    data class SaveClip(val clip: ProjectClip, val requestId: String = "") : EditorUiEvent
    /** 按目标片段 ID 调整顺序（拖拽/上移/下移共用）；顺序即导出顺序。 */
    data class MoveClip(
        val clipId: String,
        val anchorClipId: String?,
        val placeAfter: Boolean,
        val requestId: String = "",
    ) : EditorUiEvent
    data class RemoveClip(val clipId: String, val requestId: String = "") : EditorUiEvent
    data object UndoRemoveClip : EditorUiEvent
    data class SetClipSelected(val clipId: String, val selected: Boolean) : EditorUiEvent
    data object SelectAllClips : EditorUiEvent
    data object ClearClipSelection : EditorUiEvent
    /** 仅重置所选片段到 AI 原始推荐区间，不改变 AI 原始结果或其它片段。 */
    data class RestoreRecommendation(val clipId: String, val requestId: String = "") : EditorUiEvent
    /** UE-05 独立接口：加入已验证的 AI 高光本地片段导入数据。 */
    data class AddAiClip(val import: AiClipImport, val requestId: String = "") : EditorUiEvent
    /** 界面消费带 requestId 的片段操作结果，避免重复关闭或重复报错。 */
    data class AckClipOperation(val requestId: String) : EditorUiEvent
    data object ClearClipFeedback : EditorUiEvent
    data class OffsetChanged(val input: String) : EditorUiEvent
    data class DurationChanged(val input: String) : EditorUiEvent
    data class Generate(val permission: ExportPermission?) : EditorUiEvent
    /** UE-07 统一导出设置提交：内容、范围、交付方式由设置面板选择，片段读取 clipExportContract。 */
    data class StartProjectExport(
        val content: ExportContent,
        val scope: ExportScope,
        val delivery: Delivery,
        val permission: ExportPermission? = null,
    ) : EditorUiEvent
    data class RetryProjectExportItem(val itemId: String? = null) : EditorUiEvent
    /** 重新核对状态未知的导出片段；只读任务日志，不提交新导出。 */
    data class RecheckProjectExportItem(val itemId: String? = null) : EditorUiEvent
    data object CancelProjectExport : EditorUiEvent
    data object DismissProjectExport : EditorUiEvent
    data class PermissionReturned(val permission: ExportPermission, val granted: Boolean) : EditorUiEvent
    data class PermissionLaunchFailed(val permission: ExportPermission) : EditorUiEvent
    data class CancelExport(val id: String) : EditorUiEvent
    data object PickVideo : EditorUiEvent
    data class CreateVideoProject(val uri: String) : EditorUiEvent
    data class VideoPicked(val uri: String) : EditorUiEvent
    data object ReplaceVideo : EditorUiEvent
    data object RemoveVideo : EditorUiEvent
    data object ReauthorizeVideo : EditorUiEvent
    data object CancelVideoImport : EditorUiEvent
    /** 用户从「恢复关联」弹层重新选择原片。 */
    data object RelinkVideo : EditorUiEvent
    data object ResolveReplayVideo : EditorUiEvent
    data object ConfirmReplayDownload : EditorUiEvent
    data object DismissReplayConfirm : EditorUiEvent
    data object CancelReplayDownload : EditorUiEvent
    data object ResumeReplayDownload : EditorUiEvent
    data object RedownloadReplay : EditorUiEvent
    data object DismissReplayResult : EditorUiEvent
}
