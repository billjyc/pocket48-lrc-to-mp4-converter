package com.pockt48.lrc_to_cc_video.data.ai.audio

import com.pockt48.lrc_to_cc_video.data.ai.AiTestFixtures
import com.pockt48.lrc_to_cc_video.domain.ai.AiAudioProfileRules
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiAudioDigesterAndProfileTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val examples = AiTestFixtures.examples()
    private val digester = MessageDigestAiAudioDigester(Dispatchers.Unconfined)

    @Test
    fun computesKnownSha256Md5Base64AndExactSize() = runTest {
        val file = tempFolder.newFile("abc.m4a").apply { writeBytes("abc".toByteArray()) }
        val digests = digester.digest(file)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", digests.sha256)
        assertEquals("kAFQmDzST7DWlj99KOF/cg==", digests.contentMd5)
        assertEquals(3L, digests.sizeBytes)

        val empty = tempFolder.newFile("empty.m4a")
        val emptyDigests = digester.digest(empty)
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", emptyDigests.sha256)
        assertEquals("1B2M2Y8AsgTpgAmY7PhCfg==", emptyDigests.contentMd5)
        assertEquals(0L, emptyDigests.sizeBytes)

        val missing = File(tempFolder.root, "missing.m4a")
        assertTrue(runCatching { digester.digest(missing) }.exceptionOrNull() is IOException)
    }

    @Test
    fun digestsStreamLargeFileConsistentWithBytes() = runTest {
        val file = tempFolder.newFile("large.m4a")
        val bytes = ByteArray(300_000) { index -> (index % 251).toByte() }
        file.writeBytes(bytes)
        val digests = digester.digest(file)
        assertEquals(bytes.size.toLong(), digests.sizeBytes)
        assertEquals(64, digests.sha256.length)
        assertTrue(digests.sha256.matches(Regex("^[0-9a-f]{64}$")))
        assertTrue(digests.contentMd5.matches(Regex("^[A-Za-z0-9+/]{22}==$")))
    }

    @Test
    fun validatesAudioProfileAgainstServerCapabilities() {
        val capabilities = examples.capabilities
        val declare = examples.declare
        assertTrue(AiAudioProfileRules.supports(capabilities, declare))
        assertNull(AiAudioProfileRules.rejectionMessage(capabilities, declare))

        assertFalse(AiAudioProfileRules.supports(null, declare))
        assertFalse(AiAudioProfileRules.supports(capabilities, declare.copy(sampleRateHz = 48000)))
        assertFalse(AiAudioProfileRules.supports(capabilities, declare.copy(channels = 1)))
        assertFalse(AiAudioProfileRules.supports(capabilities, declare.copy(sizeBytes = 268_435_457L)))
        assertFalse(AiAudioProfileRules.supports(capabilities, declare.copy(durationMs = 18_000_001L)))
        assertFalse(AiAudioProfileRules.supports(capabilities, declare.copy(codec = "mp3")))
        assertNotNull(AiAudioProfileRules.rejectionMessage(capabilities, declare.copy(channels = 1)))

        val only48000 = capabilities.copy(
            profiles = listOf(capabilities.profiles.single().copy(sampleRatesHz = listOf(48000))),
        )
        assertFalse(AiAudioProfileRules.supports(only48000, declare))
        assertTrue(AiAudioProfileRules.supports(only48000, declare.copy(sampleRateHz = 48000)))
    }
}
