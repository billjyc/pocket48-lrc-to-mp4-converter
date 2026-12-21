package com.pockt48.lrc_to_cc_video.data.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.TextureView
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayerStatus
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 预览播放器的真实设备验证：真实 MP4 的加载、可变帧率下的定位精度、释放与重建语义，
 * 以及容器 rotation 是否真的作用到输出面。
 *
 * 全部断言走真实 ExoPlayer 与真实解码，不使用替身；像素断言读取设备截图，
 * 因此不依赖 ExoPlayer 内部结构。
 */
@RunWith(AndroidJUnit4::class)
class ExoVideoPlayerTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val directory = File(context.cacheDir, "exo-video-player-${UUID.randomUUID()}")
    private lateinit var scenario: ActivityScenario<ComponentActivity>
    private lateinit var player: ExoVideoPlayer

    @Before
    fun setUp() {
        directory.mkdirs()
        FIXTURES.forEach(::stage)
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        onMain { player = ExoVideoPlayer(context) }
    }

    @After
    fun tearDown() {
        onMain { player.release() }
        scenario.close()
        directory.deleteRecursively()
    }

    @Test
    fun loadsARealSourceAndReportsDuration() {
        onMain { player.load(asset(SAMPLE)) }

        awaitStatus("未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        assertTrue("未识别到视频轨", player.status.value.hasVideo)
        assertNear(2_000_000L, player.status.value.durationUs)
    }

    @Test
    fun seekingACfrSourceLandsOnTheRequestedPosition() {
        onMain { player.load(asset(SAMPLE)) }
        awaitStatus("未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }

        listOf(0L, 500_500L, 1_500_000L, 1_900_000L).forEach { target ->
            onMain { player.seekTo(target) }
            awaitPosition(target)
        }
    }

    /**
     * 真实回放为可变帧率。素材前 1.5s 为 20fps，之后每 150ms 一帧且只有一个同步帧，
     * 定位必须落在请求位置而不是最近的同步帧。
     */
    @Test
    fun seekingAVfrSourceLandsOnTheRequestedPosition() {
        val vfr = asset(VFR)
        val metadata = vfr.metadata
        assertTrue("夹具必须是可变帧率，frameRate=${metadata.frameRate}", metadata.frameRate?.let { it < 20f } == true)
        assertNear(2_900_000L, metadata.durationUs)

        onMain { player.load(vfr) }
        awaitStatus("未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        assertNear(2_900_000L, player.status.value.durationUs)

        listOf(0L, 250_000L, 1_400_000L, 2_850_000L).forEach { target ->
            onMain { player.seekTo(target) }
            awaitPosition(target)
        }
    }

    @Test
    fun releaseAllowsThePlayerToBeRecreatedOnTheNextLoad() {
        onMain { player.load(asset(SAMPLE)) }
        awaitStatus("未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }

        onMain { player.release() }
        assertEquals(VideoPlayerStatus.PlaybackState.Idle, player.status.value.state)
        assertEquals(0L, positionUs())

        onMain { player.load(asset(SAMPLE)) }
        awaitStatus("释放后无法重新加载") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        assertTrue("重建后未识别到视频轨", player.status.value.hasVideo)
    }

    @Test
    fun reloadingTheSameAssetKeepsPositionAndReadyState() {
        onMain { player.load(asset(SAMPLE)) }
        awaitStatus("未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        onMain { player.seekTo(500_500L) }
        awaitPosition(500_500L)

        // 工作台 ↔ 全屏交接会对同一素材再次 load，不得重载、回到 0 或进入 Idle。
        onMain { player.load(asset(SAMPLE)) }
        await(
            message = "重复加载同一素材后状态或位置被重置：${player.status.value} / ${positionUs()}",
            timeoutMs = 1_500L,
        ) {
            player.status.value.state == VideoPlayerStatus.PlaybackState.Ready &&
                abs(positionUs() - 500_500L) <= 50_000L
        }
    }

    @Test
    fun rapidSeeksAndSeekBeforeReadyLandOnTheLatestTarget() {
        onMain { player.load(asset(SAMPLE)) }
        awaitStatus("未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }

        // 快速连续 seek：只有最后一次目标生效，中间旧位置不得回写。
        onMain {
            player.seekTo(300_000L)
            player.seekTo(1_800_000L)
            player.seekTo(700_000L)
        }
        awaitPosition(700_000L)

        // 重新加载后在 Ready 前 seek：就绪后仍落到请求位置。
        onMain {
            player.load(asset(SWITCH))
            player.seekTo(1_500_000L)
        }
        awaitStatus("切换素材后未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        awaitPosition(1_500_000L)
    }

    @Test
    fun unloadResetsStateAndAllowsLoadingAgain() {
        onMain { player.load(asset(SAMPLE)) }
        awaitStatus("未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        onMain { player.play() }
        await("播放器未开始播放") { player.status.value.playWhenReady }

        onMain { player.unload() }
        assertEquals(VideoPlayerStatus.PlaybackState.Idle, player.status.value.state)
        assertEquals(0L, positionUs())
        assertNull(player.loadedAssetKey)

        onMain { player.load(asset(SAMPLE)) }
        awaitStatus("卸载后无法重新加载") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        assertTrue(player.status.value.hasVideo)
    }

    @Test
    fun failedLoadCanBeRetriedAfterSourceBecomesReadable() {
        val missing = File(directory, "retry-later.mp4")
        val retryAsset = asset(SAMPLE).copy(
            id = "retry-later",
            access = VideoAssetAccess.File(missing.absolutePath),
        )
        onMain { player.load(retryAsset) }
        awaitStatus("缺失文件未进入失败态") { it.state == VideoPlayerStatus.PlaybackState.Failed }
        assertEquals("retry-later", player.loadedAssetKey?.substringBefore(":"))

        File(directory, SAMPLE).copyTo(missing)
        onMain { player.retry() }
        awaitStatus("重试后未恢复 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        assertTrue("重试后未识别到视频轨", player.status.value.hasVideo)
        assertNear(2_000_000L, player.status.value.durationUs)
    }

    @Test
    fun sameIdWithDifferentPathReplacesFailedMedia() {
        val missing = File(directory, "missing.mp4")
        val broken = asset(SAMPLE).copy(
            id = "shared-id",
            fingerprint = "fp-broken",
            access = VideoAssetAccess.File(missing.absolutePath),
        )
        onMain { player.load(broken) }
        awaitStatus("旧素材未进入失败态") { it.state == VideoPlayerStatus.PlaybackState.Failed }

        val replacement = asset(VFR).copy(id = "shared-id", fingerprint = "fp-vfr")
        onMain { player.load(replacement) }
        awaitStatus("同 ID 换路径后未恢复 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        assertNear(2_900_000L, player.status.value.durationUs)
        assertTrue("旧素材失败态不得污染新媒体", player.status.value.hasVideo)
    }

    @Test
    fun sameIdWithDifferentPathReplacesLoadedMediaAndVersionBumpReloads() {
        val first = asset(SAMPLE).copy(id = "shared-id", fingerprint = "fp-sample")
        onMain { player.load(first) }
        awaitStatus("首个素材未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        assertNear(2_000_000L, player.status.value.durationUs)

        val second = asset(VFR).copy(id = "shared-id", fingerprint = "fp-vfr")
        onMain { player.load(second) }
        await("同 ID 换路径后未加载新媒体") {
            player.status.value.state == VideoPlayerStatus.PlaybackState.Ready &&
                abs(player.status.value.durationUs - 2_900_000L) <= 50_000L
        }

        // 重新关联会递增 version：即使路径/指纹不变也必须重新加载，而不是沿用旧进度。
        onMain { player.seekTo(1_400_000L) }
        awaitPosition(1_400_000L)
        onMain { player.load(second.copy(version = 2)) }
        await("版本变化后未重新加载") {
            player.status.value.state == VideoPlayerStatus.PlaybackState.Ready &&
                abs(positionUs()) <= 200_000L
        }
    }

    @Test
    fun rapidSameIdSwitchKeepsCurrentMediaState() {
        val missing = File(directory, "rapid-missing.mp4")
        val broken = asset(SAMPLE).copy(
            id = "rapid-id",
            fingerprint = "fp-broken",
            access = VideoAssetAccess.File(missing.absolutePath),
        )
        val good = asset(VFR).copy(id = "rapid-id", fingerprint = "fp-good")
        onMain {
            player.load(broken)
            player.load(good)
        }
        awaitStatus("快速切换后未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        assertNear(2_900_000L, player.status.value.durationUs)
        // 旧素材迟到的异步错误不得把当前状态改回 Failed。
        repeat(10) {
            Thread.sleep(50L)
            assertEquals(VideoPlayerStatus.PlaybackState.Ready, player.status.value.state)
        }
    }

    @Test
    fun staleSurfaceDetachDoesNotClearTheNewlyAttachedSurface() {
        val (first, second) = attachTwoSurfaces()
        onMain {
            player.attachSurface(first)
            player.load(asset(SWITCH))
        }
        awaitStatus("未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        onMain {
            player.attachSurface(second)
            player.seekTo(500_000L)
            player.play()
        }
        awaitPixel(second) { it == Pixel.Red }

        // 旧页面的销毁回调晚于新页面绑定：只能解绑自己持有的输出面。
        onMain {
            player.detachSurface(first)
            player.pause()
            player.seekTo(1_500_000L)
            player.play()
        }
        awaitPixel(second) { it == Pixel.Blue }
    }

    private fun attachTwoSurfaces(): Pair<TextureView, TextureView> {
        val activity = requireNotNull(activityOf(scenario)) { "测试宿主 Activity 不可用" }
        lateinit var first: TextureView
        lateinit var second: TextureView
        onMain {
            val container = android.widget.FrameLayout(activity)
            first = TextureView(activity).apply {
                layoutParams = android.widget.FrameLayout.LayoutParams(240, 320)
            }
            second = TextureView(activity).apply {
                layoutParams = android.widget.FrameLayout.LayoutParams(240, 320).apply { leftMargin = 260 }
            }
            container.addView(first)
            container.addView(second)
            activity.addContentView(
                container,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
            )
        }
        await("双输出面未完成布局") {
            first.width == 240 && first.height == 320 && second.width == 240 && second.height == 320
        }
        return first to second
    }

    @Test
    fun callsAfterReleaseAreIgnoredInsteadOfThrowing() {
        onMain { player.load(asset(SAMPLE)) }
        awaitStatus("未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        onMain { player.release() }

        onMain {
            player.play()
            player.pause()
            player.seekTo(1_000_000L)
            player.setMuted(true)
            player.detachSurface()
        }

        assertEquals(VideoPlayerStatus.PlaybackState.Idle, player.status.value.state)
        assertEquals(0L, positionUs())
    }

    /**
     * 素材编码为横屏 320x240，四个象限按编码顺序是红（左上）、绿（右上）、蓝（左下）、黄（右下），
     * 并带 ffmpeg display matrix 90（平台读作 270 顺时针）。
     *
     * 平台按 [VideoMetadata.rotationDegrees] 顺时针旋转后，显示应为 240x320 竖屏且象限整体换位；
     * 若 rotation 没作用到输出面，四个象限会保持编码顺序。
     */
    @Test
    fun containerRotationIsAppliedToTheRenderedSurface() {
        val rotated = asset(ROTATION)
        assertEquals("夹具必须带容器旋转", 270, rotated.metadata.rotationDegrees)
        assertEquals("旋转后应为竖屏", 240, rotated.metadata.displayWidth)
        assertEquals("旋转后应为竖屏", 320, rotated.metadata.displayHeight)

        val surface = attachSurface(widthPx = 480, heightPx = 640)
        onMain {
            // 先绑输出面再加载：覆盖「界面先就绪、素材后到」的顺序。
            player.attachSurface(surface)
            player.load(rotated)
            player.play()
        }
        awaitStatus("未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }

        val expected = expectedQuadrants(rotated.metadata.rotationDegrees)
        val quadrants = awaitPaintedQuadrants(surface)
        assertEquals("显示左上", expected[0], quadrants[0])
        assertEquals("显示右上", expected[1], quadrants[1])
        assertEquals("显示左下", expected[2], quadrants[2])
        assertEquals("显示右下", expected[3], quadrants[3])
    }

    /** 编码象限按 [rotationDegrees] 顺时针旋转后的显示顺序：左上、右上、左下、右下。 */
    private fun expectedQuadrants(rotationDegrees: Int): List<Pixel> {
        val encoded = listOf(Pixel.Red, Pixel.Green, Pixel.Blue, Pixel.Yellow)
        val turns = (((rotationDegrees % 360) + 360) % 360) / 90
        var displayed = encoded
        repeat(turns) {
            // 顺时针 90°：编码左上→显示右上，右上→右下，右下→左下，左下→左上。
            displayed = listOf(displayed[2], displayed[0], displayed[3], displayed[1])
        }
        return displayed
    }

    /**
     * 退到后台时系统销毁输出面、回到前台时重建输出面；生产侧在 `surfaceCreated` 重新绑定。
     * 这里验证重新绑定确实让播放器把新画面画到同一个 SurfaceView 上：
     * 素材前 1s 纯红、后 1s 纯蓝，脱离期间定位到 1.5s，重新绑定后必须看到蓝色。
     */
    @Test
    fun reattachingTheSurfaceRendersTheFrameAtTheNewPosition() {
        val surface = attachSurface(widthPx = 480, heightPx = 640)
        onMain {
            player.attachSurface(surface)
            player.load(asset(SWITCH))
            // 定位到红色区（0–1000ms）并立即暂停，把红色帧冻结在输出面上。
            // 前 1s 红色窗口在高负载全量运行下可能被错过，改为确定性取帧。
            player.seekTo(500_000L)
            player.play()
            player.pause()
        }
        awaitStatus("未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        awaitPixel(surface) { it == Pixel.Red }

        onMain {
            player.detachSurface() // 等价 surfaceDestroyed
            player.pause()
            player.seekTo(1_500_000L)
            player.attachSurface(surface) // 等价 surfaceCreated
            player.play()
        }
        awaitPixel(surface) { it == Pixel.Blue }
    }

    /**
     * 播放到结束后重建输出面（等价于看完回放切后台再回前台）：末帧必须重新回到画面。
     * 播放结束态不会自行重绘，若不补一次定位，用户看到的是一整块黑屏。
     */
    @Test
    fun reattachingAfterPlaybackEndedRepaintsTheLastFrame() {
        val surface = attachSurface(widthPx = 480, heightPx = 640)
        onMain {
            player.attachSurface(surface)
            player.load(asset(SWITCH))
            player.play()
        }
        awaitStatus("未进入 Ready") { it.state == VideoPlayerStatus.PlaybackState.Ready }
        awaitStatus("未播到结尾") { it.state == VideoPlayerStatus.PlaybackState.Ended }
        awaitPixel(surface) { it == Pixel.Blue }

        recreateSurface(surface)

        awaitPixel(surface) { it == Pixel.Blue }
    }

    private fun stage(name: String) {
        val file = File(directory, name)
        instrumentation.context.assets.open("video/$name").use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
    }

    private fun asset(name: String): VideoAsset {
        val file = File(directory, name)
        return VideoAsset(
            id = name,
            fingerprint = "fixture",
            access = VideoAssetAccess.File(file.absolutePath),
            metadata = runBlocking { VideoMetadataReader(context).readFile(file) },
        )
    }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    /** 时长只要求落在一帧误差内：两种容器对末帧时长的取整口径不同。 */
    private fun assertNear(expectedUs: Long, actualUs: Long) {
        assertTrue("durationUs=$actualUs，期望 $expectedUs ± 50ms", abs(actualUs - expectedUs) <= 50_000L)
    }

    private fun positionUs(): Long {
        var position = 0L
        onMain { position = player.currentPositionUs() }
        return position
    }

    private fun awaitPosition(targetUs: Long) {
        await("seekTo($targetUs) 未落到目标位置，实际 ${positionUs()}us") {
            abs(positionUs() - targetUs) <= 1_000L
        }
    }

    private fun awaitStatus(message: String, predicate: (VideoPlayerStatus) -> Boolean) {
        await("$message，最终状态 ${player.status.value}") { predicate(player.status.value) }
    }

    /** 轮询而非固定等待：模拟器解码启动时间不稳定。 */
    private fun await(message: String, timeoutMs: Long = 10_000L, predicate: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(50L)
        }
        fail("$message（超时 ${timeoutMs}ms）")
    }

    private fun attachSurface(widthPx: Int, heightPx: Int): TextureView {
        val activity = requireNotNull(activityOf(scenario)) { "测试宿主 Activity 不可用" }
        lateinit var view: TextureView
        onMain {
            view = TextureView(activity).apply {
                layoutParams = ViewGroup.LayoutParams(widthPx, heightPx)
            }
            activity.addContentView(view, view.layoutParams)
        }
        await("输出面未完成布局") { view.width == widthPx && view.height == heightPx }
        return view
    }

    /** 移出窗口再放回：真正销毁并重建输出面，等价于退后台再回前台的效果。 */
    private fun recreateSurface(view: TextureView) {
        val parent = requireNotNull(view.parent as? ViewGroup) { "输出面不在窗口里" }
        onMain { parent.removeView(view) }
        await("输出面未销毁") { !view.isAvailable }
        onMain { parent.addView(view, view.layoutParams) }
        await("输出面未重建") { view.isAvailable }
    }

    private fun activityOf(scenario: ActivityScenario<ComponentActivity>): ComponentActivity? {
        var activity: ComponentActivity? = null
        scenario.onActivity { activity = it }
        return activity
    }

    /** 反复取设备截图，直到输出面的四个象限都能识别出夹具颜色。 */
    private fun awaitPaintedQuadrants(surface: TextureView): List<Pixel> {
        var quadrants: List<Pixel> = emptyList()
        await("输出面未绘制出夹具画面，最后采样 $quadrants") {
            val shot = instrumentation.uiAutomation.takeScreenshot() ?: return@await false
            quadrants = cropQuadrants(shot, surface)
            shot.recycle()
            quadrants.none { it == Pixel.Unknown }
        }
        return quadrants
    }

    /** 反复取设备截图，直到输出面中心落在预期颜色上。 */
    private fun awaitPixel(surface: TextureView, predicate: (Pixel) -> Boolean): Pixel {
        var pixel = Pixel.Unknown
        await("输出面未绘制出预期画面，最后采样 $pixel") {
            val shot = instrumentation.uiAutomation.takeScreenshot() ?: return@await false
            pixel = centerPixel(shot, surface)
            shot.recycle()
            predicate(pixel)
        }
        return pixel
    }

    private fun centerPixel(screen: Bitmap, surface: TextureView): Pixel {
        val location = IntArray(2)
        onMain { surface.getLocationOnScreen(location) }
        val x = location[0] + surface.width / 2
        val y = location[1] + surface.height / 2
        if (x >= screen.width || y >= screen.height) return Pixel.Unknown
        return classify(screen.getPixel(x, y))
    }

    private fun cropQuadrants(screen: Bitmap, surface: TextureView): List<Pixel> {
        val location = IntArray(2)
        onMain { surface.getLocationOnScreen(location) }
        val left = location[0]
        val top = location[1]
        val width = surface.width
        val height = surface.height
        if (left < 0 || top < 0 || left + width > screen.width || top + height > screen.height) {
            return listOf(Pixel.Unknown, Pixel.Unknown, Pixel.Unknown, Pixel.Unknown)
        }
        return listOf(
            classify(screen.getPixel(left + width / 4, top + height / 4)),
            classify(screen.getPixel(left + width * 3 / 4, top + height / 4)),
            classify(screen.getPixel(left + width / 4, top + height * 3 / 4)),
            classify(screen.getPixel(left + width * 3 / 4, top + height * 3 / 4)),
        )
    }

    /** 相邻色距足够远：红绿蓝黄两两间距均大于 250，取 120 作为容差不会混淆。 */
    private fun classify(color: Int): Pixel {
        val candidates = Pixel.entries.filter { it != Pixel.Unknown }
        val nearest = candidates.minByOrNull { distance(color, it.rgb) } ?: return Pixel.Unknown
        return if (distance(color, nearest.rgb) <= 120.0) nearest else Pixel.Unknown
    }

    private fun distance(color: Int, reference: Int): Double {
        val dr = (Color.red(color) - Color.red(reference)).toDouble()
        val dg = (Color.green(color) - Color.green(reference)).toDouble()
        val db = (Color.blue(color) - Color.blue(reference)).toDouble()
        return sqrt(dr * dr + dg * dg + db * db)
    }

    private enum class Pixel(val rgb: Int) {
        Red(0xFFFF0000.toInt()),
        Green(0xFF00FF00.toInt()),
        Blue(0xFF0000FF.toInt()),
        Yellow(0xFFFFFF00.toInt()),
        Unknown(0),
    }

    private companion object {
        const val SAMPLE = "sample_h264_aac.mp4"
        const val ROTATION = "rotation_90.mp4"
        const val VFR = "vfr_20fps.mp4"
        const val SWITCH = "color_switch.mp4"
        val FIXTURES = listOf(SAMPLE, ROTATION, VFR, SWITCH)
    }
}
