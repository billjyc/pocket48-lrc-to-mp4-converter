# AI-INT G0–G2 Issue 修复汇总（2026-12-19 最终收尾）

关联总任务：#46。范围：#42、#44、#51、#52、#53、#54、#50。所有结论基于实际源码、测试输出、真机证据与合并记录；Mock 验证、真实设备测试与真实云服务验证严格区分。

## 汇总表

| Issue | 标题 | 最终状态 | 处理与合并依据 | 证据 |
|---|---|---|---|---|
| #42 | 上传协调器并发去重、账号隔离及创建结果未知恢复（P1） | **已修复并验收关闭** | main 已含协调器原子 claim/去重、TaskKey(scope,taskId) 隔离、持久化 Create 快照与未知保护；PR #78 新增 4 项确定性并发/账号/响应丢失/恢复测试并合并（main `15afad7`） | `AiAudioUploadCoordinatorTest.kt`（34 tests）；`P1-issue-42-coordinator-fix-report.md`；`evidence/P1-closeout/` |
| #44 | 正式链路门禁、上传任务恢复与未知计费结果保护（P1） | **已修复并验收关闭** | main 已含默认关闭正式门禁、DisabledAiBackend/GatedAiMobileApi、同意/能力/上传校验、resume(taskId)、fail-closed 重新推荐保护；PR #78 + Backend PR #6 补充真实进程信号与未知计费测试并合并 | Android 796 JVM + 23 Compose 设备通过；Backend 765 passed；`P1-issue-44-paid-gate-fix-report.md` |
| #51 | ASR 明确拒绝导致 Worker 队列永久阻塞（P1） | **已修复并验收关闭** | PR #5 收紧人工核销白名单（main `0049b2b`）；PR #6 定向修正（main `3842395` 含 `3d2666b`）区分 pre-send 传输失败为 `rejected:not_sent`，其余保持 UNKNOWN | Backend 全量 765 passed；ASR/分类子集 21 passed；DashScope 分类 9 passed；`P1-issue-51-worker-queue-fix-report.md` |
| #52 | Worker 日志泄露供应商签名结果 URL（P2） | 已修复（GitHub 状态仍 OPEN） | main 已实现 `logsafe` 并在 API/CLI/Worker/voice monitor/app 入口安装；真实运行日志扫描 0 命中；本轮未重复修复或改变其状态 | `logsafe.py`、`tests/test_logsafe.py`、`evidence/G4B-real-run-20261219/logs/` |
| #53 | 离线无法打开已缓存结果、标签与 Worker SIGTERM（P2/P3） | 已修复（PASS WITH NOTES；GitHub 状态仍 OPEN） | Android main `0f5e350` 修复；当前 main 前序 aiInt 真机复验离线缓存可读；Worker 真实子进程 SIGTERM/SIGKILL 测试在 PR #6 补充。备注：重新选择原片不自动重关联为既有行为 | `evidence/G0-G2-closeout/device-offline-cached-result.png`；`test_paid_call_safety.py` |
| #54 | AI 原片预览将竖屏视频横向拉伸（P2） | 已修复（PASS WITH NOTES；GitHub 状态仍 OPEN） | Android main `0f5e350` 等比适配并考虑旋转；真机 9:16 定位预览通过，JVM 覆盖 9:16/16:9/旋转；16:9/旋转真机截图沿用 G3-fix Debug 证据 | `AiPreviewLayoutTest.kt`、`evidence/G0-G2-closeout/device-preview-916.png` |
| #50 | OSS 测试 Bucket 独立性与最小权限 RAM（P2） | **CLOSED（所有者风险接受；非技术最小权限 PASS）** | 所有者决定隔离测试沿用现有主账号 AccessKey，不创建专用 RAM 用户；按风险例外记录，不重新要求更换 Access Key、不重复开启；生产前仍建议最小权限 | `G2-upload-validation-report.md` §4、`evidence/G4/oss-scope-probe-current-key.json` |

补充：#49（upload-only 清理依赖模型凭据）已在 Backend main `0a88bca` / PR #4 增加清理测试并关闭；不在本轮重复范围。

## 关键结论（最终）

### #42 / #44 Android 协调器与门禁

- 5 路并发相同请求只产生 1 个 taskId、1 次提取/declare/OSS/创建；恢复在途再次 submit/resume 仍复用同一任务与幂等键。
- 同请求不同账号创建隔离 taskId/存储/幂等键；旧账号任务不可 observe/resume/cancel。
- 服务端已创建但响应丢失时，用同幂等键与原请求快照恢复同一 job，服务端逻辑任务数保持 1。
- 正式门禁默认关闭；未知创建/重新推荐结果保持 `NeedsVerification`/保护记录，不自动重投，`forceNew` 不能绕过未知保护。

### #51 ASR 分类与 Worker 恢复（最终代码）

- **明确未受理 → 明确失败并释放队列**：
  - provider 明确 4xx 白名单（`400 InvalidParameter`、`401 InvalidApiKey`、`403 AccessDenied`、`403 AccessDenied.Unpurchased`、`403 AllocationQuota.FreeTierOnly`、`404 ModelNotFound`，无 task id）→ `rejected:<status>:<code>`。
  - `ConnectError`（DNS/连接失败）、`ConnectTimeout`、`PoolTimeout`、`UnsupportedProtocol` → `ProviderRequestNotSentError` → `rejected:not_sent`。
  - 状态：任务 `failed(asr_submit_rejected, retryable=false)`、阶段 `failed`、预算 `settled(0)`；后续 queued 任务继续；重启不重投。
- **保持 UNKNOWN（fail-closed）**：
  - `ReadTimeout`、`RemoteProtocolError`、`WriteError`、`ReadError`，429、5xx、未列入白名单的 4xx、非 JSON、带 task id、200 无 task id、响应解析失败。
  - 阶段 `unknown`、任务 `remote_outcome_unknown`、预算冻结为 `unknown`；重启不重投；需同键核验或按白名单证据人工核销。
- **真实进程信号**：独立子进程运行 `worker_cli.run_worker(mode="mobile")`，ASR 提交在途发送真实 OS `SIGTERM` 与 `SIGKILL`，重启后恢复为 UNKNOWN、`/transcription` 仅 1 次、预算 `reserved=0 / unknown=原预留 / spent=0`、`retry` 409。
- 原有两个进程内测试（`worker.stop()`、`run_one().cancel()`）保留，报告已注明仅覆盖协程级取消，不作为 OS 信号验收。

### #52 日志安全

- `logsafe.install()` 对根 logger 所有 handler 过滤查询串、Bearer/Authorization、签名/Token/密码、`LTAI`/`sk-` 密钥；HTTP/OSS SDK 日志降为 WARNING；API/CLI/Worker/voice monitor/app 入口均安装。
- 真实运行日志扫描（G4-B-R3）签名 URL/AccessKey/Token 命中 0；`tests/test_logsafe.py` 在最终 Backend 全量中通过；新增异常仅含通用中文消息，不含 URL/密钥/供应商正文。

### #50 OSS 权限

- 技术事实：现用凭据为主账号 AccessKey，权限覆盖共享 Bucket 与账号其他资源，不满足最小权限；历史 G2/G4 只读探测证据保留。
- 所有者决定：仅限隔离联调沿用现有 AccessKey 并接受风险；Issue #50 已关闭，不重新要求更换。**该风险接受不等于最小权限 PASS**；正式生产启用前仍建议独立 Bucket/限定前缀 RAM 用户与旧 Key 轮换。

## 未解决/后续

- 真实云服务 ASR/LLM/OSS 付费链路未在本阶段执行；G3/G4 仍需所有者按原授权与费用门禁放行，不因本轮通过自动放行。
- Android 真机 Compose 已通过 23/23；G1 真机 UI 流程沿用历史证据，如需最终 main 逐项复验需后续真机批次。
- 生产部署内部状态（Release SHA、Web/Worker 同版本、迁移、备份、容量、配置一致性）与 `deploy-common.sh` mobile drain 仍待有授权后核对/修复。
- #52/#53/#54 本轮未列入关闭操作，GitHub 状态保持 OPEN；证据已归档，后续可按需关闭。
