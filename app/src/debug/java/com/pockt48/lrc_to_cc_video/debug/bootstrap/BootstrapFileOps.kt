package com.pockt48.lrc_to_cc_video.debug.bootstrap

import java.io.File
import java.io.IOException

/**
 * BootstrapRunner 的文件系统操作边界，默认使用真实 IO；测试可注入故障以验证 #13 的统一失败记录。
 */
internal data class BootstrapFileOps(
    val ensureDirectory: (File) -> Unit = { dir ->
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) {
            throw IOException("无法创建目录：${dir.path}")
        }
    },
    val resetDirectory: (File) -> Unit = { dir ->
        if (dir.exists() && !dir.deleteRecursively() && dir.exists()) {
            throw IOException("无法清理目录：${dir.path}")
        }
        if (!dir.mkdirs() && !dir.isDirectory) {
            throw IOException("无法创建目录：${dir.path}")
        }
    },
    val hashFile: (File) -> String = { file -> sha256Hex(file) },
    val fileLength: (File) -> Long = { file -> file.length() },
    val copyArtifact: (File, File) -> Unit = { source, target ->
        source.copyTo(target, overwrite = true)
    },
    val writeRecord: (File, String) -> Unit = { file, text ->
        file.writeText(text)
    },
    val cleanupTemp: (File) -> BootstrapTempCleanup = { workDir ->
        BootstrapTempCleaner.cleanup(workDir)
    },
)

/** 按任务目录隔离的临时文件清理与残留判定（#14），绝不把其他任务目录计为本任务残留。 */
internal object BootstrapTempCleaner {
    fun cleanup(workDir: File): BootstrapTempCleanup {
        runCatching { workDir.deleteRecursively() }
        val exists = workDir.exists()
        val leftovers = if (exists) {
            workDir.walkTopDown().filter { it.isFile }.map { it.absolutePath }.toList()
        } else {
            emptyList()
        }
        return BootstrapTempCleanup(
            tempDirectory = workDir.absolutePath,
            deleted = !exists,
            leftovers = leftovers,
        )
    }
}
