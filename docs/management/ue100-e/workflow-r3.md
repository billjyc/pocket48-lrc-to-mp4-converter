# R3 跨入口及项目恢复验收（场景 A–H）

## 1. 结果总览

| 场景 | 结果 | 可复现测试与证据 |
|---|---|---|
| A 普通编辑与 AI 入口同时请求同一场回放 | PASS（本地可控 HLS 服务） | `SharedReplayDownloadDeviceTest`（1/1）：受控 HLS 播放列表/分片 + 可控 remux/素材仓储，双入口并发 submit 只启动 1 个任务、完整链路只登记 1 次素材、完成后再次 submit 不重下、素材失效后仅重下并登记 1 份新素材；JVM `AiWorkspaceViewModelTest.inFlightReplayDownloadStartedByEditorIsSharedWithoutSecondTaskOrRegistration` |
| B 下载期间手动替换底片，完成后不得覆盖 | PASS | JVM `EditorViewModelTest.manualReplacementWinsBeforeReplayCompletion`、`manualReplacementWinsDuringReplayVerification`、`manualReplacementIsPersistedAndSurvivesForceStopRestore`、`removingVideoDuringReplayVerificationIsNotOverwritten`；设备 `ProjectDraftStoreTest`（2/2）验证 `updateVideoBinding` 重启保留 |
| C 下载 A 时切换项目 B，完成 B 后返回 A 可通过素材索引找回回放 | PASS | JVM `EditorViewModelTest.replayCompletedWhileEditingAnotherProjectIsAdoptedAfterReturningAndRestart`、`manualBindingAndAutomaticBindingAreIsolatedAcrossProjectSwitch`；`maybeAdoptSavedReplay` 按来源索引补绑定 |
| D 手动移除底片后强停应用，重启不得自动绑定已移除视频 | PASS | JVM `EditorViewModelTest.removedVideoStaysRemovedAfterRestartUntilExplicitRedownloadRestoresBinding`；`ProjectDraftStoreTest` 验证 `VideoSelection.Removed` 持久化；设备强停由 JVM 重新创建 ViewModel 与上一轮 `UpgradeProbeD` 覆盖 |
| E 旧版本本地视频项目覆盖安装后不得被同场回放覆盖 | PASS（自动化迁移）；旧 APK 探针沿用基线证据 | `EditorViewModelTest` 旧记录缺少 `videoSelection` 时：已有底片保留为 `ManualPick`，空项目为 `Automatic`；`ProjectDraftStoreCompatTest` 兼容缺省/损坏字段；`ProjectDraftStoreRecoveryTest` 6/6（本轮复跑）；旧 APK 覆盖探针 `docs/management/ue100-d/UpgradeProbeD.kt` 证据未在本轮重跑 |
| F 旧任务入口、旧深链、历史项目进入统一工作台 | PASS（自动化/模拟入口）；系统外部真实深链唤起 NOT TESTED | JVM `EditorViewModelTest.openTargetIsConsumedOnceAcrossRecreationAndMissingTargetKeepsCurrentProject`、`repeatedAiHistoryOpenWithFreshRequestIdsReturnsToTargetProject`；`EditorAiNavigation.historyTarget` 带 `requestId` 去重；`AiWorkspaceViewModelTest` 旧任务恢复；旧 AI 登录/任务/详情/深链适配器保留 |
| G 删除/移动/撤销素材权限后的重新关联、提示与恢复 | PASS | 设备 `RelinkSheetTest` 2/2、`VideoAssetStoreTest` 10/10、`ReplayAssetReuseTest` 1/1；JVM `EditorViewModelTest.unavailableVideoShowsRelinkSheetAndRejectsMismatchedFileWithoutChangingDraft`、`batchExportRejectsFingerprintMismatchAndMissingSource` |
| H 同名不同来源的 A/B 独立 | PASS | 设备 `ProjectDraftStoreRecoveryTest` 6/6 覆盖同名不同来源、独立偏移与素材；JVM `EditorViewModelTest` 项目切换隔离；`ProjectDraftStoreCompatTest` 同名不合并 |

## 2. 跨入口共享回放实现复核

- `ReplayDownloadCoordinator`：同一来源在途请求合并；已完成且素材有效时直接合并结果不重下；取消/失败/中断状态按 `replay-<liveId>` 隔离；应用启动清理孤儿下载目录。
- `EditorViewModel`：项目级 `VideoSelection`（`Automatic / ManualPick / ManualReplace / Removed`）持久化到项目清单；手动选择/替换/移除与自动绑定递增 `videoBindingGeneration`，异步校验恢复后复核项目与代际；手动或移除保护期间回放完成不得覆盖；用户明确重新下载才解除保护。
- `AiWorkspaceViewModel`：与编辑器共用 `ReplayDownloads` 和 `VideoAssets`，按 `projectId`、来源、账号隔离，不重复登记。
- 本轮真实网络下的数百 MB 同场回放并发下载：**NOT TESTED**（与 R1 相同原因）；已有可控 HLS 服务下的计数与生命周期验证。

## 3. 本轮真机复跑结果

| 测试类 | 用例数 | 结果 |
|---|---:|---|
| `SharedReplayDownloadDeviceTest` | 1 | PASS |
| `ReplayAssetReuseTest` | 1 | PASS |
| `ProjectDraftStoreTest` | 2 | PASS |
| `ProjectDraftStoreRecoveryTest` | 6 | PASS |
| `Ue06EndToEndFlowTest` | 1 | PASS |
| `UnifiedPlaybackTimelineTest` | 6 | PASS |
| `PlaybackLifecycleTest` | 1 | PASS |
| `RelinkSheetTest` | 2 | PASS |
| 合计 | 20 | PASS |
