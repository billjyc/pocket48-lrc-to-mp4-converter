# AI-04 Review Fix 01：Android 云端审核同步与恢复（交付记录）

- 分支：`fix/ai-04-review-fix-01`（基于 `feat/ai-04-cloud-analysis-recovery` / `9352805`）
- 日期：2026-12-24
- 范围：只处理 D1（逐条高光审核云端持久化、跨安装恢复、离线待同步、冲突处理）及配套 E2E 延展；不重写 AI-04。
- 结论：**PASS**（D1 通过；原 AI-04 核心恢复用例全部保持通过；真实卸载重装 E2E 在本轮重新执行并通过，零真实付费调用）。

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
- 结果版本变化：服务端迁移审核并保留修改区间；客户端 `merge` 不因原片时长变化或结果版本变化静默丢弃 `edited` 区间，导出仍通过 `effectiveRange` 回退非法区间。
- 账号隔离：全部读写走当前认证账号与账号范围本地存储；其他账号不可见。

## 4. 自动化验证（本轮实际执行）

- JVM 测试：`./gradlew :app:testDebugUnitTest`：**1177 passed, 0 failed, 0 skipped**。
  - 新增/补充：`AiJsonCodecTest`（审核请求/响应严格契约）、`HttpAiMobileApiTest`（审核 GET/PUT 路径、Bearer、幂等头、409 解析）、`DefaultAiRepositoryTest`（审核读写、ID 一致性、404、冲突透传）、`AiClipStoresTest`（云端元数据与旧文件兼容）、`AiHighlightReviewRulesTest`（恢复优先级、旧 pending 不覆盖新云端、时间范围保留）、`AiWorkspaceViewModelTest`（云端恢复写回、在线/离线同步与同幂等键重试、两设备冲突刷新、结果版本迁移）。
- 构建：`./gradlew :app:assembleDebug :app:assembleDebugAndroidTest`：**BUILD SUCCESSFUL**。
- Lint：`./gradlew :app:lintDebug`：**BUILD SUCCESSFUL**（无阻断项）。
- 真机 E2E：在 **OPPO PGFM10 / Android 16 / API 36 / 1240×2772** 上重新执行完整 `run_e2e.py`，退出码 0，全部断言通过（详见 [E2E 验收报告](../ai-04-e2e/ACCEPTANCE.md) 与 [e2e-report.json](../ai-04-e2e/evidence/e2e-report.json)）。
  - 首次分析 + 保存人工审核（本地 + 云端 `PUT highlight-reviews`，`review_version=1`，范围 `1500–4500ms`）。
  - 真实 `adb uninstall`（包列表不再包含，外部数据目录 `absent`）→ 重新安装 → 仅凭直播 ID 恢复：结果摘要/高光 hash 与首次一致，`result_version=2` 一致，云端审核恢复并写回本地，`reviewMatchesExactly=true`。
  - 账号 B：by-live `not_found`、无 jobId 泄露、读取/写入账号 A 审核被拒绝。
  - 恢复阶段增量：`UploadGrant=0 / CreateJob=0 / review PUT=0 / Mock OSS PUT=0`，供应商调用 `{}`，预算 `spent=3520` 不变。
  - 两设备同时修改同一审核：旧设备提交 409 `review_conflict`，最终 `review_version=3`、范围 `1700–4300ms`、较新版本未被覆盖，结果与预算不变。
  - legacy v1 重新分析：API 直接 403 `authorization_scope_mismatch`，未创建 queued 任务、Worker 日志无 scope mismatch、原 `completed`/v2 结果与审核保留。
  - grant v2 重新分析：生成 v3，v1/v2 payload hash 完全保留，审核迁移到 v3（`base_result_version=2`、`review_version 1→2`、范围 `1500–4500ms` 不变），无额外 Provider 调用。
  - API/Worker 重启后恢复结果与云端审核一致；LLM 在途卸载重装恢复原 pending 并由原 Worker 完成，供应商调用仍各 1 次。
- E2E 环境说明（测试基础设施，不涉及产品代码）：Android 16/OPPO 上 `adb shell mkdir` 创建的 `ai04-fixture` 目录属主为 shell，应用无法遍历，脚本在 `push_fixture`/`reinstall_fresh` 增加 `chmod 777` 后夹具可读；OPPO 安装确认弹窗由测试期间的临时 adb 点击流程自动处理，结束后已恢复设备设置（`com.oplus.appdetail`、`com.coloros.securityguard`、`oplus_customize_apk_prescan_switch`、`install_non_market_apps`）。

## 5. 已知风险与未验证事项

1. 真实后端下的 UI 手工逐屏点击冒烟未执行；UI/状态流转由 JVM ViewModel 测试与 Compose 设备测试覆盖，本轮真机 E2E 走生产 Repository/文件存储/网络/API/Worker。
2. 本轮仅一台 OPPO Android 16/API 36 设备可用，未覆盖 API 28–35 及其他品牌兼容性矩阵。
3. 重新分析在本次模拟中复用既有扫描调用，未产生额外 Provider 调用与预算支出（产品与后端对“重新分析是否必须重新调用 LLM”的语义需另行确认）。
4. 未执行生产数据库迁移、生产部署、真实 OSS/ASR/LLM 调用（按要求禁止）。

## 6. AI-04-FIX-01 增补（批量同步、加载态与双高光卸载重装 E2E）

- 新增批量接口模型/编解码/Repository：`AiCloudReviewBatchItem`、`AiCloudReviewBatchUpdate`、`AiJsonCodec.encodeHighlightReviewBatchUpdate`、`AiRepository.updateHighlightReviews`、`HttpAiMobileApi`/`GatedAiMobileApi`/`DefaultAiRepository` 实现；单条 PUT/GET 保持兼容。
- `AiWorkspaceViewModel.syncPendingReviews` 批量同步所有待同步审核：单条沿用原 `pendingRequestId`，多条使用 `SHA-256(jobId + 排序后的 pendingRequestId)` 稳定幂等键；超时/离线重试复用同键；成功后校验返回 `job_id` 与高光集合再回写；冲突沿用云端刷新逻辑。
- `AiReviewUi.loading`：云端审核加载期间工作台展示 `ai-review-loading`、隐藏未经合并的高光卡片；AI 面板展示 `ai-panel-review-loading` 并隐藏定位区；完成后工作台与面板共享合并结果。
- 云端/本地边界：云端 `mobile_highlight_reviews` 为卸载重装恢复权威来源；本地 `FileAiHighlightReviewStore` 为账号作用域离线缓存并保留 `pendingSync` 标记；旧缓存不覆盖较新云端审核。
- 实际执行（2026-12-24）：
  - JVM 单元测试：`./gradlew :app:testDebugUnitTest`：**1199 passed, 0 failed, 0 skipped**（含 AI-04-FINAL-FIX 审核同步期间连续编辑快照保护 6 项回归，以及 FINAL-FIX-02 本地保存/云端合并竞态 T01–T07 与磁盘乱序写入保护）。
  - 构建：`./gradlew :app:assembleDebug :app:assembleDebugAndroidTest`：成功。
  - 真机 Compose：`AiWorkspaceScreenTest` **31 passed**、`AiPanelWorkflowTest` **16 passed**。
  - 真实 E2E：`run_e2e.py` 在 OPPO PGFM10 / Android 16 / API 36 通过（退出码 0）；场景为接受 1 条高光修改为 `1500–4500ms` + 拒绝 1 条高光，真实 `adb uninstall` 重装后两条审核完整恢复；恢复阶段 UploadGrant=0、CreateJob=0、ASR/LLM=0、预算增量 0；详见 [E2E 验收报告](../ai-04-e2e/ACCEPTANCE.md)。
