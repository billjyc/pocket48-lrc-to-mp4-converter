# AI-04 Review Fix 01：Android 云端审核同步与恢复（进度记录）

- 分支：`fix/ai-04-review-fix-01`（基于 `feat/ai-04-cloud-analysis-recovery` / `9352805`）
- 日期：2026-12-24
- 范围：只处理 D1（逐条高光审核云端持久化、跨安装恢复、离线待同步、冲突处理）及配套 E2E 延展；不重写 AI-04。

## 1. 数据模型与本地缓存（向后兼容）

- `AiHighlightReview` 新增可选字段（旧构造函数与本地文件兼容）：
  - `reviewVersion`：云端审核版本；0 表示尚未上云；
  - `baseResultVersion`：用户编辑所基于的结果版本；
  - `pendingSync` / `pendingRequestId`：离线未同步标记与稳定幂等键。
- `AiClipCodec` 审核文件向后兼容：新字段仅在非默认时写入；旧版本文件缺少字段时按 `0 / false / null` 解码，不损坏历史记录。
- 新增云端模型：`AiCloudHighlightReview`、`AiCloudReviewSnapshot`、`AiCloudReviewUpdate`。

## 2. 云端 API 接入

- `AiMobileApi` / `HttpAiMobileApi` / `GatedAiMobileApi` 新增：
  - `GET /api/mobile/v1/analysis-jobs/{job_id}/highlight-reviews`
  - `PUT /api/mobile/v1/analysis-jobs/{job_id}/highlight-reviews/{highlight_id}`（Bearer + `Idempotency-Key` + 严格 JSON）
- `AiJsonCodec` 新增严格请求/响应编解码（未知字段、类型不符、非法状态、缺字段、非法区间均拒绝）。
- `AiRepository` / `DefaultAiRepository` 新增 `highlightReviews(jobId)` 与 `updateHighlightReview(jobId, highlightId, requestId, request)`；保持会话代次/401 失效/账号范围校验；不写入 AI 原始结果。
- `DisabledAiRepository` / `FakeAiRepository` 明确返回不可用（Fake 演示模式保持本地审核行为不变，不发起网络）。

## 3. 恢复优先级、离线同步与冲突处理

恢复优先级（`AiHighlightReviewRules.mergeCloud` + `AiWorkspaceViewModel.ensureJobExtras`）：

1. 云端最新分析结果（沿用 AI-04 恢复流程）；
2. 云端最新有效人工审核记录；
3. 本地未同步审核记录（仅当本地 `reviewVersion >= 云端版本` 时保留，避免旧本地编辑覆盖新云端）；
4. AI 原始推荐结果。

关键行为：

- 冷启动/卸载重装后：本地缓存 `Missing` 时以云端审核为准恢复并写回本地；本地记录来源可重绑（同直播 ID、同时长）时保留用户修改区间。
- 在线保存：先落本地缓存并立即更新界面，再后台以 `pendingRequestId` 同步云端；成功后回写云端 `review_version` 并清除 pending。
- 离线编辑：保存本地并标记 `pendingSync=true`，界面提示“已保存在本地，网络恢复后自动同步”；回到前台/任务同步成功时自动重试，重试复用同一幂等键。
- 冲突（409 `review_conflict` / `result_version_conflict`）：拉取云端最新审核，采用较新的云端版本，不重试旧本地编辑覆盖云端；向用户展示冲突提示，其他未冲突 pending 记录保留。
- 结果版本变化：服务端迁移审核并保留修改区间；客户端合并时不因原片时长变化或结果版本变化静默丢弃 `edited` 区间，导出仍通过 `effectiveRange` 回退非法区间。
- 账号隔离：全部读写走当前认证账号与账号范围本地存储；其他账号不可见。

## 4. Android 自动化验证（已执行）

- 新增/补充 JVM 测试：
  - `AiJsonCodecTest`：审核请求/响应严格契约；
  - `HttpAiMobileApiTest`：审核 GET/PUT 路径、Bearer、幂等头、请求体与 409 错误解析；
  - `DefaultAiRepositoryTest`：审核读取/更新、ID 一致性校验、旧服务端 404、冲突透传；
  - `AiClipStoresTest`：云端元数据往返与旧审核文件兼容；
  - `AiHighlightReviewRulesTest`：云端/本地恢复优先级、旧 pending 不覆盖新云端、时间范围保留、旧记录迁移标记；
  - `AiWorkspaceViewModelTest`：本地缓存缺失时云端恢复并写回、在线保存同步、离线 pending 与网络恢复同幂等键重试、两设备冲突刷新、本地 pending 新于旧云端时保留并同步。
- 执行记录：
  - `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`：**BUILD SUCCESSFUL**；
  - `./gradlew :app:compileDebugAndroidTestKotlin`：**BUILD SUCCESSFUL**。
- 未验证/待执行：真机仪器化 UI 全量回归与本轮 E2E 重跑（见下）。

## 5. E2E 用例更新（脚本与设备用例已更新，本轮未重跑）

已更新并编译通过的联动用例：

- `Ai04CloudRecoveryE2eDeviceTest`：
  - `phase1`：首次分析后同时保存本地审核与云端审核（`PUT highlight-reviews`），记录云端版本与范围；
  - `phase2`：真实卸载重装后先验证账号 B 无法读取账号 A 云端审核；账号 A 仅凭直播 ID 恢复结果、恢复云端审核并写回本地，严格断言修改区间 `1500–4500ms` 完全一致；
  - `restart`：API/Worker 重启后除结果外再次验证云端审核恢复；
  - `legacy-gate`：legacy v1 重新分析要求 API 直接 403 `authorization_scope_mismatch`，同步与 `by-live` 仍为 `completed` 且原结果保留；
  - `reanalysis`：grant v2 重新分析生成新版本后，验证审核记录迁移到新 `result_version`、编辑区间保持、`review_version` 递增、旧结果版本完整；
  - 新增 `review-conflict`：同账号两台设备同时修改同一审核记录，旧版本提交必须 409 `review_conflict`，较新云端版本不被覆盖。
- `docs/management/ai-04-e2e/scripts/run_e2e.py`：
  - 新增 `mobile_highlight_reviews`、`mobile_highlight_runs`、`mobile_highlight_actions` 观测与断言；
  - 恢复阶段断言审核 PUT 为 0、云端审核生效且与卸载前范围完全一致、账号 B 审核请求被拒；
  - legacy 断言 API 拒绝、无 queued 任务、Worker 无 scope mismatch、原结果/审核/预算不变；
  - 两设备冲突阶段断言请求计数、最终较新版本落库、旧结果 hash 不变；
  - 重新分析阶段断言审核迁移及旧结果版本 hash 完整、无额外 Provider 调用。
- 历史基线证据：`docs/management/ai-04-e2e/ACCEPTANCE.md` 与 `evidence/` 仍保留上一轮 **FAIL** 结论（D1/D2 阻断项）；本轮真机 E2E 执行被中断，**尚未产出新的通过证据**，需重新运行后再更新验收结论。

## 6. 已知风险与待办

1. 真机 E2E 重跑（真实 `adb uninstall`/重装、云端审核恢复、两设备冲突、legacy 拒绝、grant v2 重分析、API/Worker 重启、旧版本完整性）尚未完成，最终结论暂不宣布 PASS。
2. 真实后端下 UI 手工逐步点击冒烟未执行；本轮 UI 行为由 JVM ViewModel 测试覆盖。
3. 仅单台 HUAWEI Android 12 / API 31 设备可用。
4. 提交 PR 前需完成 E2E 重跑并补充最终验收报告与缺陷清单。
