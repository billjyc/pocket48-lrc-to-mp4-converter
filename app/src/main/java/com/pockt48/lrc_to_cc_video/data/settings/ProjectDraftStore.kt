package com.pockt48.lrc_to_cc_video.data.settings

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.lrc.Lrc
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSelection
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.CorruptProjectException
import com.pockt48.lrc_to_cc_video.domain.repository.FrameRateFieldState
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraftMutation
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDrafts
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditRepository
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditResult
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectStorageException
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImports
import com.pockt48.lrc_to_cc_video.domain.repository.UnsupportedProjectVersionException
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Named
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** 读取草稿的视频素材引用；旧草稿没有该字段时返回 null，兼容纯弹幕模式。 */
internal fun JSONObject.videoSourceId(): String? = optString("video").takeUnless(String::isBlank)

/**
 * 严格读取草稿中的项目级帧率字段（仅类型/范围解析，不含业务校验）。
 * 缺失、JSON null 返回 null 且不触发诊断；非整数类型或超出 Int 范围返回 null 并回调 [onInvalid]。
 */
internal fun parseFrameRateFps(record: JSONObject, onInvalid: (String) -> Unit = {}): Int? {
    if (!record.has("frameRateFps") || record.isNull("frameRateFps")) return null
    return when (val raw = record.opt("frameRateFps")) {
        is Int -> raw
        is Long -> if (raw in Int.MIN_VALUE..Int.MAX_VALUE) {
            raw.toInt()
        } else {
            onInvalid("frameRateFps out of Int range: $raw")
            null
        }
        else -> {
            onInvalid("frameRateFps invalid type: ${raw?.let { it::class.java.simpleName } ?: "null"}")
            null
        }
    }
}

/** 项目级帧率写入草稿记录：null 清除字段，保持未初始化语义。 */
internal fun JSONObject.storeFrameRateFps(frameRateFps: Int?) {
    if (frameRateFps == null) remove("frameRateFps") else put("frameRateFps", frameRateFps)
}

internal class ProjectDraftStore(
    context: Context,
    private val images: BackgroundImageFiles,
    @param:Named("cpu") private val cpu: CoroutineDispatcher,
    private val recent: RecentImports? = null,
) : ProjectDrafts, ProjectEditRepository {
    private val directory = File(context.noBackupFilesDir, "active-project")
    private val manifest = AtomicFile(File(directory, "project.json"))
    private val migrationsDirectory = File(directory, "migrations")
    private val backupsDirectory = File(directory, "backups")
    private val corruptDirectory = File(directory, "corrupt")
    private val tombstonesDirectory = File(directory, "tombstones")
    private val mutex = Mutex()

    override suspend fun restore(): ProjectDraft? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = read(manifest) ?: return@withLock null
            val id = record.getString("id")
            if (isTombstoned(id)) {
                manifest.delete()
                return@withLock null
            }
            decodeDraft(record)
        }
    }

    override suspend fun open(id: String): ProjectDraft? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (isTombstoned(id)) return@withLock null
            val record = readRecordFile(id) ?: return@withLock null
            val draft = decodeDraft(record) ?: return@withLock null
            activate(record)
            draft
        }
    }

    override suspend fun read(id: String): ProjectDraft? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (isTombstoned(id)) return@withLock null
            val record = readRecordFile(id) ?: return@withLock null
            decodeDraft(record)
        }
    }

    override suspend fun repairIndex() {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                repairMigrationsLocked()
                repairIndexLocked()
            }
        }
    }

    private suspend fun decodeDraft(record: JSONObject?): ProjectDraft? {
        val id = record?.getString("id")
        val style = record?.getJSONObject("style")?.let(::decode)
        if (record == null || id == null || style == null) return null
        check(style.customBackground?.image?.let(images::exists) != false) { "草稿背景已丢失" }
        val context = currentCoroutineContext()
        val source = sourceFor(record).inputStream().use { Lrc.readText(it) { context.ensureActive() } }
        val document = withContext(cpu) { Lrc.parse(source) { ensureActive() } }
        val originalSource = record.optString("source").takeUnless(String::isBlank)?.let { value ->
            when (record.optString("sourceType")) {
                "file" -> CommentSource.File(value)
                "link" -> CommentSource.Link(value)
                "video" -> CommentSource.VideoProject(value)
                else -> null
            }
        }
        var frameRateInvalidType = false
        val frameRateFps = parseFrameRateFps(record) { reason ->
            frameRateInvalidType = true
            Log.w("ProjectDraftStore", "Ignoring draft $reason")
        }
        val frameRateFieldState = when {
            frameRateInvalidType -> FrameRateFieldState.InvalidType
            frameRateFps == null -> FrameRateFieldState.Uninitialized
            else -> FrameRateFieldState.Parsed
        }
        val clips = try {
            ProjectDraftRecordRules.decodeClips(record.optJSONArray("clips"))
        } catch (error: RuntimeException) {
            val quarantined = quarantine(manifestFileFor(record), record.toString().toByteArray(Charsets.UTF_8))
            throw CorruptProjectException(sourceFor(record), quarantined, error)
        }
        return ProjectDraft(
            id,
            ImportedComments(record.getString("name"), document, source),
            style,
            originalSource ?: if (document.comments.isEmpty() && record.videoSourceId() != null) {
                CommentSource.VideoProject(id)
            } else null,
            record.optJSONObject("baseline")?.let(::decode) ?: VideoStyle(),
            record.optLong("positionUs", -1).takeIf { it >= 0 }
                ?: record.optLong("position", -1).takeIf { it >= 0 }?.times(1_000),
            record.optJSONObject("exportRange")?.let {
                ExportRange(
                    it.optLong("startUs"),
                    it.optLong("endUs", -1).takeIf { end -> end >= 0 },
                    it.optBoolean("keepContext", true),
                )
            } ?: ExportRange(),
            record.videoSourceId(),
            ProjectDraftRecordRules.videoSelection(record),
            record.optJSONObject("replay")?.let(::decodeReplay),
            ExportMode.entries.firstOrNull { it.name == record.optString("exportMode") },
            frameRateFps,
            frameRateFieldState,
            ProjectDraftRecordRules.revision(record),
            clips,
            record.optString("activeClipId").takeIf { it.isNotBlank() },
        )
    }

    override suspend fun replace(draft: ProjectDraft): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (isTombstoned(draft.id)) throw ProjectStorageException("项目已删除，不能重新写入")
            val previous = readRecordFile(draft.id)
            val text = checkNotNull(draft.imported.sourceText) { "无法保存导入素材" }
            check(directory.isDirectory || directory.mkdirs() || directory.isDirectory)
            val target = source(UUID.randomUUID().toString())
            try {
                FileOutputStream(target).use { output ->
                    output.write(text.toByteArray(Charsets.UTF_8))
                    output.fd.sync()
                }
                val revision = if (previous != null) {
                    maxOf(draft.revision, ProjectDraftRecordRules.revision(previous) + 1)
                } else {
                    draft.revision
                }
                val record = JSONObject().put("version", ProjectDraftRecordRules.CURRENT_VERSION)
                    .put("revision", revision)
                    .put("id", draft.id).put("name", draft.imported.name)
                    .put("baseline", encode(draft.baseline.copy(customBackground = null), null))
                    .put("exportRange", encodeRange(draft.exportRange))
                    .put("clips", ProjectDraftRecordRules.encodeClips(draft.clips))
                    .put("sourceFile", target.name)
                draft.activeClipId?.let { record.put("activeClipId", it) }
                draft.videoSourceId?.let { record.put("video", it) }
                ProjectDraftRecordRules.storeVideoSelection(record, draft.videoSelection)
                draft.replay?.let { record.put("replay", encodeReplay(it)) }
                draft.exportMode?.let { record.put("exportMode", it.name) }
                record.storeFrameRateFps(draft.frameRateFps)
                draft.previewPositionUs?.let { record.put("positionUs", it).put("position", it / 1_000) }
                when (val original = draft.source) {
                    is CommentSource.File -> record.put("sourceType", "file").put("source", original.uri)
                    is CommentSource.Link -> record.put("sourceType", "link").put("source", original.address)
                    is CommentSource.VideoProject -> record.put("sourceType", "video").put("source", original.projectId)
                    null -> Unit
                }
                persist(record, previous, draft.style, activate = true)
            } catch (error: Throwable) {
                remove(target)
                throw error
            }
            if (previous != null) remove(sourceFor(previous))
        }
    }

    override suspend fun rename(id: String, name: String): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val original = readRecordFile(id) ?: return@withLock
            if (original.getString("name") == name) return@withLock
            val updated = prepareWrite(original, bumpRevision = true).put("name", name)
            writeRecord(id, updated, original, target = targetFor(id))
            reconcileIndexQuietly(updated)
        }
    }

    override suspend fun delete(id: String): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = readRecordFile(id)
            // 先写 tombstone，再移除索引与归档，避免重启后复活。
            writeTombstone(id)
            recent?.removeByProjectId(id)
            if (record != null) {
                val localSource = sourceFor(record)
                val imageId = record.optJSONObject("style")?.optJSONObject("picture")?.optString("image")
                archive(id).delete()
                if (readManifestId() == id) manifest.delete()
                remove(localSource)
                imageId?.takeIf { it.startsWith("project-") }?.let(images::delete)
            } else {
                archive(id).delete()
                if (readManifestId() == id) manifest.delete()
            }
            deleteMiscFiles(id)
            check(readRecordFile(id) == null) { "无法删除当前草稿" }
        }
    }

    override suspend fun updateStyle(id: String, style: VideoStyle, range: ExportRange?): Unit =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val original = readRecordFile(id) ?: return@withLock
                val updated = prepareWrite(original, bumpRevision = true)
                if (range != null) updated.put("exportRange", encodeRange(range))
                persist(updated, original, style)
            }
        }

    override suspend fun updateVideo(id: String, videoSourceId: String?): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val original = readRecordFile(id) ?: return@withLock
            if (original.videoSourceId() == videoSourceId) return@withLock
            val updated = prepareWrite(original, bumpRevision = true)
            if (videoSourceId == null) updated.remove("video") else updated.put("video", videoSourceId)
            writeRecord(id, updated, original, target = targetFor(id))
        }
    }

    override suspend fun updateVideoBinding(
        id: String,
        videoSourceId: String?,
        selection: VideoSelection,
    ): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val original = readRecordFile(id) ?: return@withLock
            if (original.videoSourceId() == videoSourceId &&
                ProjectDraftRecordRules.videoSelection(original) == selection
            ) {
                return@withLock
            }
            val updated = prepareWrite(original, bumpRevision = true)
            if (videoSourceId == null) updated.remove("video") else updated.put("video", videoSourceId)
            ProjectDraftRecordRules.storeVideoSelection(updated, selection)
            writeRecord(id, updated, original, target = targetFor(id))
        }
    }

    override suspend fun updateExportMode(id: String, mode: ExportMode): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val original = readRecordFile(id) ?: return@withLock
            if (original.optString("exportMode") == mode.name) return@withLock
            val updated = prepareWrite(original, bumpRevision = true).put("exportMode", mode.name)
            writeRecord(id, updated, original, target = targetFor(id))
        }
    }

    override suspend fun updatePosition(id: String, positionUs: Long): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val original = readRecordFile(id) ?: return@withLock
            if (original.optLong("positionUs", -1) == positionUs) return@withLock
            // 浏览位置不是实质修改：不推进 revision，也不使导出快照失效。
            val updated = prepareWrite(original, bumpRevision = false)
                .put("positionUs", positionUs).put("position", positionUs / 1_000)
            writeRecord(id, updated, original, target = targetFor(id))
        }
    }

    override suspend fun updateFrameRate(id: String, frameRateFps: Int?): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val original = readRecordFile(id) ?: return@withLock
            val current = parseFrameRateFps(original)
            if (current == frameRateFps) return@withLock
            val updated = prepareWrite(original, bumpRevision = true)
            updated.storeFrameRateFps(frameRateFps)
            writeRecord(id, updated, original, target = targetFor(id))
        }
    }

    override suspend fun commit(
        id: String,
        expectedRevision: Long,
        mutation: ProjectDraftMutation,
    ): ProjectEditResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                if (isTombstoned(id)) return@withLock ProjectEditResult.Missing
                val original = readRecordFile(id) ?: return@withLock ProjectEditResult.Missing
                val latest = decodeDraft(original) ?: return@withLock ProjectEditResult.StorageFailure(
                    IllegalStateException("草稿无法解码"),
                )
                val conflict = latest.revision != expectedRevision
                if (conflict && !mutation.canReplayOnConflict(latest)) {
                    return@withLock ProjectEditResult.Conflict(latest)
                }
                val mutated = mutation.apply(latest)
                // 无实际变更（含冲突重放后仍无变更）不得写盘或推进 revision。
                if (mutated == latest) return@withLock ProjectEditResult.Applied(latest)
                val revision = latest.revision + 1
                val updated = applyDraft(original, latest, mutated, revision)
                val styleChanged = mutated.style != latest.style
                val stored = persist(updated, original, mutated.style, activate = targetFor(id) == manifest, styleChanged = styleChanged)
                val snapshot = mutated.copy(revision = revision, style = stored)
                ProjectEditResult.Applied(snapshot)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: UnsupportedProjectVersionException) {
                ProjectEditResult.StorageFailure(error)
            } catch (error: CorruptProjectException) {
                ProjectEditResult.StorageFailure(error)
            } catch (error: Exception) {
                Log.w(TAG, "Could not commit project edit", error)
                ProjectEditResult.StorageFailure(error)
            }
        }
    }

    private fun applyDraft(
        original: JSONObject,
        latest: ProjectDraft,
        mutated: ProjectDraft,
        revision: Long,
    ): JSONObject = ProjectDraftRecordRules.upgradeToV2(original).apply {
        put("revision", revision)
        put("name", mutated.imported.name)
        put("baseline", encode(mutated.baseline.copy(customBackground = null), null))
        put("exportRange", encodeRange(mutated.exportRange))
        put("clips", ProjectDraftRecordRules.encodeClips(mutated.clips))
        if (mutated.activeClipId != null) put("activeClipId", mutated.activeClipId) else remove("activeClipId")
        if (mutated.videoSourceId != null) put("video", mutated.videoSourceId) else remove("video")
        ProjectDraftRecordRules.storeVideoSelection(this, mutated.videoSelection)
        if (mutated.replay != null) put("replay", encodeReplay(mutated.replay)) else remove("replay")
        if (mutated.exportMode != null) put("exportMode", mutated.exportMode.name) else remove("exportMode")
        storeFrameRateFps(mutated.frameRateFps)
        mutated.previewPositionUs?.let { put("positionUs", it).put("position", it / 1_000) }
        when (val source = mutated.source) {
            is CommentSource.File -> put("sourceType", "file").put("source", source.uri)
            is CommentSource.Link -> put("sourceType", "link").put("source", source.address)
            is CommentSource.VideoProject -> put("sourceType", "video").put("source", source.projectId)
            null -> {
                remove("sourceType")
                remove("source")
            }
        }
        // 保留未迁移字段（sourceFile、style 等）；style 由 persist 按需更新。
        if (mutated.style == latest.style) {
            if (original.has("style")) put("style", JSONObject(original.getJSONObject("style").toString()))
        }
    }

    // ---- 记录读写、迁移与恢复 ----

    private fun prepareWrite(original: JSONObject, bumpRevision: Boolean): JSONObject {
        val updated = ProjectDraftRecordRules.upgradeToV2(original)
        if (bumpRevision) {
            updated.put("revision", ProjectDraftRecordRules.revision(original) + 1)
        }
        return updated
    }

    private fun targetFor(id: String): AtomicFile =
        if (readManifestId() == id) manifest else archive(id)

    private fun readRecordFile(id: String): JSONObject? {
        var unsupported: UnsupportedProjectVersionException? = null
        var higherId: String? = null
        val current = try {
            read(manifest)
        } catch (error: CorruptProjectException) {
            // 损坏的活跃清单已隔离；继续允许打开其他归档项目。
            null
        } catch (error: UnsupportedProjectVersionException) {
            unsupported = error
            higherId = readHigherVersionManifestId()
            null
        } catch (error: RuntimeException) {
            null
        }
        if (current != null && current.getString("id") == id) return current
        val archived = read(archive(id))
        if (archived != null) return archived
        if (unsupported != null && (higherId == null || higherId == id)) throw unsupported
        return null
    }

    private fun readHigherVersionManifestId(): String? = try {
        if (!manifest.baseFile.isFile) {
            null
        } else {
            val raw = manifest.openRead().bufferedReader().use { it.readText() }
            JSONObject(raw).optString("id").takeIf { it.isNotBlank() }
        }
    } catch (error: Exception) {
        null
    }

    private fun readManifestId(): String? = try {
        read(manifest, quarantineOnCorrupt = false)?.getString("id")
    } catch (error: Exception) {
        null
    }

    private fun read(target: AtomicFile, quarantineOnCorrupt: Boolean = true): JSONObject? {
        val raw = try {
            target.openRead().bufferedReader().use { it.readText() }
        } catch (error: FileNotFoundException) {
            if (target.baseFile.exists()) throw error else return null
        }
        return parseRecord(target.baseFile, raw, quarantineOnCorrupt)
    }

    private fun parseRecord(file: File, raw: String, quarantineOnCorrupt: Boolean): JSONObject {
        val record = try {
            JSONObject(raw)
        } catch (error: JSONException) {
            throw corrupt(file, raw.toByteArray(Charsets.UTF_8), quarantineOnCorrupt, error)
        }
        val version = try {
            record.getInt("version")
        } catch (error: RuntimeException) {
            throw corrupt(file, raw.toByteArray(Charsets.UTF_8), quarantineOnCorrupt, error)
        }
        if (version > ProjectDraftRecordRules.CURRENT_VERSION) {
            throw UnsupportedProjectVersionException(version)
        }
        if (version != ProjectDraftRecordRules.LEGACY_VERSION && version != ProjectDraftRecordRules.CURRENT_VERSION) {
            throw corrupt(file, raw.toByteArray(Charsets.UTF_8), quarantineOnCorrupt,
                IllegalArgumentException("未知草稿版本 $version"))
        }
        if ((record.opt("id") as? String).isNullOrBlank()) {
            record.put("id", ProjectDraftRecordRules.resolvedId(record))
        }
        if (version == ProjectDraftRecordRules.CURRENT_VERSION) {
            try {
                ProjectDraftRecordRules.revision(record)
                ProjectDraftRecordRules.decodeClips(record.optJSONArray("clips"))
            } catch (error: RuntimeException) {
                throw corrupt(file, raw.toByteArray(Charsets.UTF_8), quarantineOnCorrupt, error)
            }
        }
        return record
    }

    private fun corrupt(file: File, raw: ByteArray, quarantineOnCorrupt: Boolean, cause: Throwable): Throwable {
        if (!quarantineOnCorrupt) return CorruptProjectException(file, null, cause)
        val target = quarantine(file, raw)
        return CorruptProjectException(file, target, cause)
    }

    private fun quarantine(file: File, raw: ByteArray): File? {
        if (!quarantineOutput(file.name)) return null
        val target = File(corruptDirectory, "${System.currentTimeMillis()}-${file.name}")
        return try {
            if (!corruptDirectory.isDirectory && !corruptDirectory.mkdirs() && !corruptDirectory.isDirectory) {
                return null
            }
            FileOutputStream(target).use { output ->
                output.write(raw)
                output.fd.sync()
            }
            if (file.exists() && !file.renameTo(target)) {
                // 已知原路径无法移走时保留原文件并额外保留副本，避免数据丢失。
                Log.w(TAG, "Could not move corrupt project file; kept a copy")
            }
            target
        } catch (error: Exception) {
            Log.w(TAG, "Could not quarantine corrupt project file", error)
            null
        }
    }

    private fun quarantineOutput(name: String): Boolean = name.endsWith(".json")

    private suspend fun writeRecord(
        id: String,
        updated: JSONObject,
        original: JSONObject?,
        target: AtomicFile,
    ) {
        val migrating = original != null && original.optInt("version", 0) == ProjectDraftRecordRules.LEGACY_VERSION
        if (migrating) {
            ensureV1Backup(original.getString("id"), original)
            writeJournal(id = id, stage = MigrationStage.Prepared, target = journalTarget(target), pending = updated.toString())
            writeAtomic(updated, target)
            writeJournal(id = id, stage = MigrationStage.ManifestCommitted, target = journalTarget(target))
            reconcileIndexOrThrow(updated)
            writeJournal(id = id, stage = MigrationStage.Indexed, target = journalTarget(target))
        } else {
            writeAtomic(updated, target)
        }
    }

    private fun journalTarget(target: AtomicFile): String =
        if (target.baseFile == manifest.baseFile) "manifest" else "archive"

    private fun targetFile(id: String, marker: String): AtomicFile =
        if (marker == "manifest") manifest else archive(id)

    private suspend fun reconcileIndexOrThrow(record: JSONObject) {
        val recent = recent ?: return
        val entry = ProjectDraftRecordRules.recentEntry(record) ?: return
        recent.reconcile(entry, System.currentTimeMillis())
    }

    private suspend fun reconcileIndexQuietly(record: JSONObject) {
        try {
            reconcileIndexOrThrow(record)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not reconcile recent index", error)
        }
    }

    private fun ensureV1Backup(id: String, record: JSONObject) {
        if (!backupsDirectory.isDirectory && !backupsDirectory.mkdirs() && !backupsDirectory.isDirectory) {
            throw ProjectStorageException("无法创建草稿备份目录")
        }
        val file = File(backupsDirectory, "$id.v1.json")
        if (file.exists()) return
        val bytes = record.toString().toByteArray(Charsets.UTF_8)
        FileOutputStream(file).use { output ->
            output.write(bytes)
            output.fd.sync()
        }
    }

    private enum class MigrationStage(val wire: String) {
        Prepared("prepared"),
        ManifestCommitted("manifestCommitted"),
        Indexed("indexed");

        companion object {
            fun fromWire(value: String): MigrationStage? = entries.firstOrNull { it.wire == value }
        }
    }

    private fun journalFile(id: String) = AtomicFile(File(migrationsDirectory, "$id.json"))

    private fun writeJournal(id: String, stage: MigrationStage, target: String, pending: String? = null) {
        if (!migrationsDirectory.isDirectory && !migrationsDirectory.mkdirs() && !migrationsDirectory.isDirectory) {
            throw ProjectStorageException("无法创建迁移日志目录")
        }
        val json = JSONObject().put("version", 1).put("projectId", id)
            .put("stage", stage.wire).put("target", target)
        if (pending != null) json.put("pendingManifest", pending)
        val file = journalFile(id)
        val stream = file.startWrite()
        try {
            stream.write(json.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (error: Throwable) {
            file.failWrite(stream)
            throw error
        }
    }

    private fun readJournal(file: File): JSONObject? = try {
        JSONObject(file.readText(Charsets.UTF_8)).also { check(it.getInt("version") == 1) }
    } catch (error: Exception) {
        Log.w(TAG, "Ignoring unreadable migration journal ${file.name}", error)
        null
    }

    private suspend fun repairMigrationsLocked() {
        val files = migrationsDirectory.listFiles { file -> file.isFile && file.name.endsWith(".json") }.orEmpty()
        for (file in files) {
            val journal = readJournal(file) ?: continue
            val id = journal.optString("projectId").takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
            val stage = MigrationStage.fromWire(journal.optString("stage")) ?: continue
            if (stage == MigrationStage.Indexed) continue
            if (isTombstoned(id)) {
                file.delete()
                continue
            }
            val marker = journal.optString("target").takeIf { it == "manifest" || it == "archive" } ?: "archive"
            val target = targetFile(id, marker)
            try {
                if (stage == MigrationStage.Prepared) {
                    val pendingRaw = journal.optString("pendingManifest").takeIf { it.isNotBlank() }
                    if (pendingRaw != null) {
                        val pending = JSONObject(pendingRaw)
                        val existing = read(target, quarantineOnCorrupt = false)
                        if (existing != null && existing.optInt("version") == 1) {
                            ensureV1Backup(id, existing)
                        }
                        writeAtomic(ProjectDraftRecordRules.upgradeToV2(pending), target)
                    } else {
                        val existing = read(target, quarantineOnCorrupt = false)
                            ?: return
                        if (existing.optInt("version") == 1) {
                            ensureV1Backup(id, existing)
                            writeAtomic(ProjectDraftRecordRules.upgradeToV2(existing), target)
                        }
                    }
                    writeJournal(id, MigrationStage.ManifestCommitted, marker)
                }
                val committed = read(target, quarantineOnCorrupt = false) ?: continue
                reconcileIndexOrThrow(committed)
                writeJournal(id, MigrationStage.Indexed, marker)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not replay project migration $id at ${stage.wire}", error)
            }
        }
    }

    private suspend fun repairIndexLocked() {
        val records = LinkedHashMap<String, Pair<JSONObject, Long>>()
        val manifestRecord = tryReadForRepair(manifest)
        if (manifestRecord != null) {
            records[manifestRecord.getString("id")] = manifestRecord to manifest.baseFile.lastModified()
        }
        directory.listFiles { file -> file.isFile && file.name.endsWith(".json") && UUID_PATTERN.matches(file.nameWithoutExtension) }
            .orEmpty()
            .forEach { file ->
                val record = tryReadForRepair(AtomicFile(file)) ?: return@forEach
                records.getOrPut(record.getString("id")) { record to file.lastModified() }
            }
        val candidatesBySource = HashMap<String, MutableList<String>>()
        for ((id, pair) in records) {
            val record = pair.first
            if (isTombstoned(id)) {
                archive(id).delete()
                if (readManifestId() == id) manifest.delete()
                recent?.removeByProjectId(id)
                continue
            }
            ProjectDraftRecordRules.sourceKey(record)?.let { key ->
                candidatesBySource.getOrPut(key) { mutableListOf() }.add(id)
            }
            val entry = ProjectDraftRecordRules.recentEntry(record, id) ?: continue
            val editedAt = pair.second.takeIf { it > 0 } ?: System.currentTimeMillis()
            try {
                recent?.reconcile(entry, editedAt)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not rebuild recent index for $id", error)
            }
        }
        val recentStore = recent ?: return
        val entries = try {
            recentStore.list()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not read recent index for repair", error)
            return
        }
        for (entry in entries) {
            if (entry.projectId != null) continue
            val key = ProjectDraftRecordRules.sourceKey(entry.source)
            val candidates = candidatesBySource[key].orEmpty()
            if (candidates.size != 1) continue // 同名或同来源不唯一时不自动合并，交由用户处理
            val id = candidates.single()
            val record = records[id]?.first ?: continue
            val rebuilt = ProjectDraftRecordRules.recentEntry(record, id) ?: continue
            try {
                recentStore.reconcile(
                    rebuilt.copy(
                        customName = entry.customName ?: rebuilt.customName,
                        lastEditedAt = entry.lastEditedAt,
                    ),
                    entry.lastEditedAt ?: System.currentTimeMillis(),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not bind legacy recent entry to project $id", error)
            }
        }
    }

    private fun tryReadForRepair(target: AtomicFile): JSONObject? = try {
        read(target)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: UnsupportedProjectVersionException) {
        Log.w(TAG, "Preserving higher-version project manifest", error)
        null
    } catch (error: CorruptProjectException) {
        Log.w(TAG, "Quarantined corrupt project manifest", error)
        null
    } catch (error: Exception) {
        Log.w(TAG, "Could not read project manifest during repair", error)
        null
    }

    private fun tombstoneFile(id: String): AtomicFile {
        UUID.fromString(id)
        return AtomicFile(File(tombstonesDirectory, "$id.json"))
    }

    private fun isTombstoned(id: String): Boolean = try {
        tombstoneFile(id).baseFile.isFile
    } catch (_: IllegalArgumentException) {
        false
    }

    private fun writeTombstone(id: String) {
        if (!tombstonesDirectory.isDirectory && !tombstonesDirectory.mkdirs() && !tombstonesDirectory.isDirectory) {
            throw ProjectStorageException("无法创建删除墓碑目录")
        }
        val file = tombstoneFile(id)
        if (file.baseFile.exists()) return
        val stream = file.startWrite()
        try {
            stream.write(
                JSONObject().put("version", 1).put("projectId", id)
                    .put("deletedAtMs", System.currentTimeMillis()).toString().toByteArray(Charsets.UTF_8),
            )
            file.finishWrite(stream)
        } catch (error: Throwable) {
            file.failWrite(stream)
            throw error
        }
    }

    private fun deleteMiscFiles(id: String) {
        journalFile(id).baseFile.delete()
        File(backupsDirectory, "$id.v1.json").delete()
    }

    private fun encodeRange(range: ExportRange) = JSONObject()
        .put("startUs", range.startUs)
        .put("endUs", range.endUs)
        .put("keepContext", range.keepContext)

    private fun encodeReplay(replay: ReplayMediaSource) = JSONObject()
        .put("liveId", replay.liveId)
        .put("playlistUrl", replay.playlistUrl)
        .put("title", replay.title)
        .put("streamerName", replay.streamerName)
        .put("startedAtMs", replay.startedAtMs)
        .put("coverUrl", replay.coverUrl)

    private fun decodeReplay(raw: JSONObject) = ReplayMediaSource(
        liveId = raw.getString("liveId"),
        playlistUrl = raw.getString("playlistUrl"),
        title = raw.optString("title"),
        streamerName = raw.optString("streamerName"),
        startedAtMs = raw.optLong("startedAtMs"),
        coverUrl = raw.opt("coverUrl") as? String,
    )

    private suspend fun persist(
        record: JSONObject,
        previous: JSONObject?,
        style: VideoStyle,
        activate: Boolean = false,
        styleChanged: Boolean = true,
    ): VideoStyle {
        val recordId = record.getString("id")
        val target = if (activate || targetFor(recordId) == manifest) manifest else archive(recordId)
        val old = previous?.optJSONObject("style")?.optJSONObject("picture")
        val oldImageId = old?.getString("image")
        val picture = style.customBackground
        val image = picture?.image
        val retained = when {
            !styleChanged && previous?.optJSONObject("style") != null -> null
            image == null -> null
            image.id == oldImageId -> image
            oldImageId != null && old.optString("source") == image.id -> image.copy(id = oldImageId)
            else -> images.copy(image, "project-${UUID.randomUUID()}")
        }
        val stored = if (!styleChanged) style else style.copy(
            customBackground = retained?.let { checkNotNull(picture).copy(image = it) },
        )
        try {
            if (styleChanged) {
                record.put("style", encode(stored, image?.id))
            }
            if (activate) {
                writeAndActivate(record, previous)
            } else {
                writeRecord(recordId, record, previous, target)
            }
        } catch (error: Throwable) {
            if (styleChanged) {
                retained?.id?.takeUnless { it == oldImageId }?.let(images::delete)
            }
            throw error
        }
        if (styleChanged) {
            // v1 升级备份仍可能引用旧背景资源；保留以便降级回滚，非迁移写入才清理旧图。
            val migrating = previous?.optInt("version", 0) == ProjectDraftRecordRules.LEGACY_VERSION
            if (!migrating) oldImageId?.takeUnless { it == retained?.id }?.let(images::delete)
        }
        return stored
    }

    private suspend fun writeAndActivate(record: JSONObject, previous: JSONObject?) {
        val previousActive = read(manifest)
        val id = record.getString("id")
        val migrating = previous != null && previous.optInt("version", 0) == ProjectDraftRecordRules.LEGACY_VERSION
        if (previousActive != null && previousActive.getString("id") != id) {
            write(previousActive, archive(previousActive.getString("id")))
        }
        if (migrating) {
            ensureV1Backup(id, checkNotNull(previous))
            writeJournal(id, MigrationStage.Prepared, "manifest", pending = record.toString())
            writeAtomic(record, manifest)
            writeJournal(id, MigrationStage.ManifestCommitted, "manifest")
            reconcileIndexOrThrow(record)
            writeJournal(id, MigrationStage.Indexed, "manifest")
        } else {
            writeAtomic(record, manifest)
        }
        archive(id).delete()
    }

    private fun activate(record: JSONObject) {
        val previousActive = read(manifest)
        val id = record.getString("id")
        if (previousActive != null && previousActive.getString("id") != id) {
            write(previousActive, archive(previousActive.getString("id")))
        }
        write(record, manifest)
        archive(id).delete()
    }

    private fun archive(id: String): AtomicFile {
        UUID.fromString(id)
        return AtomicFile(File(directory, "$id.json"))
    }

    private fun manifestFileFor(record: JSONObject): File =
        if (readManifestId() == record.optString("id")) manifest.baseFile else archive(record.optString("id")).baseFile

    private fun write(record: JSONObject, target: AtomicFile) {
        val stream = target.startWrite()
        try {
            stream.write(record.toString().toByteArray(Charsets.UTF_8))
            target.finishWrite(stream)
        } catch (error: Throwable) {
            target.failWrite(stream)
            throw error
        }
    }

    private fun writeAtomic(record: JSONObject, target: AtomicFile) = write(record, target)

    private fun sourceFor(record: JSONObject): File =
        source(record.optString("sourceFile").removeSuffix(".lrc").ifBlank { record.getString("id") })

    private fun source(id: String): File {
        UUID.fromString(id)
        return File(directory, "$id.lrc")
    }

    private fun remove(file: File) {
        if (!file.delete() && file.exists()) Log.w("ProjectDraftStore", "Could not discard an unused draft source")
    }

    private fun encode(style: VideoStyle, imageSource: String?): JSONObject {
        val raw = JSONObject().put("size", style.size.storageKey).put("background", style.background)
            .put("nickname", style.nickname).put("body", style.bodyColor).put("nicknameFormat", style.text.nicknameFormat.toFlags())
            .put("messageFormat", style.text.messageFormat.toFlags()).put("face", style.typeface.name)
            .put("font", style.font).put("row", style.row).put("visible", style.visible)
            .put("animation", style.animationMs).put("offset", style.offsetMs).put("duration", style.durationMs)
            .put("solidRegion", JSONObject()
                .put("left", style.solidRegion.left.toDouble()).put("top", style.solidRegion.top.toDouble())
                .put("right", style.solidRegion.right.toDouble()).put("bottom", style.solidRegion.bottom.toDouble()))
            .put("videoRegion", JSONObject()
                .put("left", style.videoRegion.left.toDouble()).put("top", style.videoRegion.top.toDouble())
                .put("right", style.videoRegion.right.toDouble()).put("bottom", style.videoRegion.bottom.toDouble()))
            .put("videoFit", style.videoFitMode.name).put("videoAudio", style.videoKeepAudio)
            .put("scaleLongEdge", style.textScaleByLongEdge)
        style.customBackground?.let { picture ->
            raw.put("picture", JSONObject().put("image", picture.image.id).put("source", imageSource)
                .put("width", picture.image.width).put("height", picture.image.height).put("name", picture.name)
                .put("left", picture.region.left.toDouble()).put("top", picture.region.top.toDouble())
                .put("right", picture.region.right.toDouble()).put("bottom", picture.region.bottom.toDouble()))
        }
        return raw
    }

    private fun decode(raw: JSONObject): VideoStyle = VideoStyle(
        size = checkNotNull(VideoFrameSize.restore(raw.getString("size"), null)),
        background = raw.getInt("background"), row = raw.getInt("row"), visible = raw.getInt("visible"),
        text = DanmuTextStyle(
            fontSizePx = raw.getInt("font"), nicknameColor = raw.getInt("nickname"), messageColor = raw.getInt("body"),
            family = CommentFont.entries.firstOrNull { it.name == raw.optString("face") } ?: CommentFont.SansSerif,
            nicknameFormat = raw.optInt("nicknameFormat", -1).toTextFormat(TextFormat.NicknameDefault),
            messageFormat = raw.optInt("messageFormat", -1).toTextFormat(TextFormat()),
        ),
        animationMs = raw.getInt("animation"), offsetMs = raw.getInt("offset"), durationMs = raw.getInt("duration"),
        solidRegion = raw.optJSONObject("solidRegion")?.let {
            NormalizedRect.fromEdges(it.optDouble("left").toFloat(), it.optDouble("top").toFloat(),
                it.optDouble("right").toFloat(), it.optDouble("bottom").toFloat())
        } ?: NormalizedRect.Full,
        videoRegion = raw.optJSONObject("videoRegion")?.let {
            NormalizedRect.fromEdges(it.optDouble("left").toFloat(), it.optDouble("top").toFloat(),
                it.optDouble("right").toFloat(), it.optDouble("bottom").toFloat(), allowOverflow = true)
        } ?: NormalizedRect.Full,
        videoFitMode = VideoFitMode.entries.firstOrNull { it.name == raw.optString("videoFit") } ?: VideoFitMode.Fit,
        videoKeepAudio = raw.optBoolean("videoAudio", true),
        textScaleByLongEdge = raw.opt("scaleLongEdge") as? Boolean,
        customBackground = raw.optJSONObject("picture")?.let {
            CustomBackground(
                BackgroundImage(it.getString("image"), it.getInt("width"), it.getInt("height")),
                NormalizedRect(it.getDouble("left").toFloat(), it.getDouble("top").toFloat(),
                    it.getDouble("right").toFloat(), it.getDouble("bottom").toFloat()),
                it.optString("name").ifBlank { null },
            )
        },
    )

    private companion object {
        const val TAG = "ProjectDraftStore"
        val UUID_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    }
}
