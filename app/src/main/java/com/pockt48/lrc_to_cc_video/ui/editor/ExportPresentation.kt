package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.annotation.StringRes
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportFailureKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset

/**
 * 导出确认面板的音轨状态，对应设计 §8 的四态。
 *
 * 纯弹幕不读取视频素材，因此音轨与素材状态无关；素材失效时无法确认原声是否存在。
 */
internal enum class ExportAudioState {
    Original,
    NoTrack,
    Unavailable,
    PureDanmu;

    @get:StringRes
    val label: Int
        get() = when (this) {
            Original -> R.string.workbench_audio_original
            NoTrack -> R.string.workbench_audio_no_track
            Unavailable -> R.string.workbench_audio_unavailable
            PureDanmu -> R.string.workbench_audio_pure_danmu
        }
}

internal fun audioStateOf(mode: ExportMode, video: VideoAsset?, keepAudio: Boolean): ExportAudioState = when {
    mode == ExportMode.PureDanmu -> ExportAudioState.PureDanmu
    video == null || !video.available -> ExportAudioState.Unavailable
    !video.metadata.hasAudio -> ExportAudioState.NoTrack
    keepAudio -> ExportAudioState.Original
    else -> ExportAudioState.NoTrack
}

/** 成功页按导出时的音轨快照呈现，不再按编辑器当前状态推测。 */
internal fun audioStateOf(track: ExportAudioTrack): ExportAudioState = when (track) {
    ExportAudioTrack.Original -> ExportAudioState.Original
    ExportAudioTrack.NoTrack -> ExportAudioState.NoTrack
    ExportAudioTrack.PureDanmu -> ExportAudioState.PureDanmu
}

/** 失败分类的界面呈现。设计 §11 的八类异常各有标题与处置说明。 */
internal data class ExportFailurePresentation(
    @param:StringRes val title: Int,
    @param:StringRes val detail: Int,
)

internal fun presentationOf(kind: ExportFailureKind): ExportFailurePresentation = when (kind) {
    ExportFailureKind.StorageFull -> ExportFailurePresentation(
        R.string.workspace_failure_storage_title, R.string.workspace_failure_storage_detail,
    )
    ExportFailureKind.UnsupportedFormat -> ExportFailurePresentation(
        R.string.workspace_failure_format_title, R.string.workspace_failure_format_detail,
    )
    ExportFailureKind.AssetMissing -> ExportFailurePresentation(
        R.string.workspace_failure_asset_title, R.string.workspace_failure_asset_detail,
    )
    ExportFailureKind.Permission -> ExportFailurePresentation(
        R.string.workspace_failure_permission_title, R.string.workspace_failure_permission_detail,
    )
    ExportFailureKind.Encoder -> ExportFailurePresentation(
        R.string.workspace_failure_encoder_title, R.string.workspace_failure_encoder_detail,
    )
    ExportFailureKind.Timeout -> ExportFailurePresentation(
        R.string.workspace_failure_timeout_title, R.string.workspace_failure_timeout_detail,
    )
    ExportFailureKind.Internal -> ExportFailurePresentation(
        R.string.workspace_failure_internal_title, R.string.workspace_failure_internal_detail,
    )
    ExportFailureKind.Unknown -> ExportFailurePresentation(
        R.string.workspace_failure_unknown_title, R.string.workspace_failure_unknown_detail,
    )
}

/** 进度呈现方式。初始化阶段没有可比进度，引擎长时间不报数时按不可用处理。 */
internal enum class ExportProgressMode { Indeterminate, Determinate, Unavailable }

internal fun progressModeOf(stage: ExportStage, progress: Int): ExportProgressMode = when {
    stage == ExportStage.Waiting || stage == ExportStage.Preparing || stage == ExportStage.Initializing ->
        ExportProgressMode.Indeterminate
    progress > 0 -> ExportProgressMode.Determinate
    else -> ExportProgressMode.Unavailable
}
