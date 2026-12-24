package com.pockt48.lrc_to_cc_video.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.ExportJournal
import com.pockt48.lrc_to_cc_video.data.replay.ReplayDownloadJournal
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetFiles
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetStore
import com.pockt48.lrc_to_cc_video.data.video.VideoMetadataReader
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportBackground
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportSource
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.upgradeContext
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 旧包 seed 后覆盖安装新包再 verify。仅访问私有测试目录，不向系统相册发布。 */
@RunWith(AndroidJUnit4::class)
class Ue101MediaUpgradeFixture {
    @Test
    fun seed() {
        val context = upgradeContext("seed", "media")
        runBlocking(Dispatchers.IO) {
            val root = context.noBackupFilesDir
            val input = File(root, "source.mp4").apply { writeBytes(sampleBytes()) }
            val asset = store(context).adopt(input, VIDEO_NAME, SOURCE_ID)
            val replay = replayRecord(asset.id, asset.metadata.sizeBytes)
            val downloads = ReplayDownloadJournal(context)
            downloads.write(replay)
            assertEquals(replay, downloads.read())

            // 后续单次导出覆盖最新记录，旧批量任务必须仍能独立按 ID 找回。
            val exports = ExportJournal(context)
            exports.write(batchExport)
            exports.write(latestExport)
            assertEquals(batchExport, exports.readTask(batchExport.id))
            assertEquals(latestExport, exports.read())

            // 将旧包生成的身份单独留作断言依据，避免以新包的读回结果推断预期值。
            File(root, "identity.txt").writeText("${asset.id}\n${asset.fingerprint}\n${asset.metadata.durationUs}")
        }
    }

    @Test
    fun verify() {
        val context = upgradeContext("verify", "media")
        runBlocking(Dispatchers.IO) {
            val (id, fingerprint, durationUs) = File(context.noBackupFilesDir, "identity.txt").readLines()
            val bytes = sampleBytes()
            val downloads = checkNotNull(ReplayDownloadJournal(context).read())
            assertEquals(replayRecord(id, bytes.size.toLong()), downloads)
            assertEquals(ReplayDownloadState.Saved(downloads.id, id, VIDEO_NAME, 0L), downloads.terminalState())

            val assets = store(context)
            val asset = checkNotNull(assets.verify(downloads.assetId))
            assertEquals(id, asset.id)
            assertEquals(fingerprint, asset.fingerprint)
            assertEquals(1, asset.version)
            assertEquals(SOURCE_ID, asset.sourceId)
            assertEquals(VIDEO_NAME, asset.metadata.displayName)
            assertEquals(durationUs.toLong(), asset.metadata.durationUs)
            assertEquals(bytes.size.toLong(), asset.metadata.sizeBytes)
            val copy = VideoAssetFiles(context).copyFile(id)
            assertEquals(VideoAssetAccess.File(copy.absolutePath), asset.access)
            assertArrayEquals(bytes, copy.readBytes())
            assertEquals(asset, assets.findReusableBySourceId(SOURCE_ID))

            val exports = ExportJournal(context)
            assertEquals(latestExport, exports.read())
            val historical = checkNotNull(exports.readTask(batchExport.id))
            assertEquals(batchExport, historical)
            assertTrue(historical.terminalState() is ExportState.Saved)
        }
    }

    private fun sampleBytes() = InstrumentationRegistry.getInstrumentation().context.assets
        .open("video/sample_no_audio.mp4").use { it.readBytes() }

    private fun store(context: Context) =
        VideoAssetStore(context, VideoMetadataReader(context), VideoAssetFiles(context))

    private fun replayRecord(assetId: String, bytes: Long) = ReplayDownloadJournal.Record(
        id = "ue101-download",
        liveId = LIVE_ID,
        playlistUrl = "https://ue101.invalid/replay.m3u8",
        title = VIDEO_NAME,
        streamerName = "测试主播",
        startedAtMs = 1_700_000_000_000L,
        downloadedBytes = bytes,
        segmentCount = 3,
        completedSegments = 3,
        assetId = assetId,
        status = ReplayDownloadJournal.SAVED,
    )

    private val batchExport = ExportJournal.Record(
        id = "ue101-earlier",
        status = "saved",
        uri = "content://ue101.invalid/earlier",
        bytes = 123456L,
        outputName = "升级_合并.mp4",
        engine = ExportEngineKind.Media3,
        mode = ExportMode.Composition,
        audio = ExportAudioTrack.NoTrack,
        batchId = "ue101-batch",
        itemId = "ue101-item",
        projectId = "ue101-project",
        source = ExportSource.ProjectBatch("ue101-batch", "ue101-item", "ue101-project"),
    )

    private val latestExport = ExportJournal.Record(
        id = "ue101-latest",
        status = "saved",
        uri = "content://ue101.invalid/latest",
        bytes = 654321L,
        outputName = "幕刻_20261224_120000_000_0123abcd.mp4",
        background = ExportBackground.Blue,
    )

    private companion object {
        const val LIVE_ID = "ue101-live"
        const val SOURCE_ID = "replay:$LIVE_ID"
        const val VIDEO_NAME = "升级回放.mp4"
    }
}
