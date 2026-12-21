package com.pockt48.lrc_to_cc_video.domain.task

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskCenterReadModelTest {
    private val scopeA = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "alice")
    private val scopeB = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "bob")

    private class FakeSession(initial: AiAccountScope? = null) : TaskCenterSession {
        val scope = MutableStateFlow(initial)
        override val activeScope = scope
    }

    private class FakeSource(
        override val id: TaskSourceId,
        private val rowsFor: (TaskOwner, Long) -> List<TaskRow>,
        private val failures: List<TaskSourceFailure> = emptyList(),
        private val offline: Boolean = false,
    ) : TaskCenterSource {
        val updates = MutableSharedFlow<TaskSourceSlice>(extraBufferCapacity = 8)
        val observedOwners = mutableListOf<TaskOwner>()

        override fun observe(owner: TaskOwner, generation: Long): Flow<TaskSourceSlice> = flow {
            observedOwners += owner
            emit(
                TaskSourceSlice(
                    source = id,
                    owner = owner,
                    generation = generation,
                    rows = rowsFor(owner, generation),
                    failures = failures,
                    offline = offline,
                ),
            )
            updates.collect { emit(it) }
        }
    }

    private fun row(owner: TaskOwner, kind: TaskKind, id: String, bucket: TaskBucket = TaskBucket.Active) = TaskRow(
        key = TaskKey(owner, kind, id),
        projectId = null,
        title = id,
        stage = TaskStage(kind, "stage"),
        bucket = bucket,
        progress = TaskProgress.Determinate(10),
        updatedAtMs = 10L,
        version = 1L,
    )

    @Test
    fun accountSwitchClearsPreviousAccountImmediatelyAndRejectsLateResponses() = runTest {
        val session = FakeSession(scopeA)
        val device = FakeSource(
            TaskSourceId.ReplayDownloads,
            rowsFor = { _, _ -> listOf(row(TaskOwner.Device, TaskKind.ReplayDownload, "device-1")) },
        )
        val ai = FakeSource(
            TaskSourceId.AiTasks,
            rowsFor = { owner, gen ->
                when (val current = owner) {
                    is TaskOwner.Ai -> listOf(row(current, TaskKind.AiCloudAnalysis, "analysis-${current.scope.account}-$gen"))
                    TaskOwner.Device -> emptyList()
                }
            },
        )
        val model = TaskCenterReadModel(session, listOf(device), listOf(ai))
        val snapshots = mutableListOf<TaskCenterSnapshot>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            model.observe().collect { snapshots += it }
        }

        val first = snapshots.last()
        assertEquals(scopeA, first.aiScope)
        assertTrue(first.rows.any { it.key.owner == TaskOwner.Ai(scopeA) })
        assertTrue(first.rows.any { it.key.owner == TaskOwner.Device })
        val generationA = first.generation

        session.scope.value = scopeB
        val afterSwitch = snapshots.last()
        assertEquals(scopeB, afterSwitch.aiScope)
        assertFalse("切换账号后旧账号数据必须立即清空", afterSwitch.rows.any { it.key.owner == TaskOwner.Ai(scopeA) })
        assertTrue(afterSwitch.rows.any { it.key.owner == TaskOwner.Ai(scopeB) })
        assertTrue(afterSwitch.generation > generationA)

        // 迟到响应：旧账号/旧代次切片不得污染当前 B 视图。
        val lateOwnerA = TaskSourceSlice(
            source = TaskSourceId.AiTasks,
            owner = TaskOwner.Ai(scopeA),
            generation = generationA,
            rows = listOf(row(TaskOwner.Ai(scopeA), TaskKind.AiCloudAnalysis, "late-a")),
        )
        ai.updates.emit(lateOwnerA)
        testScheduler.runCurrent()
        assertFalse(snapshots.last().rows.any { it.key.sourceId == "late-a" })
        val generationB = snapshots.last().generation
        ai.updates.emit(lateOwnerA.copy(generation = generationB))
        testScheduler.runCurrent()
        assertFalse("即使代次匹配，旧 owner 也不得进入当前账号", snapshots.last().rows.any { it.key.sourceId == "late-a" })

        // A → B → A 也重新订阅并生成新代次。
        session.scope.value = scopeA
        testScheduler.runCurrent()
        val backToA = snapshots.last()
        assertEquals(scopeA, backToA.aiScope)
        assertTrue(backToA.rows.any { it.key.sourceId == "analysis-alice-${backToA.generation}" })
        assertTrue(backToA.generation > generationB)
        job.cancel()
    }

    @Test
    fun logoutOrExpiredScopeClearsAiRowsButKeepsDeviceRows() = runTest {
        val session = FakeSession(scopeA)
        val device = FakeSource(
            TaskSourceId.ReplayDownloads,
            rowsFor = { _, _ -> listOf(row(TaskOwner.Device, TaskKind.ReplayDownload, "device-1")) },
        )
        val ai = FakeSource(
            TaskSourceId.AiTasks,
            rowsFor = { owner, _ ->
                if (owner is TaskOwner.Ai) listOf(row(owner, TaskKind.AiCloudAnalysis, "analysis")) else emptyList()
            },
        )
        val model = TaskCenterReadModel(session, listOf(device), listOf(ai))
        val snapshots = mutableListOf<TaskCenterSnapshot>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            model.observe().collect { snapshots += it }
        }
        assertTrue(snapshots.last().rows.any { it.key.owner is TaskOwner.Ai })

        session.scope.value = null
        testScheduler.runCurrent()
        val loggedOut = snapshots.last()
        assertEquals(null, loggedOut.aiScope)
        assertFalse(loggedOut.rows.any { it.key.owner is TaskOwner.Ai })
        assertTrue(loggedOut.rows.any { it.key.owner == TaskOwner.Device })
        job.cancel()
    }

    @Test
    fun multipleConcurrentObserversDoNotInvalidateEachOther() = runTest {
        val session = FakeSession(scopeA)
        val device = FakeSource(
            TaskSourceId.ReplayDownloads,
            rowsFor = { _, gen -> listOf(row(TaskOwner.Device, TaskKind.ReplayDownload, "device-$gen")) },
        )
        val model = TaskCenterReadModel(session, listOf(device), emptyList())
        val first = mutableListOf<TaskCenterSnapshot>()
        val second = mutableListOf<TaskCenterSnapshot>()
        val job1 = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            model.observe().collect { first += it }
        }
        testScheduler.runCurrent()
        val firstReady = first.last { !it.loading }
        assertTrue(firstReady.rows.isNotEmpty())

        val job2 = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            model.observe().collect { second += it }
        }
        testScheduler.runCurrent()
        val secondReady = second.last { !it.loading }
        assertTrue(secondReady.rows.isNotEmpty())
        assertFalse("第二个订阅不得使第一个订阅失效", first.last().loading)
        assertTrue(first.last().rows.isNotEmpty())
        // 第二个订阅加入后第一个订阅仍持续收到可用结果，不被全局代次判定失效。
        device.updates.emit(
            TaskSourceSlice(
                TaskSourceId.ReplayDownloads,
                TaskOwner.Device,
                generation = firstReady.generation,
                rows = listOf(row(TaskOwner.Device, TaskKind.ReplayDownload, "device-updated")),
            ),
        )
        testScheduler.runCurrent()
        assertTrue(first.any { it.rows.any { row -> row.key.sourceId == "device-updated" } })
        job1.cancel()
        job2.cancel()
    }

    @Test
    fun sourceFailureAndOfflineAreExposedWithoutHidingOtherSources() = runTest {
        val session = FakeSession(scopeA)
        val broken = FakeSource(
            TaskSourceId.AiTasks,
            rowsFor = { _, _ -> emptyList() },
            failures = listOf(TaskSourceFailure(TaskSourceId.AiTasks, "corrupt", "记录损坏")),
            offline = true,
        )
        val replay = FakeSource(
            TaskSourceId.ReplayDownloads,
            rowsFor = { _, _ -> listOf(row(TaskOwner.Device, TaskKind.ReplayDownload, "replay")) },
        )
        val model = TaskCenterReadModel(session, listOf(replay), listOf(broken))
        val snapshot = model.observe().let { flow ->
            var result: TaskCenterSnapshot? = null
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                flow.collect { if (!it.loading) result = it }
            }
            testScheduler.runCurrent()
            job.cancel()
            requireNotNull(result)
        }
        assertEquals(1, snapshot.rows.size)
        assertEquals("replay", snapshot.rows.single().key.sourceId)
        assertEquals(listOf(TaskSourceFailure(TaskSourceId.AiTasks, "corrupt", "记录损坏")), snapshot.sourceErrors)
        assertTrue(snapshot.offline)
    }
}
