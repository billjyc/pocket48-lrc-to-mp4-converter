package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class RemuxProgressTest {

    @Test
    fun `fraction is zero when total duration unknown`() {
        val progress = RemuxProgress.Remuxing(processedDurationUs = 5_000_000L, totalDurationUs = 0L)

        assertEquals(0f, progress.fraction, 0.0001f)
    }

    @Test
    fun `fraction clamps to one when timestamps exceed nominal duration`() {
        // 真实回放存在内容空洞：FFmpeg 处理到的媒体时间可能超过容器标称时长。
        val progress = RemuxProgress.Remuxing(
            processedDurationUs = 423_300_000L,
            totalDurationUs = 419_400_000L,
        )

        assertEquals(1f, progress.fraction, 0.0001f)
    }

    @Test
    fun `fraction reports linear position inside the media`() {
        val progress = RemuxProgress.Remuxing(
            processedDurationUs = 30_000_000L,
            totalDurationUs = 120_000_000L,
        )

        assertEquals(0.25f, progress.fraction, 0.0001f)
    }
}
