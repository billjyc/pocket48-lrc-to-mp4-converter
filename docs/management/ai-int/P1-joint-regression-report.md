# AI-INT 第一轮 P1 联合回归报告（2026-12-19）

关联 Issue：#42、#44、#51、#46。

结论：**PASS WITH NOTES**。联合回归在隔离环境 + Mock OSS/ASR/LLM + Fake Android 数据下通过；Android Compose 设备回归已在 HUAWEI NOH-AN00 补跑通过（23/23）；**未执行真实云调用**。

## 1. 基线与提交

| 仓库 | 基线 main | 本轮提交 / 合并状态 |
|---|---|---|
| Android | `cf213a100ff70e4f440ca8aa620ea798434556ee` | `fix/ai-int-p1-coordinator` @ `2e5b36c89aaae1b74fabdbaf10e384232415fd61`（测试）+ `eade4f1`（设备/报告）；PR #78 已合并至 main `15afad7773f75f55d701bbcd98c7e46ef4b73317`，CI success |
| Backend | `0049b2b43e6286cd37a0d2c608fd8780a1b4017d`（含 PR #5 #51 白名单修复） | `fix/ai-int-p1-worker` @ `3d2666b8573a419f2d4d82cacb767227ef3ca31d`（pre-send 分类 + 真实进程信号测试）；PR #6 已合并至 main `384239586d8d16b1a26d5c1121b85fb704fdb715`，CI success |

## 2. 联合回归流程映射（15 步）

| # | 流程步骤 | 验证用例/证据 | 结果 |
|---|---|---|---|
| 1 | 用户登录 | Backend `test_p1_joint_regression_...`（alice 登录）；Android 既有 ViewModel 登录/恢复测试 + 本轮协调器全流程 | PASS |
| 2 | 查询 Capability | Backend 联合测试 `GET capabilities 200`；Android `DisabledAiBackendTest`、协调器 `canUpload/canAnalyze` 门禁与 `AiWorkspaceViewModelTest.disabledCapabilitiesBlockAnalysisWithoutCreatingTask` | PASS |
| 3 | 提取本地音频 | Android `AiAudioUploadCoordinatorTest.fullFlowExtractsHashesUploadsVerifiesAndCreatesJobWithProgress` 及新增并发用例（真实提取器为 Fake，验证调用次数） | PASS |
| 4 | 上传 OSS | Android Fake OSS 直传 + Backend Mock Store declare/complete；真实 OSS 证据见既有 G2 报告（非本轮云调用） | PASS（Mock） |
| 5 | 创建分析任务 | Backend 联合测试创建 job A/B/C 返回 202；Android 协调器创建 1 次/请求，幂等键冻结快照 | PASS |
| 6 | 模拟客户端请求超时 | Android `serverCreatedJobWithLostResponseRecoversSameJobUsingSameKey`（服务端已创建但响应丢失）；Backend 联合测试同 Idempotency-Key 重放返回同一 job_id，DB job 数不增加 | PASS |
| 7 | 恢复原任务 | Android resume 使用同一 taskId、同一 `create-job:<taskId>` 键和同一请求快照恢复 `job_server_1`；Backend 同键重放原任务 | PASS |
| 8 | 模拟 ASR 403 | Backend 联合测试 Mock ASR 返回 `403 AllocationQuota.FreeTierOnly`；`test_definite_asr_refusal_fails_job_and_next_queued_job_runs`；另有独立 DNS/ConnectTimeout → `rejected:not_sent` 明确失败测试与分类矩阵 | PASS |
| 9 | 任务进入正确失败状态 | 任务 `failed`、`error.code=asr_submit_rejected`、`retryable=false`；阶段 `submit_state=failed`、`remote_id=NULL`、`error_code=rejected:403:AllocationQuota.FreeTierOnly`；预算 `settled(0)` | PASS |
| 10 | 后续任务继续执行 | 联合测试与 `test_definite_asr_refusal...` 中排队 job B 正常 `completed`；`/transcription` 提交总数等于任务数（不重投 A） | PASS |
| 11 | 模拟 Worker 重启 | 联合测试 stop/start；真实子进程 `test_worker_process_signal_during_asr_submit_recovers_unknown_without_resubmit[SIGTERM/SIGKILL]`（OS 信号 → 重启子进程）；进程内 `mobile_worker_cli.py` SIGTERM 测试 | PASS |
| 12 | UNKNOWN 任务不会重复提交 | 联合测试中 ASR `ReadTimeout` → `remote_outcome_unknown`/阶段 `unknown`；重启后 `/transcription` 仍 1 次；真实子进程 SIGTERM/SIGKILL 同样保持 1 次且预算 `reserved=0 / unknown=原预留`；`test_asr_unknown_submit_without_remote_id_survives_restart_without_resubmit` | PASS |
| 13 | 用户退出登录 | 联合测试 `POST auth/logout → 204`；Android `differentAccountTaskVisibilityAndLogoutAreIsolatedImmediately` 断言语义清除可见状态 | PASS |
| 14 | 切换另一个账号 | 联合测试以 bob 重新登录并查能力 200；Android 新增 `sameRequestForDifferentAccountCreatesIsolatedTaskAndIdempotencyKey` 验证独立 taskId/幂等键/存储 | PASS |
| 15 | 无法访问原账号任务 | 联合测试 bob 访问 alice 的 job A/B/C 状态与结果全部 404；Android 测试 bob 无法 observe/resume/cancel demo 任务 | PASS |

说明：第 6 步客户端超时由 Android 协调器测试（响应丢失）与 Backend 幂等重放测试共同证明；真实跨端网络抓包/真机未执行。

## 3. 执行命令与测试数量

| 范围 | 命令 | 结果 |
|---|---|---|
| Backend 联合回归 | `pytest -q tests/test_mobile.py::test_p1_joint_regression_isolation_idempotency_refusal_unknown_and_account_switch` | **1 passed**（1.97s） |
| Backend ASR/分类/核销子集 | `pytest -q tests/test_mobile.py -k "request_definitely_not_sent or uncertain_asr_outcomes or definite_asr_refusal or allowlisted_asr_refusals or manual_reconcile or reconcile_refuses or p1_joint_regression"` | **21 passed**，13.27s |
| Backend DashScope 分类矩阵 | `pytest -q tests/test_dashscope.py` | **9 passed**，1.08s |
| Backend Worker 进程内与真实进程信号 | `pytest -q tests/test_paid_call_safety.py -k "worker_process_signal_during_asr_submit or worker_graceful_stop_during_asr_submit or worker_killed_during_asr_submit"` | **4 passed**，5.41s（2 进程内 + 2 真实子进程 SIGTERM/SIGKILL） |
| Backend P1 定向 | `pytest -q tests/test_worker.py tests/test_mobile_worker_cli.py tests/test_mobile_asr.py tests/test_dashscope.py tests/test_logsafe.py tests/test_paid_call_safety.py tests/test_mobile_budget.py` | **98 passed**，27.27s |
| Backend 全量（`env -i`） | `pytest -q` | **765 passed, 4 skipped, 0 failed**，2 warnings |
| Android 协调器定向 | `./gradlew :app:testDebugUnitTest --tests "...AiAudioUploadCoordinatorTest"` | **34 tests / 0 failed** |
| Android 全量 JVM + 构建 + Lint | `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug` | **796 tests / 0 failed / 0 skipped**；Debug/AndroidTest APK 构建成功；Lint **0 errors, 120 warnings, 1 hint** |
| Android Compose 设备回归 | `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreenTest` | **BUILD SUCCESSFUL**（NOH-AN00 / Android 12）：**23 tests / 0 failed / 0 errors / 0 skipped**（1m） |

失败测试：无。4 条 Backend skipped 保持既有环境依赖状态，未跳过或削弱任何断言。

## 4. 隔离、日志安全与费用

- Backend：pytest `conftest.py` 强制临时隔离目录/数据库并保护生产 Web DB；本轮生产 DB SHA-256 前后均为 `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d`。
- Android：全部使用 `ScriptedAiMobileApi`、Fake OSS、内存/临时文件存储与 `StandardTestDispatcher` 确定性调度，无真实网络。
- 日志安全：Backend `test_logsafe.py` 通过（含在 89/754）；403 响应不包含供应商原文；新增测试不输出凭据/Token/签名/音频正文。
- 费用：真实 ASR/LLM/OSS 云调用 **0 次**，新增费用 **CNY 0.00**；未知结果均 fail-closed，未产生或模拟新的付费请求重试。

## 5. 失败测试与未验证事项

- 无失败测试（修前 `test_asr_unknown...` 一项因 DNS 分类修正需将模拟错误由 ConnectError 改为 ReadTimeout，已保持 UNKNOWN 断言）。
- Compose 真机回归（`AiWorkspaceScreenTest`，HUAWEI NOH-AN00 / Android 12）已在设备连接后补跑通过：23/23，0 失败；Android 侧未修改生产代码，796 项 JVM 测试与 23 项真机证据保留，PR #78 CI 已通过。
- Worker 真实子进程信号测试使用独立子进程执行真实 `worker_cli`，供应商由 `httpx.MockTransport` 模拟，不产生真实网络调用。
- 真实服务 + 真实 OSS/ASR/LLM 的付费链路不在本阶段授权范围；#50 已按所有者风险接受关闭（非最小权限技术 PASS，不重新开启）。
- Backend 4 条 skipped 原因未逐条展开（既有环境依赖）。

## 6. 是否具备进入下一阶段条件

- 三个 P1 的**代码与 Mock 回归**满足进入后续审阅的条件；PR 待 Review 且不自动合并。
- 若下一阶段定义为 G3/G4 真实付费分析：**仍不具备自动放行条件**，仍须遵守所有者授权、费用/预算与单任务门禁及真实链路验证；本阶段按要求不启动 G3/G4。

证据目录：`docs/management/ai-int/evidence/P1-closeout/`。
