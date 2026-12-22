package com.pockt48.lrc_to_cc_video.domain.task

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import java.util.concurrent.atomic.AtomicLong

/** D3-02 纯领域聚合：按 owner/generation 过滤迟到数据、按稳定键去重、仅排序不改业务状态。 */
internal object TaskCenterAggregator {
    fun accepts(slice: TaskSourceSlice, aiScope: AiAccountScope?, generation: Long): Boolean {
        if (slice.generation != generation) return false
        return when (val owner = slice.owner) {
            TaskOwner.Device -> true
            is TaskOwner.Ai -> aiScope != null && owner.scope == aiScope
        }
    }

    fun aggregate(
        aiScope: AiAccountScope?,
        generation: Long,
        slices: List<TaskSourceSlice>,
    ): TaskCenterSnapshot {
        val accepted = slices.filter { accepts(it, aiScope, generation) }
        val rows = LinkedHashMap<TaskKey, TaskRow>()
        for (slice in accepted) {
            for (row in slice.rows) {
                val normalized = row.copy(children = dedupeChildren(row.children))
                val existing = rows[normalized.key]
                rows[normalized.key] = if (existing == null) normalized else newer(existing, normalized)
            }
        }
        val errors = accepted.flatMap { it.failures }.distinctBy { it.source to it.code }
        val ordered = rows.values.sortedWith(
            compareBy<TaskRow> { bucketOrder(it.bucket) }
                .thenByDescending { it.updatedAtMs ?: Long.MIN_VALUE }
                .thenBy { it.key.owner.toString() }
                .thenBy { it.key.kind.ordinal }
                .thenBy { it.key.sourceId },
        )
        return TaskCenterSnapshot(
            aiScope = aiScope,
            rows = ordered,
            sourceErrors = errors,
            loading = accepted.any { it.loading },
            offline = accepted.any { it.offline },
            generation = generation,
        )
    }

    private fun dedupeChildren(children: List<TaskChild>): List<TaskChild> {
        if (children.isEmpty()) return emptyList()
        val map = LinkedHashMap<String, TaskChild>()
        for (child in children) {
            val previous = map[child.itemId]
            map[child.itemId] = if (previous == null) child else newerChild(previous, child)
        }
        return map.values.toList()
    }

    private fun newer(existing: TaskRow, incoming: TaskRow): TaskRow {
        if (incoming.version != existing.version) return if (incoming.version > existing.version) incoming else existing
        val existingTime = existing.updatedAtMs ?: Long.MIN_VALUE
        val incomingTime = incoming.updatedAtMs ?: Long.MIN_VALUE
        if (incomingTime != existingTime) return if (incomingTime > existingTime) incoming else existing
        return if (freshnessRank(incoming.freshness) > freshnessRank(existing.freshness)) incoming else existing
    }

    private fun newerChild(existing: TaskChild, incoming: TaskChild): TaskChild {
        if (incoming.version != existing.version) return if (incoming.version > existing.version) incoming else existing
        val existingTime = existing.updatedAtMs ?: Long.MIN_VALUE
        val incomingTime = incoming.updatedAtMs ?: Long.MIN_VALUE
        return if (incomingTime >= existingTime) incoming else existing
    }

    private fun freshnessRank(freshness: TaskFreshness): Int = when (freshness) {
        TaskFreshness.Live -> 4
        TaskFreshness.Cached -> 3
        TaskFreshness.Stale -> 2
        TaskFreshness.Offline -> 1
    }

    /** 待核对/待核验/异常优先，其次进行中，最后已结束；组内按最近更新时间倒序。 */
    private fun bucketOrder(bucket: TaskBucket): Int = when (bucket) {
        TaskBucket.Pending -> 0
        TaskBucket.Active -> 1
        TaskBucket.Finished -> 2
    }
}

/**
 * 只读聚合器：
 * - 账号切换立即清空旧账号派生行，再订阅新作用域；
 * - 每个会话代次递增，旧来源切片/迟到响应因 owner 或 generation 不匹配被拒绝；
 * - 仅观察来源 StateFlow/持久只读存储，不调用 restore、submit、retry、upload 或同步轮询。
 */
internal class TaskCenterReadModel(
    private val session: TaskCenterSession,
    private val deviceSources: List<TaskCenterSource>,
    private val aiSources: List<TaskCenterSource>,
) {
    /**
     * 返回独立只读流；每个订阅者使用自己的代次序列，多个页面/ViewModel 同时观察互不干扰。
     * 同一订阅内账号切换会递增代次并通过 flatMapLatest 取消旧来源，迟到旧 owner/generation 切片被聚合器拒绝。
     */
    fun observe(): Flow<TaskCenterSnapshot> {
        val generation = AtomicLong(0L)
        return session.activeScope
            .distinctUntilChanged()
            .map { scope -> scope to generation.incrementAndGet() }
            .flatMapLatest { (scope, gen) ->
                val aiOwner = scope?.let { TaskOwner.Ai(it) }
                val flows: List<Flow<TaskSourceSlice>> =
                    deviceSources.map { it.observe(TaskOwner.Device, gen) } +
                        if (aiOwner != null) aiSources.map { it.observe(aiOwner, gen) } else emptyList()
                val initial = TaskCenterSnapshot(
                    aiScope = scope,
                    rows = emptyList(),
                    loading = flows.isNotEmpty(),
                    generation = gen,
                )
                if (flows.isEmpty()) {
                    flowOf(initial)
                } else {
                    combine(flows) { slices ->
                        if (generation.get() != gen) {
                            // 旧会话迟到结果不得污染新账号视图。
                            TaskCenterSnapshot(aiScope = scope, rows = emptyList(), loading = true, generation = gen)
                        } else {
                            TaskCenterAggregator.aggregate(scope, gen, slices.toList()).copy(loading = false)
                        }
                    }.onStart { emit(initial) }
                }
            }
    }
}
