# AI-04-E2E：云端分析结果跨安装恢复联合验收报告（Review Fix 01 重跑）

- 验收日期：2026-12-24（Asia/Shanghai）
- Android 分支：`fix/ai-04-review-fix-01`（基于 `feat/ai-04-cloud-analysis-recovery` / `9352805`，含 D1/D2 修复）
- 后端分支：`fix/ai-04-review-fix-01`（基于 `feat/ai-04-cloud-analysis-persistence` / `ad185a3`，含 D1 审核持久化与 D2 legacy 授权修复）
- 真机设备：**OPPO PGFM10 / Android 16 / API 36 / 1240×2772**
- 隔离环境：真实设备 Debug APK `com.pockt48.lrc_to_cc_video.debug` + 真实 FastAPI API 进程 + 真实 Worker 进程 + 独立 SQLite + 磁盘 Fake OSS + Mock ASR/LLM 传输层 + 本地 TLS 终止代理 + 端口计数/故障注入
- 真实付费供应商调用：**0 次**；真实费用：**0 元**（全部为 Mock/磁盘 Fake，未访问外部网络）
- 复现脚本：[run_e2e.py](scripts/run_e2e.py)、[runtime_wrapper.py](scripts/runtime_wrapper.py)
- 设备端 E2E：[Ai04CloudRecoveryE2eDeviceTest.kt](file:///Users/xli62/AndroidStudioProjects/Lrctoccvideo/app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/ai/Ai04CloudRecoveryE2eDeviceTest.kt)
- 原始脱敏证据：[e2e-report.json](evidence/e2e-report.json) 及 `evidence/` 目录（本轮实际执行 `startedAt=2026-12-24T09:42:01+0800`，`finishedAt=2026-12-24T09:44:25+0800`）
- **最终结论：PASS**
  - 上一轮基线报告的阻断项 D1（审核未上云）与 D2（legacy 重新分析卡 queued）均已修复并在真实卸载重装 E2E 中重新验证通过。
  - 原 AI-04 核心恢复用例（跨安装恢复、账号隔离、pending 恢复、网络故障、API/Worker 重启、无重复 AI 费用、旧版本完整）全部保持 PASS。

## 1. 测试方法与安全边界

1. 宿主脚本启动后端隔离沙箱（`scripts/mobile_e2e_fake`，`MOBILE_E2E_FAKE=1`，沙箱位于临时目录，拒绝真实密钥、不加载 `.env`、不构造真实 OSS）。
2. 构建并安装真实 Debug APK 与 AndroidTest APK；设备端 instrumentation 使用**生产代码路径**：
   - `DefaultAiRepository`、`HttpAiMobileApi`、`HttpAiOssClient`、`OkHttpAiHttpTransport`、`MediaExtractorAudioExtractor`、`MessageDigestAiAudioDigester`；
   - 生产持久化根目录 `noBackupFilesDir/ai`（凭据、快照、操作日志、审核、项目绑定）；
   - 真实 HTTPS + 证书 pinning → `adb reverse tcp:18780` → 本地 TLS 代理 → API 18781 → 独立 SQLite/Worker。
3. 卸载重装使用真实命令：`adb uninstall com.pockt48.lrc_to_cc_video.debug`（并卸载 test 包），核对 `pm list packages` 不再列出、外部数据目录 `absent`；随后重新安装 APK 并重新登录，**不传递、不保留任何原 jobId**（phase2 断言本地凭据/快照/审核/绑定/操作日志全部不存在）。
4. 供应商为 `httpx.MockTransport`，记录真实调用次数；OSS 为磁盘 Fake，所有计数来自宿主实际读取的 SQLite、代理日志与供应商计数文件。

## 2. 核心验收场景结果

### E2E-01 首次分析 + 保存人工审核：PASS

真机 `main/phase1`（`alice`，`liveId=1341159893559480320`）：

| 项 | 实测值 |
|---|---|
| account_id | `alice`（服务端 user id `d12593f4-fa9d-4911-ac66-a28a9b87a68d`） |
| live_id | `1341159893559480320`（`mobile_jobs.live_id` 已持久化） |
| job_id | `job_87b97daa47ae797b4d0c2c23f96021c9` |
| result_version | `2`（同时保留 v1、v2 快照） |
| summary Hash | `e6697ac1b78a504bbe48006d9958d886ee95e10de57c6cdd5970b6cfa91fafb9` |
| highlights Hash | `0e2b1f3b63302bd6ff060006433a5e28d60813e0f2082d5b6c4501a89df388fb` |
| 完整 result Hash | `dcfa444e6fe3b8e2362d8f66c83857b838e5448a33e523357bfbd98e3f04b0be` |
| 高光原始范围 | `1000–5000 ms` |
| 用户修改后范围 | `1500–4500 ms`（`Adopted`；本地 `FileAiHighlightReviewStore` 落盘 + 云端 `mobile_highlight_reviews`） |
| 云端审核版本 | `review_version=1`，`base_result_version=2`，`result_version=2` |
| upload_id | `up_6db6f09cc1d02bb5312cf97d26cc00ca` |

调用与账本（宿主读取）：

- 代理：UploadGrant=1、complete=1、Mock OSS PUT=1、CreateJob=1、by-live=0、review GET=1、review PUT=1。
- 供应商：`asr_submit=1, asr_task=1, asr_result=1, llm_summary=1, llm_highlight=1`。
- 预算账本：`limit=5,000,000 micros`，`spent=3520 micros`，`reserved=0`，`unknown=0`，`guard_state=ok`。
- 远端真实付费费用：0。

### E2E-02 完整卸载重装 + 仅凭直播 ID 恢复（含人工审核）：PASS

真实 `adb uninstall` 记录：`uninstalled=true, packageListed=false, externalDataDir=absent`；phase2 确认 `localDataCleared=true`。

| 检查项 | 实测 |
|---|---|
| 本地数据清除 | PASS：凭据、快照、审核、绑定、操作日志全部不存在 |
| 找到历史任务 | PASS：`job_87b97daa...f96021c9`，`resultVersion=2` |
| 不重新上传/创建 | PASS：恢复阶段增量 `UploadGrant=0, complete=0, CreateJob=0, mock_oss_put=0` |
| 不重新调用供应商 | PASS：恢复阶段增量 `{}`，累计仍各 1 次 |
| 摘要/高光完整恢复 | PASS：summary/highlights Hash 与首次完全一致 |
| 用户审核后的高光范围与状态 | PASS：`cloudReviewRecovered=true`、`localReviewRecovered=true`、`reviewMatchesExactly=true`，恢复 `1500–4500ms`、`Adopted`、`review_version=1` |
| 恢复阶段不写审核 | PASS：`review GET=2`（含账号 B 拒绝与账号 A 恢复），`review PUT=0` |
| 预算/任务/上传不变 | PASS：`spent=3520/reserved=0/unknown=0`，`jobs=1, uploads=1`，审核行与卸载前一致 |

### E2E-03 账号隔离：PASS

重装后先登录 `bob` 查询同一 `liveId`：by-live `not_found`、无 jobId/结果泄露；`bob` 读取账号 A 云端审核被拒（`bobReviewRejected=true`）、同步 A 的 job 被拒（`bobSyncRejected=true`）。切回 `alice` 恢复正常。

### E2E-04 任务进行中恢复（LLM 在途卸载重装）：PASS

独立沙箱 `liveId=1341159893559480321`，Uninstall 时 `jobState=summarizing`、`provider calls={asr_submit:1, asr_task:1, asr_result:1, llm_summary:1}`：

- 重装后仅凭 liveId 查询：`lookupStatus=pending`、`jobStatus=summarizing`、同 jobId；恢复阶段 `UploadGrant=0, CreateJob=0`，供应商调用 delta 全 0。
- Worker 完成原任务：`completed, result_version=2`，累计供应商调用仍为首次 5 项各 1 次；`pending3` 再查询 `completed`，无新增调用。

### E2E-05 网络故障、响应丢失、超时、API/Worker 重启：PASS

| 场景 | 实测 |
|---|---|
| `drop_response` | `AiFailure.Network`，未误报 `not_found` |
| 查询超时 | `AiFailure.Network`，未误报 `not_found` |
| 故障后重试 | `completed`，jobId/v2/摘要与高光 hash 一致；全程 UploadGrant/CreateJob/供应商增量=0 |
| API + Worker 重启后重新登录 | `completed`，jobId/v2/summary hash 一致；云端审核恢复 `1500–4500ms`、`Adopted`；`review PUT=0`，供应商增量 `{}` |

### E2E-06 Legacy v1 重新分析拒绝（D2 修复验证）：PASS

主沙箱任务处于合法 legacy v1（`g4b-one-job-v1`）授权。设备端主动重新分析：

- API 在入队前直接返回 **403 `authorization_scope_mismatch`**，`reanalyzeRejected=true`；
- 未创建 queued 任务：`jobs_count=1, state=completed, result_version=2`；
- Worker 日志 `authorization_scope_mismatch` 计数为 **0**；
- `syncJob` 与 `by-live` 均返回 `completed:v2` 且保留原结果；
- 供应商调用 `{}`、预算不变、审核行不变、`highlight_runs/actions` 不变。

### E2E-07 两设备同时修改审核记录（冲突处理）：PASS

同账号设备 A 先更新审核（`review_version 1→2`，范围 `1600–4400ms`）；设备 B 持旧版本提交 → **409 `review_conflict`**；B 刷新后更新成功（`review_version 2→3`，范围 `1700–4300ms`）；A 持旧版本回写 → **409 `review_conflict`**。最终云端保留 B 的较新版本（`1700–4300ms`, `review_version=3`），AI 结果 v1/v2 hash 与预算均未变化；期间 `review GET=3, review PUT=4, CreateJob=0`。

### E2E-08 Grant v2 重新分析 + 审核版本迁移：PASS

`g4b-multi-grant-v2` 沙箱发放含 `analysis,highlights,highlight_reanalysis` 的授权：

- 首次分析 + 云端审核（`review_version=1`, `1500–4500ms`）→ 真实卸载重装 → 仅凭 liveId 恢复结果与审核（`reviewMatchesExactly=true`，`review PUT=0`）。
- 显式重新分析：`POST /analysis-jobs/{id}/highlight-runs` 进入队列并完成，`result_version 2→3`；`mobile_results` 保留 v1/v2/v3，v1/v2 payload SHA-256 与重分析前完全一致。
- 审核迁移：`result_version=3`、`base_result_version=2`、`review_version=2`、范围仍为 `1500–4500ms`、状态 `adopted`；设备端恢复 `reviewMigrated=true`。
- 供应商调用 `{}`、预算 `spent=3520` 不变、`CreateJob=0`。

## 3. 费用及调用审计对照（主场景实测）

| 指标 | 首次分析（phase1） | 卸载重装恢复（phase2） |
|---|---:|---:|
| UploadGrant | 1 | 0 |
| complete upload | 1 | 0 |
| Mock OSS PUT | 1 | 0 |
| CreateJob | 1 | 0 |
| 审核 GET / PUT | 1 / 1 | 2 / 0 |
| ASR（submit/task/result） | 1 / 1 / 1 | 0 / 0 / 0 |
| LLM（summary/highlight） | 1 / 1 | 0 / 0 |
| 新任务数 | 1 | 0（总计仍 1） |
| 预算支出 | 3520 micros | 0（`spent=3520, reserved=0, unknown=0` 不变） |
| 真实供应商付费 | 0 | 0 |

## 4. 验收标准清单

| # | 标准 | 结果 | 证据 |
|---:|---|---|---|
| 1 | 完整卸载重装后恢复成功 | PASS | `main/phase2-evidence.json`、uninstall 记录 |
| 2 | 不依赖本地 jobId | PASS | 卸载后 `localDataCleared=true`，仅 liveId 查询 |
| 3 | 不依赖原本地数据库 | PASS | 凭据/快照/审核/绑定/操作日志均不存在 |
| 4 | 同账号数据正确恢复 | PASS | alice 重登恢复同 jobId/v2/同 hash |
| 5 | 不同账号严格隔离 | PASS | bob `not_found`、审核与 sync 均被拒 |
| 6 | 已完成任务不重复创建 | PASS | 恢复 delta `CreateJob=0`，jobs=1 |
| 7 | 已完成任务不重复上传 | PASS | 恢复 delta `UploadGrant=0/completed=0/OSS PUT=0` |
| 8 | 不重复 ASR | PASS | 恢复 delta 供应商调用 `{}` |
| 9 | 不重复 LLM | PASS | 恢复 delta 供应商调用 `{}` |
| 10 | 不产生额外 AI 费用 | PASS | 预算 `spent=3520/reserved=0/unknown=0` 不变 |
| 11 | pending 任务可以恢复 | PASS | LLM 在途卸载重装后 `pending:summarizing`，原 jobId，Worker 完成原任务 |
| 12 | 用户审核数据完整（D1） | PASS | 云端审核恢复 `1500–4500ms` 完全一致并写回本地；`review PUT=0` |
| 13 | 网络异常不会误触发新任务 | PASS | `drop_response`/超时均失败但非 not_found；重试成功 |
| 14 | 重新分析仍遵循授权及预算门禁（D2） | PASS | legacy 403 不入队、Worker 无 mismatch、原 completed 结果保留；grant v2 生成 v3 并保留 v1/v2 |
| 15 | 两设备并发审核冲突 | PASS | 旧版本 409 `review_conflict`，较新版本保留，AI 结果不变 |
| 16 | 结果版本迁移不丢审核区间 | PASS | v2→v3 迁移后范围/状态/base 版本不变，旧版本 hash 完整 |

## 5. 测试截图与脱敏证据

- 界面截图（真实 Compose 屏幕 + 状态夹具，非真实后端数据）：
  - [ai04-cloud-checking.png](evidence/screenshots/ai04-cloud-checking.png)
  - [ai04-cloud-failed.png](evidence/screenshots/ai04-cloud-failed.png)
  - [ai04-recovered-results.png](evidence/screenshots/ai04-recovered-results.png)
- 设备端脱敏 JSON：`evidence/main/phase1|phase2|faults|restart|legacy-gate|review-conflict-evidence.json`、`evidence/pending/pending1|2|3-evidence.json`、`evidence/reanalysis/phase1|phase2|reanalysis-evidence.json`。
- 宿主汇总脱敏 JSON：[e2e-report.json](evidence/e2e-report.json)（SQLite 任务/结果 hash/审核行、代理计数、预算账本、供应商调用、卸载记录、故障/重启/重新分析/冲突证据）。
- 已检查证据目录不包含 access token、密码或签名地址。

## 6. 最终缺陷清单

| ID | 级别 | 描述 | 状态 |
|---|---|---|---|
| AI04-E2E-D1 | 阻断 | 逐条高光审核状态/调整区间仅存在本地，卸载重装丢失 | **已修复**：后端 `mobile_highlight_reviews` + GET/PUT API，客户端云端优先恢复与离线同步；E2E-02/06/07 验证通过 |
| AI04-E2E-D2 | 高 | Legacy v1 重新分析 API 接受后 Worker 拒绝，任务卡 queued 并遮蔽 by-live | **已修复**：API 入队前 403、queue 事务复核、Worker 明确终态；E2E-06 验证通过，原结果保留 |
| AI04-E2E-R1 | 中 | 未在真实后端下人工逐步点击 UI；截图为状态夹具 | **待验证**（发布前补手工冒烟） |
| AI04-E2E-R2 | 低 | 本轮仅 OPPO Android 16/API 36 单设备，未覆盖 API 28–35 与其他品牌 | **待验证** |
| AI04-E2E-R3 | 低 | 重新分析复用既有扫描调用，无新增 Provider 调用但产生新版本 | **待产品确认语义** |

## 7. 最终结论

**PASS**：D1、D2 均修复并在真实 `adb uninstall`/重装 + 真实隔离 API/Worker + Fake OSS + Mock 供应商环境下重新执行通过；原 AI-04 核心恢复用例（跨安装仅凭直播 ID 恢复、账号隔离、不重复上传/创建/ASR/LLM、预算不变、pending 在途恢复、网络故障/超时/API/Worker 重启、旧版本完整）全部保持 PASS；无真实付费调用、无账号数据泄露。

遗留待验证项（不阻断本轮 D1/D2 验收）：真实后端下的手工 UI 逐屏冒烟、跨品牌/低版本设备矩阵、重新分析是否必须重新调用 LLM 的产品语义确认。
