package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiSourceUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import org.junit.Assert.assertEquals
import org.junit.Test

class AiPanelTaskScopeTest {
    private val server = requireNotNull(AiServiceAddress.parse("https://api.example.com"))
    private val scopeA = AiAccountScope.of(server, "demo")
    private val scopeB = AiAccountScope.of(server, "other")

    private fun video(id: String, fingerprint: String = "fp-$id") = VideoAsset(
        id = id,
        fingerprint = fingerprint,
        access = VideoAssetAccess.File("/data/user/0/test/files/$id.mp4"),
        metadata = VideoMetadata(
            displayName = "$id.mp4",
            durationUs = 10_000_000L,
            rotationDegrees = 0,
            displayWidth = 1280,
            displayHeight = 720,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC,
            hasAudio = true,
            sizeBytes = 1_024L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    private fun editor(projectId: String?, video: VideoAsset?) = EditorUiState(
        ready = true,
        projectId = projectId,
        video = video,
    )

    private fun ai(
        projectId: String? = "project-a",
        projectScope: AiAccountScope? = scopeA,
        session: AiSessionState = AiSessionState.Active(scopeA, 1_900_000_000_000L),
        asset: VideoAsset? = video("video-a"),
        job: AiJobUi = AiJobUi(jobId = "job-1"),
        screen: AiScreen? = null,
    ) = AiWorkspaceUiState(
        screen = screen,
        projectId = projectId,
        projectScope = projectScope,
        session = session,
        serviceEnabled = true,
        source = AiSourceUi(asset = asset),
        job = job,
    )

    @Test
    fun taskIsBoundOnlyForMatchingAccountProjectAndMaterial() {
        val videoA = video("video-a")
        val videoB = video("video-b")
        val bound = ai(asset = videoA)

        assertEquals(AiPanelTaskScope.CurrentProject, resolveAiPanelTaskScope(editor("project-a", videoA), bound))
        assertEquals(
            "其他项目不得看到 A 的任务",
            AiPanelTaskScope.Other,
            resolveAiPanelTaskScope(editor("project-b", videoB), bound),
        )
        assertEquals(
            "其他账号不得看到 A 的任务",
            AiPanelTaskScope.Other,
            resolveAiPanelTaskScope(
                editor("project-a", videoA),
                bound.copy(session = AiSessionState.Active(scopeB, 1_900_000_000_000L)),
            ),
        )
        assertEquals(
            "素材不一致时不得展示旧素材任务",
            AiPanelTaskScope.Other,
            resolveAiPanelTaskScope(editor("project-a", videoB), bound),
        )
        assertEquals(
            "项目匹配但当前素材已移除时不得展示旧任务",
            AiPanelTaskScope.Other,
            resolveAiPanelTaskScope(editor("project-a", null), bound),
        )
        assertEquals(
            "项目绑定缺少账号隔离信息时归为未绑定",
            AiPanelTaskScope.Unbound,
            resolveAiPanelTaskScope(editor("project-a", videoA), bound.copy(projectScope = null)),
        )
        assertEquals(
            "任务缺少素材绑定时引导重新关联",
            AiPanelTaskScope.Unbound,
            resolveAiPanelTaskScope(editor("project-a", videoA), bound.copy(source = AiSourceUi(asset = null))),
        )
    }

    @Test
    fun legacyTaskWithoutProjectBindingGuidesRelinkInsteadOfLeakingToCurrentProject() {
        val videoA = video("video-a")
        val unbound = ai(
            projectId = null,
            projectScope = null,
            asset = videoA,
            job = AiJobUi(jobId = "legacy-job", uploadTaskId = "legacy-task"),
        )
        assertEquals(AiPanelTaskScope.Unbound, resolveAiPanelTaskScope(editor("project-a", videoA), unbound))
        assertEquals(AiPanelTaskScope.Unbound, resolveAiPanelTaskScope(editor("project-b", video("video-b")), unbound))
        assertEquals(
            AiPanelTaskScope.Unbound,
            resolveAiPanelTaskScope(editor("project-a", videoA), unbound.copy(screen = AiScreen.Results)),
        )
    }

    @Test
    fun emptyAiStateHasNoTaskScope() {
        val videoA = video("video-a")
        val empty = ai(projectId = null, projectScope = null, asset = null, job = AiJobUi())
        assertEquals(AiPanelTaskScope.None, resolveAiPanelTaskScope(editor("project-a", videoA), empty))
        assertEquals(
            "仅登录页不视为可展示任务",
            AiPanelTaskScope.None,
            resolveAiPanelTaskScope(editor("project-a", videoA), empty.copy(screen = AiScreen.Login)),
        )
    }

    @Test
    fun replayLinkProjectWithoutBoundVideoStillOwnsPanelTask() {
        val liveId = "1341159893559480320"
        val replayAsset = video("video-a").copy(sourceId = "replay:$liveId")
        val bound = ai(asset = replayAsset)
        val linkEditor = editor("project-a", null).copy(
            replayDownloadable = true,
            currentSource = com.pockt48.lrc_to_cc_video.domain.repository.CommentSource.Link(
                "https://h5.48.cn/2019appshare/memberLiveShare/?id=$liveId",
            ),
        )
        assertEquals(
            "回放链接项目在编辑器尚未绑定视频时仍应展示本项目 AI 任务",
            AiPanelTaskScope.CurrentProject,
            resolveAiPanelTaskScope(linkEditor, bound),
        )
        assertEquals(
            "与原片来源不一致的历史任务不得展示在当前回放链接项目",
            AiPanelTaskScope.Other,
            resolveAiPanelTaskScope(linkEditor, ai(asset = replayAsset.copy(sourceId = "replay:9999999999"))),
        )
        assertEquals(
            "普通项目移除原片后仍不得展示旧任务",
            AiPanelTaskScope.Other,
            resolveAiPanelTaskScope(editor("project-a", null), bound),
        )
    }

    @Test
    fun taskBelongingToCurrentProjectRestoresAfterSwitchingBack() {
        val videoA = video("video-a")
        val videoB = video("video-b")
        val bound = ai(asset = videoA)
        assertEquals(AiPanelTaskScope.Other, resolveAiPanelTaskScope(editor("project-b", videoB), bound))
        assertEquals(AiPanelTaskScope.CurrentProject, resolveAiPanelTaskScope(editor("project-a", videoA), bound))
    }
}
