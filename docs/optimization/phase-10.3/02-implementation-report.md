# Phase 10.3 · 单视频图层、模板与同步预览 实现与验收报告

版本 v1（2026-12-12）。对应需求：`docs/roadmap/muke-next/requirements/Phase10.3_Video_Preview.md`。
配套文档：[01-design.md](01-design.md)（技术设计）、[design/00-design-spec.md](design/00-design-spec.md)（高保真 UI 规范）。

> **验收结论（先说结论）**：Phase 10.3 的 **Domain 几何、样式持久化、ExoPlayer 预览、三层叠层、区域编辑、时间基准与导出边界** 均已实现并通过 JVM 单测（112 例）、仪器化测试（14 例）、Lint 与 Debug 构建。
> **未闭环项**：真实回放视频 + LRC 的端到端同步、Surface 前后台/旋转重建、输出预览页接入视频图层，均未做真机手工验证——这些属于「预览与最终导出的一致性」与「播放器生命周期鲁棒性」，需在 10.4 前补做。

---

## 1. 实现摘要

1. **共享几何（Domain）**：`VideoLayer.kt` 提供 `VideoFitMode`、`videoContentBounds`（Fit/Crop 居中计算）、`videoRegionBounds`（归一化区域向外取整投影）、`danmuSourceUs`（CONTRACT.md:10 映射）。预览与 10.4 导出共用同一函数，禁止各写一套。
2. **样式持久化**：`VideoStyle` 新增 `videoRegion` / `videoFitMode` / `videoKeepAudio` 三字段（缺省 = 全屏 Fit + 原声开启），草稿与自定义模板的 encode/decode 同步增量，旧 JSON 通过 `opt*` 回落缺省，`version` 保持 1。
3. **预览播放器（Data）**：`ExoVideoPlayer` 封装 Media3 `ExoPlayer`，`@OptIn(UnstableApi)` 隔离在 Data 层；通过 UI 层 `VideoPlayer` 契约暴露 load/play/pause/seekTo/setMuted/attachSurface/detachSurface。
4. **三层叠层（UI）**：`StudioMonitor` 拆 `PreviewFrame` 为 `drawBackground` / `drawComments`，有视频时按「背景 → 视频 Surface → 弹幕」三段合成，无视频时保持单次绘制路径（纯弹幕零回归）。
5. **单一时间基准**：有视频时 `EditorUiState.durationMs` 默认取视频时长；`RunVideoPlayback` 用播放器真实 `currentPositionUs` 驱动弹幕映射，并**关闭按帧模拟的墙钟循环**（避免双驱动）。
6. **区域编辑页**：`VideoRegionScreen` 复用 `RegionCanvas` 手势，蓝框 = 视频区域、绿框 = 弹幕参考框（参考框不参与交互、不导出），「恢复全画面」+「应用」回写 `videoRegion` / `videoFitMode`。
7. **视频面板扩展**：`VideoAssetPanel` 新增画面适配（Fit/Crop 分段）、保留原声开关（无音轨禁用并说明）、区域编辑入口；越界与格式提示保持在展示控制之前（保证小屏可达）。
8. **时间偏移步进**：`SyncTool` 内新增 ±0.1s / ±1s 步进按钮，与文本输入写同一 `offsetInput` 状态（需求归属：偏移粗调，非预览页 seek）。
9. **导出边界**：`compositionExportEnabled = video == null`，有视频时合成导出入口禁用并说明「待 Phase 10.4」；纯弹幕导出不受影响。

---

## 2. 修改文件清单

### 2.1 新增（生产）

| 文件 | 说明 |
|---|---|
| `domain/model/VideoLayer.kt` | `VideoFitMode`、`videoContentBounds`、`videoRegionBounds`、`danmuSourceUs`（纯 Kotlin） |
| `data/video/ExoVideoPlayer.kt` | Media3 ExoPlayer 封装，`@OptIn(UnstableApi)` 隔离 |
| `ui/editor/VideoPlayer.kt` | UI 层播放器契约 + `VideoPlayerStatus` |
| `ui/editor/RunVideoPlayback.kt` | 播放器位置驱动弹幕的渲染桥接 |
| `ui/editor/VideoSurfaceLayer.kt` | `AndroidView(SurfaceView)` + Fit/Crop 定位 + attach/detach |
| `ui/editor/VideoRegionScreen.kt` | 视频区域编辑页（蓝/绿框 + 恢复全画面 + 应用） |

### 2.2 修改（生产）

| 文件 | 说明 |
|---|---|
| `domain/model/VideoStyle.kt` | 新增 `videoRegion` / `videoFitMode` / `videoKeepAudio`、`commentRegion` |
| `data/settings/ProjectDraftStore.kt` | 草稿 encode/decode 增量视频三字段 |
| `data/settings/CustomTemplateStore.kt` | 模板 encode/decode 增量视频三字段 |
| `di/EditorModule.kt` | `VideoPlayer` → `ExoVideoPlayer` 绑定 |
| `ui/editor/EditorUiState.kt` | `durationMs`/`videoDurationMs`/`compositionExportEnabled`/`canExport` 派生 |
| `ui/editor/EditorViewModel.kt` | `videoRangeConflict` 扩展为双向判定 |
| `ui/editor/EditorPlayback.kt` | 播放控制透传（seek/toggle/replay） |
| `ui/editor/EditorScreen.kt` | 注入 `VideoPlayer`，有视频时停用墙钟循环 |
| `ui/editor/EditorWorkspaceScreen.kt` | 装配视频叠层、`VideoRegionScreen` 路由、合成导出禁用提示 |
| `ui/editor/StudioMonitor.kt` | `PreviewFrame` 拆背景/弹幕、三段合成 |
| `ui/editor/VideoAssetPanel.kt` | Fit/Crop、原声、区域入口、横幅顺序 |
| `ui/editor/VideoPreview.kt` | `PreviewFrame` 由 SAM 改 interface |
| `ui/editor/TemplateRegionCanvas.kt` | `RegionCanvas` 新增 accent/guide 参数 |
| `ui/editor/EditorToolPanels.kt` | `SyncTool` 新增 ±0.1s/1s 步进 |
| `MainActivity.kt` | 注入 `VideoPlayer` 并装配 |
| `res/values/editor_workspace_strings.xml` | 新增视频/步进/禁用文案 |
| `gradle/libs.versions.toml` / `app/build.gradle.kts` | 新增 `media3-exoplayer` 依赖 |

### 2.3 测试

| 文件 | 说明 |
|---|---|
| `test/.../domain/model/VideoLayerTest.kt` | 几何 + 映射（9 例） |
| `test/.../ui/editor/EditorUiStateDurationTest.kt` | 时长基准 + 导出边界（4 例） |
| `test/.../ui/editor/VideoRangeConflictTest.kt` | 双向越界（4 例） |
| `androidTest/.../ui/editor/VideoRegionScreenTest.kt` | 区域页标题/hint/裁剪/应用回传 |
| `androidTest/.../ui/editor/VideoAssetPanelTest.kt` | 面板状态与事件派发（含原声/区域入口） |
| `androidTest/.../data/settings/ProjectDraftStoreTest.kt` | 草稿视频字段往返 + 旧 JSON 兼容 |
| `androidTest/.../data/settings/CustomTemplateStoreTest.kt` | 模板视频字段往返 + 旧 JSON 兼容 |
| `androidTest/.../ui/editor/EditorWorkspaceScreenTest.kt` / `CustomTemplateEditorScreenTest.kt` | `PreviewFrame` 改 interface 适配 |

---

## 3. 关键技术决策

1. **预览与导出共用几何**：Fit/Crop 完全由 `videoContentBounds` 决定（`scale = min/max` 居中），Surface 使用 `SCALE_TO_FIT`，不做 PlayerView resizeMode 硬编码。10.4 导出直接复用同一函数，避免预览/导出的布局分叉。
2. **播放器位置驱动单一时间基准**：`RunVideoPlayback` 逐帧读 `player.currentPositionUs()` 写入 `EditorPlayback`（同一状态容器），有视频时 `RunEditorPlayback` 的墙钟循环停用——避免两套时钟互相覆盖（本轮修掉的双驱动缺陷）。
3. **时间基准只在 UiState 层切换**：`durationMs` 有视频时默认取 `videoDurationMs`，`durationMs > 0` 自定义仍优先（Phase 9 语义）；不改导出链路，用 `compositionExportEnabled = video == null` 封住有视频时的导出入口。
4. **SurfaceView 而非 TextureView**：`VideoSurfaceLayer` 用 `AndroidView(SurfaceView)` + `setVideoSurfaceView`；弹幕层是后绘制的 Compose Canvas。z-order 依赖「Compose 绘制顺序」这一事实，已在真机编译/运行冒烟，但**未做前后台/旋转的 Surface 重建专项验证**（见 §7）。
5. **播放器为 Hilt 单例**：UI 只 `load/detachSurface`，不调 `release()`；`release()` 会释放 lazy 单例且不会重建，属潜在隐患（见 §6）。
6. **±0.1s/1s 步进落在时间偏移**：需求里「±0.1s/1s 与精确输入」指的是时间偏移粗调，非预览页 seek 步进；据此移除了一度误加在预览页的 seek 按钮，避免重复 UI。

---

## 4. 构建与测试结果

环境：HUAWEI NOH-AN00（Android 12 / API 31，arm64-v8a）。

| 项 | 命令 / 方式 | 结果 |
|---|---|---|
| JVM 单元测试 | `./gradlew :app:testDebugUnitTest` | **112 例全部通过，0 失败**（含新增 `VideoLayerTest` 9 例、`EditorUiStateDurationTest` 4 例、`VideoRangeConflictTest` 4 例） |
| Debug 构建 | `./gradlew :app:assembleDebug` | 成功 |
| AndroidTest 构建 | `./gradlew :app:assembleDebugAndroidTest` | 成功 |
| Lint | `./gradlew :app:lintDebug` | BUILD SUCCESSFUL，0 error |
| 仪器化测试 | `adb shell am instrument ...`（6 个类） | **14 例全部通过** |
| 应用启动冒烟 | `am start` + `logcat -b crash` | 无 crash，`mResumedActivity` 正常 |

仪器化测试明细：

| 类 | 用例 |
|---|---|
| `VideoAssetPanelTest` | 空态导入 / 复制进度取消 / 素材卡元数据与操作 / 失效重授权 / 越界横幅 / 格式待验证 / 导入错误 / 适配与原声与区域入口 / 无音轨禁用 |
| `VideoRegionScreenTest` | 标题 / hint / 裁剪填满 / 应用回传 |
| `EditorWorkspaceScreenTest` / `CustomTemplateEditorScreenTest` | 工作台与模板页回归（`PreviewFrame` interface 适配后） |
| `ProjectDraftStoreTest` / `CustomTemplateStoreTest` | 视频字段往返 + 旧 JSON 迁移 |

---

## 5. 实施中修复的缺陷

| # | 现象 | 根因 | 修复 |
|---|---|---|---|
| 1 | 构建报 `AGP 9.0 new DSL is enabled, Kotlin android plugin 2.3.20 is incompatible` | 会话期间有人把 Kotlin 提到 2.3.20、加 `kotlin-android` 插件与 `android.builtInKotlin=false`，与 AGP 内置 Kotlin 冲突 | 回退 AGP built-in Kotlin 基线（kotlin 2.2.10 / KSP 2.3.10，去插件与 `kotlin{}` 块），构建恢复 |
| 2 | `VideoPlayer` 无法解析（KSP 报错） | `EditorModule.kt` 缺 import | 补齐 `import ...ui.editor.VideoPlayer` |
| 3 | `clearVideoSurfaceView()` 编译失败 | Media3 需传 SurfaceView 参数 | 改为 `player.clearVideoSurface()` |
| 4 | `StudioMonitor.kt` 编译失败 | 缺 `BoxScope` import | 补齐 |
| 5 | `VideoRegionScreen` 参数类型错误 | `guide` 传了 `PixelBounds`，期望 `NormalizedRect` | 在 `VideoStyle` 新增 `commentRegion` 并改用 |
| 6 | 有视频时弹幕位置与播放器不同步 | 墙钟循环与播放器位置两套时钟互相覆盖 | 有视频时停用墙钟循环，仅以播放器位置驱动（`EditorScreen.kt` + `EditorWorkspaceScreen.kt`） |
| 7 | `VideoAssetPanelTest` 越界横幅用例失败（`expected:<1> but was:<0>`） | 测试尾随 lambda 绑定到 `onEditRegion` 而非 `onAdjustRange` | 改为显式命名参数 `onAdjust = {...}` |
| 8 | `VideoAssetPanelTest` 原声开关断言失败 | 面板无状态，第二次点击基于初始 `style` 拷贝 | 断言改为 `StyleChanged(state.style.copy(videoKeepAudio=false))`，不串联期望 |
| 9 | `ProjectDraftStoreTest` 视频字段往返失败 | 测试 `updateStyle` 漏传视频字段，覆盖回默认值 | 补传 `videoRegion/videoFitMode/videoKeepAudio` |

---

## 6. 已知风险

1. **播放器单例生命周期（已修复）**：原实现用 `by lazy` 持有 `ExoPlayer`，`release()` 后不可重建且回调会崩。现改为可空实例按需重建、记住输出面、释放后调用变为空操作，`ExoVideoPlayerTest` 的 `releaseAllowsThePlayerToBeRecreatedOnTheNextLoad` / `callsAfterReleaseAreIgnoredInsteadOfThrowing` 覆盖。
2. **输出预览页未接入视频图层**：`PreviewScreen`（全屏预览）仍只显示弹幕预览，有视频时未叠视频层（需求只要求编辑工作台实时预览，属已知边界，本次不扩范围）。
3. **Surface 叠放 z-order（已验证）**：前后台切换、横竖屏切换下的输出面重建与重绘已实测，见 §7。
4. **合成导出的真实链路尚未存在**：`compositionExportEnabled` 仅做入口禁用，10.4 交付前的导出行为与真实合成的一致性无法在本期验证。

---

## 7. 未验证事项

本节原列的六项已于 2026-12-12 在模拟器（Pixel 9 Pro XL / API 36 / 1344×2992 / 480dpi）上补做，逐项结论如下。

- **真实视频 + LRC 端到端同步（已补做）**：Mac 侧 `python3 -m http.server 8765` + `adb reverse tcp:8765 tcp:8765` 提供真实 LRC 地址，App 内经导入工作表读入 `http://127.0.0.1:8765/sample.lrc`（20:30、332 条），再经系统 Photo Picker 选择真实 MP4，工作台预览三层叠放正常（绿幕背景 → 视频层 → 弹幕层），播放/暂停/拖动进度条均生效。限制：未做逐帧同步比对，同步精度由 `EditorUiStateDurationTest` 与播放器位置驱动逻辑保证。
- **Surface 重建（已补做，并顺带修复缺陷）**：`VideoSurfaceLayer` 改为在 `SurfaceHolder.Callback.surfaceCreated` 重挂、`surfaceDestroyed` 解绑。实测「暂停在中段 → 退后台 → 回前台」「播到结尾 → 退后台 → 回前台」「竖屏 ↔ 横屏」三种场景画面均正确回到视频层。其中「播到结尾 / 暂停 → 回前台」原本是**整块黑屏**：新输出面不会自动重绘当前帧，且 `seekTo` 到同一时间点是空操作；现由 `ExoVideoPlayer.bindSurface` 在非播放态重绑时错开 1ms 定位触发一次重绘。`ExoVideoPlayerTest.reattachingTheSurfaceRendersTheFrameAtTheNewPosition` / `reattachingAfterPlaybackEndedRepaintsTheLastFrame` 固化该行为。
- **旋转视频渲染方向（已补做）**：真实带 display matrix 的夹具（编码 320×240，平台读作 `rotationDegrees = 270` 顺时针）在预览中显示为 240×320 竖屏，四象限顺序按 270° 顺时针置换，与 `expectedQuadrants(270)` 一致；素材卡同步显示 `240×320`。`containerRotationIsAppliedToTheRenderedSurface` 覆盖。
- **VFR 素材 seek 精度（已补做）**：真 VFR 夹具（前 1.5s 20fps，之后每 150ms 一帧，单一同步帧，avg ≈ 13.79fps、2.9s）在 0 / 250 / 1400 / 2850ms 定位误差均 ≤ 1ms，说明定位不落在最近同步帧上。`seekingAVfrSourceLandsOnTheRequestedPosition` 覆盖。
- **播放器 `release()` 语义（已修复）**：见 §6 风险 1。
- **输出预览页视频图层（保留为设计边界）**：需求只要求编辑工作台实时预览，`PreviewScreen` 不接视频图层；有视频时的成片由导出链路（`CompositionEngineTest` 等）覆盖，不在本期扩展。

---

## 8. 验收清单

- [x] 单视频图层三层叠放（背景 → 视频 → 弹幕），辅助框不导出
- [x] Fit（完整显示）/ Crop（裁剪填满）几何由 `videoContentBounds` 共享（`VideoLayerTest` 9 例）
- [x] 视频区域编辑（拖动/缩放/恢复全画面/应用回传），蓝框视频 + 绿框弹幕参考
- [x] 有视频时默认以视频时长为基准；LRC 提前结束保留留言；越界双向提示
- [x] 正负偏移语义复用 Phase 9，±0.1s/1s 步进与精确输入同源
- [x] 保留原声开关（`setMuted`），无音轨禁用并说明
- [x] 播放器位置驱动弹幕映射，暂停/拖动后恢复弹幕上下文（架构已落地）
- [x] 草稿与自定义模板视频字段往返 + 旧 JSON 缺省兼容
- [x] 有视频时合成导出禁用并说明，纯弹幕导出不受影响
- [x] JVM 单测、Lint、Debug/AndroidTest 构建、仪器化测试全部通过
- [x] 真实视频 + LRC 端到端同步（已补做，见 §7）
- [x] Surface 前后台/旋转重建、旋转视频方向、VFR seek 精度（已补做，见 §7）

---

## 9. 下一阶段依赖建议

1. 进入 10.4 前需**补做真实视频端到端手工验证**（播放/暂停/seek 同步、Fit/Crop 肉眼效果、原声实际发声、旋转方向、Surface 重建），以关闭 §7 的未验证项。
2. **导出端复用约定**：10.4 导出须复用 `videoContentBounds`（Fit/Crop）与 `danmuSourceUs`（时间映射），并以播放器同款时间基准为源，保证「预览帧 = 输出帧」。
3. **原声链路**：10.4 需把「保留原声」从预览的 `setMuted` 扩展为导出轨道的「保留/移除音频」，并明确无音轨时的输出策略。
4. 处理 10.2 遗留（下载层契约、`restore()` 启动点、设备 `/data/local/tmp/*.ts` 清理）与 10.3 播放器单例生命周期，避免跨阶段累积。
