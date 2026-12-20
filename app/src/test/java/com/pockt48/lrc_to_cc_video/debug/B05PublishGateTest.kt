package com.pockt48.lrc_to_cc_video.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Issue #23：取证工具验证失败时不得调用真实相册发布，并标记明确失败阶段。 */
class B05PublishGateTest {
    @Test
    fun onlyFullyVerifiedArtifactsMayPublish() {
        assertTrue(B05PublishGate.mayPublish(emptyList(), containerPassed = true, decodePassed = true))
        assertNull(B05PublishGate.failureStage(emptyList(), containerPassed = true, decodePassed = true))
    }

    @Test
    fun encoderFailureBlocksPublishWithExplicitStage() {
        val failures = listOf("actual-encoder-mismatch")
        assertFalse(B05PublishGate.mayPublish(failures, containerPassed = true, decodePassed = true))
        assertEquals(
            "encoder-verify-failed",
            B05PublishGate.failureStage(failures, containerPassed = true, decodePassed = true),
        )
    }

    @Test
    fun containerFailureBlocksPublishWithExplicitStage() {
        assertFalse(B05PublishGate.mayPublish(emptyList(), containerPassed = false, decodePassed = true))
        assertEquals(
            "container-verify-failed",
            B05PublishGate.failureStage(emptyList(), containerPassed = false, decodePassed = true),
        )
    }

    @Test
    fun decodeFailureBlocksPublishWithExplicitStage() {
        assertFalse(B05PublishGate.mayPublish(emptyList(), containerPassed = true, decodePassed = false))
        assertEquals(
            "decode-verify-failed",
            B05PublishGate.failureStage(emptyList(), containerPassed = true, decodePassed = false),
        )
    }
}
