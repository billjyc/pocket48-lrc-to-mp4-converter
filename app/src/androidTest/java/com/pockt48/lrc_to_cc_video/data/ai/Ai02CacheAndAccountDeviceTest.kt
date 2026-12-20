package com.pockt48.lrc_to_cc_video.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.ai.store.key
import com.pockt48.lrc_to_cc_video.data.ai.store.sha256Hex
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * AI-02 真机验收（任务 A / C / E 的持久化层）：
 * 生产 `DefaultAiRepository` + 真实文件快照/幂等日志/加密凭据存储 + 脚本化网络边界。
 * 不访问真实服务、不产生模型费用。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class Ai02CacheAndAccountDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val examples = loadDeviceAiExamples(context)
    private val server = requireNotNull(AiServiceAddress.parse("https://device.test"))
    private val aliceScope = AiAccountScope.of(server, "alice")
    private val now = 1_800_000_000_000L

    private fun <T> AiCallResult<T>.value(): T = when (this) {
        is AiCallResult.Success -> value
        is AiCallResult.Failure -> error("期望成功，实际失败：$failure")
    }

    private fun scripted(): DeviceScriptedAiMobileApi = DeviceScriptedAiMobileApi(examples, now = { now }).apply {
        jobOwner["job_demo"] = "alice"
        statusByJob["job_demo"] = examples.statusV2
        resultByJob["job_demo"] = examples.resultV2
    }

    private fun snapshotFile(files: Ai02RepositoryFiles, scope: AiAccountScope, jobId: String): File =
        File(File(files.snapshotsRoot, sha256Hex(scope.key())), "${sha256Hex(jobId)}.json")

    private fun evidence(case: String): File =
        File(context.getExternalFilesDir(null), "ai02-acceptance/$case").apply { mkdirs() }

    @Test
    fun completedResultIsCachedReadableOfflineAndRefetchedAfterCacheClear() = runBlocking {
        val root = File(context.filesDir, "ai02-cache-${UUID.randomUUID()}")
        val files = Ai02RepositoryFiles.create(root)
        val evidence = evidence("cache-offline")
        val log = StringBuilder()
        try {
            val api1 = scripted()
            val repo1 = files.repository(api1, now = { now })
            val active = repo1.login(server, "alice", "secret").value()
            assertEquals(aliceScope, active.scope)
            assertTrue(repo1.capabilities.value.gate.canAnalyze)
            val synced = repo1.syncJob("job_demo").value()
            assertEquals(AiJobState.Completed, synced.status.status)
            assertEquals(2L, synced.resultVersion)
            assertEquals("主播与观众互动。", synced.result?.summary?.overview)
            assertEquals(1, synced.result?.summary?.chapters?.size)
            assertEquals("回应观众", synced.result?.highlights?.single()?.title)
            val snapshotPath = snapshotFile(files, aliceScope, "job_demo")
            assertTrue("缓存快照应写入真实文件：$snapshotPath", snapshotPath.isFile)
            assertEquals(1, api1.statusCalls)
            assertEquals(1, api1.resultCalls)
            log.appendLine("onlineSync: statusCalls=${api1.statusCalls} resultCalls=${api1.resultCalls} file=${snapshotPath.name}")

            // 第二个任务缓存相互独立。
            api1.jobOwner["job_other"] = "alice"
            api1.statusByJob["job_other"] = examples.statusV2.copy(jobId = "job_other")
            api1.resultByJob["job_other"] = examples.resultV2.copy(
                jobId = "job_other",
                summary = examples.resultV2.summary.copy(overview = "第二个任务总结"),
            )
            val other = repo1.syncJob("job_other").value()
            assertEquals("第二个任务总结", other.result?.summary?.overview)
            assertEquals("主播与观众互动。", repo1.jobSnapshot("job_demo")?.result?.summary?.overview)
            assertEquals("第二个任务总结", repo1.jobSnapshot("job_other")?.result?.summary?.overview)
            assertNull("不存在的任务不得读到任何缓存", repo1.jobSnapshot("job_unknown"))

            // 冷启动 + 断网：新的 Repository 实例只从真实文件恢复会话与缓存。
            val api2 = scripted().apply { offline = true }
            val repo2 = files.repository(api2, now = { now })
            repo2.restoreSession()
            val restoredSession = repo2.session.value as? AiSessionState.Active
                ?: error("离线冷启动应恢复同账号会话：${repo2.session.value}")
            assertEquals(aliceScope, restoredSession.scope)
            assertTrue("断网刷新能力失败后应关闭新建/重排门禁", !repo2.capabilities.value.gate.canAnalyze)
            val cached = repo2.jobSnapshot("job_demo")
            assertNotNull("离线冷启动应读取已缓存完整结果", cached)
            assertEquals("主播与观众互动。", cached!!.result?.summary?.overview)
            assertEquals(1, cached.result?.summary?.chapters?.size)
            assertEquals("回应观众", cached.result?.highlights?.single()?.title)
            assertEquals(2L, cached.resultVersion)
            val syncOffline = repo2.syncJob("job_demo")
            assertTrue("断网同步应失败", syncOffline is AiCallResult.Failure)
            assertTrue((syncOffline as AiCallResult.Failure).failure is com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.Network)
            assertEquals("断网同步失败不得清空已有缓存", "回应观众", repo2.jobSnapshot("job_demo")?.result?.highlights?.single()?.title)
            assertEquals("读取缓存/同步失败不得隐式创建任务", 0, api2.createCalls)
            assertEquals("读取缓存/同步失败不得隐式重试高光", 0, api2.retryCalls)
            assertEquals("读取缓存/同步失败不得隐式发起重新推荐", 0, api2.reanalyzeCalls)
            assertEquals("读取缓存不得触发取消任务", 0, api2.cancelCalls)
            log.appendLine("offlineColdStart: statusCalls=${api2.statusCalls} resultCalls=${api2.resultCalls} create=${api2.createCalls} retry=${api2.retryCalls} reanalyze=${api2.reanalyzeCalls}")

            // 缓存版本变化/不兼容：按缓存失效处理，不展示半截数据。
            val original = snapshotPath.readText(Charsets.UTF_8)
            assertTrue(original.contains("\"snapshot_version\":1"))
            snapshotPath.writeText(original.replace("\"snapshot_version\":1", "\"snapshot_version\":999"))
            val repo3 = files.repository(scripted().apply { offline = true }, now = { now }).also { it.restoreSession() }
            assertNull("不支持的快照版本必须视为缓存失效", repo3.jobSnapshot("job_demo"))
            snapshotPath.writeText("{broken-json")
            val repo4 = files.repository(scripted().apply { offline = true }, now = { now }).also { it.restoreSession() }
            assertNull("损坏快照必须按缓存缺失处理", repo4.jobSnapshot("job_demo"))

            // 清除缓存后在线重新获取结果并重新写入缓存。
            files.snapshotsRoot.deleteRecursively()
            val api5 = scripted()
            val repo5 = files.repository(api5, now = { now })
            repo5.restoreSession()
            assertNull("清除缓存后不得读到旧结果", repo5.jobSnapshot("job_demo"))
            val refetched = repo5.syncJob("job_demo").value()
            assertEquals("回应观众", refetched.result?.highlights?.single()?.title)
            assertEquals("主播与观众互动。", repo5.jobSnapshot("job_demo")?.result?.summary?.overview)
            assertTrue("重新获取后应重建真实缓存文件", snapshotPath.isFile)
            log.appendLine("afterClearRefetch: statusCalls=${api5.statusCalls} resultCalls=${api5.resultCalls} file=${snapshotPath.isFile}")
            File(evidence, "cache-offline.txt").writeText(
                "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n$log",
            )
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun newerVersionWinsAndStaleResponseDoesNotDowngradeCache() = runBlocking {
        val root = File(context.filesDir, "ai02-version-${UUID.randomUUID()}")
        val files = Ai02RepositoryFiles.create(root)
        val evidence = evidence("cache-version")
        try {
            val api = DeviceScriptedAiMobileApi(examples, now = { now }).apply {
                jobOwner["job_demo"] = "alice"
                // 第一轮：v1 partial_failed（仅总结）。
                statusByJob["job_demo"] = examples.status
                resultByJob["job_demo"] = examples.result
            }
            val repo = files.repository(api, now = { now })
            repo.login(server, "alice", "secret").value()
            val first = repo.syncJob("job_demo").value()
            assertEquals(AiJobState.PartialFailed, first.status.status)
            assertEquals(1L, first.resultVersion)
            assertTrue(first.result?.highlights.isNullOrEmpty())
            assertEquals("主播与观众互动。", first.result?.summary?.overview)

            // 服务端升到 v2：completed + 高光。
            api.statusByJob["job_demo"] = examples.statusV2
            api.resultByJob["job_demo"] = examples.resultV2
            val second = repo.syncJob("job_demo").value()
            assertEquals(AiJobState.Completed, second.status.status)
            assertEquals(2L, second.resultVersion)
            assertEquals("回应观众", second.result?.highlights?.single()?.title)

            // 迟到的旧版本响应不得把缓存降级回 v1/partial_failed。
            api.statusByJob["job_demo"] = examples.status
            api.resultByJob["job_demo"] = examples.result
            val stale = repo.syncJob("job_demo")
            assertTrue("旧响应按 Stale 返回当前可信快照", stale is AiCallResult.Success)
            val staleSnapshot = (stale as AiCallResult.Success).value
            assertEquals(2L, staleSnapshot.resultVersion)
            assertEquals(AiJobState.Completed, staleSnapshot.status.status)
            assertEquals("回应观众", staleSnapshot.result?.highlights?.single()?.title)

            // 冷启动断网读取到的仍是 v2，不被旧响应覆盖。
            val offline = files.repository(scripted().apply { offline = true }, now = { now }).also { it.restoreSession() }
            val cached = checkNotNull(offline.jobSnapshot("job_demo"))
            assertEquals(2L, cached.resultVersion)
            assertEquals(AiJobState.Completed, cached.status.status)
            assertEquals("回应观众", cached.result?.highlights?.single()?.title)
            File(evidence, "cache-version.txt").writeText(
                "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                    "v1=partial_failed resultVersion=1\n" +
                    "v2=completed resultVersion=2 highlights=${second.result?.highlights?.size}\n" +
                    "staleResponseKept=resultVersion=${staleSnapshot.resultVersion} status=${staleSnapshot.status.status}",
            )
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun networkRecoveryAfterServerCompletionFetchesFinalResultWithoutDuplicatePaidCalls() = runBlocking {
        val root = File(context.filesDir, "ai02-network-recovery-${UUID.randomUUID()}")
        val files = Ai02RepositoryFiles.create(root)
        val evidence = evidence("network-recovery")
        try {
            // 客户端最后已知 v1 partial_failed。
            val api1 = DeviceScriptedAiMobileApi(examples, now = { now }).apply {
                jobOwner["job_demo"] = "alice"
                statusByJob["job_demo"] = examples.status
                resultByJob["job_demo"] = examples.result
            }
            val repo1 = files.repository(api1, now = { now })
            repo1.login(server, "alice", "secret").value()
            assertEquals(1L, repo1.syncJob("job_demo").value().resultVersion)

            // 断网/进程重启：只读旧缓存，不得推进状态或调用付费接口。
            val api2 = DeviceScriptedAiMobileApi(examples, now = { now }).apply {
                offline = true
                jobOwner["job_demo"] = "alice"
                statusByJob["job_demo"] = examples.statusV2
                resultByJob["job_demo"] = examples.resultV2
            }
            val repo2 = files.repository(api2, now = { now })
            repo2.restoreSession()
            assertEquals(1L, repo2.jobSnapshot("job_demo")?.resultVersion)
            assertTrue(repo2.syncJob("job_demo") is AiCallResult.Failure)
            assertEquals("断网恢复失败不得改变缓存版本", 1L, repo2.jobSnapshot("job_demo")?.resultVersion)

            // 网络恢复：服务端任务已在客户端离线期间完成到 v2，同步只读获取终态与结果。
            api2.offline = false
            val recovered = repo2.syncJob("job_demo").value()
            assertEquals(AiJobState.Completed, recovered.status.status)
            assertEquals(2L, recovered.resultVersion)
            assertEquals("回应观众", recovered.result?.highlights?.single()?.title)
            assertEquals(0, api2.createCalls)
            assertEquals(0, api2.retryCalls)
            assertEquals(0, api2.cancelCalls)
            assertEquals(0, api2.reanalyzeCalls)
            // 再次冷启动断网仍能读到 v2 结果。
            val api3 = DeviceScriptedAiMobileApi(examples, now = { now }).apply { offline = true }
            val repo3 = files.repository(api3, now = { now }).also { it.restoreSession() }
            val cached = checkNotNull(repo3.jobSnapshot("job_demo"))
            assertEquals(2L, cached.resultVersion)
            assertEquals(AiJobState.Completed, cached.status.status)
            assertEquals("回应观众", cached.result?.highlights?.single()?.title)
            File(evidence, "network-recovery.txt").writeText(
                "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                    "before=v1 partial_failed offlineKeptV1=true afterSync=v2 completed highlight=${recovered.result?.highlights?.size} " +
                    "create=${api2.createCalls} retry=${api2.retryCalls} cancel=${api2.cancelCalls} reanalyze=${api2.reanalyzeCalls}",
            )
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun persistentAccountsAreIsolatedAndReloginRestoresOwnCache() = runBlocking {
        val root = File(context.filesDir, "ai02-accounts-${UUID.randomUUID()}")
        val files = Ai02RepositoryFiles.create(root)
        val evidence = evidence("account-isolation")
        try {
            val api = scripted().apply {
                jobOwner["job_bob"] = "bob"
                statusByJob["job_bob"] = examples.statusV2.copy(jobId = "job_bob")
                resultByJob["job_bob"] = examples.resultV2.copy(
                    jobId = "job_bob",
                    summary = examples.resultV2.summary.copy(overview = "Bob 自己的任务"),
                )
            }
            val repo = files.repository(api, now = { now })

            // 账号 A 登录并同步结果。
            assertEquals(aliceScope, repo.login(server, "alice", "secret").value().scope)
            assertEquals("主播与观众互动。", repo.syncJob("job_demo").value().result?.summary?.overview)
            assertNotNull(repo.jobSnapshot("job_demo"))
            repo.logout().value()
            assertEquals(AiSessionState.LoggedOut, repo.session.value)
            assertNull("退出后不得读取旧账号缓存", repo.jobSnapshot("job_demo"))

            // 账号 B 登录：看不到 A 的任务与缓存，同步被服务端 404 拒绝。
            val bobScope = AiAccountScope.of(server, "bob")
            assertEquals(bobScope, repo.login(server, "bob", "secret").value().scope)
            assertNull("账号 B 不得读到 A 的任务缓存", repo.jobSnapshot("job_demo"))
            val bibRead = repo.syncJob("job_demo")
            assertTrue("账号 B 同步 A 的任务应失败", bibRead is AiCallResult.Failure)
            assertEquals(404, ((bibRead as AiCallResult.Failure).failure as com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure.Api).status)
            assertNull(repo.jobSnapshot("job_demo"))
            assertNotNull(repo.syncJob("job_bob").value().result)
            assertEquals("Bob 自己的任务", repo.jobSnapshot("job_bob")?.result?.summary?.overview)
            assertEquals("账号 B 仍不得读取 A 缓存", null, repo.jobSnapshot("job_demo"))

            val aliceDir = File(files.snapshotsRoot, sha256Hex(aliceScope.key()))
            val bobDir = File(files.snapshotsRoot, sha256Hex(bobScope.key()))
            assertTrue("不同账号应使用各自独立的缓存目录", aliceDir.isDirectory && bobDir.isDirectory)
            assertTrue(aliceDir.listFiles()!!.none { it.name == "${sha256Hex("job_bob")}.json" })
            assertTrue(bobDir.listFiles()!!.none { it.name == "${sha256Hex("job_demo")}.json" })

            // 重新登录 A：恢复 A 自己的缓存；B 的缓存不可见。
            repo.logout().value()
            assertEquals(aliceScope, repo.login(server, "alice", "secret").value().scope)
            assertNull(repo.jobSnapshot("job_bob"))
            val restoredA = repo.jobSnapshot("job_demo")
            assertNotNull("重新登录 A 后应恢复 A 自己的缓存", restoredA)
            assertEquals("回应观众", restoredA!!.result?.highlights?.single()?.title)
            assertTrue(repo.syncJob("job_demo") is AiCallResult.Success)
            File(evidence, "account-isolation.txt").writeText(
                "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                    "aliceDirFiles=${aliceDir.listFiles()?.map { it.name }}\n" +
                    "bobDirFiles=${bobDir.listFiles()?.map { it.name }}\n" +
                    "bobReadAlice=null bobSyncAlice=404 reloginAliceRestored=${restoredA.result?.highlights?.size}",
            )
        } finally {
            root.deleteRecursively()
        }
    }
}
