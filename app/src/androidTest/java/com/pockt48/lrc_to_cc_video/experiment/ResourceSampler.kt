package com.pockt48.lrc_to_cc_video.experiment

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * 10.5 的导出期资源采样：按固定间隔记录进程 PSS 与 RSS 峰值，结束时补 VmHWM、热状态和电量。
 * 仅在 `-e sample105 yes` 显式开启时由门禁测试启用，不参与任何断言。
 */
internal class ResourceSampler(private val tag: String, private val intervalMs: Long = 1000) {
    private val stopped = AtomicBoolean(false)
    private val peakPssKb = AtomicLong(0)
    private val peakRssKb = AtomicLong(0)
    private val sampleCount = AtomicLong(0)
    private var worker: Thread? = null

    fun start() {
        worker = Thread(::sampleLoop, "resource-sampler").apply {
            isDaemon = true
            start()
        }
    }

    /** 停止采样并输出峰值；热状态与电量取结束时刻的一次读数。 */
    fun finish() {
        stopped.set(true)
        worker?.join(intervalMs * 2)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.getSystemService(PowerManager::class.java).currentThermalStatus
        } else {
            -1
        }
        Log.i(
            tag,
            "pss_peak_kb=$peakPssKb rss_peak_kb=$peakRssKb vmsize_hwm_kb=${statusKb("VmHWM")} " +
                "thermal=$thermal samples=$sampleCount " +
                "battery_pct=${batteryPercent(context)} current_now_ua=${batteryCurrentUa(context)}",
        )
    }

    private fun sampleLoop() {
        val info = Debug.MemoryInfo()
        while (!stopped.get()) {
            Debug.getMemoryInfo(info)
            peakPssKb.accumulateAndGet(info.totalPss.toLong(), ::maxOf)
            peakRssKb.accumulateAndGet(statusKb("VmRSS"), ::maxOf)
            sampleCount.incrementAndGet()
            try {
                Thread.sleep(intervalMs)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
        }
    }

    private fun statusKb(key: String): Long {
        val line = File("/proc/self/status").useLines { lines ->
            lines.firstOrNull { it.startsWith("$key:") }
        } ?: return 0
        return line.substringAfter(':').trim().removeSuffix("kB").trim().toLongOrNull() ?: 0
    }

    private fun batteryPercent(context: Context): Long = battery(context)
        ?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1

    private fun batteryCurrentUa(context: Context): Long = battery(context)
        ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)?.toLong() ?: 0

    private fun battery(context: Context): BatteryManager? {
        val manager = context.getSystemService(BatteryManager::class.java) ?: return null
        // 只有注册过电量广播的设备才返回实时属性，否则读数是常量占位值。
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        return manager
    }
}
