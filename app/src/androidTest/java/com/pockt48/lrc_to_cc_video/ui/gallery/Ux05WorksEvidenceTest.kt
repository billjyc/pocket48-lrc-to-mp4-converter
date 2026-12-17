package com.pockt48.lrc_to_cc_video.ui.gallery

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.GalleryVideo
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import com.pockt48.lrc_to_cc_video.ui.Ux05EvidenceFiles
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onSubscription
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** 作品页验收证据。所有作品与任务摘要均为显式测试夹具，不代表生产记录。 */
class Ux05WorksEvidenceTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val thumbnailBytes by lazy { fixtureThumbnail() }

    private val completedA = GalleryVideo(
        uri = "content://fixture-done-a",
        name = "fixture_done_a.mp4",
        durationMs = 12_000,
        sizeBytes = 1_800_000,
        width = 1280,
        height = 720,
        folder = "Movies",
        createdAtMs = 1_760_000_000_000L,
        displayName = "测试夹具 · 已完成作品 A",
    )
    private val completedB = GalleryVideo(
        uri = "content://fixture-done-b",
        name = "fixture_done_b.mp4",
        durationMs = 8_500,
        sizeBytes = 900_000,
        width = 1280,
        height = 720,
        folder = "Movies",
        createdAtMs = 1_759_990_000_000L,
        displayName = "测试夹具 · 已完成作品 B",
    )
    private val missing = GalleryVideo(
        uri = "content://fixture-missing",
        name = "fixture_missing.mp4",
        durationMs = 10_000,
        sizeBytes = 1_000,
        width = 1280,
        height = 720,
        folder = "Movies",
        createdAtMs = 1_759_980_000_000L,
        displayName = "测试夹具 · 失效记录",
        available = false,
    )

    private fun runningTask(progress: Int = 42) = ExportState.Working(
        id = "fixture-running-task",
        progress = progress,
        stage = ExportStage.Encoding,
        size = VideoSize.LANDSCAPE_MEDIUM,
        durationMs = 180_000,
        frameRateFps = 30,
        startedAtMs = SystemClock.elapsedRealtime() - 12_000L,
        projectName = "测试夹具 · 生成中状态（非生产记录）",
    )

    private fun show(
        videos: List<GalleryVideo>,
        task: ExportState = ExportState.Idle,
        width: Dp? = null,
        darkTheme: Boolean = true,
        fontScale: Float = 1f,
    ): GalleryViewModel {
        val model = GalleryViewModel(FixtureGallery(videos, thumbnailBytes))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = darkTheme) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(
                        (if (width != null) Modifier.requiredWidth(width) else Modifier.fillMaxSize())
                            .fillMaxHeight()
                            .testTag("evidence-root"),
                    ) {
                        ExportHistoryScreen(
                            model = model,
                            onOpen = {},
                            navigation = {},
                            onStart = {},
                            task = task,
                            onTask = {},
                        )
                    }
                }
            }
        }
        compose.waitUntil(5_000) { model.history.value.videos == videos }
        compose.waitForIdle()
        return model
    }

    private fun capture(name: String) {
        val bitmap = compose.onNodeWithTag("evidence-root").captureToImage().asAndroidBitmap()
        Ux05EvidenceFiles.write(context, name, bitmap)
    }

    @Test
    fun worksPageWithDataFixture() {
        show(listOf(completedA, completedB))
        compose.onNodeWithText("测试夹具 · 已完成作品 A").assertIsDisplayed()
        compose.onNodeWithText("测试夹具 · 已完成作品 B").assertIsDisplayed()
        assertEquals(2, compose.onAllNodesWithTag("works-card").fetchSemanticsNodes().size)
        compose.waitForIdle()
        capture("works-data-fixture.png")
    }

    @Test
    fun worksPageWithInvalidRecordFixture() {
        show(listOf(completedA, missing))
        compose.onNodeWithText("已完成作品").assertIsDisplayed()
        compose.onNodeWithTag("works-incomplete-section").assertIsDisplayed()
        compose.onNodeWithText("测试夹具 · 失效记录").assertIsDisplayed()
        compose.onNodeWithText("相册中的视频已移除或文件不存在。").assertExists()
        compose.waitForIdle()
        capture("works-invalid-fixture.png")
    }

    @Test
    fun worksPageWithActualRunningStateFixture() {
        show(listOf(completedA), task = runningTask())
        compose.onNodeWithText("正在渲染并写入 MP4").assertIsDisplayed()
        compose.onNodeWithText("42%").assertIsDisplayed()
        compose.onNodeWithText("测试夹具 · 生成中状态（非生产记录）").assertIsDisplayed()
        compose.onNodeWithText("测试夹具 · 已完成作品 A").assertIsDisplayed()
        compose.waitForIdle()
        capture("works-running-all-fixture.png")

        compose.onNodeWithText("生成中").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("正在渲染并写入 MP4").assertIsDisplayed()
        compose.onNodeWithText("42%").assertIsDisplayed()
        compose.onNodeWithText("测试夹具 · 已完成作品 A").assertDoesNotExist()
        compose.onNodeWithText("当前没有生成任务").assertDoesNotExist()
        capture("works-running-active-fixture.png")
    }

    @Test
    fun worksPageLightThemeNarrowFixture() {
        show(listOf(completedA, missing), width = 360.dp, darkTheme = false, fontScale = 1.3f)
        compose.onNodeWithText("全部").assertIsDisplayed()
        compose.onNodeWithText("测试夹具 · 已完成作品 A").assertIsDisplayed()
        compose.onNodeWithTag("works-incomplete-section").assertIsDisplayed()
        compose.onNodeWithText("测试夹具 · 失效记录").assertIsDisplayed()
        compose.waitForIdle()
        capture("works-360dp-light-fixture.png")
    }

    private class FixtureGallery(
        private val videos: List<GalleryVideo>,
        private val thumbnail: ByteArray,
    ) : GalleryVideos {
        private val signal = MutableSharedFlow<Unit>()
        override val changes = signal.onSubscription { emit(Unit) }
        override suspend fun list() = videos
        override suspend fun delete(uri: String): Boolean = true
        override suspend fun hide(uri: String) = Unit
        override suspend fun thumbnail(video: GalleryVideo): ByteArray? = thumbnail
        override suspend fun rename(video: GalleryVideo, displayName: String) = Unit
        override suspend fun clearThumbnails() = Unit
        override suspend fun find(uri: String) = videos.firstOrNull { it.uri == uri }
    }

    private fun fixtureThumbnail(): ByteArray {
        val bitmap = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(38, 43, 51))
        val accent = Paint().apply { color = Color.rgb(201, 246, 108); strokeWidth = 18f }
        canvas.drawLine(20f, 140f, 300f, 40f, accent)
        val label = Paint().apply { color = Color.WHITE; textSize = 22f }
        canvas.drawText("FIXTURE", 20f, 34f, label)
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        bitmap.recycle()
        return output.toByteArray()
    }
}
