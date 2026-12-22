package com.pockt48.lrc_to_cc_video.data.replay

import java.io.File

/**
 * 回放下载快照的读写边界。生产实现为 [ReplayDownloadJournal]；
 * 抽出接口以便协调器状态机在 JVM 测试中注入内存快照而不依赖 Android Context。
 */
internal interface ReplayDownloadRecordStore {
    fun read(): ReplayDownloadJournal.Record?
    fun write(record: ReplayDownloadJournal.Record)
    fun clear()
}

/**
 * 回放下载工作目录与分片文件的边界。生产实现为 [ReplayDownloadFiles]；
 * 抽出接口以便协调器状态机在 JVM 测试中注入临时目录实现。
 */
internal interface ReplayDownloadWorkspace {
    fun workDirectory(taskId: String): File
    fun segmentsDirectory(taskId: String): File
    fun joinedFile(taskId: String): File
    fun outputFile(taskId: String): File
    suspend fun ensureSpaceForJoin(segmentsBytes: Long)
    suspend fun ensureMinimumFreeSpace()
    suspend fun join(taskId: String, segments: List<File>): File
    fun inspectSegments(
        taskId: String,
        expectedSegmentCount: Int? = null,
        proofs: Map<Int, ReplaySegmentProof> = emptyMap(),
    ): ReplayDownloadFiles.SegmentInspection
    fun deleteTask(taskId: String)
    fun pruneExcept(keepTaskId: String?)
    fun deleteDerived(taskId: String)
}
