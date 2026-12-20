package com.pockt48.lrc_to_cc_video.data.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Issue #22：竖屏 Media3 产物可能以横屏 coded 尺寸 + 旋转元数据表达，显示尺寸必须严格等于请求规格。 */
class ExportArtifactVerifierRotationTest {
    @Test
    fun displaySizeAccountsForRotationMetadata() {
        assertEquals(2160, ExportArtifactVerifier.videoDisplayWidth(2160, 4096, 0))
        assertEquals(4096, ExportArtifactVerifier.videoDisplayHeight(2160, 4096, 0))
        assertEquals(4096, ExportArtifactVerifier.videoDisplayWidth(2160, 4096, 90))
        assertEquals(2160, ExportArtifactVerifier.videoDisplayHeight(2160, 4096, 90))
        assertEquals(2160, ExportArtifactVerifier.videoDisplayWidth(2160, 4096, 180))
        assertEquals(4096, ExportArtifactVerifier.videoDisplayHeight(2160, 4096, 180))
        assertEquals(4096, ExportArtifactVerifier.videoDisplayWidth(2160, 4096, 270))
        assertEquals(2160, ExportArtifactVerifier.videoDisplayHeight(2160, 4096, 270))
    }

    @Test
    fun rotatedLandscapeCodedPortraitDecodesToRequestedPortraitDisplay() {
        // iQOO #22 证据：请求 2160×4096，Media3 输出 coded 4096×2160 + rotation=90。
        assertEquals(2160, ExportArtifactVerifier.videoDisplayWidth(4096, 2160, 90))
        assertEquals(4096, ExportArtifactVerifier.videoDisplayHeight(4096, 2160, 90))
    }

    @Test
    fun negativeRotationNormalizesAndMissingDimensionsStayNull() {
        assertEquals(270, ExportArtifactVerifier.normalizeVideoRotation(-90))
        assertEquals(90, ExportArtifactVerifier.normalizeVideoRotation(450))
        assertNull(ExportArtifactVerifier.videoDisplayWidth(null, 2160, 90))
        assertNull(ExportArtifactVerifier.videoDisplayHeight(4096, null, 90))
    }
}
