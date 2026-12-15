package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** RegistryVersion 的数据模型表达：schemaVersion + contentHash。 */
class RegistryVersionTest {

    @Test
    fun versionExposesSchemaVersionAndContentHash() {
        val version = RegistryVersion(schemaVersion = 1, contentHash = "sha256:abc")

        assertEquals(1, version.schemaVersion)
        assertEquals("sha256:abc", version.contentHash)
        assertEquals(version, RegistryVersion(1, "sha256:abc"))
    }

    @Test
    fun schemaVersionChangeProducesADifferentRegistryVersion() {
        assertNotEquals(RegistryVersion(1, "hash"), RegistryVersion(2, "hash"))
    }

    @Test
    fun contentHashChangeProducesADifferentRegistryVersion() {
        assertNotEquals(RegistryVersion(1, "hash-a"), RegistryVersion(1, "hash-b"))
    }
}
