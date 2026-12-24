# AI-04-E2E 联合验收报告（AI-04-FIX-01 / FINAL-FIX-02 回归）

- 验收日期：2026-12-24（Asia/Shanghai）
- Android 分支：`feat/ai-04-cloud-analysis-recovery`（追加到原 Android PR #183：Review Fix 01 + FIX-02 + AI-04-FIX-01）
- 后端分支：`feat/ai-04-cloud-analysis-persistence`（追加到原 Backend PR #24：Review Fix 01 + FIX-02 + AI-04-FIX-01）
- 真机设备：**OPPO PGFM10 / Android 16 / API 36 / 1240×2772**
- 隔离环境：真实设备 Debug APK `com.pockt48.lrc_to_cc_video.debug` + 真实 FastAPI API 进程 + 真实 Worker 进程 + 独立 SQLite + 磁盘 Fake OSS + Mock ASR/LLM 传输层 + 本地 TLS 终止代理 + 端口计数/故障注入
- 真实付费供应商调用：**0 次**；真实费用：**0 元**（全部为 Mock/磁盘 Fake，未访问外部网络）
- 复现脚本：[run_e2e.py](scripts/run_e2e.py)、[runtime_wrapper.py](scripts/runtime_wrapper.py)
- 设备端 E2E：[Ai04CloudRecoveryE2eDeviceTest.kt](file:///Users/xli62/AndroidStudioProjects/Lrctoccvideo/app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/ai/Ai04CloudRecoveryE2eDeviceTest.kt)
- 原始脱敏证据：[e2e-report.json](evidence/e2e-report.json) 及 `evidence/` 目录（本轮实际执行 `startedAt=2026-12-24T12:00:22+0800`，`finishedAt=2026-12-24T12:03:17+0800`）
- **最终结论：PASS**
  - AI-04-FIX-01 新增验收：接受 1 条高光修改为 `1500–4500ms`、拒绝 1 条高光，真实 `adb uninstall` + 重装 + 重新登录 + 仅凭账号与 `liveId` 完整恢复全部人工审核状态、编辑区间与 `resultVersion`；恢复阶段 UploadGrant / CreateJob / ASR / LLM / 预算增量均为 0。
  - 原 AI-04 核心恢复用例、Review Fix 01 冲突/迁移用例、FIX-02 Legacy/Grant 场景 A/B 全部保持 PASS。

## 1. 测试方法与安全边界

1. 宿主脚本启动后端隔离沙箱（`scripts/mobile_e2e_fake`，`MOBILE_E2E_FAKE=1`，沙箱位于临时目录，拒绝真实密钥、不加载 `.env`、不构造真实 OSS）。
2. 真实 Debug APK / AndroidTest APK 走**生产代码路径**：`DefaultAiRepository`、`HttpAiMobileApi`、`HttpAiOssClient`、`OkHttpAiHttpTransport`、`MediaExtractorAudioExtractor`、`MessageDigestAiAudioDigester`，持久化根目录 `noBackupFilesDir/ai`，HTTPS + 证书 pinning → `adb reverse` → 本地 TLS 代理 → API → 独立 SQLite/Worker。
3. 卸载重装使用真实 `adb uninstall`，核对包不再列出、外部数据目录 `absent`；重装后仅凭直播 ID 与重新登录恢复，不传递任何旧 jobId；phase2 断言本地凭据、快照、审核、绑定、操作日志全部不存在。
4. 供应商为 `httpx.MockTransport`（本轮 ASR Mock 返回两条高光片段，满足标准 20% 预算）；OSS 为磁盘 Fake；计数来自真实 SQLite/代理日志/供应商计数文件。
5. OPPO/ColorOS 安装确认页在测试期间由临时 watcher 自动点击，测试结束已恢复 `com.oplus.appdetail`、`com.coloros.securityguard`、`oplus_customize_apk_prescan_switch`、`install_non_market_apps` 原始状态。

## 2. 核心验收场景结果

### E2E-01 首次分析 + 批量保存人工审核（接受 + 拒绝 + 编辑区间）：PASS

真机 `main/phase1`（`alice`，`liveId=1341159893559480320`）：

| 项 | 实测值 |
|---|---|
| account_id | `alice`（服务端 user id `5c1bf55a-00e0-493d-a904-9a75a0103b55`） |
| job_id | `job_a81b5d1f057fff08c920f331f2538d40` |
| result_version | `2`（保留下方 v1/v2 快照） |
| summary Hash | `7a3542cbe67e99253cf2bba4d7c52326794c8bcc5e429383a81984a2d4057f59` |
| highlights Hash | `18324b43bdf57f13f46f44d635527ee319246bd8ef171096c4ec945664a63543` |
| 高光数量 | `2` |
| 高光 1（接受）原始范围 | `1000–5000 ms` → 用户修改为 `1500–4500 ms`（Adopted） |
| 高光 2（拒绝）原始范围 | `3500–6500 ms` → 拒绝，无编辑区间（Rejected） |
| 云端审核版本 | 两条均 `review_version=1, base_result_version=2, result_version=2` |
| 同步接口 | `PUT /api/mobile/v1/analysis-jobs/{id}/highlight-reviews`（批量，1 次）；单条 PUT = 0 |
| upload_id | `up_5215ffec8057b80c26c380bc1b6507fb` |

调用与预算（宿主读取）：代理 UploadGrant=1/complete=1/PUT=1/CreateJob=1/by-live=0/review GET=1/review single PUT=0/review batch PUT=1；供应商调用 ASR submit/task/result 各 1、LLM summary/highlight 各 1；预算 `limit=5,000,000, spent=3520 micros, reserved=0, unknown=0, guard_state=ok`；真实付费 0。数据库两条审核行：接受行 `status=adopted, edited_start_ms=1500, edited_end_ms=4500, review_version=1`；拒绝行 `status=rejected, edited_start_ms=NULL, edited_end_ms=NULL, review_version=1`。

### E2E-02 完整卸载重装 + 仅凭账号和直播 ID 恢复结果及全部人工审核：PASS

真实卸载 `uninstalled=true, packageListed=false, externalDataDir=absent`，phase2 确认 `localDataCleared=true`（本地审核文件、快照、凭据、绑定、操作日志均不存在）。

- 恢复 `job_a81b5d1f...2538d40`、`resultVersion=2`、摘要/高光 hash 与首次一致；
- 云端恢复 2 条审核并写回本地缓存：`cloudReviewCountRestored=2`、`localReviewCountRestored=2`、`localReviewRecovered=true`；
- 接受行：`h_3e555e48...9e1613`，`status=adopted`，`edited=1500–4500ms`，`reviewMatchesExactly=true`；
- 拒绝行：`h_434af5eb...553f03`，`status=rejected`，`edited=null`，`rejectedMatchesExactly=true`；
- 增量：`UploadGrant=0, complete=0, CreateJob=0, mock_oss_put=0, review single PUT=0, review batch PUT=0, review GET=2`，供应商调用 `{}`，预算 `spent=3520` 不变，`jobs=1, uploads=1`，数据库审核行与卸载前完全一致。

### E2E-03 账号隔离：PASS

`bob` 查询同 liveId：`not_found`、无 jobId/结果泄露；读取账号 A 云端审核被拒、同步 A 的 job 被拒；切回 `alice` 正常恢复。

### E2E-04 任务进行中恢复（LLM 在途卸载重装）：PASS

`pending` 场景（`job_372cc6a4ebd761ca844161e18bdea5bd`）：卸载时 `summarizing`，重装仅凭 liveId 恢复 `pending:summarizing` 且同 jobId；恢复阶段 `UploadGrant=0/CreateJob=0`、供应商调用 delta 0；Worker 完成原任务后 `pending3` 返回 `completed`，累计调用仍各 1 次。

### E2E-05 网络故障、响应丢失、超时、API/Worker 重启：PASS

`drop_response` / 超时均返回网络失败而非 `not_found`；重试恢复 `completed` 且摘要/高光 hash 一致；重启 API + Worker 后查询仍 `completed:v2`，云端两条审核（`adopted 1500–4500ms` + `rejected`）完整恢复，`review single PUT=0 / batch PUT=0`、供应商增量 `{}`。

### E2E-06 场景 A：Legacy 授权重新分析：PASS

主沙箱为 Legacy 策略（`g4b-one-job-v1`），任务 `job_a81b5d1f...2538d40`：

| 检查项 | 实测 |
|---|---|
| Android 能力识别 | `canReanalyzeHighlights=false`，`highlights` 仍可用 |
| Android 本地拒绝 | repository 返回 `CapabilityDisabled`，不发送重分析 HTTP、不进入排队 |
| API 直接拒绝 | 直接调用返回 **403 `authorization_scope_mismatch`**（`reanalyzeRejected=true`） |
| 是否创建 queued | 否：`jobs_count=1, state=completed, result_version=2`；无新 `highlight_runs`/`actions` |
| 预算/调用/审核 | 供应商 `{}`、预算不变、两条审核行不变、`highlight_runs` 不变 |
| by-live | `completed:v2` 且原结果可读 |
| 重启 API/Worker 后（`legacy-gate-restart`） | 仍 `completed:v2`，能力 false，`syncJob=completed`，高光与两条审核（含 rejected）保留；重启阶段 `UploadGrant=0/CreateJob=0/reanalyze=0/by-live=1/review PUT=0`，供应商 `{}`，v1/v2 hash 与审核行不变 |

### E2E-07 场景 B：Grant v2 重新分析 + 重启：PASS

独立沙箱 `g4b-multi-grant-v2`，任务 `job_79a6f01a...6503f3`：

- 授权含 `analysis,highlights,highlight_reanalysis`；能力 `canReanalyzeHighlights=true`；
- 卸载重装恢复结果与两条审核（`reviewMatchesExactly=true`、`rejectedMatchesExactly=true`，`review PUT=0`）；
- 主动重新分析：`result_version 2→3`；v1/v2/v3 payload hash `89f61e76...` / `49d32df0...` / `c9560d43...` 保留（旧版本 hash 未变化）；
- 审核迁移：两条均 `base_result_version=2, result_version=3, review_version 1→2`；接受行保留 `1500–4500ms`、`adopted`；拒绝行保持 `rejected` 且无编辑区间；
- 预算/调用：`spent=3520/reserved=0/unknown=0` 不变，供应商 `{}`，`CreateJob=0, UploadGrant=0`，`reanalyze=1`；
- 重启 API/Worker 后（`reanalysis-restart`）：`completed:v3`、`syncStatus=completed`、两条审核仍迁移至 v3 且区间/状态/版本不回退；重启阶段 `reanalyze=0/by-live=1/review PUT=0`、供应商 `{}`、v1/v2/v3 hash 完整保留。

### E2E-08 两设备并发审核冲突：PASS

设备 A 更新接受行（`review_version 1→2`, `1600–4400ms`）；设备 B 旧版本 409 `review_conflict`；B 刷新后更新成功（`2→3`, `1700–4300ms`）；A 再以旧版本回写 409 `review_conflict`；最终接受行保留 `1700–4300ms`、`review_version=3`；同时被拒绝审核行仍为 `rejected`、无编辑区间、版本不变；结果 hash 与预算不变；`review GET=3 / single PUT=4 / batch PUT=0 / CreateJob=0`。

## 3. 费用及调用审计对照

| 指标 | 首次分析 | 卸载重装恢复 | Legacy 拒绝+重启 | Grant 重分析+重启 |
|---|---:|---:|---:|---:|
| UploadGrant / CreateJob | 1 / 1 | 0 / 0 | 0 / 0 | 0 / 0 |
| 重分析 API 请求 | 0 | 0 | 1（403 拒绝） | 1 |
| ASR / LLM 新调用 | 各 1 | 0 | 0 | 0 |
| 预算新增支出 | 3520 micros | 0 | 0 | 0（累计仍 3520） |
| 人工审核写入（batch / single） | 1 / 0 | 0 / 0 | 0 / 0 | 0 / 0 |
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
| 17 | 结果版本迁移不丢审核区间与拒绝状态 | PASS |
| 18 | FIX-02 场景 A：Legacy 能力识别、本地+API 拒绝、重启后 completed 保持 | PASS |
| 19 | FIX-02 场景 B：Grant 合法重分析、重启后最终状态与历史版本保持 | PASS |
| 20 | AI-04-FIX-01：接受 1 条 + 拒绝 1 条 + 编辑为 `1500–4500ms`，真实卸载重装后全部恢复 | PASS |
| 21 | AI-04-FIX-01：恢复仅凭账号 + liveId，不依赖卸载前本地文件 | PASS |
| 22 | AI-04-FIX-01：恢复阶段 UploadGrant/CreateJob/ASR/LLM/预算增量均为 0 | PASS |

## 5. 证据索引

- 宿主汇总：[e2e-report.json](evidence/e2e-report.json)
- 设备端：`evidence/main/phase1|phase2|faults|restart|legacy-gate|legacy-gate-restart|review-conflict-evidence.json`、`evidence/pending/pending1|2|3-evidence.json`、`evidence/reanalysis/phase1|phase2|reanalysis|reanalysis-restart-evidence.json`
- 关键字段：`phase1-evidence.json` 含 `highlightId`/`editedStartMs=1500`/`editedEndMs=4500`/`rejectedHighlightId`/`rejectedStatus=rejected`/`cloudReviewsPersisted=2`；`phase2-evidence.json` 含 `cloudReviewCountRestored=2`/`localReviewCountRestored=2`/`reviewMatchesExactly=true`/`rejectedMatchesExactly=true`/`localDataCleared=true`。
- 审核同步/本地保存竞态（AI-04-FINAL-FIX / FINAL-FIX-02）不在 E2E 外部流程中新增步骤，由 JVM 可控挂起网络与磁盘保存回归测试覆盖（上一轮 6 项并发回归保留 + 本轮 T01–T07 7 项及 `FileAiHighlightReviewStore` 乱序写入 1 项，全量 **1199 passed**），本次 E2E 回归同时确认原有断言未降低。
- 推荐面与数据契约：后端 `docs/ai-04/README.md` 第 10 节、`docs/ai-04-review-fix-01/README.md` 第 7 节；Android `docs/management/ai-04/README.md` 第 9 节；OpenAPI `docs/phase-11.1/mobile-v1.openapi.json`、`docs/phase-11.4/mobile-v1.openapi.json`。
- 已检查证据目录不含 access token、密码或签名地址。

## 6. 最终缺陷清单与遗留

| ID | 级别 | 描述 | 状态 |
|---|---|---|---|
| AI04-E2E-D1 | 阻断 | 人工审核未上云、卸载重装丢失 | **已关闭**（Review Fix 01 + AI-04-FIX-01 批量/created_ms/双高光真机重跑复验） |
| AI04-E2E-D2 | 高 | Legacy 重新分析被 API 接受、Worker 拒绝、任务永久 queued | **已关闭**（FIX-02：能力不宣告 + API 403 + Worker 永久/临时错误分类 + 重启复验） |
| AI04-E2E-R1 | 中 | 真实后端 UI 手工逐屏冒烟未执行 | 待验证（发布前补充） |
| AI04-E2E-R2 | 低 | 仅 OPPO Android 16/API 36 单设备，未覆盖 API 28–35 及其他品牌 | 待验证 |
| AI04-E2E-R3 | 低 | 重新分析复用既有扫描调用，无新增 Provider 调用但生成新版本 | 待产品确认语义 |
| AI04-FIX01-R4 | 低 | 生产数据库迁移 049 与备份恢复演练未执行（按要求禁止访问生产） | 待上线前执行并保留备份 |
| AI04-FIX02-R5 | 低 | 生产库历史 queued 异常任务数量未检查（未访问生产库）；上线后由 Worker 首次领取安全终结，建议先用只读 SQL 核对 | 待上线前核对 |
