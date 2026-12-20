package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectWorkspaceContractsTest {
    @Test
    fun contextAndEditListExposeStableProjectIdentityAndOrderedClips() {
        val draft = testDraft()

        val context = testContext(draft)
        val list = testEditList(draft)

        assertEquals("project-1", context.projectId)
        assertEquals(3L, context.revision)
        assertEquals("asset-1", context.assetId)
        assertEquals(2, context.assetVersion)
        assertEquals("fp-1", context.fingerprint)
        assertEquals(3L, list.revision)
        assertEquals(listOf("a", "b"), list.clips.map { it.id })
        assertEquals(draft.activeClipId, list.clips.first().id)
        assertNull(list.clips.last().recommendationRef)
    }

    @Test
    fun openTargetCarriesPanelJobAndSingleConsumptionRequestId() {
        val target = testOpenTarget()

        assertEquals("project-1", target.projectId)
        assertEquals(Panel.Ai, target.panel)
        assertEquals("job-1", target.jobId)
        assertEquals("req-1", target.requestId)
    }
}
