# 跨路线素材复用与项目恢复（任务 F）

- 执行日期：2026-12-23
- 被测构建：`f3ab729` + `ec35868` + `ddd3033`（Debug / AndroidTest）
- 本轮实际执行设备：API 36 模拟器（`DEVICE-API36-01`）、API 31 真机 NOH-AN00（`DEVICE-API31-01`）

## F-01 跨路线素材复用

普通路线与 AI 路线共用同一素材索引 `VideoAssetStore` / 回放下载协调器 `ReplayDownloadCoordinator`，素材唯一标识由场次（`liveId`）与分片身份（`ReplaySegmentIdentity`）确定，实际文件保存于 `ReplayDownloadFiles` 管理的任务目录。

| 验证点 | 本轮结果 | 证据 |
| --- | --- | --- |
| 普通路线下载同场素材，AI 路线打开同场回放复用已有文件 | PASS（可控本地 HLS：两入口并发提交只启动 1 个任务、`VideoAssets` 仅登记 1 次；资产移除后可重新获取） | `SharedReplayDownloadDeviceTest#concurrentSubmitsFromTwoEntriesStartOneTaskRegisterOnceAndRecoverAfterAssetRemoval`（API36 `api36-recovery.txt`、API31 `api31-recovery.txt`） |
| 反向（AI → 普通 → AI）与最新可读素材复用、删除后失效 | PASS | `ReplayAssetReuseTest#newestReadableAssetForSourceIsReusedAndRemovalInvalidatesIt`（API36/API31） |
| 返回普通路线不重复下载 | PASS（同一 `ReplayDownloadCoordinator` 任务键 + 素材索引；并发提交断言只启动一次） | 同上；`docs/management/ue10/UE10-COMPATIBILITY-AND-RECOVERY.md` §3（`2417695`） |
| 真实 HLS 网络请求次数 / 断点续传 | 复用既有证据（本轮未重跑） | `docs/management/ue10/UE10-REAL-MEDIA-EVIDENCE.md`（2026-12-23，`2417695`）：H10 真实 `am force-stop` 后 `reused=3 / redownloaded=7 / httpRequests=8`；13/13 真实 HLS 输出主机校验通过 |
| 素材唯一标识 / 路径 / 大小 / 索引关系 / 重复媒体文件 | 由 `ReplayAssetReuseTest` 与 `SharedReplayDownloadDeviceTest` 的计数与目录断言覆盖（非仅 UI“已下载”） | 用例断言 `VideoAssets` 登记次数与任务数量；JVM `ReplaySegmentSourceIdentityTest`、`ReplayResumeRulesTest` |

说明：跨路线复用的**实际网络请求计数**本轮由可控拦截服务验证（并发两入口 → 仅一次任务/一次登记）；真实外网 HLS 的请求计数沿用既有同源证据（下载/复用核心逻辑未被 #176/#178 修改）。

## F-02 项目恢复

| 场景 | 本轮结果 | 证据 |
| --- | --- | --- |
| 返回首页后重新打开 / 正常退出再启动 / 历史项目恢复 | PASS：旧项目跨切换与进程重启保持独立；同名不同源旧项目绑定正确；历史项目与作品库可打开 | `ProjectDraftStoreRecoveryTest#m1LegacyProjectsStayIndependentAcrossSwitchingAndProcessRestart`、`#m2SameNameDifferentSourcesLegacyWithoutIdAndIndexBinding`（API36/API31） |
| 草稿持久化字段：时间偏移 / 弹幕样式 / 片段列表与顺序 / 导出配置 | PASS（`ProjectDraftStore` 持久化 `style`、`clips`（含 AI 元数据与顺序/选择）、`frameRateFps`、导出范围/来源等；重启恢复） | `ProjectDraftStoreTest`(2)、`ProjectDraftStoreFrameRateTest`(5)、`ProjectDraftStoreRecoveryTest#ue06ClipCommitPersistsAiMetadataOrderSelectionAndRestoresAfterRestart`；JVM `ProjectDraftRecordRulesTest` |
| Activity 重建 / 横竖屏切换 | PASS（`D3OrientationDeviceTest` 真机旋转/重建/返回；`rememberSaveable` 保留页面与返回来源） | `evidence/api31-b.txt`（`D3OrientationDeviceTest` 1/1） |
| 系统回收进程后恢复 | PASS（真实进程强杀两阶段既有证据；草稿/队列以文件持久化，重启仅重试未完成项） | `ProjectDraftStoreRecoveryTest#m2InterruptedMigrationReplaysEachStageIdempotently`；`docs/management/ue10/UE10-COMPATIBILITY-AND-RECOVERY.md` §3（`AiClipRecoveryDeviceTest` 两阶段，`2417695`） |
| 素材文件被外部删除 | PASS：资产移除后索引失效、需重新获取；作品库失效媒体归入“文件失效”分组不静默删除；任务中心识别 MediaStore 记录已删除 | `ReplayAssetReuseTest`、`TaskCenterScreenTest#deletedMediaStoreResultIsDetectedWithoutOpeningAPlayer`、`ExportHistoryScreenTest#missingFilesAreGroupedAsIncompleteRecordsAndNeverSilentlyRemoved` |
| 授权失效后重新进入 | PASS（AI 会话过期/401 → 需显式重新登录；同账号登录后恢复待处理操作；普通编辑不受影响） | `AiPanelWorkflowTest#signedOutAndExpiredPanelsRequireExplicitEntryAndEmitNoAiEvents`；JVM `DefaultAiRepositoryTest` |
| 损坏/高版本草稿隔离 | PASS | `ProjectDraftStoreRecoveryTest#m2CorruptAndHigherVersionAreIsolatedWhileOtherProjectsStayOpenable` |
| 删除墓碑防复活 | PASS | `ProjectDraftStoreRecoveryTest#m2TombstonePreventsDeletedProjectResurrectionAndConditionalCommitWorks` |
| 业务数据 vs 临时 UI 状态 | 明确区分：项目草稿（样式/偏移/片段/导出配置等）持久化；面板展开高度、样式面板展开状态等为纯界面临时状态不持久化（符合 AGENTS.md 约定） | 源码 `ProjectDraftStore` / `EditorUiState`；`ProjectDraftStoreRecoveryTest` |

## 结论

- **跨路线素材复用 PASS**：可控 HLS 双入口并发提交只产生一次任务与一次登记，资产移除后可恢复；真实外网请求计数沿用既有证据并已明确标注。
- **项目与进程恢复 PASS**：草稿/历史项目/片段顺序/导出配置时间偏移样式、旋转重建、进程重建与异常格式隔离均在当前构建验证；业务数据与临时 UI 状态边界清晰。
- 限制：未验证真机同签名旧 APK 覆盖升级（既有签名阻塞 #116，见 `qa-gap-reconciliation.md`）；真实账号切换下的跨账号素材隔离仅有组件级证据。
