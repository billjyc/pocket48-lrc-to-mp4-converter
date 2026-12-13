package com.pockt48.lrc_to_cc_video.experiment

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import android.system.Os
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.lang.reflect.Field
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * 10.5 的导出期资源采样：按固定间隔记录 PSS/RSS 以及 Java、Native、Graphics、Swap 分项峰值，
 * 并统计文件描述符与线程数的起始、结束和峰值；结束时补 VmHWM、CPU 占用、热状态与电量。
 * 仅在 `-e sample105 yes` 显式开启时由门禁测试启用，不参与任何断言。
 *
 * 10.5.1 追加（仅诊断用途，不影响被测代码）：
 * 1. 文件描述符按 `readlink` 目标分类计数（dma_buf / sync_file / socket / pipe / 普通文件等），
 *    因为 `FdSize` 与 `/proc/self/fd` 的实际条目数不是同一指标。
 * 2. 通过反射读取诊断版 media3-effect 中 `MultipleInputVideoGraph` 的 GL fence 计数器；
 *    原版依赖没有这些字段，读取失败时记为 -1，不影响采样。
 * 3. 每 1000 个已处理输入帧输出一条 milestone 行，用于证明资源是否随帧数无界增长。
 */
internal class ResourceSampler(private val tag: String, private val intervalMs: Long = 1000) {
    private val stopped = AtomicBoolean(false)
    private val samples = AtomicLong(0)
    private val peak = HashMap<String, AtomicLong>()
    private val last = HashMap<String, Long>()
    private var worker: Thread? = null
    private var startedAtMs = 0L
    private var startTicks = 0L
    private var fdStart = 0L
    private var threadsStart = 0L
    private var thermalStart = -1
    private var lastMilestone = 0L
    private val fenceCreated = counterField("sCompositionInputFenceCreated")
    private val fenceDeleted = counterField("sCompositionInputFenceDeleted")

    fun start() {
        startedAtMs = SystemClock.elapsedRealtime()
        startTicks = cpuTicks()
        fdStart = fdCount()
        threadsStart = statusKb("Threads")
        thermalStart = thermal()
        worker = Thread(::sampleLoop, "resource-sampler").apply {
            isDaemon = true
            start()
        }
    }

    /** 停止采样并输出峰值与结束读数。 */
    fun finish() {
        stopped.set(true)
        worker?.join(intervalMs * 2)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val wallMs = SystemClock.elapsedRealtime() - startedAtMs
        val cpuPct = if (wallMs > 0) (cpuTicks() - startTicks) * 1000.0 / wallMs else 0.0
        val created = counter(fenceCreated)
        val deleted = counter(fenceDeleted)
        Log.i(
            tag,
            "pss_peak_kb=${peak["pss"]} pss_end_kb=${last["pss"]} " +
                "rss_peak_kb=${peak["rss"]} rss_end_kb=${last["rss"]} " +
                "java_peak_kb=${peak["java"]} native_peak_kb=${peak["native"]} " +
                "graphics_peak_kb=${peak["graphics"]} swap_peak_kb=${peak["swap"]} " +
                "vmsize_hwm_kb=${statusKb("VmHWM")} " +
                "cpu_pct=${"%.1f".format(cpuPct)} cpu_ticks=${cpuTicks() - startTicks} wall_ms=$wallMs " +
                "fd_start=$fdStart fd_end=${fdCount()} fd_peak=${peak["fd"]} " +
                "fence_created=$created fence_deleted=$deleted " +
                "fence_live=${if (created >= 0 && deleted >= 0) created - deleted else -1} " +
                "fd_types_end=${formatTypes(fdTypeCounts())} " +
                "threads_start=$threadsStart threads_end=${statusKb("Threads")} threads_peak=${peak["threads"]} " +
                "thermal_start=$thermalStart thermal_end=${thermal()} " +
                "battery_pct=${batteryPercent(context)} battery_temp_c=${batteryTempC(context)} " +
                "current_now_ua=${batteryCurrentUa(context)} samples=${samples.get()}",
        )
    }

    private fun sampleLoop() {
        val info = Debug.MemoryInfo()
        val startedAt = startedAtMs
        while (!stopped.get()) {
            Debug.getMemoryInfo(info)
            sample("pss", info.totalPss.toLong())
            sample("java", info.getMemoryStat("summary.java-heap")?.toLongOrNull() ?: 0)
            sample("native", info.getMemoryStat("summary.native-heap")?.toLongOrNull() ?: 0)
            sample("graphics", info.getMemoryStat("summary.graphics")?.toLongOrNull() ?: 0)
            sample("swap", info.getMemoryStat("summary.total-swap")?.toLongOrNull() ?: 0)
            sample("rss", statusKb("VmRSS"))
            val created = counter(fenceCreated)
            val deleted = counter(fenceDeleted)
            sample("fence_created", created)
            sample("fence_deleted", deleted)
            val types = fdTypeCounts()
            val descriptors = types.values.sum().toLong()
            sample("fd", descriptors)
            sample("threads", statusKb("Threads"))
            samples.incrementAndGet()
            // 逐秒一行，行内自带帧数、fence 计数与 FD 分类，便于事后对齐时间轴；
            // 只有诊断版依赖能读到 fence 计数，原版依赖记为 -1。
            Log.i(
                tag,
                "sample t_ms=${SystemClock.elapsedRealtime() - startedAt} frames=$created " +
                    "fence_created=$created fence_deleted=$deleted " +
                    "fence_live=${if (created >= 0 && deleted >= 0) created - deleted else -1} " +
                    "fd=$descriptors pss_kb=${info.totalPss} native_kb=${info.getMemoryStat("summary.native-heap")} " +
                    "graphics_kb=${info.getMemoryStat("summary.graphics")} rss_kb=${statusKb("VmRSS")} " +
                    "fd_types=${formatTypes(types)}",
            )
            if (created >= 0) {
                // 帧数里程碑：每 1000 个已处理输入帧记录一次，直接回答「每 1000 帧资源变化」。
                val milestone = created / 1000
                if (milestone > lastMilestone) {
                    lastMilestone = milestone
                    Log.i(
                        tag,
                        "milestone frames=${milestone * 1000} t_ms=${SystemClock.elapsedRealtime() - startedAt} " +
                            "fence_created=$created fence_deleted=$deleted fence_live=${created - deleted} " +
                            "fd=$descriptors pss_kb=${info.totalPss} " +
                            "native_kb=${info.getMemoryStat("summary.native-heap")} " +
                            "graphics_kb=${info.getMemoryStat("summary.graphics")} rss_kb=${statusKb("VmRSS")} " +
                            "fd_types=${formatTypes(types)}",
                    )
                }
            }
            try {
                Thread.sleep(intervalMs)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
        }
    }

    /** 反射读取诊断版 `MultipleInputVideoGraph` 的静态计数器；原版依赖没有该字段，返回 -1。 */
    private fun counterField(name: String): Field? = try {
        Class.forName("androidx.media3.effect.MultipleInputVideoGraph")
            .getDeclaredField(name)
            .apply { isAccessible = true }
    } catch (missing: ClassNotFoundException) {
        null
    } catch (missing: NoSuchFieldException) {
        null
    } catch (denied: SecurityException) {
        null
    }

    private fun counter(field: Field?): Long {
        if (field == null) return -1
        return try {
            (field.get(null) as? AtomicLong)?.get() ?: -1
        } catch (denied: IllegalAccessException) {
            -1
        }
    }

    /** `readlink` 每个 FD 的真实目标并按类别聚合，避免用 `FdSize` 之类的近似指标代替实际数量。 */
    private fun fdTypeCounts(): Map<String, Int> {
        val counts = HashMap<String, Int>()
        val entries = File("/proc/self/fd").list() ?: return counts
        for (entry in entries) {
            val target = try {
                Os.readlink("/proc/self/fd/$entry")
            } catch (gone: Exception) {
                // 采样与编码并发，FD 可能刚被关闭，跳过即可。
                continue
            }
            val kind = when {
                target.contains("dmabuf") || target.contains("dma_buf") -> "dmabuf"
                target.contains("sync_file") -> "sync_file"
                target.startsWith("socket:") -> "socket"
                target.startsWith("pipe:") -> "pipe"
                target.startsWith("anon_inode:") -> "anon_inode"
                target.startsWith("/dev/kgsl") -> "kgsl"
                target.startsWith("/dev/mali") -> "mali"
                target.startsWith("/dev/") -> "dev"
                target.startsWith("/proc/") -> "proc"
                target.startsWith("/data/") || target.startsWith("/storage/") -> "file"
                target.startsWith("/system/") || target.startsWith("/apex/") -> "system"
                else -> "other"
            }
            counts[kind] = (counts[kind] ?: 0) + 1
        }
        return counts
    }

    private fun formatTypes(counts: Map<String, Int>): String = counts.entries
        .sortedByDescending { it.value }
        .joinToString(",") { "${it.key}:${it.value}" }

    private fun sample(key: String, value: Long) {
        peak.getOrPut(key) { AtomicLong(0) }.accumulateAndGet(value, ::maxOf)
        last[key] = value
    }

    private fun cpuTicks(): Long = File("/proc/self/stat").readText()
        .substringAfterLast(')')
        .trim()
        .split(' ')
        .let { it.getOrNull(11)!!.toLong() + it.getOrNull(12)!!.toLong() }

    private fun fdCount(): Long = File("/proc/self/fd").list()?.size?.toLong() ?: 0

    private fun thermal(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            InstrumentationRegistry.getInstrumentation().targetContext
                .getSystemService(PowerManager::class.java).currentThermalStatus
        } else {
            -1
        }

    private fun statusKb(key: String): Long = procStatusKb(key)

    private fun batteryPercent(context: Context): Long = battery(context)
        ?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1

    private fun batteryCurrentUa(context: Context): Long = battery(context)
        ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)?.toLong() ?: 0

    private fun batteryTempC(context: Context): Double {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return -1.0
        return intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) / 10.0
    }

    private fun battery(context: Context): BatteryManager? {
        val manager = context.getSystemService(BatteryManager::class.java) ?: return null
        // 只有注册过电量广播的设备才返回实时属性，否则读数是常量占位值。
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        return manager
    }
}

/** 读取 `/proc/self/status` 指定字段（单位 kB），供采样器与连续导出趋势测试共用。 */
internal fun procStatusKb(key: String): Long {
    val line = File("/proc/self/status").useLines { lines ->
        lines.firstOrNull { it.startsWith("$key:") }
    } ?: return 0
    return line.substringAfter(':').trim().removeSuffix("kB").trim().toLongOrNull() ?: 0
}

