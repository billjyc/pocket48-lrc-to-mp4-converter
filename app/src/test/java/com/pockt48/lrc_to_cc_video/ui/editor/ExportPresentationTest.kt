package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportFailureKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ExportPresentationTest {
    @Test
    fun rejectedProjectExportCannotShowThePreviousSavedFile() {
        val previous = ExportState.Saved("old", "content://fixture/old", "old.mp4")
        val state = EditorUiState(export = previous)
        assertEquals(previous, state.renderResult)
        assertEquals(null, state.copy(submitting = true).renderResult)
        assertEquals(null, state.copy(awaitingPermission = true).renderResult)
        assertEquals(null, state.copy(exportError = "导出失败").renderResult)
        assertEquals(null, state.copy(projectExportError = "未授予写入权限").renderResult)
    }

    private fun video(hasAudio: Boolean) = VideoAsset(
        id = "video-1",
        fingerprint = "fingerprint",
        access = VideoAssetAccess.Uri("content://media/external/video/1"),
        metadata = VideoMetadata(
            displayName = "replay.mp4", durationUs = 423_199_000, rotationDegrees = 0,
            displayWidth = 1_920, displayHeight = 1_080, frameRate = 30f,
            containerMime = "video/mp4", videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = if (hasAudio) VideoMetadata.MIME_AUDIO_AAC else null,
            hasAudio = hasAudio, sizeBytes = 1_024, hdr = false, seekable = true, modifiedMs = 0,
        ),
    )

    private fun working(stage: ExportStage, progress: Int = 0, cancelling: Boolean = false) =
        ExportState.Working(id = "task-1", stage = stage, progress = progress, cancelling = cancelling)

    @Test
    fun compositionReportsTheAudioTheAssetActuallyCarries() {
        assertEquals(ExportAudioState.Original, audioStateOf(ExportMode.Composition, video(hasAudio = true), true))
        assertEquals(ExportAudioState.NoTrack, audioStateOf(ExportMode.Composition, video(hasAudio = false), true))
    }

    @Test
    fun turningTheOriginalTrackOffReportsSilenceNotAMissingTrack() {
        assertEquals(ExportAudioState.NoTrack, audioStateOf(ExportMode.Composition, video(hasAudio = true), false))
    }

    @Test
    fun compositionWithoutAUsableAssetDoesNotGuessTheAudio() {
        assertEquals(ExportAudioState.Unavailable, audioStateOf(ExportMode.Composition, null, true))
        assertEquals(
            ExportAudioState.Unavailable,
            audioStateOf(ExportMode.Composition, video(hasAudio = true).copy(access = VideoAssetAccess.Unavailable), true),
        )
    }

    @Test
    fun pureDanmuIsSilentRegardlessOfTheAsset() {
        assertEquals(ExportAudioState.PureDanmu, audioStateOf(ExportMode.PureDanmu, video(hasAudio = true), true))
        assertEquals(ExportAudioState.PureDanmu, audioStateOf(ExportMode.PureDanmu, null, true))
    }

    @Test
    fun theSavedResultDescribesItsOwnAudioInsteadOfTheCurrentEditorState() {
        assertEquals(ExportAudioState.Original, audioStateOf(ExportAudioTrack.Original))
        assertEquals(ExportAudioState.NoTrack, audioStateOf(ExportAudioTrack.NoTrack))
        assertEquals(ExportAudioState.PureDanmu, audioStateOf(ExportAudioTrack.PureDanmu))
    }

    @Test
    fun everyAudioStateHasItsOwnLabel() {
        val labels = ExportAudioState.entries.map { it.label }
        assertEquals(4, labels.size)
        assertEquals(labels.size, labels.distinct().size)
        assertEquals(R.string.workbench_audio_original, ExportAudioState.Original.label)
    }

    @Test
    fun everyFailureKindHasItsOwnTitleAndDetail() {
        val presentations = ExportFailureKind.entries.map { presentationOf(it) }
        assertEquals(8, presentations.size)
        assertEquals(8, presentations.map { it.title }.distinct().size)
        assertEquals(8, presentations.map { it.detail }.distinct().size)
    }

    @Test
    fun encoderAndFormatFailuresAskForParameterChangesInsteadOfRetry() {
        // 不可重试的分类改变底部按钮文案，这里锁住 Domain 的判定，避免界面单方面改动。
        assertEquals(
            listOf(false, false),
            listOf(ExportFailureKind.UnsupportedFormat, ExportFailureKind.Encoder).map { it.retryable },
        )
    }

    @Test
    fun earlyStagesStayIndeterminateEvenWhenTheyReportProgress() {
        for (stage in listOf(ExportStage.Waiting, ExportStage.Preparing, ExportStage.Initializing)) {
            assertEquals(ExportProgressMode.Indeterminate, progressModeOf(stage, 0))
            assertEquals(ExportProgressMode.Indeterminate, progressModeOf(stage, 50))
        }
    }

    @Test
    fun encodingWithoutAReportedProgressIsUnavailableNotZeroPercent() {
        assertEquals(ExportProgressMode.Unavailable, progressModeOf(ExportStage.Encoding, 0))
        assertEquals(ExportProgressMode.Determinate, progressModeOf(ExportStage.Encoding, 1))
        assertEquals(ExportProgressMode.Determinate, progressModeOf(ExportStage.Encoding, 100))
    }

    @Test
    fun theTailStagesUseTheReportedProgressOnly() {
        for (stage in listOf(ExportStage.Finalizing, ExportStage.Saving)) {
            assertEquals(ExportProgressMode.Unavailable, progressModeOf(stage, 0))
            assertEquals(ExportProgressMode.Determinate, progressModeOf(stage, 40))
        }
    }

    @Test
    fun everyStageTellsWhatItIsDoing() {
        val labels = ExportStage.entries.map { taskStageLabel(working(it)) }
        assertEquals(6, labels.size)
        assertEquals(6, labels.distinct().size)
        assertEquals(R.string.workspace_stage_preparing_assets, taskStageLabel(working(ExportStage.Preparing)))
        assertEquals(R.string.workspace_stage_initializing_engine, taskStageLabel(working(ExportStage.Initializing)))
    }

    @Test
    fun cancellingOverridesTheStageLabel() {
        val cancelling = taskStageLabel(working(ExportStage.Encoding, progress = 60, cancelling = true))
        assertEquals(R.string.editor_cancelling, cancelling)
        assertNotEquals(taskStageLabel(working(ExportStage.Encoding, progress = 60)), cancelling)
    }
}
