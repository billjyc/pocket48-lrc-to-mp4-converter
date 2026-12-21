package com.pockt48.lrc_to_cc_video.domain.model

/**
 * D3 Review Fix P1-01：导出任务的可持久化来源身份。
 * - 普通单次导出：Device 单次任务可见；
 * - 项目批量子任务：由批次队列聚合，不作为设备级单次任务重复展示；
 * - AI 片段子任务：归属账号作用域（仅存不可逆 scope hash），由账号隔离的片段队列聚合；
 * - Unknown：无法识别的新来源字段安全降级，不作为设备级任务展示，避免跨账号泄露。
 */
internal sealed interface ExportSource {
    val wire: String

    data object Single : ExportSource {
        override val wire: String = "single"
    }

    data class ProjectBatch(
        val batchId: String,
        val itemId: String,
        val projectId: String? = null,
    ) : ExportSource {
        override val wire: String = "project_batch"
    }

    data class AiClip(
        /** 账号作用域稳定哈希；不持久化账号、令牌或服务端敏感信息。 */
        val scopeKeyHash: String,
        val jobId: String,
        val clipId: String,
    ) : ExportSource {
        override val wire: String = "ai_clip"
    }

    data object Unknown : ExportSource {
        override val wire: String = "unknown"
    }

    companion object {
        fun decode(
            kind: String?,
            batchId: String?,
            itemId: String?,
            projectId: String?,
            scopeKeyHash: String?,
            jobId: String?,
            clipId: String?,
        ): ExportSource = when (kind) {
            "single" -> Single
            "project_batch" -> ProjectBatch(batchId.orEmpty(), itemId.orEmpty(), projectId)
            "ai_clip" -> AiClip(scopeKeyHash.orEmpty(), jobId.orEmpty(), clipId.orEmpty())
            "unknown" -> Unknown
            null, "" -> fromLegacy(batchId, itemId, projectId)
            else -> Unknown
        }

        /** 旧版本无 sourceKind 记录：按既有 batchId/itemId 规则识别批量子任务，否则兼容为普通单次导出。 */
        fun fromLegacy(batchId: String?, itemId: String?, projectId: String? = null): ExportSource =
            if (!batchId.isNullOrBlank() || !itemId.isNullOrBlank()) {
                ProjectBatch(batchId.orEmpty(), itemId.orEmpty(), projectId)
            } else {
                Single
            }
    }
}
