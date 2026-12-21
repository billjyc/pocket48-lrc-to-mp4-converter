# UE-04 独立审查遗留问题复核与回归报告

- 关联 Issue：[#136](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/136)（P1 播放器失败处理）、[#137](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/137)（P2 同 ID 素材重载）
- 原任务与合并基线：#102、Epic #100、PR #135（merge `c317b1f`），基线 `main` `e831ff0`
- 修复分支：`codex/ue-04-playback-review-fixes`（独立 worktree `Lrctoccvideo-ue04-fix`）
- 修复提交：`fb2cec6`；Pull Request：[#138](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/138)
- CI：[PR #138 Checks](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/138/checks)
- 范围：播放器失败反馈、素材身份与重新加载、绑定交接及相关测试；未改动 applicationId、签名、草稿格式、导出引擎，未合并 main、未关闭 Epic #100。

## 1. 审查结论：两个问题是否真实存在

### 问题一（P1，真实存在）

**结论：成立，但需区分场景。** `VideoPlayerStatus.canPlay` 仅在 `Ready`/`Ended` 返回 true；`RunVideoPlayback` 以 `ready` 作为播放循环 `LaunchedEffect` 的 key，并在 `!ready` 时直接暂停返回；`Failed` 处理写在循环内部。

- **首次加载失败（Idle → Failed）**：`ready` 始终为 false，播放协程从未进入循环，`Failed` 分支不会执行，界面没有任何错误反馈。**稳定复现。**
- **暂停态失败（Ready → Failed，未播放）**：`ready` 从 true 变 false 触发 effect 重启，新 effect 在 `!ready` 提前返回，同样没有错误反馈。**稳定复现。**
- **播放中失败（Ready → Failed，正在播放）**：若帧循环恰好在 recomposition 取消旧 effect 前读取到 `Failed`，循环内的 `Failed` 分支会执行并暂停时间轴；但该行为依赖帧时序，且错误写入了 `locateError` 而非独立播放错误。原审查“协程未启动或被取消导致错误处理未执行”的风险对首次加载失败与暂停态失败必然发生，对播放中失败存在时序竞态。**本轮已一并改为不依赖播放循环的失败监听。**
- **失败后恢复**：失败后没有显式重试入口，也没有“恢复成功后清除过期错误 / 切换素材清除旧错误”的机制。

修复前在真机（OPPO PGFM10，Android 16）运行新增回归测试的失败证据：

```text
firstLoadFailureReportsErrorAndDoesNotKeepPlaying FAIL
  Expected exactly '1' node ... contains '原视频无法播放，请检查文件或重新关联'
readyToFailedWhilePausedReportsError FAIL
  Expected exactly '1' node ... contains '原视频无法播放，请检查文件或重新关联'
failureThenImmediateAssetSwitchClearsOldErrorAndLoadsNewAsset FAIL（同样无错误节点）
```

### 问题二（P2，真实存在）

**结论：成立。** `RunVideoAsset` 使用 `LaunchedEffect(player, asset?.id)` 触发 `player.load(asset)`，而 `ExoVideoPlayer` 的素材身份为 `id + fingerprint + access`（URI / 文件路径）。实际业务路径中 `VideoAssetStore.relink()` 会保留 `id`、递增 `version`，并可能替换 `access`（例如私有副本路径切换回相册 URI、重新选择同指纹原片）或指纹（`reauthorize` 允许 `expectedFingerprint=null`）。当 `id` 不变而其他身份字段变化时，Compose 不会重启效果，`player.load()` 不会被调用，播放器继续持有旧媒体。

修复前真机失败证据：

```text
sameIdChangedUriReloadsCurrentMedia FAIL          同 ID 更换 URI 必须重新加载 expected:<2> but was:<1>
sameIdChangedFilePathReloadsCurrentMedia FAIL     同 ID 更换文件路径必须重新加载 expected:<2> but was:<1>
sameIdChangedFingerprintReloadsCurrentMedia FAIL  同 ID 更换指纹必须重新加载 expected:<2> but was:<1>
rapidSameIdAssetSwitchesLoadLatestAsset FAIL      最后加载仍是旧路径 /data/test/a.mp4
```

## 2. 复现步骤（修复前）

1. 构造 `VideoAsset(id="video-1", fingerprint="fp-1", access=File("/data/test/a.mp4"))`，用假播放器接入 `RunVideoAsset` + `PlaybackPreviewBanner`。
2. 问题一：
   - 假播放器状态从 Idle 直接变为 Failed → 无错误提示；
   - 假播放器 Ready 后不播放，再变为 Failed → 无错误提示；
   - 假播放器 Ready 并开始播放后变为 Failed → 时间轴暂停存在，但错误写入 `locateError`，且没有重试机制。
3. 问题二：保持 `id="video-1"` 不变，依次把 `access` 改为另一 URI、另一文件路径，或修改 `fingerprint` / `version`；Compose 层 `load()` 调用次数保持为 1，播放器未切换媒体。
4. 另以真实 `ExoVideoPlayer` 验证：修复前 `load()` 本身能按 key 重载，但 Compose 层未调用 `load()`，因此实际预览链路无法刷新媒体。

## 3. 根因与修复方案

### 3.1 播放器失败处理与恢复

根因：失败处理绑定在依赖 `ready` 的播放循环中，且 `ready=false` 时效果提前返回；失败状态没有独立状态字段与显式重试语义。

修复：

- `RunVideoPlayback` 新增独立的 `LaunchedEffect(playback, player, active, playerState)`：
  - `Failed`：立即 `player.pause()`、`playback.pause()`、`playback.reportPlaybackError(message)`，不依赖播放循环是否启动；
  - `Ready`/`Ended`：`playback.clearPlaybackError()` 清除过期错误；
  - 播放循环新增 `failed` 前置返回与循环内 `reportPlaybackError`，失败后不再推进时间轴。
- `EditorPlayback` 新增 `playbackError`（与 `locateError` 分离）、`retryVersion` 与 `reportPlaybackError/clearPlaybackError`：
  - 失败后 `toggle()` 再次播放或 `replay()` 时仅递增一次 `retryVersion`，由 `RunVideoPlayback` 调用 `player.retry()` 重试一次；不会自动循环重试；
  - `onProjectContextChanged` 清理旧上下文错误；`RunVideoAsset` 在素材切换或置空时清理旧素材错误；
  - 失败后 `playing` 被置为 false，界面不再显示虚假播放状态。
- `VideoPlayer` 新增带默认实现的 `retry()` 与 `unload()`；`ExoVideoPlayer` 保存 `loadedAsset` 并强制重新准备当前素材，实现真实重试；不可用素材时 `unload()` 释放媒体条目并回到 Idle。
- `PlaybackPreviewBanner` 增加播放错误行（`playback.playbackError`）与显式「重试」按钮（`playback.retry`），工作台与全屏均接入。
- 工作台 ↔ 全屏切换时增加播放绑定令牌（`EditorPlayback.beginPlaybackBinding/releasePlaybackBinding/isCurrentPlaybackBinding`），旧绑定的延迟清理不会暂停新页面已接管的同一播放器，解决交接时播放状态丢失。

### 3.2 素材身份统一与重新加载

根因：Compose 与 Exo 播放器使用两套素材身份口径。

修复：

- `VideoAsset` 新增 `playbackKey = "$id:$version:$fingerprint:$accessKey"`，Compose 与 `ExoVideoPlayer` 共用。
- `RunVideoAsset` 以 `asset?.playbackKey` 为 key；身份变化时暂停时间轴、清除旧错误并重新加载；素材置空时 `unload()` + `detachSurface()`。
- `VideoPlayer` 新增默认属性 `loadedAssetKey`，`ExoVideoPlayer` 返回当前已加载 key；`RunVideoAsset` 在跨页面重新绑定时若播放器已加载同一 key 则跳过 `load()`，避免工作台 ↔ 全屏交接重复加载。
- `ExoVideoPlayer` 的媒体项 `mediaId` 使用统一 `playbackKey`，旧素材异步回调在 `isCurrentMedia()` 中按 `mediaId` 过滤，避免污染当前素材状态。

### 3.3 关键技术决策

1. **失败反馈与播放循环解耦**：失败处理由状态驱动，不依赖 `ready` 或协程是否在运行。
2. **显式有界重试**：只有用户再次播放/重播/点击重试才重新加载一次；失败后多帧推进不会自动重试，重试失败不会自循环。
3. **统一素材身份**：`playbackKey` 纳入 `version`，保证重新关联后即使路径/指纹相同也能重新加载；同素材正常重组与跨页面交接不重复加载。
4. **绑定所有权令牌**：解决 Compose 旧 effect 延迟 `finally` 清理与新页面播放之间的竞态。
5. **接口兼容**：`VideoPlayer` 新增成员均带默认实现，既有测试替身与 AI 预览调用方无需强制改动。

## 4. 修改文件清单

### 生产代码

| 文件 | 改动 |
| --- | --- |
| `domain/model/VideoAsset.kt` | 新增统一素材身份 `playbackKey` |
| `ui/editor/VideoPlayer.kt` | 接口新增默认 `loadedAssetKey`、`retry()`、`unload()` |
| `data/video/ExoVideoPlayer.kt` | 使用 `playbackKey`；保存当前素材并实现 `retry()`/`unload()`；撤销重复加载与失败重试逻辑保留 |
| `ui/editor/RunVideoPlayback.kt` | 以 `playbackKey` 绑定素材、置空卸载、失败独立监听、显式重试、绑定交接保护 |
| `ui/editor/EditorPlayback.kt` | 新增 `playbackError`、`retryVersion`、播放绑定令牌、上下文清理与重试触发 |
| `ui/editor/WorkspaceTimeline.kt` | 预览横幅展示播放失败并提供「重试」按钮 |
| `ui/editor/EditorWorkspaceScreen.kt` | 横幅接入重试回调 |
| `ui/editor/FullscreenEditorPreview.kt` | 横幅接入重试回调 |
| `res/values/editor_workspace_strings.xml` | 新增 `playback_retry` 文案 |

### 测试

| 文件 | 覆盖 |
| --- | --- |
| `androidTest/ui/editor/PlaybackReviewRegressionTest.kt`（新增，15 项） | Idle→Failed、Ready→Failed（播放中/暂停）、播放中解码错误停止、失败后显式重试与恢复、重试再次失败不自循环、无自动重试、恢复清除错误、重组不重复报错、失败后立即切素材、同 ID 不同 URI/路径/指纹/版本、同素材重复绑定、快速连续切换、素材不可用卸载与重新授权重载、工作台↔全屏单次加载/共享失败/返回/点击重试 |
| `androidTest/data/video/ExoVideoPlayerTest.kt`（由 11 项扩展到 16 项） | 真实播放器 `unload()`、失败后文件恢复 `retry()`、同 ID 换路径替换失败/已加载媒体、版本递增重载、快速同 ID 切换旧回调不污染 |
| `test/domain/model/VideoAssetTest.kt` | `playbackKey` 对 id/version/fingerprint/access 的敏感性 |
| `test/ui/editor/EditorPlaybackTest.kt` | 失败错误状态、显式重试计数、重播重试、上下文切换清理旧错误 |

## 5. 测试与构建结果

### 修复前（证明问题存在）

- `PlaybackReviewRegressionTest` 首轮运行：8 项中 6 项失败（首次加载失败、同 ID 换 URI、换路径、换指纹、失败后切换素材、快速同 ID 切换）；追加暂停态失败用例单独运行失败。
- `readyToFailedDuringPlaybackStopsTimelineAndPlayer` 与 `sameAssetRebindingDoesNotReload` 修复前通过，作为既有正确行为的保护用例保留。

### 修复后

| 检查 | 命令/范围 | 结果 |
| --- | --- | --- |
| JVM 单元测试 | `./gradlew :app:testDebugUnitTest` | 890 / 890 通过，0 失败/错误/跳过（原 887 + 新增 3） |
| Debug APK | `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| AndroidTest APK | `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| Lint | `./gradlew :app:lintDebug` | BUILD SUCCESSFUL，0 error；输出为既有类型警告级检查项（UnusedResources/UseKtx 等），修改行未新增功能性告警 |
| 新增 Compose 回归 | `PlaybackReviewRegressionTest`（真机） | 15 / 15 PASS |
| 真实播放器仪器化 | `ExoVideoPlayerTest`（真机） | 16 / 16 PASS |
| UE-04 既有核心回归 | `PlaybackLifecycleTest` 1、`UnifiedWorkspaceTest` 7、`UnifiedPlaybackTimelineTest` 6、`EditorWorkspaceScreenTest` 11、`ExportRangeControlsTest` 2、`FullscreenPreviewZoomTest` 2 | 29 / 29 PASS |

## 6. 真机验证情况

- 设备：OPPO PGFM10，Android 16（API 36），设备序列号不记录在文档中。
- 在真机上执行了新增 Compose 回归 15 项、真实 ExoPlayer 测试 16 项、UE-04 既有核心回归 29 项，全部通过。
- 真机冷启动冒烟：安装现有 Debug APK 后启动 `com.pockt48.lrc_to_cc_video/.MainActivity`，`Status: ok`、`LaunchState: WARM`、`TotalTime: 280ms`，crash buffer 无记录。
- 未清空应用数据、未覆盖或删除真实用户素材及既有草稿；测试使用 `androidTest/assets/video` 夹具文件复制到应用缓存目录，测试结束清理。

## 7. 未验证事项与已知风险

- 未在真机上通过系统文件选择器手工走查“原片权限失效 → 重新选择 → 恢复关联”的完整 UI 流程；该链路由 `PlaybackReviewRegressionTest`（素材不可用/重新授权/重载）与现有 `VideoAssetStore` 测试覆盖逻辑层，手工选择器链路标记 **NOT TESTED**。
- 未执行完整导出链路回归（导出引擎未改动，沿用 UE-04 既有证据）。
- 未重新运行 API31 模拟器交叉验证；本轮真机与 JVM 均通过。
- `ExoVideoPlayer` 的旧素材回调隔离依赖 `mediaId == loadedKey` 与 Media3 主线程消息顺序；新增真机快速切换用例验证了当前版本（项目锁定 Media3 版本）行为，未直接验证其他 Media3 版本。
- 真实扬声器听感仍未采集，沿用 UE-04 既有说明。

## 8. 对 UE-05、UE-06 的影响

- **接口兼容**：`VideoPlayer` 新增的 `loadedAssetKey`/`retry()`/`unload()` 均有默认实现，现有 Fake/替身与 AI 预览调用方无需强制修改。
- **UE-05（#103，AI 面板）**：内嵌 AI 预览若复用 `RunVideoAsset`/`RunVideoPlayback`，可直接获得失败反馈、显式重试与素材重新关联后的自动重载；`EditorPlayback.playbackError` 与 `retryVersion` 为只读/受控状态，避免与 AI 错误提示混用。`EditorWorkspaceScreen` 的横幅回调改动为单行，合入时注意该行与 `FullscreenEditorPreview` 的同类改动冲突。
- **UE-06（#104，片段列表）**：片段定位/预览继续使用 `EditorPlayback.previewLocate`/`previewRange`；播放失败与定位错误已分离（`playbackError` vs `locateError`），片段错误提示不受播放器失败影响；素材版本递增会触发预览重新加载，符合“同素材重新关联后预览刷新”的预期。
- **状态与数据**：未修改草稿/素材登记格式、导出引擎与公共 Intent；仅扩展内存播放状态与播放器行为，不影响正在并行开发的 UE-05/UE-06 数据契约。
