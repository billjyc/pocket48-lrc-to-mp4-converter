package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.runtime.Immutable
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.ImportProgress
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport

internal data class EditorUiState(
    val address: String = "",
    val document: LrcDocument? = null,
    val sourceName: String = "",
    val currentSource: CommentSource? = null,
    val importRevision: Int = 0,
    val restoredPositionMs: Long? = null,
    val loading: Boolean = false,
    val committingImport: Boolean = false,
    val importProgress: ImportProgress? = null,
    val recentImports: List<RecentImport> = emptyList(),
    val linkError: Boolean = false,
    val importError: String? = null,
    val settingsError: String? = null,
    val exportError: String? = null,
    val ready: Boolean = false,
    val style: VideoStyle = VideoStyle(),
    val nicknameInput: String = "#C8DF78",
    val offsetInput: String = "0",
    val durationInput: String = "",
    val nicknameError: Boolean = false,
    val offsetError: Boolean = false,
    val durationError: Boolean = false,
    val timeline: List<Comment> = emptyList(),
    val preparingTimeline: Boolean = false,
    val awaitingPermission: Boolean = false,
    val permissionToLaunch: ExportPermission? = null,
    val submitting: Boolean = false,
    val export: ExportState = ExportState.Idle,
) {
    val durationMs get() = style.duration(timeline)
    val formValid get() = !nicknameError && !offsetError && !durationError
    val exportInProgress get() = export is ExportState.Working || awaitingPermission || submitting
    val canImport get() = ready && !loading && !exportInProgress
    val canExport get() = ready && !preparingTimeline && timeline.isNotEmpty() && formValid && canImport
    val hasCommentsBeyondDuration get() = timeline.lastOrNull()?.let { it.timeMs >= durationMs } == true
    val styleFields get() = EditorStyleFields(
        style = style,
        nicknameInput = nicknameInput,
        offsetInput = offsetInput,
        durationInput = durationInput,
        nicknameError = nicknameError,
        offsetError = offsetError,
        durationError = durationError,
        settingsError = settingsError,
    )
}

@Immutable
internal data class EditorStyleFields(
    val style: VideoStyle,
    val nicknameInput: String,
    val offsetInput: String,
    val durationInput: String,
    val nicknameError: Boolean,
    val offsetError: Boolean,
    val durationError: Boolean,
    val settingsError: String?,
) {
    val mayCropOldComments: Boolean get() {
        val picture = style.customBackground
        val height = picture?.image?.fit(style.size)?.project(picture.region)?.height ?: style.size.height
        return (style.visible * style.row + 18) * style.scale > height
    }
}

internal enum class ExportPermission { Notifications, Storage }

internal sealed interface EditorUiEvent {
    data class AddressChanged(val value: String) : EditorUiEvent
    data object ImportLink : EditorUiEvent
    data object CancelImport : EditorUiEvent
    data class ImportFile(val uri: String) : EditorUiEvent
    data class ImportRecent(val entry: RecentImport) : EditorUiEvent
    data object ResetStyle : EditorUiEvent
    data class SolidBackgroundChanged(val color: Int) : EditorUiEvent
    data class ApplyTemplate(val style: VideoStyle, val keepProjectTiming: Boolean = false) : EditorUiEvent
    data class StyleChanged(val value: VideoStyle) : EditorUiEvent
    data class PaletteChanged(val nickname: Int, val body: Int) : EditorUiEvent
    data class NicknameChanged(val input: String) : EditorUiEvent
    data class OffsetChanged(val input: String) : EditorUiEvent
    data class DurationChanged(val input: String) : EditorUiEvent
    data class Generate(val permission: ExportPermission?) : EditorUiEvent
    data class PermissionReturned(val permission: ExportPermission, val granted: Boolean) : EditorUiEvent
    data class PermissionLaunchFailed(val permission: ExportPermission) : EditorUiEvent
    data class CancelExport(val id: String) : EditorUiEvent
}
