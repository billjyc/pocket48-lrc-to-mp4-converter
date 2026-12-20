package com.pockt48.lrc_to_cc_video.debug.bootstrap

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Issue #14：Bootstrap 临时目录清理与残留判定必须按 taskId 隔离。 */
class BootstrapTempCleanerTest {
    @Test
    fun cleanupDeletesOnlyOwnTaskDirectoryAndIgnoresSiblingTasks() {
        val root = Files.createTempDirectory("bootstrap-cleanup").toFile()
        try {
            val own = File(root, "task-a").apply { mkdirs() }
            File(own, "nested/leftover.bin").apply {
                parentFile?.mkdirs()
                writeText("own")
            }
            val sibling = File(root, "task-b").apply { mkdirs() }
            val siblingFile = File(sibling, "other.bin").apply { writeText("sibling") }

            val cleanup = BootstrapTempCleaner.cleanup(own)

            assertTrue("本任务目录应被删除", cleanup.deleted)
            assertTrue("清空后不应依赖其他任务目录判定残留", cleanup.leftovers.isEmpty())
            assertTrue("清理成功", cleanup.succeeded)
            assertFalse(own.exists())
            assertTrue("不得误删其他任务文件", siblingFile.isFile)
            assertTrue("不得删除其他任务目录", sibling.isDirectory)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun cleanupOfMissingDirectorySucceeds() {
        val root = Files.createTempDirectory("bootstrap-cleanup-missing").toFile()
        try {
            val cleanup = BootstrapTempCleaner.cleanup(File(root, "not-created"))
            assertTrue(cleanup.deleted)
            assertTrue(cleanup.leftovers.isEmpty())
            assertTrue(cleanup.succeeded)
        } finally {
            root.deleteRecursively()
        }
    }
}
