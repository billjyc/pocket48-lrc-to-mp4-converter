package com.pockt48.lrc_to_cc_video.data.export

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagedExportFileNamesTest {
    @Test
    fun recognizesLegacyAndProjectClipAndMergedExportNames() {
        val valid = listOf(
            "直播弹幕-20261211-100000-000-123e4567-e89b-12d3-a456-426614174000.mp4",
            "幕刻_20261223_174251_882_a19b6b4d.mp4",
            "ai03-dup-tag_同名片段_00h00m03s-00h00m05s.mp4",
            "ai03-dup-tag_同名片段_00h00m03s-00h00m05s_2.mp4",
            "ai03-dup-tag_同名片段_00h00m03s-00h00m05s_1798012345678.mp4",
            "看看谁想我了_01_片段 1ManualClip1.mp4",
            "看看谁想我了_02_片段 1_2.mp4",
            "看看谁想我了_03_AI-H2-Tired_1798012345678.mp4",
            "看看谁想我了_合并.mp4",
            "看看谁想我了_合并_2.mp4",
            "看看谁想我了_合并_1798012345678.mp4",
        )
        valid.forEach { name ->
            assertTrue("expected managed name: $name", ManagedExportFileNames.matches(name))
        }
    }

    @Test
    fun rejectsUnrelatedOrSuspiciousNames() {
        val invalid = listOf(
            "unrelated.mp4",
            "看看谁想我了.mp4",
            "看看谁想我了_1_片段.mp4",
            "看看谁想我了_01_.mp4",
            "看看谁想我了_合并.mov",
            "folder/看看谁想我了_合并.mp4",
            "看看谁想我了_合并.mp4.exe",
            "幕刻_20261223_174251_882_nothex.mp4",
        )
        invalid.forEach { name ->
            assertFalse("expected unmanaged name: $name", ManagedExportFileNames.matches(name))
        }
    }
}
