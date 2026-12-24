# AI-04-E2E 联合验收报告（AI-04-FIX-02 重跑）

- 验收日期：2026-12-24（Asia/Shanghai）
- Android 分支：`feat/ai-04-cloud-analysis-recovery`（追加到原 Android PR #183：Review Fix 01 + FIX-02）
- 后端分支：`feat/ai-04-cloud-analysis-persistence`（追加到原 Backend PR #24：Review Fix 01 + FIX-02）
- 真机设备：**OPPO PGFM10 / Android 16 / API 36 / 1240×2772**
- 隔离环境：真实设备 Debug APK `com.pockt48.lrc_to_cc_video.debug` + 真实 FastAPI API 进程 + 真实 Worker 进程 + 独立 SQLite + 磁盘 Fake OSS + Mock ASR/LLM 传输层 + 本地 TLS 终止代理 + 端口计数/故障注入
- 真实付费供应商调用：**0 次**；真实费用：**0 元**（全部为 Mock/磁盘 Fake，未访问外部网络）
- 复现脚本：[run_e2e.py](scripts/run_e2e.py)、[runtime_wrapper.py](scripts/runtime_wrapper.py)
- 设备端 E2E：[Ai04CloudRecoveryE2eDeviceTest.kt](file:///Users/xli62/AndroidStudioProjects/Lrctoccvideo/app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/ai/Ai04CloudRecoveryE2eDeviceTest.kt)
- 原始脱敏证据：[e2e-report.json](evidence/e2e-report.json) 及 `evidence/` 目录（本轮实际执行 `startedAt=2026-12-24T10:03:16+0800`，`finishedAt=2026-12-24T10:08:05+0800`）
- **最终结论：PASS**
  - D1（审核上云/卸载重装恢复/冲突/迁移）、D2（Legacy 授权重新分析拒绝/无 queued/Worker 明确终态）、原 AI-04 核心恢复用例全部 PASS。
  - FIX-02 要求的两组真实隔离环境 E2E：场景 A（Legacy）与场景 B（Grant v2），含 API/Worker 重启后复验，全部 PASS。

## 1. 测试方法与安全边界

1. 宿主脚本启动后端隔离沙箱（`scripts/mobile_e2e_fake`，`MOBILE_E2E_FAKE=1`，沙箱位于临时目录，拒绝真实密钥、不加载 `.env`、不构造真实 OSS）。
2. 真实 Debug APK / AndroidTest APK 走**生产代码路径**：`DefaultAiRepository`、`HttpAiMobileApi`、`HttpAiOssClient`、`OkHttpAiHttpTransport`、`MediaExtractorAudioExtractor`、`MessageDigestAiAudioDigester`，持久化根目录 `noBackupFilesDir/ai`，HTTPS + 证书 pinning → `adb reverse` → 本地 TLS 代理 → API → 独立 SQLite/Worker。
3. 卸载重装使用真实 `adb uninstall`，核对包不再列出、外部数据目录 `absent`，重装后仅凭直播 ID 与重新登录恢复，不传递任何旧 jobId。
4. 供应商为 `httpx.MockTransport`；OSS 为磁盘 Fake；计数来自真实 SQLite/代理日志/供应商计数文件。
5. 本轮新增：Legacy 策略能力与本地/API 拒绝、Legacy 拒绝后 API/Worker 重启复验、Grant 重分析后 API/Worker 重启复验。

## 2. 核心验收场景结果

### E2E-01 首次分析 + 保存人工审核：PASS

真机 `main/phase1`（`alice`，`liveId=1341159893559480320`）：

| 项 | 实测值 |
|---|---|
| account_id | `alice`（服务端 user id `8621de61-4316-4e5e-8c9f-cf097df9a63e`） |
| job_id | `job_fdcee0d5591f88b5bbd963633ee24999` |
| result_version | `2`（保留下方 v1/v2 快照） |
| summary Hash | `e6697ac1b78a504bbe48006d9958d886ee95e10de57c6cdd5970b6cfa91fafb9` |
| highlights Hash | `5ad9f1f86afec4c71aecfb7f4413b07c0a68ee02b13795328022a73d43784081` |
| 高光原始范围 | `1000–5000 ms` |
| 用户修改后范围 | `1500–4500 ms`（Adopted；本地 + 云端审核） |
| 云端审核版本 | `review_version=1, base_result_version=2, result_version=2` |
| upload_id | `up_6686957618d5ea57030dbb2dd4fe2525` |

调用与预算（宿主读取）：代理 UploadGrant=1/complete=1/PUT=1/CreateJob=1/by-live=0/review GET=1/review PUT=1；供应商调用各 1 次；预算 `limit=5,000,000, spent=3520 micros, reserved=0, unknown=0, guard_state=ok`；真实付费 0。

### E2E-02 完整卸载重装 + 仅凭直播 ID 恢复（含审核）：PASS

真实卸载 `uninstalled=true, packageListed=false, externalDataDir=absent`，phase2 确认 `localDataCleared=true`。

- 恢复 `job_fdcee0d...e24999`、`resultVersion=2`、摘要/高光 hash 与首次一致；
- 云端审核恢复并写回本地：`cloudReviewRecovered=true`、`localReviewRecovered=true`、`reviewMatchesExactly=true`、范围 `1500–4500ms`、`Adopted`；
- 增量：`UploadGrant=0, complete=0, CreateJob=0, mock_oss_put=0, review PUT=0, review GET=2`，供应商调用 `{}`，预算 `spent=3520` 不变，`jobs=1, uploads=1`。

### E2E-03 账号隔离：PASS

`bob` 查询同 liveId：`not_found`、无 jobId/结果泄露；读取账号 A 云端审核被拒、同步 A 的 job 被拒；切回 `alice` 正常恢复。

### E2E-04 任务进行中恢复（LLM 在途卸载重装）：PASS

`pending` 场景（`job_91f9a773737f1485da36ef32f42b770a`）：卸载时 `summarizing`，重装仅凭 liveId 恢复 `pending:summarizing` 且同 jobId；恢复阶段 `UploadGrant=0/CreateJob=0`、供应商调用 delta 0；Worker 完成原任务后 `pending3` 返回 `completed`，累计调用仍各 1 次。

### E2E-05 网络故障、响应丢失、超时、API/Worker 重启：PASS

`drop_response` / 超时均返回网络失败而非 `not_found`；重试恢复 `completed` 且摘要/高光 hash 一致；重启 API + Worker 后查询仍 `completed:v2`、云端审核 `1500–4500ms` 恢复，`review PUT=0`、供应商增量 `{}`。

### E2E-06 场景 A：Legacy 授权重新分析：PASS

主沙箱为 Legacy 策略（`g4b-one-job-v1`），任务 `job_fdcee0d...e24999`：

| 检查项 | 实测 |
|---|---|
| Android 能力识别 | `canReanalyzeHighlights=false`，`highlights` 仍可用 |
| Android 本地拒绝 | repository 返回 `CapabilityDisabled`，不发送重分析 HTTP、不进入排队 |
| API 直接拒绝 | 直接调用返回 **403 `authorization_scope_mismatch`**（`reanalyzeRejected=true`） |
| 是否创建 queued | 否：`jobs_count=1, state=completed, result_version=2`；无新 `highlight_runs`/`actions` |
| 预算/调用/审核 | 供应商 `{}`、预算不变、审核行不变、`highlight_runs` 不变 |
| by-live | `completed:v2` 且原结果可读 |
| 重启 API/Worker 后（`legacy-gate-restart`） | 仍 `completed:v2`，能力仍为 false，`syncJob=completed`，高光保留；重启阶段 `UploadGrant=0/CreateJob=0/reanalyze=0/by-live=1/review PUT=0`，供应商 `{}`，v1/v2 结果 hash 与审核行不变 |

### E2E-07 场景 B：Grant v2 重新分析 + 重启：PASS

独立沙箱 `g4b-multi-grant-v2`，任务 `job_5d93cbc934e772ad9a243f5ef5754e99`：

- 授权含 `analysis,highlights,highlight_reanalysis`；能力 `canReanalyzeHighlights=true`；
- 卸载重装恢复结果与审核（`reviewMatchesExactly=true`，`review PUT=0`）；
- 主动重新分析：`result_version 2→3`；v1/v2 payload hash 保持 `559b0030...` / `9128698b...`，新增 v3 `7206655c...`；
- 审核迁移：`base_result_version=2, result_version=3, review_version 1→2`，范围 `1500–4500ms`、`adopted`；
- 预算/调用：`spent=3520/reserved=0/unknown=0` 不变，供应商 `{}`，`CreateJob=0, UploadGrant=0`，`reanalyze=1`；
- 重启 API/Worker 后（`reanalysis-restart`）：`completed:v3`、`syncStatus=completed`、审核仍迁移至 v3 且区间/版本不回退；重启阶段 `reanalyze=0/by-live=1/review PUT=0`、供应商 `{}`、v1/v2/v3 hash 完整保留。

### E2E-08 两设备并发审核冲突：PASS

设备 A 更新（`review_version 1→2`, `1600–4400ms`）；设备 B 旧版本 409 `review_conflict`；B 刷新后更新成功（`2→3`, `1700–4300ms`）；A 再以旧版本回写 409 `review_conflict`；最终保留 `1700–4300ms`、`review_version=3`，结果 hash 与预算不变；`review GET=3/review PUT=4/CreateJob=0`。

## 3. 费用及调用审计对照

| 指标 | 首次分析 | 卸载重装恢复 | Legacy 拒绝+重启 | Grant 重分析+重启 |
|---|---:|---:|---:|---:|
| UploadGrant / CreateJob | 1 / 1 | 0 / 0 | 0 / 0 | 0 / 0 |
| 重分析 API 请求 | 0 | 0 | 1（403 拒绝） | 1 |
| ASR / LLM 新调用 | 各 1 | 0 | 0 | 0 |
| 预算新增支出 | 3520 micros | 0 | 0 | 0（累计仍 3520） |
| 真实供应商付费 | 0 | 0 | 0 | 0 |

## 4. 验收标准清单

| # | 标准 | 结果 |
|---:|---|---|
| 1-11 | 跨安装恢复、账号隔离、不重复上传/创建/ASR/LLM/预算、pending 恢复、网络故障/重启 | PASS |
| 12 | 审核数据完整恢复（D1） | PASS |
| 13 | 网络异常不误触发新任务 | PASS |
| 14 | Legacy 重新分析前置拒绝、无 queued（D2） | PASS |
| 15 | Grant v2 重分析生成新版本并保留历史版本、预算/授权账本正确 | PASS |
| 16 | 两设备并发审核冲突 | PASS |
| 17 | 结果版本迁移不丢审核区间 | PASS |
| 18 | FIX-02 场景 A：Legacy 能力识别、本地+API 拒绝、重启后 completed 保持 | PASS |
| 19 | FIX-02 场景 B：Grant 合法重分析、重启后最终状态与历史版本保持 | PASS |

## 5. 证据索引

- 宿主汇总：[e2e-report.json](evidence/e2e-report.json)
- 设备端：`evidence/main/phase1|phase2|faults|restart|legacy-gate|legacy-gate-restart|review-conflict-evidence.json`、`evidence/pending/pending1|2|3-evidence.json`、`evidence/reanalysis/phase1|phase2|reanalysis|reanalysis-restart-evidence.json`
- 截图：`evidence/screenshots/ai04-cloud-checking.png`、`ai04-cloud-failed.png`、`ai04-recovered-results.png`（状态夹具，非本轮后端实时 UI）
- 已检查证据目录不含 access token、密码或签名地址。

## 6. 最终缺陷清单与遗留

| ID | 级别 | 描述 | 状态 |
|---|---|---|---|
| AI04-E2E-D1 | 阻断 | 人工审核未上云、卸载重装丢失 | **已关闭**（Review Fix 01 + 本轮复验） |
| AI04-E2E-D2 | 高 | Legacy 重新分析被 API 接受、Worker 拒绝、任务永久 queued | **已关闭**（FIX-02：能力不宣告 + API 403 + Worker 永久/临时错误分类 + 重启复验） |
| AI04-E2E-R1 | 中 | 真实后端 UI 手工逐屏冒烟未执行 | 待验证（发布前补充） |
| AI04-E2E-R2 | 低 | 仅 OPPO Android 16/API 36 单设备，未覆盖 API 28–35 及其他品牌 | 待验证 |
| AI04-E2E-R3 | 低 | 重新分析复用既有扫描调用，无新增 Provider 调用但生成新版本 | 待产品确认语义 |
| AI04-FIX02-R4 | 低 | 生产库历史 queued 异常任务数量未检查（未访问生产库）；上线后由 Worker 首次领取安全终结，建议先用只读 SQL 核对 | 待上线前核对 |
