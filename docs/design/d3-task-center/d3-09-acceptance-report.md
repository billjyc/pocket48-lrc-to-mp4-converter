# D3-09 完整历史保留与清理策略评审 — 验收报告（Issue #153）

- 仓库：`billjyc/pocket48-lrc-to-mp4-converter`
- Issue：[#153 [D3-09] 完整历史保留与清理策略评审（可选）](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/153)
- 前置：#146 统一任务只读模型与账号隔离（已关闭）
- 基线：`main` @ `a61373b`
- 本轮性质：只读代码/测试/文档审计 + 设计评审文档；**未修改生产代码、未新增数据库 Migration、未执行真实数据清理、未删除任何作品或待核验凭据、未改变任务状态机或导出执行方式**。
- 交付文档：
  1. [d3-09-data-inventory.md](d3-09-data-inventory.md) — 数据来源与保留规则矩阵
  2. [d3-09-retention-policy.md](d3-09-retention-policy.md) — 保留策略比较、推荐与待决策项
  3. [d3-09-cleanup-and-recovery.md](d3-09-cleanup-and-recovery.md) — 退出清理、回填、损坏重建、回滚设计
  4. 本报告

## 1. 结论摘要

1. **推荐策略：E（分来源分级保留）**，在当前实现下等价于 **A（不主动删除现有来源数据）**；若未来批准「完整历史索引」，索引层采用 **D（时间 + 数量双限）**，来源层继续执行分来源边界。保留天数与数量上限因缺少生产数据依据，**全部标记为待所有者决策**。
2. 当前系统**没有 Room/SQLite 历史库**，任务中心是对五类现有来源的只读聚合；设计稿中的 Room 索引、30 天/200 条、退出清账号索引均未落地。现有来源呈「覆盖式单条/单项目/单 job + AI 来源无限累积」的混合状态。
3. 退出登录当前只清理凭据与内存态，保留全部持久任务记录并靠 `AiAccountScope` 分区隔离，符合「退出不删除作品/未决凭据」的安全边界；建议未来补清 AI 来源内存缓存。
4. 发现若干实现/设计差异与风险（历史覆盖、AI 存储无上限、项目删除遗留批量队列、部分损坏粒度等），均只记录证据与影响，未扩大修改范围。

## 2. 代码审计证据（已由代码验证）

| 审计主题 | 代码证据 | 结论 |
|---|---|---|
| 任务中心只读聚合与五来源 | `data/task/TaskCenterDataSources.kt`、`domain/task/TaskCenterModels.kt`、`domain/task/TaskCenterAggregator.kt`、`domain/task/AiTaskRowMapper.kt`、`di/TaskCenterModule.kt` | 无独立历史库；来源只读订阅；按 `TaskKey(owner, kind, sourceId)` 去重；不调用 submit/retry/restore/upload/encode |
| 账号切换与迟到响应 | `TaskCenterReadModel.observe()`（generation + owner 校验 + `flatMapLatest`）、`TaskCenterViewModel.sanitizeForSession` / `buildState` / `onEvent` | 切换/退出立即净化旧 AI 行、错误、选择；设备行保留；旧代次切片被拒绝 |
| 回放保留规则 | `ReplayDownloadJournal`（单文件 `last_replay_download.json`）、`ReplayDownloadCoordinator`（`restore/pruneExcept/discard/submit`）、`ReplayDownloadFiles` | 单条覆盖；成功删任务目录；失败/取消保留分片；重启仅保留 journal 任务；无时间/数量上限 |
| 导出保留规则 | `ExportJournal`（`last_export.json` + `export-task-journal/<taskId>.json`）、`ExportCoordinator.saveTerminal/clearTaskRecord`、`ExportDiagnosticsStore` | 最近一条 `last_export` 会被任意来源导出覆盖；项目批量任务旁路日志确认终态后清理；诊断心跳单文件覆盖 |
| 项目批量队列 | `ProjectExportQueueStore`（每项目单文件、`readAll`）、`ProjectExportCoordinator`（`start` 覆盖保存、`clearResolvedTaskRecords`）、`ProjectBatchTaskSource` | 每项目最近一批；`clear()` 无生产调用点；项目删除不清理队列；`Unknown` 保留对账日志 |
| AI 存储目录与保留 | `di/AiModule.kt`（`ai/credentials.bin`、`snapshots`、`operations`、`reanalysis-guards`、`reviews`、`clip-exports`、`project-bindings`、`uploads`、`upload-tasks`）、`FileAiStores.kt`、`AiProjectBindingStore.kt`、`AiUploadTaskStore.kt`、`AiClipStores.kt`、`AiReanalysisGuardStore.kt`、`AiUploadFiles.kt` | 按 `sha256(scope.key())` 分区；均为无限累积或按业务收敛；`deleteByTask`/`AiUploadTaskStore.delete` 无生产调用点；上传任务完成/取消只清音频临时文件不清记录 |
| AI 凭据与退出 | `AiCredentialFileStore`（加密/损坏清理）、`DefaultAiRepository.logout/expireLocked/restoreSession` | 退出/过期/损坏清凭据文件；不清任务/快照/绑定/幂等/审核/队列/保护记录 |
| 上传状态与幂等 | `AiAudioUploadCoordinator`、`AiOperationRecorder`、`AiUploadTaskCodec`、`AiJsonCodec` | `createOutcomeUnknown`/`NeedsVerification` 保存冻结请求与幂等键；uncertain/Pending 长期保留；损坏记录阻断重复创建 |
| 项目草稿与作品 | `ProjectDraftStore`（目录、迁移备份/journal、corrupt 隔离、tombstone、repairIndex）、`ProjectDraftRecordRules`、`EditorViewModel.deleteCurrentProject/deleteRecentProject` | 作品无自动淘汰；显式删除写 tombstone 并清记录/源文本/归档/v1 备份；删除项目不清理批量队列、AI 绑定/队列、素材 |
| 最近项目索引 | `RecentImportStore`、`RecentImportRules` | 无 `projectId` 旧条目限制 5 条；带 `projectId` 条目不被数量上限淘汰 |
| 视频素材与背景 | `VideoAssetStore`（assets.json/pending-delete/租约）、`BackgroundImageFiles`（draft 前缀清扫） | 仅显式移除/relink；无项目级自动回收；背景仅清扫 `draft-` 临时图 |
| 备份与隐私边界 | `AndroidManifest.xml`、`res/xml/backup_rules.xml`、`res/xml/data_extraction_rules.xml` | 禁止云备份与设备迁移；所有本地数据仅本机 |
| 与设计稿差异 | 对比 `docs/design/d3-task-center/TECH.md` 与源码 | Room 索引/30 天/200 条/退出清索引均未实现；实际为用户要求审计的真实状态 |

## 3. 由现有测试验证（代码库已有自动化测试）

本轮未修改/新增自动化测试，也未重新运行 Gradle（任务仅允许评审文档）。以下测试存在且覆盖相关约束：

| 场景 | 现有测试 | 覆盖结论 |
|---|---|---|
| A→B→A 账号切换 / 迟到响应 | `TaskCenterReadModelTest.accountSwitchClearsPreviousAccountImmediatelyAndRejectsLateResponses`、`logoutOrExpiredScopeClearsAiRowsButKeepsDeviceRows`、`TaskCenterViewModelTest.aToBToAQuickSwitchRejectsFirstASessionLateResultAndClearsDetailOnLogout`、`accountFirstAndDelayedOldSnapshotNeverLeakIntoAnyIntermediateState`、`snapshotFirstAndDelayedAccountChangeDropsNewScopeRowsUntilAccountArrives`、`resubscribeAfterAccountSwitchDoesNotReplayOldAccountUiState`、`accountSwitchDuringFirstReadDiscardsOldScopeData` | 旧账号行在所有中间发射与最终 UI 不泄露；设备行保留 |
| 退出登录 / 重新登录恢复 | `DefaultAiRepositoryTest.loginStoresCredentialsQueriesCapabilitiesAndLogoutClearsEverything`、`logoutClearsLocalCredentialsEvenWhenServerCallFails`、`Ai02CacheAndAccountDeviceTest.persistentAccountsAreIsolatedAndReloginRestoresOwnCache`（仪器化）、`AiAudioUploadCoordinatorTest.differentAccountTaskVisibilityAndLogoutAreIsolatedImmediately`、`TaskCenterViewModelTest` | 退出仅清凭据与可见状态，持久缓存按账号隔离且重新登录同账号可恢复 |
| 同名项目隔离 | `TaskCenterAggregatorTest.sameTitleDifferentProjectsStayIsolatedAndBatchChildrenDeduplicate` | 稳定键与项目隔离不依赖标题 |
| 旧数据/旧格式兼容 | `TaskCenterDataSourcesReviewFixTest.exportSourceDecodeKeepsLegacyCompatibilityAndSafeUnknown`、`ProjectDraftStoreCompatTest` 各用例、`ProjectDraftStoreRecoveryTest`（`m1LegacyProjectsStayIndependentAcrossSwitchingAndProcessRestart`、`m2SameNameDifferentSourcesLegacyWithoutIdAndIndexBinding`、`m2InterruptedMigrationReplaysEachStageIdempotently`、`m2TombstonePreventsDeletedProjectResurrectionAndConditionalCommitWorks`） | 旧导出/旧草稿/迁移中断/墓碑兼容与隔离 |
| 空态、损坏与部分失败 | `TaskCenterDataSourcesTest.singleExportSourceShowsOnlyStoppedNonBatchRowsAndDistinguishesCorruptJournal`、`projectBatchSourceEnumeratesAllProjectsReadOnlyAndDistinguishesCorruptRecord`、`aiAnalysisSourceMergesBindingAndKeepsAccountIsolationAndReadOnlyFailureFallback`、`TaskCenterReadModelTest.sourceFailureAndOfflineAreExposedWithoutHidingOtherSources`、`AiLocalStoresTest.snapshotStoreIsolatesAccountsAndHandlesCorruptFiles`、`AiClipStoresTest.reviewStoreRoundTripsIsolatesAccountsAndFailsClosedOnCorruption`、`queueStoreRoundTripsFullSnapshotAndFailsClosedOnCorruption`、`AiUploadTaskStoreTest.fileStoreIsolatesAccountsAndDistinguishesMissingFromUnreadable` / `unreadableFileOrDirectoryNeverReportsMissingOrEmpty`、`FileAiReanalysisGuardStoreTest.corruptGuardFileFailsClosedAndIsKeptUntouched` | 缺失与损坏区分；部分损坏保留其他行；损坏 fail-closed 不静默删除 |
| 未决凭据 / 待核验保护 | `AiAudioUploadCoordinatorTest.corruptTaskRecordBlocksDuplicateCreationAndRecovery`、`noAudioCorruptAndStorageFailuresDoNotCallRemote`、`serverCreatedJobWithLostResponseRecoversSameJobUsingSameKey`、`cancelAfterCreateSentRecoversWithoutSourceOrAudio`、`knownJobIdRestoresWithoutExtractingOrCreating`、`AiSessionJournalAndConsistencyTest.corruptJournalBlocksNewRemoteRequestWithoutGeneratingKey`、`AiTaskRowMapperTest.needsVerificationMapsToPendingActionWithoutAutoRetryOrFakeSuccess`、`AiTaskRowMapperRecoveryTest.unknownCreateRowOffersOnlyVerificationAndCarriesStableTaskIdentity`、`FileAiReanalysisGuardStoreTest` 全部用例、`AiUploadTaskStoreTest.codecRoundTripsEveryRecoveryFieldWithoutSecrets` | 未决创建不被当作普通失败/删除；同键恢复；损坏保护记录阻断重发 |
| 运行中任务保护 / 导出前台与恢复 | `ProjectExportCoordinatorTest`（取消、恢复对账、未知阻断重试、终态写盘失败保留日志、`backgroundSessionDenies...`）、`AiClipExportCoordinatorTest`、`ExportForegroundSessionTest`、`TaskCenterDataSourcesReviewFixTest.singleExportSourceUsesPersistedIdentityAndFailsClosedWithoutAuthoritativeJournal`、`ExportJournalTest` / `ProjectExportCoordinatorTest.queueCodecRoundTrip...` | 运行/未知/未确认状态不被误判；导出仍要求交互前台 |
| 任务中心筛选与只读性 | `TaskCenterViewModelTest.filtersUseRealBucketsAndAccountErrorsDoNotBecomeEmptyState`、`TaskCenterDataSourcesReviewFixTest` 只读断言、`TaskCenterAggregatorTest.unknownAndEstimatedProgressAreRepresentedWithoutFabricatingPercentages` | 不自动提交/重试/同步；不伪造进度或成功 |

## 4. 测试方案（本轮不实施破坏性清理）

若未来实施历史索引、回填或清理，所有涉及删除/写入的测试必须使用**独立临时目录 + 隔离 Store 夹具 + Fake 仓库**，不得触碰真实用户目录或真实后端；优先 JVM 测试，Android 文件系统行为补仪器化测试。

| 编号 | 场景 | 测试类型 | 夹具与步骤 | 通过标准 |
|---|---|---|---|---|
| T-01 | A→B→A 账号切换 | JVM + Compose | 两账号 Fake 来源与真实 File store 临时目录；先 A 载入行，切 B 携带迟到 A 响应，再切回 A | 所有中间发射与最终 UI 无跨账号行/标题/URI；设备行保留；A 重新登录恢复 A 行 |
| T-02 | 退出登录后重新登录 | JVM + 仪器化 | 造未决上传（`NeedsVerification`/`createOutcomeUnknown`）、未确认导出、审核记录；logout 后检查磁盘目录，再同账号登录 | 凭据清除；全部任务/幂等/绑定/审核记录仍在；重新登录可见待核验且不自动提交；不生成新幂等键 |
| T-03 | 同名项目隔离 | JVM | 两个不同 `projectId` 同名项目，各自批次/AI 绑定与任务行 | 行按项目/任务键分别存在，不合并；返回与动作目标不串项目 |
| T-04 | 历史记录重复回填 | JVM | 构造旧 JSON 来源文件；执行回填两次与中断后重入；制造同主键不同版本/更新时间 | 索引行数不增加；版本高者胜；中断可续；报告无重复计数 |
| T-05 | 旧版本快照读取 | JVM + 仪器化 | 旧 `last_export.json` 缺 `sourceKind`；旧草稿 v1；旧 journal 缺 manifest；旧上传记录缺可选字段；高版本/未知字段文件 | 兼容项正常展示；未知/高版本 fail-closed 保留原文件不覆盖；不伪造成功/时间 |
| T-06 | 空记录与损坏记录 | JVM | 分离构造：目录不存在、合法空列表、部分坏文件、全不可解析、非普通文件/目录不可读 | 空→空态；部分损坏→有效行+来源失败；不可解析→明确失败且原文件保留/隔离；不静默删除、不当作空 |
| T-07 | 未决凭据与待核验保护 | JVM | 造 `createOutcomeUnknown` + 幂等 uncertain 记录 + 重分析保护；运行清理候选筛选/未来清理任务 | 全部被豁免，不被标记为候选；损坏保护记录阻止新请求；清理 dry-run 报告列为保留 |
| T-08 | 运行中任务保护 | JVM | 回放 `Working`、项目批量 `Running/Pending/Unknown`、AI 上传 `Working`、AI 片段 `active`；运行清理候选筛选/清理 | 运行/排队/待恢复/未知不被清理；不自动恢复或重做 |
| T-09 | 作品关联完整性 | JVM + 仪器化 | 造项目草稿+背景+素材+相册文件+引用；执行清理/删除索引/回填；再删除项目检查关联 | 自动清理不删除作品/素材/背景/相册；项目删除后历史/队列不触发重做；来源失效明确展示 |
| T-10 | 清理中断 | JVM | 在候选标记后、删除前、删除中注入失败/取消/进程终止，重入 | 无部分删除丢记录；manifest 可重入；已完成项不重复处理；失败保留原文件与明确状态 |
| T-11 | 数据库升级失败 | JVM + 仪器化（若引入 Room/新 schema） | 构造旧库/旧 JSON → 模拟写失败、磁盘满、schema 不符、升级中断；回退旧版本读取 | 旧数据与作品完整；高版本被拒绝覆盖；升级可重放或回退；失败明确记录不静默 |
| T-12 | 新旧版本回滚 | JVM + 仪器化 | 新版本生成索引/标记/（若批准）备份；关闭开关或回退版本后运行只读视图；检查未决任务 | 旧版本仍能读取来源作品并展示可读任务；未决凭据/记录保留；索引可丢弃后重建 |
| T-13 | 大量历史记录查询性能 | JVM 基准/仪器化 | 生成可配置数量来源文件（数量阈值待所有者决策，不在此编造）；测量冷启动首次订阅、筛选、展开、来源全量读取耗时与内存 | 记录基线数据；无明显主线程 I/O（阻塞 IO 必须在 IO dispatcher）；超过阈值时启动历史索引决策；不出现列表卡死/ANR |

补充：所有新增清理/回填实现必须同步增加「豁免规则」参数化单元测试，覆盖 7 类安全边界；若改动导出/任务状态机则按 AGENTS.md 复跑 `:app:testDebugUnitTest :app:assembleDebug`、`:app:lintDebug` 及相关仪器化测试（本轮未涉及）。

## 5. 风险与已知问题（仅记录，不扩大修改范围）

| 风险 | 证据 | 影响 | 建议 |
|---|---|---|---|
| R-01 AI 终态记录/日志/快照无上限 | `FileAiUploadTaskStore`、`FileAiSnapshotStore`、`AiProjectBindingStore`、`FileAiHighlightReviewStore`、`FileAiClipQueueStore`、`AiOperationRecorder` 无批量删除调用点 | 长期占用存储；来源读取全量扫描变慢 | 待所有者决策后，仅对可重建索引或已确认无引用终态做条件清理；未决永久豁免 |
| R-02 设计稿与实现不一致 | `TECH.md` 建议 Room 索引/30 天/200 条/退出清索引；实际无 Room、无期限/上限、退出不清持久记录 | 易被误认为已实现 | 已在文档与 Issue 明确标注设计提案未落地；后续实现需单独批准 |
| R-03 项目删除遗留批量导出队列 | `EditorViewModel.deleteCurrentProject` 不调用 `ProjectExportQueueStore.clear`；`ProjectBatchTaskSource` 枚举全部队列文件 | 任务中心出现已删项目的孤儿批次行，带无效应打开项目动作 | 待批准后增加只读有效性校验或受控清理；不得自动删 Unknown |
| R-04 单次导出历史被覆盖 | `ExportJournal.write()` 总写 `last_export.json`；`SingleExportTaskSource` 过滤非 Single 来源 | 仅保留最近一次且可能被批量/AI 片段导出挤掉 | 首版接受；完整历史需独立索引审批 |
| R-05 部分损坏粒度不一致 | `FileAiUploadTaskStore.list()` 单坏文件导致整账号 Unreadable；`FileAiSnapshotStore.load()` 损坏表现为缺失 | 任务中心整源不可读或单行暂缺 | 保持 fail-closed；按清理/恢复文档的隔离与重建流程处理，不静默删文件 |
| R-06 退出仅清 UI/凭据，未清 AI 内存缓存 | `AiAnalysisTaskSource.cache`、`AiClipExportTaskSource.cache`、`AiClipExportCoordinator.queues` | 旧账号数据在内存滞留至进程结束（当前 UI 有 scope 过滤，未见展示泄漏） | 后续在会话切换/退出清理内存缓存并补测试 |
| R-07 回放失败/取消分片占空间 | `ReplayDownloadCoordinator` 失败/取消保留分片；`restore` 只保留最近一条失败/取消目录 | 长期占用可达 GB 级 | 由用户显式 discard/重新下载收敛；不做自动 TTL；可考虑设置页展示占用（待决策） |
| R-08 真实环境未验证 | 本轮未连真实后端/真机 | 真实多账号并发、真实数据量、真实服务端行为未确认 | 列为后续实施验收项，不宣称已验证 |

## 6. 尚未验证事项

- 未执行 Gradle 构建/测试/Lint（本轮只改 docs，无生产代码变更）。
- 未在真机或模拟器运行应用验证退出/切换/清理行为（无生产实现改动，且任务禁止破坏性清理）。
- 未采集真实生产/设备上的任务数量、存储大小、查询耗时分布；无法据此给出保留天数与数量上限依据。
- 未连接真实后端验证多账号服务端隔离与真实服务端数据保留；沿用 [account-isolation.md](../../management/d3-04/account-isolation.md) 的限制声明。

## 7. 需要项目所有者决策的事项

见 [d3-09-retention-policy.md](d3-09-retention-policy.md) §5：OD-01 是否保留完整终态历史；OD-02 保留期限；OD-03 数量上限；OD-04 退出是否清理历史；OD-05 是否提供用户主动清空入口；OD-06 项目删除遗留队列/绑定处理；OD-07 AI 终态记录是否条件清理；OD-08 是否引入 Room 索引；OD-09 默认值可配置性。**批准前不拆实现 Issue、不建库、不迁移、不删除。**

## 8. 验收清单（对应任务完成标准）

- [x] 所有历史数据来源均有明确审计记录（见数据清单矩阵与代码证据）。
- [x] 每种数据都有明确的保留和清理边界（7 类不可自动清理边界 + 矩阵）。
- [x] 退出清理与账号隔离规则明确（内存/缓存/持久三层处置 + 现有测试证据）。
- [x] 回填、损坏重建和回滚方案完整（清理与恢复文档 §2–§4）。
- [x] 用户作品和未决凭据保护规则明确（策略文档 §4 + 恢复文档 §3.3）。
- [x] 推荐策略有代码证据和技术理由（数据清单 + 策略比较；无数据的数值明确标待决策）。
- [x] 所有未决产品决策明确列出（OD-01～OD-09）。
- [x] Issue #153 留有正式评审结果（见 Issue 评论；Issue 保持 OPEN，不擅自关闭、不拆实现 Issue）。

## 9. 最终结论

本轮评审完成。推荐当前阶段维持**不自动清理现有来源数据（A/E 当前形态）**，首版不引入完整历史库，不阻塞发布；如所有者要求完整终态历史，再按「派生索引 + 分来源分级 + 索引层时间/数量双限 + 工作/未决凭据硬豁免 + 回填幂等/损坏隔离/两阶段清理可回滚」方案单独批准实现。所有涉及数据库迁移、自动清理或历史删除的动作均需项目所有者明确批准。


## 10. 项目所有者决策与术语澄清（2026-12-23）

项目所有者确认采纳本报告推荐方案，OD-01～OD-09 决策如下：

| 决策项 | 最终决定 |
|---|---|
| OD-01 完整终态历史 | 首版不建设完整历史索引 |
| OD-02 保留期限 | 现有来源数据不设置自动到期删除 |
| OD-03 数量上限 | 现有来源数据不设置自动数量淘汰 |
| OD-04 退出登录 | 清除登录凭据及内存/UI 状态；持久任务记录按完整账号作用域隔离保留 |
| OD-05 用户清空历史入口 | 首版不增加 |
| OD-06 项目删除后的孤儿队列/绑定 | 暂时保留，不自动删除；后续需明确标记项目不可用并单独实施 |
| OD-07 AI 终态记录 | 暂不自动清理；先积累数据量依据再评估 |
| OD-08 Room 历史索引 | 不引入，不作为首版发布条件 |
| OD-09 保留策略可配置性 | 首版不增加配置项 |

**重要术语澄清**：「登录凭据」仅指 `ai/credentials.bin`，显式登出/过期时按既有逻辑清除；「未决任务恢复/核验依据」指上传任务记录、冻结请求快照、幂等键、`Pending/uncertain` 日志及 `NeedsVerification/createOutcomeUnknown` 状态，必须持久保留。清除登录凭据不等于清除未决任务凭据，任何清理不得导致重新创建任务或重复计费。

上述决策不授权删除用户作品、素材、相册成片、未决任务记录或执行数据库迁移。后续 R-03、R-05、R-06、R-07 均应独立排期，不回填为 #153 的范围。
