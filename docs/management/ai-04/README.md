# AI-04-Android：卸载重装后的云端 AI 分析结果恢复

本阶段基于后端 AI-04-BE 接口契约（`GET /api/mobile/v1/analysis-jobs/by-live/{live_id}`，创建请求可选 `source.live_id`）补齐客户端“账号 + 直播 ID”维度的历史分析恢复，不修改生产服务器和既有 API。

## 1. Repository 与 ViewModel 设计

### 1.1 数据层/API

- `AiLiveLookup` / `AiLiveLookupStatus` / `AiLiveLookupRules`：表达后端 `not_found / pending / completed / partial_failed / failed / cancelled` 状态与直播 ID 校验。
- `AiMobileApi.lookupAnalysisByLive` → `HttpAiMobileApi`：
  - `GET /api/mobile/v1/analysis-jobs/by-live/{live_id}`，Bearer 认证，无请求体。
  - 客户端先校验 `^[0-9A-Za-z_-]{1,128}$`，非法直播 ID 不发请求。
  - 严格解码后端响应；`completed` 必须携带与 `result_version` 一致的结果，非法/损坏响应作为安全失败处理。
  - 旧后端无该路由时返回 404，归类为“能力不支持”而非 `not_found` 或网络错误。
- `DefaultAiRepository.lookupByLive`：
  - 只调用只读历史接口，不声明上传、不创建任务、不重试任务、不拉取结果。
  - 成功后将任务快照按既有 `AiSnapshotStore`（账号作用域 + `jobId` + 单调 `revision/result_version`）持久化，旧响应不会覆盖新版本。
  - 返回的 `AiLiveLookup.snapshot` 是合并后的可信本地快照。
- `AiSource.liveId` / `AiAudioUploadRequest.liveId` / upload task JSON：新客户端创建任务时可携带 `live_id`；未提供时 JSON 字段完全省略，保持旧协议兼容。
- `AiProjectBinding` 增加可选 `liveId`，`AiProjectBindingStore` 增加 `loadByLive`，作为账号私有离线缓存索引；`updateResult` 单调保留更大 `resultVersion`。

### 1.2 ViewModel 入口与职责

`AiWorkspaceViewModel` 新增：

- 事件 `CheckCloudHistory(liveId, projectId, asset, danmakuSnapshot)`：打开直播项目 AI 面板/AI 工作台、登录状态变化时由 `EditorScreen` 触发。
- 事件 `RetryCloudHistory`：网络失败或离线缓存提示时的显式重新查询。
- `requestCloudHistory` / `startCloudLookup` / `handleCloudLookupSuccess` / `handleCloudLookupFailure` / `applyCloudSnapshot`。
- `currentLiveId` 随素材、直播链接、项目恢复持久化到 SavedState；创建任务时自动携带（旧服务端不支持时自动省略）。
- 登录前发起的查询暂存为 `pendingCloudAfterLogin`，登录成功后自动继续，不需要用户重新操作。
- 账户切换/退出通过 `resetAccountVisibleState` 取消在途云端查询、清理内存状态并重置本地可见任务；所有本地快照/审核/绑定/导出队列继续按 `AiAccountScope` 物理隔离。

## 2. 云端恢复状态机

| 云端状态 | 客户端状态 | 界面/行为 |
|---|---|---|
| 查询中 | `cloud.phase = Checking` | AI 面板展示“正在检查云端历史分析”；全屏工作台展示恢复页；不显示开始分析按钮、不创建任务 |
| `not_found` | `NotFound` | 回到正常开始分析入口（已选素材显示 Ready/SourceConfirm，无素材显示回放/素材入口） |
| `pending` | `Restored` + 快照 | 恢复 `jobId`、最新阶段、`revision/resultVersion`、模块进度到 `AiScreen.Running`，前台继续轮询同步 |
| `completed` | `Restored` + `ai.resultVersion == 2` | 直接进入 `Results`，恢复摘要/章节/高光/版本/来源；不展示新分析入口 |
| `partial_failed` | `Restored` + 快照 | 进入 `Partial`/结果内容，保留已有结果并显示失败状态 |
| `failed` | `Restored` + 快照 | 展示失败状态和错误，等待用户决定；不自动重试 |
| `cancelled` | `Restored` + 快照 | 展示已取消状态，若有已发布快照则保留 |
| 网络失败/响应丢失 | `Failed(retryable=true)` | 明确提示“暂时无法确认云端状态”，不误报 `not_found`；阻止直接开始新分析；有账号私有缓存时显示离线缓存并明确标注，恢复后重试重新查询云端 |
| 旧服务端 404 | `Unsupported` | 视为服务端暂不支持历史查询，允许按旧协议正常发起分析，且创建请求不携带 `live_id` |

## 3. 防止重复付费

- 云端 `completed / pending / partial_failed` 恢复后，`cloudBlocksNewAnalysis` 拦截：
  - `prepareProjectAnalysis` / `analyzeVideo` / `startLinkDownload` 不再进入素材上传流程；
  - `confirmAnalysis` / `submitUpload` 拒绝上传授权与任务创建，并聚焦已有任务结果。
- 查询期间或查询失败（网络不可用/超时/响应丢失）同样拦截新分析，只允许 `RetryCloudHistory` 重新查询；任何查询失败路径都不会调用上传或创建接口。
- `failed / cancelled` 任务保留历史记录；用户主动重新分析会在既有授权弹窗中显式确认，并继续走后端授权、预算、审计和幂等流程。
- 云端 `completed` 刷新发现旧版本响应时，Repository 与 ViewModel 双重单调保护，不会用旧版本覆盖本地较新 `result_version`。
- 新客户端对旧服务端 404 自动降级为不发送 `live_id`，不会破坏旧后端创建流程。

## 4. 缓存与账号隔离设计

- 既有缓存架构已按 `AiAccountScope`（服务地址 + 账号）分目录隔离；本阶段继续复用：
  - 快照缓存：`AiSnapshotStore(scope, jobId, resultVersion)`，写入遵循 revision/resultVersion 单调合并；
  - 审核缓存：`AiHighlightReviewStore(scope, jobId)`；
  - 剪辑导出队列：`AiClipExportStore(scope, jobId)`；
  - 项目绑定/离线索引：`AiProjectBindingStore(scope, operationId)` 新增 `liveId` 与 `loadByLive(scope, liveId)`，仅返回当前账号，结果版本单调不回退。
- 缓存键语义：账号作用域目录 + `liveId` 索引（绑定/快照内容含 `jobId` 与 `resultVersion`），等价于 `account_id + live_id + result_version`，且不把直播 ID 直接作为跨账号文件 Key。
- 缓存只是性能与离线体验优化：每次打开/重试优先查询云端；清空全部本地缓存或卸载后仍可仅凭直播 ID 从云端恢复。
- 账号切换/退出时可见状态重置且 `scopeEpoch` 推进，旧账号迟到响应被丢弃；重新登录账号 A 后按 A 的云端口径恢复，不显示 B 或 A 旧退出前的残留状态。

## 5. 结果恢复与合并优先级

优先级（高 → 低）：

1. 服务端最新 `revision / result_version` 的已发布结果；
2. 本地账号私有审核记录（`adopted/rejected`、用户调整后的 `edited` 时间范围）；
3. AI 原始推荐快照；
4. 项目草稿/已有片段（AI 恢复流程完全不写项目草稿，不覆盖已有片段；仅通过既有 `resolveAiHighlightClip` 校验后由用户显式加入）。

实现要点：

- 恢复快照时保留最新版本结果；本地审核记录存在时按 `jobId` 合并，已审核状态与 `edited` 区间优先，不重置为用户原始推荐。
- 回放重新下载后本地素材 `id/fingerprint` 变化时，只要直播 ID 一致且时长与云端结果一致（≤5ms 容差），把云端结果绑定到当前素材身份，使预览/高光导入可用；审核记录来源身份不同但同直播/同任务且时长一致时允许重新绑定持久化，避免丢失既有审核。
- `applyCloudSnapshot` 不修改 `ProjectDrafts`/项目片段集合；`ensureJobExtras` 只恢复 AI 账号私有审核、弹幕、剪辑导出队列。
- 离线缓存恢复使用 `job.offline = true` + 明确提示，并保持 `cloud.phase = Failed(fromCache=true, retryable=true)`，网络恢复后重新查询云端。

## 6. 自动化测试

新增/扩展测试（全部使用 Fake OSS、Fake ASR/LLM、脚本化移动 API，无真实付费调用）：

- `DefaultAiRepositoryTest`：完成/未找到/非法 ID/旧服务端 404/账号隔离/旧版本不覆盖新版本/无任何上传创建或结果拉取调用。
- `AiJsonCodecTest`：`live_id` 仅在提供时序列化；`by-live` 全部状态与结果一致性、缺 result/非法 live_id 拒绝。
- `HttpAiMobileApiTest`：GET 路径、Bearer、无请求体、非法 ID 不发请求、旧服务端 404 归类。
- `AiAudioUploadCoordinatorTest`：`live_id` 进入创建请求和持久化任务记录；缺省时旧 JSON 字段集合不变。
- `AiProjectBindingStoreTest`：`loadByLive` 账号隔离、重开文件持久化、resultVersion 不回退、不写入任何令牌/签名。
- `AiPanelStateTest`：无本地素材时云端 Checking/Failed 不被误判，not_found 回到正常入口。
- `AiWorkspaceViewModelTest`：完成恢复、本地 jobId 存在、无本地 jobId、清数据重装等价、账号 A/B 切换与重登、pending 重新发现并继续同步、网络失败/响应丢失后重试不创建、离线缓存、审核状态与调整区间恢复、旧版本保护、旧服务端降级不发送 `live_id`、项目高光导入绑定验证。

### 完整卸载重装等价模拟（JVM）

`uninstallReinstallEquivalentClearsLocalDataAndRestoresOnlyByLiveId`：

1. 第一套实例完成本地分析，持有本地任务、上传记录、绑定、审核与素材。
2. 丢弃全部本地对象，创建全新的 `SavedStateHandle`、`FakeAiUploadStore`、`FakeReviewStore`、`FakeClipExports`、`InMemoryAiProjectBindingStore`、`FakeVideoAssets`、`FakeAiRepository`（无旧 jobId）。
3. 重新登录原账号，仅通过 `liveId` 触发云端恢复。
4. 断言直接进入结果页、`jobId/resultVersion/高光` 完整恢复，无上传授权/完成/创建任务调用，本地上传与任务存储为空。

测试边界：当前为 JVM 等价流程，不依赖真实 APK 卸载重装和真实后端；真机设备验证见下方记录。

### 多设备兼容性

- 仅使用既有 Kotlin/Coroutines/Compose/Media3/OkHttp/JSON 栈与既有 Android API，无新增平台 API 或第三方依赖，不影响普通视频编辑与导出链路。
- 真机可用性记录与执行结果见第 7 节。

## 7. 实际执行记录

- `./gradlew :app:testDebugUnitTest`：**1167 passed, 0 failed, 0 skipped**（149 个测试类；其中 `AiWorkspaceViewModelTest` 72、`DefaultAiRepositoryTest` 18、`AiJsonCodecTest` 8、`HttpAiMobileApiTest` 8、`AiAudioUploadCoordinatorTest` 38、`AiProjectBindingStoreTest` 3、`AiPanelStateTest` 11）。
- `./gradlew :app:assembleDebug`：成功；产物 `app/build/outputs/apk/debug/app-debug.apk`。
- `./gradlew :app:lintDebug`：成功（无阻断项）。
- `./gradlew :app:compileDebugAndroidTestKotlin`：成功。
- `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreenTest`：在已连接设备 **HUAWEI NOH-AN00 / Android 12 / API 31 / 1344x2772** 上通过（**28 passed, 0 failed**，含新增云端恢复失败/重试不误报空状态测试）。
- 多设备兼容性边界：当前仅一台可连接真机（HUAWEI Android 12，API 31）；完整覆盖 `minSdk 28` / `targetSdk 37` 的其他品牌与系统版本矩阵未执行。本阶段未新增平台 API 或依赖，主要风险点（Compose 小屏/大字号、无障碍与恢复页布局）由 JVM 状态测试与上述真机 Compose 测试覆盖，建议发布前补充低版本及另一方品牌真机冒烟。
- 未执行：真实 APK 卸载重装 + 真实生产后端联调、真实 ASR/LLM 调用。卸载重装采用全量本地存储与 SavedState 重建的 JVM 等价流程验证，测试边界已在第 6 节明确。

## 8. 最终结论

- **没有本地 jobId 是否能恢复？** 可以；只要云端任务创建时保存了 `live_id`（新客户端创建任务会随请求携带），登录同账号后按直播 ID 查询即可恢复并得到 jobId/snapshot。
- **清除全部应用数据后是否能恢复？** 可以；清空全部本地数据后用原账号与同一 liveId 查询云端，不依赖本地缓存或旧音频。
- **卸载重装后是否能恢复？** 可以（等价清数据流程已自动化验证；需后端已部署 AI-04-BE 并已有带 `live_id` 的历史任务）。
- **已完成任务是否会产生新的 AI 费用？** 不会；恢复路径不调用上传授权、不创建任务、不触发 ASR/LLM，仅发起只读 by-live 查询；旧版本结果也不会覆盖新版本。
- **账号切换是否安全？** 安全；服务端按认证账号隔离，客户端视图重置且所有缓存按账号作用域隔离，B 无法读取 A 的结果，A 重登可恢复自己的结果。
- **用户审核后的高光是否完整保留？** 已发布到云端的最新结果版本（含后端重分析/预算档位产生的区间）可完整恢复；同一设备/账号下的本地审核状态与调整区间在恢复时保留且不被 AI 原始推荐覆盖。AI-04 Review Fix 01 已补齐逐条人工接受/拒绝/裁剪状态的云端持久化、离线待同步、冲突处理与结果版本迁移，卸载重装后可仅凭直播 ID 恢复审核状态与修改区间（见 `docs/management/ai-04-review-fix-01/README.md`）。
- **Legacy / Grant 授权下的重新分析限制如何展示？** AI-04-FIX-02 已补齐能力识别与工作台提示：Legacy/旧后端不宣告 `highlight_reanalysis`，Android 结果页/重分析页展示真实授权限制并禁用入口，服务端 403 授权拒绝明确提示并保留原高光与审核数据，不进入排队或无限重试（见 `docs/management/ai-04-fix-02/README.md`）。
