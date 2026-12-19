# Issue #44 正式链路门禁与未知计费保护 P1 报告（2026-12-19）

## 1. 基线与结论

| 项 | 值 |
|---|---|
| Android 仓库 | `billjyc/pocket48-lrc-to-mp4-converter` |
| Android 基线 main | `cf213a100ff70e4f440ca8aa620ea798434556ee` |
| Android 分支 / 测试提交 | `fix/ai-int-p1-coordinator` @ `2e5b36c89aaae1b74fabdbaf10e384232415fd61`（Android 生产代码未修改；Compose 设备回归 23/23 通过）；PR #78 已合并至 main `15afad7773f75f55d701bbcd98c7e46ef4b73317` |
| Backend 仓库 | `billjyc/pocket48-summarizer` |
| Backend 基线 main | `0049b2b43e6286cd37a0d2c608fd8780a1b4017d`（已含 PR #5 人工核销白名单修复） |
| Backend 分支 / 最终提交 | `fix/ai-int-p1-worker` @ `3d2666b8573a419f2d4d82cacb767227ef3ca31d`（含测试提交 `25cd160` 与 pre-send ASR 分类修正）；PR #6 已合并至 main `384239586d8d16b1a26d5c1121b85fb704fdb715` |
| 结论 | **PASS WITH NOTES**：默认关闭门禁、同意/能力/上传/任务状态门禁、重复提交与未知计费保护源码与测试通过（含真实子进程 SIGTERM/SIGKILL 在途恢复）；本轮未执行真实付费链路 |

## 2. 问题原因与 main 现状审计

Issue #44 历史缺陷：
1. Release 正式 AI 链路默认未独立关闭；
2. 失败任务重试未按原 taskId 恢复（`submit` 代替 `resume`），进程重建缺少 pre-jobId 恢复；
3. 重新推荐未知计费结果缺少持久保护/跨重启保护，保护记录损坏或读取失败曾按缺失处理，解除条件曾不够严格。

当前 main 审计结论（未重复开发，仅补齐/执行回归测试）：
- `app/build.gradle.kts`：`AI_USE_FAKE` 仅 Debug=true；`AI_PRODUCTION_ENABLED` 默认 false，Release/aiInt 均由属性显式开启；aiInt 还要求精确 `AI_ALLOWED_HOST`。
- `AiModule`：`AiBackend.Disabled` 时注入 `DisabledAiRepository` / `DisabledAiAudioUploads`（不构造真实 HTTP/OSS 协调器）；`GatedAiMobileApi` 在门禁关闭时于 HTTP 层前拒绝全部远端调用。
- `AiWorkspaceViewModel`：确认分析要求 `consent.agreed`、`Active` 会话、`gate.canAnalyze`、素材可用；失败重试对已有 taskId 调用 `uploads.resume(taskId)`；恢复优先按 taskId/持久记录，不自动续跑付费任务。
- 重新推荐：提交前持久化 `AiReanalysisGuard(uncertain=true)`；记录损坏/不可读抛出 `AiReanalysisGuardUnreadableException` fail-closed；写入为临时文件+原子替换；仅 `AiReanalysisGuard.isResolvedBy` 同时满足同 job、终态、完整结果版本高于基线且等于服务端状态版本、`resultSyncPending=false` 时解除，并按 operationId 条件删除。
- 后端 `AiOperationRecorder`/预算账本：先预留再发送；不确定失败保留 uncertain 标记；未知结果冻结预留、不自动重试、不释放；`paid_call_safety` 断言每个逻辑调用键最多一次供应商请求。

## 3. 本轮修改文件

| 仓库 | 文件 | 说明 |
|---|---|---|
| Android | `app/src/test/java/com/pockt48/lrc_to_cc_video/data/ai/upload/AiAudioUploadCoordinatorTest.kt` | 补充响应丢失恢复、恢复中并发 submit/resume、多并发/跨账号覆盖（共享 #42 测试） |
| Backend | `tests/test_paid_call_safety.py` | 新增 Worker 优雅停止/强杀时 ASR 提交在途恢复测试（不重复调用供应商） |
| Backend | `tests/test_mobile.py` | 新增联合回归测试与 403 响应不泄露供应商 message 断言 |
| Android | `docs/management/ai-int/P1-*.md`、`evidence/P1-closeout/` | 报告与证据 |

本轮**未修改生产代码**：审计确认 main 已实现 #44 主路径修复；历史评论中保留 open 的原因为真实链路/设备/付费门禁未验收。

## 4. 状态转换（修改前后）

| 场景 | 历史问题 | 当前实现/本轮验证 |
|---|---|---|
| 正式能力关闭（Release 默认 / 无授权） | 可能构造真实 Repository 并触发真实网络 | `DisabledAiRepository`/`DisabledAiAudioUploads` 拒绝提交；`GatedAiMobileApi` 不调用 delegate；无任何 HTTP/OSS 调用 |
| 用户未同意/未登录/能力不足/素材未上传完成 | 可能提交付费分析 | ViewModel 同意+会话+capability 前置；Coordinator 再次校验 `canUpload/canAnalyze/highlights`；Create 前必须 `verified=true` 且携带声明音频 |
| 重复点击/并发相同请求 | 可能产生重复任务/付费 | 5 路并发与恢复中再提交均返回同一 taskId，同一幂等键，仅 1 次提取/上传/创建 |
| 创建超时/响应丢失 | 可能被标成明确失败或重试生成新任务 | 先持久化 `createOutcomeUnknown=true`；失败进入 `NeedsVerification`；恢复使用原 `create-job:<taskId>` 键和原请求快照；服务端只存在 1 个逻辑 job |
| 未知→同键 422/409→forceNew | 可能解除保护重复创建 | `priorOutcomeUnknown` 保持未知，forceNew 返回原任务，不新建 |
| 重新推荐未知计费 | 退出重进/重建可再次发起 | 保护记录先落库；不确定失败保持 `outcomeProtected`；仅在严格版本/终态/非 pending 核验后按 operationId 清除 |
| 进程重启/账号切换 | 自动恢复未知任务或跨账号泄漏 | `restore` 只发布恢复状态不自动提交；切换账号清空可见状态/保护记录；迟到响应由 scopeEpoch 丢弃 |

## 5. 实际测试命令与结果

| 命令 | 结果 |
|---|---|
| Android：`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --console=plain` | BUILD SUCCESSFUL；JVM **796 tests / 0 failed / 0 skipped**（108 类）；Lint **0 errors, 120 warnings, 1 hint** |
| Backend 定向：`pytest -q tests/test_worker.py tests/test_mobile_worker_cli.py tests/test_mobile_asr.py tests/test_dashscope.py tests/test_logsafe.py tests/test_paid_call_safety.py tests/test_mobile_budget.py` | **98 passed**（27.27s） |
| Backend 全量：`env -i ... pytest -q` | **765 passed, 4 skipped, 0 failed**（最终提交 `3d2666b`） |
| Backend ASR/分类/核销子集：`pytest -q tests/test_mobile.py -k "request_definitely_not_sent or uncertain_asr_outcomes or definite_asr_refusal or allowlisted_asr_refusals or manual_reconcile or reconcile_refuses or p1_joint_regression"` | **21 passed**（13.27s） |
| Backend DashScope 分类矩阵：`pytest -q tests/test_dashscope.py` | **9 passed**（1.08s） |
| Backend Worker 信号测试：`pytest -q tests/test_paid_call_safety.py -k "worker_process_signal_during_asr_submit or worker_graceful_stop_during_asr_submit or worker_killed_during_asr_submit"` | **4 passed**（2 进程内 + 2 真实子进程 SIGTERM/SIGKILL） |
| `python -m compileall -q src` | 通过 |
| `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreenTest` | **BUILD SUCCESSFUL**（HUAWEI NOH-AN00 / Android 12）：**23 tests / 0 failed / 0 errors / 0 skipped**（1m） |

费用安全证据：`test_paid_call_safety.py` 对 429/5xx/超时/JSON/schema/语义/截断/usage 缺失/Worker 重启/租约过期等断言每个逻辑调用键最多 1 次供应商请求、未知预留冻结、`retry` 返回 409；新增真实子进程 SIGTERM/SIGKILL 测试断言 ASR `/transcription` 仍为 1 次、预算 `reserved=0` 且 `unknown=原预留`、无重复预留。全部为 MockTransport/Mock OSS/Fake 环境。

失败测试：无（修正前 1 项旧测试用 ConnectError 模拟 UNKNOWN，已随 #51 DNS 分类修正改为 ReadTimeout，未放宽断言）。4 条 skipped 为既有环境依赖用例。Compose 设备回归已在设备重新连接后补跑通过（NOH-AN00，23/23）。

## 6. 日志安全检查

- Backend `tests/test_logsafe.py` 包含在定向 98 passed 与全量 765 passed 中：验证签名 URL 查询串、Bearer、Authorization、密码/Token/密钥脱敏，`httpx/httpcore/oss2/urllib3` 日志降级，API/Worker 入口安装脱敏过滤器。
- 新增断言：403 明确拒绝任务 API 响应中不出现供应商原文 `Free quota exhausted`，只返回安全错误码/通用信息。
- 测试日志中无真实凭据/Token/签名；本轮未读取或输出生产 `.env`。

## 7. 费用与未解决风险

- 本阶段真实 ASR/LLM/OSS 调用 **0 次，费用 CNY 0.00**；未修改生产 OSS/服务器配置。
- 未知计费结果仍为 fail-closed，不会因客户端自动恢复而重发；若真实服务已创建任务但响应丢失，需同键恢复/核验，无法确认时保持待核验。
- 尚未解决：真实服务付费全链路仍为 NOT TESTED；#50 已按所有者风险接受关闭（非最小权限技术 PASS，不重新开启）。Compose 设备回归已补跑通过（NOH-AN00，`AiWorkspaceScreenTest` 23/23）；Worker ASR 在途的真实 OS 进程 SIGTERM/SIGKILL 恢复已由子进程测试覆盖（`3d2666b`，PR #6 已合并至 main `3842395`）。Issue #44 已随 PR #78/PR #6 合并与证据归档验收关闭。
