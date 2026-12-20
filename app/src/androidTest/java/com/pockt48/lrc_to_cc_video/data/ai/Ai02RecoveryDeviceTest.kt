package com.pockt48.lrc_to_cc_video.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith

/**
 * AI-02 任务 E：进程被系统终止 / 设备重启后的冷启动恢复（生产 DefaultAiRepository + 真实文件存储）。
 *
 * 通过 adb 分两阶段执行（普通 connectedDebugAndroidTest 自动跳过）：
 * 1) -e ai02RecoveryPhase 1：在线同步完成结果写入真实文件后终止应用进程；
 * 2) （可插入设备重启）-e ai02RecoveryPhase 2：全新进程离线恢复会话与缓存，校验版本/内容与零付费调用。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class Ai02RecoveryDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val args get() = InstrumentationRegistry.getArguments()
    private val root get() = File(context.filesDir, "ai02-recovery-fixed")
    private val handoff get() = File(context.filesDir, "ai02-recovery-handoff.json")

    private fun <T> AiCallResult<T>.value(): T = when (this) {
        is AiCallResult.Success -> value
        is AiCallResult.Failure -> error("期望成功，实际失败：$failure")
    }

    @Test
    fun phase1SeedCompletedCacheAndKillProcess(): Unit = runBlocking {
        Assume.assumeTrue("仅在显式指定 ai02RecoveryPhase=1 时执行", args.getString("ai02RecoveryPhase") == "1")
        val examples = loadDeviceAiExamples(context)
        val server = requireNotNull(AiServiceAddress.parse("https://device.test"))
        val now = 1_800_000_000_000L
        root.deleteRecursively()
        val files = Ai02RepositoryFiles.create(root)
        val api = DeviceScriptedAiMobileApi(examples, now = { now }).apply {
            jobOwner["job_demo"] = "alice"
            statusByJob["job_demo"] = examples.statusV2
            resultByJob["job_demo"] = examples.resultV2
        }
        val repository = files.repository(api, now = { now })
        repository.login(server, "alice", "secret").value()
        val snapshot = repository.syncJob("job_demo").value()
        assertEquals(AiJobState.Completed, snapshot.status.status)
        assertEquals("回应观众", snapshot.result?.highlights?.single()?.title)
        handoff.writeText(
            JSONObject().apply {
                put("jobId", "job_demo")
                put("account", "alice")
                put("server", server.baseUrl)
                put("resultVersion", snapshot.resultVersion)
            }.toString(),
        )
        println("AI02_RECOVERY_PHASE1_READY job=${snapshot.jobId} version=${snapshot.resultVersion}")
        android.os.Process.killProcess(android.os.Process.myPid())
        Thread.sleep(5_000)
        error("进程未被杀死，无法完成强杀恢复测试")
    }

    @Test
    fun phase2RestoreCachedResultOfflineAfterKillOrReboot(): Unit = runBlocking {
        Assume.assumeTrue("仅在显式指定 ai02RecoveryPhase=2 时执行", args.getString("ai02RecoveryPhase") == "2")
        assertTrue("缺少阶段 1 交接文件，请先执行 ai02RecoveryPhase=1", handoff.isFile)
        assertTrue("阶段 1 缓存目录应持久化在设备存储", root.isDirectory)
        val handoffData = JSONObject(handoff.readText())
        val jobId = handoffData.getString("jobId")
        val account = handoffData.getString("account")
        val server = requireNotNull(AiServiceAddress.parse(handoffData.getString("server")))
        val expectedVersion = handoffData.getLong("resultVersion")
        val examples = loadDeviceAiExamples(context)
        val now = 1_800_000_000_000L
        val evidence = File(context.getExternalFilesDir(null), "ai02-acceptance/recovery").apply { mkdirs() }
        val api = DeviceScriptedAiMobileApi(examples, now = { now }).apply {
            offline = true
            jobOwner[jobId] = account
            statusByJob[jobId] = examples.statusV2
            resultByJob[jobId] = examples.resultV2
        }
        val files = Ai02RepositoryFiles.create(root)
        val repository = files.repository(api, now = { now })
        try {
            repository.restoreSession()
            val session = repository.session.value as? AiSessionState.Active
                ?: error("冷启动应恢复账号会话：${repository.session.value}")
            assertEquals(account, session.scope.account)
            assertEquals(server, session.scope.server)
            assertFalse("断网时能力门禁保持关闭", repository.capabilities.value.gate.canAnalyze)
            val cached = repository.jobSnapshot(jobId)
            assertNotNull("冷启动离线应读取已缓存完整结果", cached)
            assertEquals(expectedVersion, cached!!.resultVersion)
            assertEquals(AiJobState.Completed, cached.status.status)
            assertEquals("回应观众", cached.result?.highlights?.single()?.title)
            assertEquals("主播与观众互动。", cached.result?.summary?.overview)
            assertEquals(1, cached.result?.summary?.chapters?.size)

            val sync = repository.syncJob(jobId)
            assertTrue("断网同步应失败", sync is AiCallResult.Failure)
            assertEquals("断网同步失败后缓存保持完整", "回应观众", repository.jobSnapshot(jobId)?.result?.highlights?.single()?.title)
            assertEquals(0, api.createCalls)
            assertEquals(0, api.retryCalls)
            assertEquals(0, api.reanalyzeCalls)
            assertEquals(0, api.cancelCalls)
            File(evidence, "recovery-metadata.txt").writeText(
                "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                    "jobId=$jobId account=$account resultVersion=${cached.resultVersion} status=${cached.status.status} " +
                    "highlights=${cached.result?.highlights?.size} chapters=${cached.result?.summary?.chapters?.size} " +
                    "offlineSyncFailure=true create=${api.createCalls} retry=${api.retryCalls} reanalyze=${api.reanalyzeCalls}",
            )
        } finally {
            root.deleteRecursively()
            handoff.delete()
        }
    }
}
