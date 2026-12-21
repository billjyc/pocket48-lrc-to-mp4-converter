package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoAssetTest {
    private fun fingerprint(
        name: String = "replay.mp4",
        size: Long = 128_000_000,
        modified: Long = 1_700_000_000_000,
        duration: Long = 205_000_000,
        width: Int = 1920,
        height: Int = 1080,
    ) = VideoFingerprint.of(name, size, modified, duration, width, height)

    @Test
    fun fingerprintIsStableForTheSameMetadata() {
        assertEquals(fingerprint(), fingerprint())
        assertEquals(32, fingerprint().length)
    }

    @Test
    fun fingerprintChangesWhenAnyRegisteredFieldChanges() {
        val base = fingerprint()
        assertNotEquals(base, fingerprint(name = "other.mp4"))
        assertNotEquals(base, fingerprint(size = 128_000_001))
        assertNotEquals(base, fingerprint(modified = 1_700_000_000_001))
        assertNotEquals(base, fingerprint(duration = 205_000_001))
        assertNotEquals(base, fingerprint(width = 1080, height = 1920))
    }

    @Test
    fun swapsPlayableSizeOnlyForQuarterTurns() {
        assertEquals(1080 to 1920, displayedSize(1920, 1080, 90))
        assertEquals(1080 to 1920, displayedSize(1920, 1080, 270))
        assertEquals(1920 to 1080, displayedSize(1920, 1080, 0))
        assertEquals(1920 to 1080, displayedSize(1920, 1080, 180))
        assertEquals(1080 to 1920, displayedSize(1920, 1080, -90))
        assertEquals(1080 to 1920, displayedSize(1920, 1080, 450))
    }

    @Test
    fun formatsByteSizesForTheAssetCard() {
        assertEquals("512 B", formatByteSize(512))
        assertEquals("1.0 KB", formatByteSize(1_024))
        assertEquals("128 MB", formatByteSize(134_217_728))
        assertEquals("3.5 GB", formatByteSize(3_758_096_384))
    }

    @Test
    fun marksFormatsOutsideTheValidatedCompositionSet() {
        val baseline = metadata(videoMime = "video/avc", audioMime = "audio/mp4a-latm", hdr = false)
        assertTrue(baseline.supportedForComposition)
        assertTrue(metadata(videoMime = "video/avc", audioMime = null).supportedForComposition)
        assertTrue(!metadata(videoMime = "video/avc", audioMime = "audio/mp4a-latm", hdr = true).supportedForComposition)
        assertTrue(!metadata(videoMime = "video/hevc", audioMime = "audio/mp4a-latm").supportedForComposition)
        assertTrue(!metadata(videoMime = "video/avc", audioMime = "audio/opus").supportedForComposition)
    }

    @Test
    fun playbackKeyCoversIdVersionFingerprintAndAccess() {
        val base = testAsset()
        assertEquals(base.playbackKey, base.copy().playbackKey)
        assertNotEquals(base.playbackKey, base.copy(access = VideoAssetAccess.Uri("content://media/video/2")).playbackKey)
        assertNotEquals(base.playbackKey, base.copy(access = VideoAssetAccess.File("/other/b.mp4")).playbackKey)
        assertNotEquals(base.playbackKey, base.copy(access = VideoAssetAccess.Unavailable).playbackKey)
        assertNotEquals(base.playbackKey, base.copy(fingerprint = "fp-2").playbackKey)
        assertNotEquals(base.playbackKey, base.copy(version = 2).playbackKey)
    }

    private fun testAsset() = VideoAsset(
        id = "video-1",
        fingerprint = "fp-1",
        access = VideoAssetAccess.File("/data/test/a.mp4"),
        metadata = metadata(videoMime = "video/avc", audioMime = "audio/mp4a-latm"),
    )

    private fun metadata(
        videoMime: String?,
        audioMime: String?,
        hdr: Boolean = false,
    ) = VideoMetadata(
        displayName = "replay.mp4",
        durationUs = 205_000_000,
        rotationDegrees = 0,
        displayWidth = 1920,
        displayHeight = 1080,
        frameRate = 30f,
        containerMime = "video/mp4",
        videoMime = videoMime,
        audioMime = audioMime,
        hasAudio = audioMime != null,
        sizeBytes = 128_000_000,
        hdr = hdr,
        seekable = true,
        modifiedMs = 1_700_000_000_000,
    )
}
