# AI-04-E2E：云端分析结果跨安装恢复联合验收报告

- 验收日期：2026-12-24（Asia/Shanghai）
- Android 分支：`feat/ai-04-cloud-analysis-recovery`（AI-04-Android PR #183；本轮新增 E2E 设备测试与证据）
- 后端分支：`feat/ai-04-cloud-analysis-persistence`（AI-04-BE PR #24，基线 `ad185a3`）
- 真机设备：**HUAWEI NOH-AN00 / Android 12 / API 31 / 1344×2772**
- 隔离环境：真实设备 Debug APK `com.pockt48.lrc_to_cc_video.debug` + 真实 FastAPI API 进程 + 真实 Worker 进程 + 独立 SQLite + 磁盘 Fake OSS + Mock ASR/LLM 传输层 + 本地 TLS 终止代理 + 端口计数/故障注入
- 真实付费供应商调用：**0 次**；真实费用：**0 元**（全部为 Mock/磁盘 Fake，未访问外部网络）
- 复现脚本：[run_e2e.py](scripts/run_e2e.py)、[runtime_wrapper.py](scripts/runtime_wrapper.py)
- 设备端 E2E：[Ai04CloudRecoveryE2eDeviceTest.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/ai/Ai04CloudRecoveryE2eDeviceTest.kt)
- 原始脱敏证据：[e2e-report.json](evidence/e2e-report.json) 及 `evidence/` 目录
- **最终结论：FAIL（核心跨安装恢复链路通过，但未满足“必须全部满足”的验收门禁）**
  - 阻断项 1：完整卸载重装后，**用户逐条审核状态与修改后的高光时间范围未恢复**（本地审核文件 `Missing`）。
  - 阻断项 2（缺陷）：legacy 授权策略（`g4b-one-job-v1`）下主动重新分析被 API 接受并入队，Worker 以 `authorization_scope_mismatch` 拒绝，任务卡在 `queued`，后续 by-live 返回 `pending:queued:v2`。
  - 其余 12 项验收标准均有真机 + 真实 API/Worker 证据通过。

## 1. 测试方法与安全边界

1. 宿主脚本启动后端隔离沙箱（`scripts/mobile_e2e_fake`，`MOBILE_E2E_FAKE=1`，沙箱位于临时目录，拒绝真实密钥、不加载 `.env`、不构造真实 OSS）。
2. 构建并安装真实 Debug APK 与 AndroidTest APK；设备端 instrumentation 使用**生产代码路径**：
   - `DefaultAiRepository`、`HttpAiMobileApi`、`HttpAiOssClient`、`OkHttpAiHttpTransport`、`MediaExtractorAudioExtractor`、`MessageDigestAiAudioDigester`；
   - 生产持久化根目录 `noBackupFilesDir/ai`（凭据、快照、操作日志、审核、项目绑定）；
   - 真实 HTTPS + 证书 pinning → `adb reverse tcp:18780` → 本地 TLS 代理 → API 18781 → 独立 SQLite/Worker。
3. 卸载重装使用真实命令：`adb uninstall com.pockt48.lrc_to_cc_video.debug`（并卸载 test 包），核对 `pm list packages` 不再列出、外部数据目录 `absent`；随后重新安装 APK 并重新登录，**不传递、不保留任何原 jobId**（phase2 断言本地凭据/快照/审核/绑定/操作日志全部不存在）。
4. 供应商为 `httpx.MockTransport`，记录真实调用次数；OSS 为磁盘 Fake，所有计数来自宿主实际读取的 SQLite、代理日志与供应商计数文件，不按预期值填写。

## 2. 核心验收场景结果

### E2E-01 首次分析：PASS

真机 `main/phase1`（`alice`，`liveId=1341159893559480320`）：

| 项 | 实测值 |
|---|---|
| account_id | `alice`（服务端 user id 见报告 `host_phase1.db.jobs.owner_id`） |
| live_id | `1341159893559480320`（`mobile_jobs.live_id` 已持久化） |
| job_id | `job_b98191ca0ea09c5c036890b934654d61` |
| result_version | `2`（同时保留 v1、v2 两行快照） |
| summary Hash（规范化 SHA-256） | `e6697ac1b78a504bbe48006d9958d886ee95e10de57c6cdd5970b6cfa91fafb9` |
| highlights Hash | `8e7c9a52a6323af55ae5102f41aa7edc1517567a19d1f96a0a9e2382ac3d6c93` |
| 完整 result Hash | `ba4c0e18c1afa24df2ddb3591f4d26f2a668b9269fcc62bcf7603e6433594fcc` |
| 高光原始范围 | `1000–5000 ms` |
| 用户修改后范围（本地审核） | `1500–4500 ms`（`Adopted`，本地 `FileAiHighlightReviewStore` 已确认落盘） |
| upload_id | `up_ce5c04ff171c437e6c14bf2ef213087e` |
| 摘要/章节/高光 | 非空；2 章节；1 高光；证据 segment 校验通过 |

实际调用与账本（宿主读取）：

- 代理：UploadGrant=1、complete=1、Mock OSS PUT=1、CreateJob=1、by-live=0。
- Mock 供应商：`asr_submit=1, asr_task=1, asr_result=1, llm_summary=1, llm_highlight=1`。
- 预算账本：`limit=5,000,000 micros`，`spent=3520 micros`（CNY 0.00352 模拟账本），`reserved=0`，`unknown=0`，`guard_state=ok`；调用 3 笔 `asr/summary/highlight` 全部 `settled`。
- 远端真实付费费用：0。

### E2E-02 完整卸载重装：**FAIL（审核范围恢复未通过；结果恢复通过）**

真实 `adb uninstall` 记录：`uninstalled=true, packageListed=false, externalDataDir=absent`；phase2 设备端确认 `localDataCleared=true`（凭据、快照、审核、绑定、操作日志全部不存在）。

重装后使用新 APK、新进程、仅直播 ID 查询：

| 检查项 | 实测 |
|---|---|
| 找到历史任务 | PASS：`job_b98191...54d61`，`resultVersion=2` |
| 不重新上传 | PASS：恢复阶段 delta `UploadGrant=0, complete=0, mock_oss_put=0` |
| 不创建新任务 | PASS：恢复阶段 delta `CreateJob=0`，`jobs_count=1, uploads=1` |
| 不重新调用 ASR | PASS：恢复阶段 delta 供应商调用 `{}`（累计仍为首次的 1 次） |
| 不重新调用 LLM | PASS：恢复阶段 delta 供应商调用 `{}` |
| 摘要/高光完整恢复 | PASS：summary Hash、highlights Hash 与首次完全一致 |
| result_version 一致 | PASS：`2 == 2` |
| 用户审核后的高光范围（1500–4500ms） | **FAIL**：`localReviewRecovered=false`，`localReviewLoadType=Missing`，本地审核文件随卸载被清除，云端无审核持久化接口/数据 |
| 额外 AI 费用 | PASS：预算账本 `spent=3520/reserved=0/unknown=0` 与恢复前完全一致 |

> 说明：高光 AI 推荐结果本身完整恢复；但 E2E-01 第 8–9 步“修改高光时间范围并保存审核”属于本地账号私有审核存储，当前后端 AI-04 接口只持久化已发布结果快照，未持久化逐条审核状态/编辑范围，因此完整卸载重装后丢失。该缺口属于 AI-04-BE/Android 已登记的数据持久化缺口，本阶段未擅自扩展后端 API 契约。

### E2E-03 账号隔离：PASS

重装后先登录 `bob` 查询同一 `liveId`：

- by-live 返回 `not_found`，`jobId=null, result=null, snapshot=null`，响应不包含 `alice` 的 jobId；
- `bob` 直接 `syncJob(aliceJobId)` 被拒绝（`bobSyncRejected=true`）；
- 切回 `alice` 后恢复原任务、v2 结果与相同 hash；预算与任务行未变化。

### E2E-04 任务进行中恢复（LLM 调用在途卸载重装）：PASS

独立沙箱与独立 liveId `1341159893559480321`，Worker 先不启动创建任务，随后以 `llm_summary=slow(30000ms)` 启动 Worker，在 **`llm_summary` 已发起且任务状态为 `summarizing`** 时执行真实卸载：

- 卸载前：`jobState=summarizing`，`provider calls={asr_submit:1, asr_task:1, asr_result:1, llm_summary:1}`。
- `adb uninstall` + 重新安装 → `pending2` 仅凭 liveId 查询：
  - `lookupStatus=pending`，`jobStatus=summarizing`，`jobId` 与首次完全一致；
  - 恢复阶段 delta：`UploadGrant=0, CreateJob=0, by-live=1`，供应商调用 delta 全为 0。
- Worker 继续完成原任务后：`state=completed, result_version=2`；累计供应商调用仍为
  `asr_submit=1, asr_task=1, asr_result=1, llm_summary=1, llm_highlight=1`；
  `jobs_count=1, uploads=1, budget spent=3520`。
- `pending3` 再查询：`completed`，jobId 一致，恢复阶段 delta `UploadGrant=0/CreateJob=0/供应商调用={}`。

### E2E-05 网络故障、响应丢失、超时、API/Worker 重启：PASS

宿主通过代理注入两项一次性故障后，设备端短超时客户端调用：

| 故障 | 设备结果 | 恢复 |
|---|---|---|
| 服务端已处理但客户端收不到响应（`drop_response`） | `AiFailure.Network`，未返回 `not_found` | 下一次重新查询成功 |
| 查询超时（`delay 3000ms` + 单次 client timeout 700ms） | `AiFailure.Network` | 重新查询成功 |
| 故障后重试 | — | `completed`，jobId/version/摘要与高光 hash 全部一致 |
| 故障阶段新增调用 | — | `UploadGrant=0, CreateJob=0, 供应商调用={}`，仍 1 个任务 |

API + Worker 重启后重新登录查询：`completed`，jobId/version/summary hash 一致；阶段 delta `UploadGrant=0, CreateJob=0, 供应商调用={}`。

### E2E-06 重复分析与版本管理：**CONDITIONAL（grant 策略成功；legacy 策略发现缺陷）**

1. 默认恢复行为：faults/restart/pending3 阶段仅 by-live/状态查询，`reanalyze=0`、`CreateJob=0`、供应商调用 `={}`，不会因默认恢复触发重新分析。
2. **Grant 策略（`g4b-multi-grant-v2`）**：宿主通过操作员流程发放授权 `grant_013c...`（scope `analysis/highlights/highlight_reanalysis`，预算 5 CNY）；首次任务创建后授权 `state=consumed` 且 scope 含 `highlight_reanalysis=true`。卸载重装恢复后用户主动发起重新分析：
   - 代理：`reanalyze=1`（`POST /analysis-jobs/{id}/highlight-runs`），`CreateJob=0`，`UploadGrant=0`；
   - 任务完成 `resultVersion 2 → 3`；
   - DB 结果版本保留 v1、v2、v3：v1/v2 payload SHA-256 重新分析前后完全一致；
   - `jobs_count=1, uploads=1`；阶段记录 `highlighting completed=2`（其余各 1）；
   - 本次模拟中未新增供应商调用与预算支出（`provider_calls={}`, `spent=3520` 不变），但通过了授权 scope 校验并生成新版本快照。
3. **Legacy 策略（`g4b-one-job-v1`）缺陷**：主沙箱中任务处于 legacy v1 消耗授权（scope 不含 `highlight_reanalysis`）。设备端用户主动重新分析：
   - API 返回 `success:queued` 并写入任务；
   - Worker 日志出现 2 次 `authorization_scope_mismatch` 并拒绝执行；
   - 任务停留在 `queued`；后续 by-live 返回 `pending:queued:v2`；
   - 无供应商调用、预算不变、旧 v1/v2 结果仍在（`results_before == results_after`）。
   - 风险：API 未在入队前依据 legacy scope 拒绝请求，导致任务卡在 `queued` 并可能让历史结果恢复视图误判为 pending。

## 3. 费用及调用审计对照（主场景实测）

| 指标 | 首次分析（phase1） | 卸载重装恢复（phase2） |
|---|---:|---:|
| UploadGrant（代理 `POST /uploads/audio`） | 1 | 0 |
| complete upload（代理 `/uploads/audio/{id}/complete`） | 1 | 0 |
| Mock OSS PUT | 1 | 0 |
| CreateJob（代理 `POST /analysis-jobs`） | 1 | 0 |
| ASR 调用（Mock：submit/task/result） | 1 / 1 / 1 | 0 / 0 / 0 |
| LLM 调用（Mock：summary/highlight） | 1 / 1 | 0 / 0 |
| 新任务数 | 1 | 0（总计仍 1） |
| 预算账本新增支出 | 3520 micros（CNY 0.00352 模拟） | 0（`spent=3520, reserved=0, unknown=0` 不变） |
| 真实供应商付费 | 0 | 0 |

账本 / 调用 / Worker 核对：

- `mobile_budget`：`limit=5000000, spent=3520, reserved=0, unknown=0, guard_state=ok`；
- `mobile_budget_calls`：`asr=settled(actual 2400)`、`summary=settled(560)`、`highlight=settled(560)`；
- Worker `mobile_stages`：`transcribing/normalizing/summarizing/highlighting` 均 `completed`；
- `mobile_actions`：`create=1, grant=1`；`mobile_uploads=1`；`mobile_jobs=1`；
- OSS 操作日志：首次 `PUT=1`，恢复阶段 `PUT=0`；
- 所有计数均来自宿主读取的 `e2e-report.json`（SQLite/代理日志/供应商计数），非预期值填写。

## 4. 前后端任务与结果对照

| 项 | Android 设备恢复结果 | 后端 SQLite/API |
|---|---|---|
| jobId | `job_b98191ca0ea09c5c036890b934654d61` | 同 jobId，`owner_id=alice`，`live_id=1341159893559480320` |
| resultVersion | `2` | `mobile_jobs.result_version=2`；`mobile_results` 含 v1/v2 |
| 摘要 hash | `e6697ac1...91fafb9` | 与设备一致（Android 模型严格解析后端快照） |
| 高光 hash | `8e7c9a52...d6c93` | 与设备一致 |
| 任务状态 | `completed` | `completed` |
| pending 场景 | jobId `job_f41067dd...42b5d8`，恢复时 `summarizing` | 同 jobId，SQLite 同状态；Worker 完成后 `completed v2` |
| 重新分析（grant） | 恢复后 v2 → 主动重新分析 v3 | `mobile_results` v1/v2 hash 不变 + 新增 v3 |

## 5. 测试截图与脱敏证据

- 界面截图（真实 Compose 屏幕 + 状态夹具，非真实后端数据）：
  - [ai04-cloud-checking.png](evidence/screenshots/ai04-cloud-checking.png)
  - [ai04-cloud-failed.png](evidence/screenshots/ai04-cloud-failed.png)
  - [ai04-recovered-results.png](evidence/screenshots/ai04-recovered-results.png)
- 设备端脱敏 JSON：`evidence/main/phase1|phase2|faults|restart|legacy-gate-evidence.json`、`evidence/pending/pending1|2|3-evidence.json`、`evidence/reanalysis/phase1|phase2|reanalysis-evidence.json`。
- 宿主汇总脱敏 JSON：[e2e-report.json](evidence/e2e-report.json)（SQLite 任务/结果 hash、代理计数、预算账本、供应商调用、卸载记录、故障/重启/重新分析证据）。
- 已检查证据目录不包含 access token、密码或签名地址。

## 6. 验收标准清单

| # | 标准 | 结果 | 证据 |
|---:|---|---|---|
| 1 | 完整卸载重装后恢复成功 | PASS（结果/版本/摘要/高光） | main `phase2-evidence.json`、uninstall 记录 |
| 2 | 不依赖本地 jobId | PASS | 卸载后 `localDataCleared=true`，仅 liveId 查询恢复 |
| 3 | 不依赖原本地数据库 | PASS | 凭据/快照/审核/绑定/操作日志全部不存在 |
| 4 | 同账号数据正确恢复 | PASS | alice 重登恢复同 jobId/v2/同 hash |
| 5 | 不同账号严格隔离 | PASS | bob `not_found`、无 jobId 泄露、sync 被拒 |
| 6 | 已完成任务不重复创建 | PASS | 恢复 delta `CreateJob=0`，jobs=1 |
| 7 | 已完成任务不重复上传 | PASS | 恢复 delta `UploadGrant=0/completed=0/OSS PUT=0` |
| 8 | 不重复 ASR | PASS | 恢复 delta 供应商调用 `{}` |
| 9 | 不重复 LLM | PASS | 恢复 delta 供应商调用 `{}` |
| 10 | 不产生额外 AI 费用 | PASS | 预算 `spent=3520/reserved=0/unknown=0` 不变 |
| 11 | pending 任务可以恢复 | PASS | LLM 在途卸载重装后 `pending:summarizing`，原 jobId，Worker 完成原任务 |
| 12 | 用户审核数据完整 | **FAIL** | `localReviewRecovered=false, loadType=Missing`，编辑范围 1500–4500ms 丢失 |
| 13 | 网络异常不会误触发新任务 | PASS | `drop_response`/超时均失败但非 not_found；重试成功；全程 UploadGrant/CreateJob/供应商 delta=0 |
| 14 | 主动重新分析仍遵循授权及预算门禁 | **CONDITIONAL** | grant 策略：授权 scope 含 `highlight_reanalysis`，通过并生成 v3、保留 v1/v2；legacy 策略：授权拒绝生效但任务卡 `queued`（缺陷） |

## 7. 缺陷与风险清单

| ID | 级别 | 描述 | 影响 | 建议 |
|---|---|---|---|---|
| AI04-E2E-D1 | 阻断 | 逐条高光审核状态/用户调整后的时间范围只存在 Android 本地审核文件，未上云；完整卸载重装后 `Missing` | E2E-02 预期“用户审核后的高光范围正确恢复”失败 | 需要新增后端审核状态持久化（或版本化审核快照）与恢复合并协议，并在客户端重新走授权/冲突合并；不能伪造数据 |
| AI04-E2E-D2 | 高 | Legacy 授权 (`g4b-one-job-v1`) 下 `mobile_highlight_reanalysis_enabled=true` 时，API 接受重新分析并入队，Worker 以 `authorization_scope_mismatch` 拒绝，任务永久 `queued`，by-live 返回 `pending:queued:v2` | 历史任务恢复视图被卡住的 pending 覆盖；任务需要人工清理 | API 入队前按 legacy scope 拒绝并返回明确错误（或 legacy 策略下不宣告/不允许 `highlight_reanalysis`）；Worker 拒绝后应让任务进入明确失败/拒绝终态而不是停留 queued |
| AI04-E2E-R1 | 中 | 本轮真机 E2E 走生产 Repository/文件存储/网络/API/Worker，但未在真实后端下人工逐步点击 UI；自动云端查询入口由 JVM ViewModel 测试与 Compose 设备测试覆盖，截图为状态夹具 | 仍存在 UI 连接层与真实后端的手工交互未逐屏验证 | 发布前在真实隔离后端上补一次手工 UI 冒烟（打开直播→自动恢复结果/审核展示） |
| AI04-E2E-R2 | 低 | 仅一台 HUAWEI Android 12/API 31 设备；未覆盖多品牌/API 28-37 | 设备兼容性矩阵不足 | 发布前补低版本与另一方品牌真机冒烟 |
| AI04-E2E-R3 | 低 | 重新分析在本次模拟中复用了既有扫描调用，无新增供应商调用/预算支出但产生 v3 | 若产品预期重新分析必须触发新 LLM 建议，需要确认缓存/复用语义 | 产品与后端确认“重新分析是否必须重新调用 LLM”；当前未额外收费但版本内容来源需可解释 |

## 8. 最终结论

**FAIL**：按“必须全部满足”的验收标准，以下两项未完全满足：

1. 用户逐条审核状态与调整后的高光范围在真实卸载重装后未能恢复（E2E-02 失败，根因是后端缺少审核状态持久化契约/存储）。
2. legacy 授权策略下主动重新分析存在 API 接受后 Worker 拒绝导致任务卡 `queued` 的缺陷。

除上述两项外，核心链路全部通过真机 + 真实本地 API/Worker + 独立 SQLite + Fake OSS + Mock 供应商验证：

- 真实 `adb uninstall` + 重装 + 重新登录后，仅凭账号 + 直播 ID 恢复同 jobId、v2 结果与摘要/高光 hash；
- 不依赖本地 jobId/数据库/缓存/原音频；
- 恢复阶段 UploadGrant/CreateJob/ASR/LLM/新增任务/预算支出全部为 0；
- 账号 A/B 严格隔离；
- LLM 调用在途卸载重装可恢复 pending 并由原 Worker 完成原任务，供应商调用未重复；
- 查询响应丢失/超时不会误判 not_found 或创建新任务，API/Worker 重启后可继续恢复；
- grant 策略下主动重新分析遵循授权 scope 并生成 v3、保留旧 v1/v2。

将结论升级为 PASS 的前置条件：修复 D1（云端审核状态持久化与恢复）与 D2（legacy reanalysis 门前拒绝/任务终态处理），并重新执行本 E2E 脚本取得全部通过证据。
