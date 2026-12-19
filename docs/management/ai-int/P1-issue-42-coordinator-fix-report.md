# Issue #42 上传协调器 P1 修复与回归报告（2026-12-19）

## 1. 基线与结论

| 项 | 值 |
|---|---|
| Android 仓库 | `billjyc/pocket48-lrc-to-mp4-converter` |
| 基线 main | `cf213a100ff70e4f440ca8aa620ea798434556ee` |
| 本轮分支 / 测试提交 | `fix/ai-int-p1-coordinator` @ `2e5b36c89aaae1b74fabdbaf10e384232415fd61` |
| 生产代码是否修改 | 否（审计确认 main 已包含 #42 历史修复；本轮不重复开发） |
| 结论 | **PASS WITH NOTES**：并发/幂等/账号隔离/未知创建恢复的源码主路径与新增确定性测试通过；真实设备+真实上传付费链路仍未执行 |

## 2. 问题原因与 main 现状审计

Issue #42 历史缺陷：
1. submit/resume 先 list 再独立生成 taskId/保存/启动，并发请求可生成不同 taskId/幂等键；
2. `states`/`observe(taskId)` 未按账号隔离，账号切换可观察到旧账号任务；
3. 创建结果未知时恢复端到端失效（重新提取/覆盖音频、422/409/forceNew 绕过未知保护、取消后删除快照等）。

对照当前 main 审计结论（未重复修改生产代码）：
- `AiAudioUploadCoordinator.submit/resume/cancel/restore` 已由 `taskMutex` 串行化“查找→保存→启动”，`launchTask` 以 `TaskKey(scope, taskId)` + `activeJobs` 去重；损坏/不可读任务记录 fail-closed（`local_io`），不盲目创建新任务。
- 公开 `states`/`flows` 随会话 scope 变化同步清空；`publish` 校验 scope；`cancel`/`resume`/`assetIdFor` 均按当前 scope 读取存储；旧任务迟到结果只写入原账号持久记录。
- 已 verified 记录跳过重新提取；创建前持久化冻结的 `createRequestSnapshot`；`createAttempted` + `createOutcomeUnknown` 先落库再发送；结果未知或同键重试遇 422/409 等保持 `NeedsVerification`，`forceNew` 无法绕过；已知 `jobId` 优先完成，不重新提取或创建。
- `DefaultAiRepository`/`AiOperationRecorder` 幂等键按 `server+account+operationKey` 记录，请求快照/键跨进程持久化，不确定失败禁止自动生成新键。

## 3. 本轮修改文件

| 仓库 | 文件 | 说明 |
|---|---|---|
| Android | `app/src/test/java/com/pockt48/lrc_to_cc_video/data/ai/upload/AiAudioUploadCoordinatorTest.kt` | 新增 4 个确定性并发/隔离/响应丢失/恢复竞态测试 |
| Android | `docs/management/ai-int/P1-issue-42-coordinator-fix-report.md`、`P1-issue-44-paid-gate-fix-report.md`、`P1-issue-51-worker-queue-fix-report.md`、`P1-joint-regression-report.md`、`evidence/P1-closeout/` | 报告与证据 |

## 4. 状态转换（修改前后）

协调器主状态机（当前实现，本轮由测试断言）：

```text
submit(同请求)
  ├─ 已有 active 任务 → Started(同一 taskId/state)，不重复提取/上传/创建
  ├─ 已有未决创建(NeedsVerification/Interrupted) → 同请求返回原 taskId；forceNew 也不新建
  ├─ 已有默认可复用记录 → Started(原 taskId)
  └─ 无记录 → Extracting → Extracted → Declaring → Uploading → Verified
        → CreatingJob(prepared: createAttempted=true, createOutcomeUnknown=true)
            ├─ 明确成功 → Completed(jobId)
            ├─ 明确且可判定未受理失败 → Failed(retryable 由服务端)
            └─ 超时/网络/断连/5xx/422-on-retry/取消 → NeedsVerification/Interrupted
                  └─ 用户 resume（同 taskId、同 createOperationId、同请求快照）→ 同键核验/恢复
```

| 场景 | 修改前（历史缺陷） | 当前实现（本轮测试验证） |
|---|---|---|
| 5 路并发相同请求 | 可能多 taskId/多 worker/多创建键 | 1 个 taskId、1 次提取、1 次 declare/OSS/创建，所有调用返回同一 taskId |
| 同请求不同账号 | 状态/记录可能串号 | demo/bob 各自独立 taskId、存储与幂等键；旧账号状态立即不可见，不能 cancel/resume 旧任务 |
| 服务端已创建但响应丢失 | 可能新建任务/新键重复计费 | 首次超时保存 NeedsVerification；resume 使用相同 key+相同 request 恢复同一 `job_server_1`；服务端只有 1 个逻辑任务 |
| 恢复进行中再次 submit/resume | 可能并发启动第二个 worker 或新键 | 仍返回原 taskId；只存在同一键的 2 次请求（首次超时+恢复核验），无第二提取/上传/创建 |

## 5. 实际测试命令与结果

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest --tests "com.pockt48.lrc_to_cc_video.data.ai.upload.AiAudioUploadCoordinatorTest" --console=plain` | BUILD SUCCESSFUL；协调器 **34 tests / 0 failed**（新增 4 个均通过） |
| `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL（3m36s）；全量 JVM **796 tests（108 类）/ 0 failures / 0 skipped**；Lint **0 errors, 120 warnings, 1 hint** |
| `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreenTest` | **BUILD SUCCESSFUL**（HUAWEI NOH-AN00 / Android 12）：**23 tests / 0 failed / 0 errors / 0 skipped**（1m） |

新增测试：
- `multipleConcurrentSameRequestSubmitsCreateOnlyOneTaskAndOperation`
- `sameRequestForDifferentAccountCreatesIsolatedTaskAndIdempotencyKey`
- `serverCreatedJobWithLostResponseRecoversSameJobUsingSameKey`
- `submitWhileResumeInFlightReusesSameTaskAndOperationKey`

确定性：并发测试通过 gate 控制 store list/save 与 API 响应，不使用延迟重试掩盖竞态；由 `StandardTestDispatcher` 显式推进。

失败测试：无。Compose 设备回归在设备重新连接后已补跑通过（NOH-AN00，23/23；见 `evidence/P1-closeout/android-compose-device.log` 与 `test-summary.txt`）。

## 6. 日志安全与费用风险

- 本轮无新增 Android 生产日志；测试中不打印 Token/签名/密钥。现有 `Log.w` 只记录异常类型/消息，不含凭据。Backend 侧 #51 定向修正新增结构化 `ProviderRequestNotSentError`，仅含通用消息，不输出 URL/密钥/供应商正文（见 P1-issue-51 报告）。
- 测试全部使用 `ScriptedAiMobileApi`/Fake OSS/内存存储，**无真实网络、无真实 ASR/LLM/OSS 调用，费用 CNY 0.00**。
- 未知创建结果保持 `NeedsVerification`/fail-closed，不自动重投；真实环境仍存在需用户恢复或人工核验的场景，但不会自动重复计费。

## 7. 尚未解决的问题

- Issue #42 按历次评论仍需真实设备 + 真实上传/付费门禁证据；本轮未代替该门禁，未关闭 Issue。
- OSS 测试凭据最小权限（#50）已按所有者风险接受决定关闭，但技术最小权限仍为 FAIL/NOT VERIFIED，不构成最小权限 PASS；正式部署前仍建议整改。
- Compose 设备回归已在 NOH-AN00 补跑通过（`AiWorkspaceScreenTest` 23/23）；真实设备+真实 OSS 付费链路仍未执行。
