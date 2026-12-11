package com.pockt48.lrc_to_cc_video.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.pockt48.lrc_to_cc_video.data.settings.ExportEngineSwitch
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 仅 debug 构建可用的导出引擎调试入口。
 *
 * ```sh
 * adb shell am broadcast -a com.pockt48.lrc_to_cc_video.DEBUG_EXPORT_ENGINE \
 *   -n com.pockt48.lrc_to_cc_video/.debug.DebugExportEngineReceiver --es engine media3
 * adb shell am broadcast -a com.pockt48.lrc_to_cc_video.DEBUG_EXPORT_ENGINE \
 *   -n com.pockt48.lrc_to_cc_video/.debug.DebugExportEngineReceiver
 * ```
 *
 * 不带 `engine` 时只回读当前值。开关只影响**新提交**的导出任务，不改变进行中的任务。
 */
@AndroidEntryPoint
internal class DebugExportEngineReceiver : BroadcastReceiver() {

    @Inject lateinit var engines: ExportEngineSwitch

    override fun onReceive(context: Context, intent: Intent) {
        val requested = intent.getStringExtra(EXTRA_ENGINE)?.takeUnless { it.isBlank() }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (requested != null) engines.write(ExportEngineKind.restore(requested))
                Log.i(TAG, "export engine = ${engines.read()}")
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not update export engine", error)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "DebugExportEngine"
        const val EXTRA_ENGINE = "engine"
    }
}
