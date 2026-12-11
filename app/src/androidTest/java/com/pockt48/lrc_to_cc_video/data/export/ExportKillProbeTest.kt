package com.pockt48.lrc_to_cc_video.data.export

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 9.2「编码中途被系统杀死」验证的驱动器。
 *
 * 提交一个较长的真实导出后保持进程存活，由外部 adb 在编码中途 `am force-stop` 模拟
 * 进程被系统回收；随后重启应用，检查任务记录与临时文件的恢复结果。
 * 本类不做任何状态备份或清理，需配合 `docs/optimization/phase-9.2/02-implementation-report.md`
 * 中的手动流程使用，验证完成后应删除残留记录。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class ExportKillProbeTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val entry by lazy {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            DebugExportEntryPoint::class.java,
        )
    }

    @Ignore("需手动配合 adb 在编码中途 force-stop，见 02-implementation-report.md §4.5")
    @Test
    fun submitLongExportForKillProbe() {
        val timeline = List(30) { index ->
            Comment(index * 2_000L + 300, "观众 ${index % 5}", "中途杀死验证 Clip $index")
        }
        val style = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            background = 0xff00ff00.toInt(),
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
        )
        val plan = ExportPlan(timeline, style, ExportClip(0, 60_000_000, true, VideoStyle.FPS))
        runBlocking {
            entry.engineSwitch().write(ExportEngineKind.Media3)
            entry.exportRepository().submit(plan)
        }
        println("kill probe submitted")
        Thread.sleep(120_000)
    }
}
