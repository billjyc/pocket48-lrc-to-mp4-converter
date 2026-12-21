package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorAiNavigationTest {
    @Test
    fun enteringAiWorkspaceRequiresExplicitDestination() {
        val empty = AiWorkspaceUiState(screen = null, job = AiJobUi())
        assertFalse(EditorAiNavigation.canEnterWorkspace(empty))

        assertTrue(EditorAiNavigation.canEnterWorkspace(empty.copy(screen = AiScreen.Results)))
        assertTrue(EditorAiNavigation.canEnterWorkspace(empty.copy(job = AiJobUi(jobId = "job-1"))))
        assertTrue(EditorAiNavigation.canEnterWorkspace(empty.copy(job = AiJobUi(uploadTaskId = "task-1"))))
    }

    @Test
    fun eachHistoryClickGeneratesIndependentRequestIdForSameTask() {
        val state = AiWorkspaceUiState(
            projectId = "project-a",
            job = AiJobUi(jobId = "job-1"),
        )
        val first = requireNotNull(
            EditorAiNavigation.historyTarget(state, EditorAiNavigation.newHistoryRequestId()),
        )
        val second = requireNotNull(
            EditorAiNavigation.historyTarget(state, EditorAiNavigation.newHistoryRequestId()),
        )
        assertEquals("project-a", first.projectId)
        assertEquals(Panel.Ai, first.panel)
        assertEquals("job-1", first.jobId)
        assertEquals("project-a", second.projectId)
        assertEquals("job-1", second.jobId)
        assertNotEquals("连续点击同一历史任务必须使用不同 requestId", first.requestId, second.requestId)
        assertTrue(first.requestId.startsWith("ai-history:"))
    }

    @Test
    fun historyTargetWithoutBoundProjectDoesNotSwitchProject() {
        val state = AiWorkspaceUiState(projectId = null, job = AiJobUi(jobId = "legacy-job"))
        assertNull(EditorAiNavigation.historyTarget(state, "req"))
    }
}
