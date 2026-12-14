# UX-02 Final Gate 补充验收

> 日期：2026-12-13。范围：UX-02 收尾最终补充验收，只做必要的小范围缺陷修复与证据补齐，不重新设计、不重构媒体引擎、不进入 UX-03。
> ⚠️ 更正：本报告第 2/3 节的「预览与导出一致」结论不准确——设备截图误用 `VideoStyle` 默认尺寸 `MEDIUM`（8:3），与导出 16:9 不同；且 Crop/严重越界的预览视频实际未渲染（SurfaceView 无法裁剪）。已在 `UX-02-preview-parity-patch.md` 定位根因并修复（TextureView），详见该文档。

## 0. 结论

- **Fit 越界专项**：审查确认 `CompositionPlan` 已按「内容矩形 ∩ 画布」而非仅 `videoRegion` 合法性判空，Fit 内容整体出画布会抛出明确异常。本轮补充了此前缺失的 5 个 JVM 用例、2 个真实导出用例，并把报错文案从「视频区域完全落在画布之外」改为「视频内容矩形与画布无交集」以消除误导。**无功能性缺陷，仅补测试与文案**。
- **预览 vs 导出**：设备级 `adb screencap` 已捕获 9 张含真实 `SurfaceView` 画面的全屏截图，与 6 张同场景导出抽帧对照，位置/尺寸/裁剪/旋转一致。
- **媒体回归**：非越界 Fit/Crop、非零起点、原声直通、30s 长合成全部通过，未引入回归。
- **未验证项**：分钟级长视频 GL 稳定性（Phase 10.4 B 样本 `b.mp4` 不在仓库，设备已重装）与吸附手感量化（主观项）明确标记未验证。

## 1. Fit 模式越界专项

### 1.1 审查结论

`CompositionPlan.of` 的可见矩形计算本就是「内容 ∩ 画布」，不是只校验 `videoRegion`：

- Crop：`display` 取区域本身（内容由区域裁掉超出部分），`shown = region ∩ canvas`。
- Fit：`display` 取等比内容矩形，`shown = content ∩ canvas`，`require(shownWidth > 0 && shownHeight > 0)` 会在「区域保留 8% 可触达边缘但内容整体出画布」时抛异常。

因此「NormalizedRect 保留 8% 可触达区域、但 Fit 后真实内容完全移出画布」这一情况在上一轮「先裁到画布内」的修复中已被正确处理；本轮仅把报错文案改为 `视频内容矩形与画布无交集`，避免把「区域仍部分可见但内容出画布」误报成「区域出画布」。

### 1.2 新增 JVM 用例（`CompositionPlanTest`，5 例）

| 用例 | 覆盖 |
|---|---|
| `fitsContentThatIsEntirelyOffCanvasIsRejected` | 区域 8% 可触达 + Fit 内容整体出画布 → 拒绝 |
| `fitsContentPartiallyOffCanvasIsClippedToTheVisiblePortion` | Fit 内容部分出画布 → 非对称 crop，只剩 74.5px 可见条带 |
| `cropRegionOverflowingVerticallyIsClippedToTheVisibleStrip` | Crop 纵向越界 → 裁到画布内 |
| `extremeAspectRatioSourceStillComposesWithInRangeCrop` | 1920×240 极端宽高比 → crop/anchor 恒在范围 |
| `minimumSizeRegionStillComposes` | 最小边长区域 → 正常构图 |

### 1.3 新增真实导出用例（`VideoRegionExportTest`，2 例）

| 用例 | 场景 | 实测几何 |
|---|---|---|
| `fitContentPartiallyOffCanvasExportsOnlyTheVisibleStrip` | Fit、区域 `(-0.5,0,0.3,1)`、竖屏源 | content `(-330.5,0,405,720)`，可见 `(0,0,74.5,720)`，inside 0/9、outside 5/5 |
| `nativeLandscapeSourceFitsInsideTheRegion` | 原生横屏源 960×540、Fit、中区 | content `(320,180,640,360)`，inside 0/9、outside 8/8 |

新增夹具 `region_marks_landscape.mp4`（由 `region_marks.mp4` `transpose=1` 重编码为 960×540 原生横屏，顶红底绿，无旋转元数据）。

## 2. 真实预览与导出对照

Compose `captureToImage` 拿不到 `SurfaceView`，本轮改用 `adb exec-out screencap -p` 抓完整屏幕（1344×2772），测试在每场景把播放器 seek 到 1s 并暂停，宿主据此截图；导出抽帧同样取 1s。测试类 `Ux02FinalGateScreenshotTest`，宿主编排脚本见第 7 节。

| 场景 | 设备截图 | 对应导出抽帧 |
|---|---|---|
| 正常 Fit | `01-fit-unselected.png` | `export-fit-lower-center.png`（Fit 中区） |
| 正常 Crop | `03-crop-selected.png` | `export-crop-left-half.png` |
| 视频拖动后 | `04-video-dragged.png` | 区域位移，见手势提交断言 |
| 视频缩放后 | `05-video-scaled.png` | 区域等比缩小，见手势提交断言 |
| 严重局部越界 | `06-video-overflow.png` | `export-crop-overflow-strip.png` |
| 旋转 90 度源 | `07-rotated-source.png` | `export-fit-rotated-source.png` |
| 全屏编辑返回 | `09-fullscreen-edit.png` | 区域/进度保留，见走查断言 |

抽样校验：`01` 中心 `(0,214,0)` 绿、两侧 `(0,0,255)` 蓝 → 竖屏内容居中、左右留背景；`06` 中心蓝、左侧窄条视频 → 越界只留 8% 可触达；`07` 中心绿 → 旋转源按横屏显示。方向与 `VideoRegionExportTest` 的抽帧像素断言一致。

## 3. 完整工作台视觉验收

9 张全屏截图覆盖：未选中、选中（蓝框 + 八把手）、Fit/Crop 上下文条、视频素材面板、全屏预览编辑、拖动、缩放、越界、旋转源。

- **独立视频展示区域页已移除**：截图与代码中均无 `VideoRegionScreen` 入口；`VideoAssetPanel` 的「视频展示区域」按钮已删除，画面适配/原声收口在面板内与画布上下文条。
- **控制点与手势一致**：`VideoRegionEditorOverlay` 只绘制 8 个把手（`RegionHandle.entries`），每个把手都命中 `closestHandle` 手势，不存在装饰性不可操作控制点；选中框与辅助线只在编辑层 Canvas 绘制，`CompositionPlan`/导出链路不引用。
- **快捷工具栏不遮挡**：`WorkspaceTransport` 位于监视器下方独立行，底部主按钮与 `EditorTools` 在 `bottomBar`，与画布无重叠。
- **设备宽度取真实 displayMetrics**：测试宽度来自 `BoxWithConstraints.maxWidth`（真实窗口），未用 `wm density` 推算；本轮全屏截图即 1344×2772 实际屏幕。

## 4. 草稿与手势补充

| 项 | 覆盖 | 结果 |
|---|---|---|
| 真实进程结束后冷启动恢复 | `ProjectDraftStoreTest`（新建 store 实例从磁盘重读越界 `videoRegion` + `Crop` + `ExportRange` + 位置） | 1/1 |
| 手势取消时临时状态清理 | `VideoRegionGestureTest.cancellingAGestureKeepsASingleConsistentCommit` | 8/8 |
| 播放状态恢复 | `EditorVideoRegionWalkthroughTest.draggingPausesPlaybackAndResumesOnRelease` | 5/5 |
| 快速连续拖动后立即导出 | 新增 `rapidDragThenSwitchFitModeCommitsImmediately`：连续两次拖动后 `commits.last() == style.videoRegion` | 5/5 |
| 切换 Fit/Crop 后立即导出 | 同上用例：切「裁剪填满」后 `style.videoFitMode == Crop` 且区域不变 | 5/5 |
| 选中边框/辅助线不进视频 | `CompositionPlan` 只消费 region/fit，不引用编辑 chrome；导出抽帧内容内无背景色、内容外无边框残留 | 9/9 |

## 5. 媒体回归

| 项 | 覆盖 | 结果 |
|---|---|---|
| 原有不越界 Fit/Crop | `VideoRegionExportTest`（fit-full/crop-full/crop-left-half/fit-lower-center） | 9/9 |
| 非零起点导出 | 新增 `CompositionMediaRegressionTest.nonZeroStartKeepsAudioAndAlignsTracks`（5s→8s，`drift_30s.mp4`） | 2/2，成片 3s |
| 原声音轨及音画同步 | 同上：`keepAudio=true`，视频轨 3.0s、音频轨 2.995s，均含音轨 | 2/2 |
| 长视频合成及 GL 稳定性 | `thirtySecondCompositionCompletesWithAudio`（30s 全范围） | 2/2，视频 30.0s、音频 30.0s |

`CompositionMediaRegressionTest` 复用仓库内 `drift_30s.mp4`（640×360、AAC、30s）。分钟级 B 样本 `b.mp4`（Phase 10.4，423s）不在仓库、设备重装后缺失，**标记未验证**，不宣称通过。

## 6. UX-01 收尾核对（仅证据，不重复修改）

| 项 | 证据 |
|---|---|
| 正式创作入口只允许直播分享链接 | `ImportScreenTest` 3/3、`ImportScreenAccessibilityTest` 3/3 |
| 不再展示独立 LRC 地址导入提示 | 同上（输入框只提示直播分享链接） |
| 底层 LRC 解析与历史项目兼容保留 | JVM `Lrc` 测试 + `ProjectDraftStoreTest` 旧草稿迁移 |
| 最近项目真实编辑时间排序 | JVM 最近项目排序/时间戳用例 |
| 项目图标/名称/元信息用真实数据 | `home-recent-*.png` 证据 + 最近项目元信息用例 |

单活动草稿架构限制仍为独立后续任务，本轮不扩展。

## 7. 交付与验证

### 7.1 新增文件

- `docs/optimization/mobile-ux-redesign/implementation/UX-02-final-gate.md`
- `app/src/androidTest/assets/video/region_marks_landscape.mp4`
- `app/src/androidTest/.../data/export/engine/CompositionMediaRegressionTest.kt`
- `app/src/androidTest/.../ui/editor/Ux02FinalGateScreenshotTest.kt`
- `after/` 下 9 张设备级截图 + 2 张导出抽帧

### 7.2 修改文件

- `CompositionPlan.kt`：越界报错文案（内容∩画布语义）+ 注释
- `CompositionPlanTest.kt`：新增 5 例
- `VideoRegionExportTest.kt`：新增 2 例 + 横屏夹具元数据
- `EditorVideoRegionWalkthroughTest.kt`：新增 1 例（快速拖动 + Fit/Crop 快照）

### 7.3 执行结果

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug   # BUILD SUCCESSFUL
# JVM：207 tests，0 failures / 0 errors / 0 skipped
# Lint：0 error / 108 warnings / 1 hint（改动文件无新增告警）
```

定向仪器化（HUAWEI NOH-AN00 / Android 12）：

| 类 | 结果 |
|---|---|
| `CompositionPlanTest`（JVM） | 16/16 |
| `VideoRegionExportTest` | 9/9 |
| `CompositionMediaRegressionTest` | 2/2 |
| `EditorVideoRegionWalkthroughTest` | 5/5 |
| `ProjectDraftStoreTest` | 1/1 |
| `VideoRegionGestureTest` | 8/8 |
| `VideoSelectionBarTest` | 1/1 |
| `VideoAssetPanelTest` | 9/9 |
| `ImportScreenTest` / `ImportScreenAccessibilityTest` | 3/3、3/3 |

### 7.4 遗留风险

- 分钟级长视频（B 样本 423s）与 GL 稳定性未复验：夹具缺失，设备重装后 `files/g104/b.mp4` 不存在。30s 合成通过只代表当前样本，不扩大到分钟级。
- 吸附手感仍为主观项：`RegionSnapper` 阈值 1.5% 画布宽未做量化调研。
- 越界部分被裁掉是预期行为（画布外像素不进输出）；若后续要求预览同步裁剪，需单独改 overlay `clipToBounds`，本轮未动。

### 7.5 验收清单

- [x] Fit 内容整体出画布被明确拒绝（内容∩画布判空，非仅 videoRegion）
- [x] 水平/垂直越界、极端宽高比、最小区域、横屏/竖屏/旋转源均有 JVM 与真实导出覆盖
- [x] 设备级截图证明真实视频 Surface 预览与导出抽帧位置/尺寸/裁剪/旋转一致
- [x] 完整工作台全屏截图，无独立视频区域页入口，把手均可操作，工具栏不遮挡
- [x] 冷启动恢复、手势取消、播放恢复、快速拖动导出、Fit/Crop 快照、辅助线不进视频
- [x] 非零起点、原声、30s 长合成媒体回归通过
- [x] UX-01 收尾事项已有证据，未重复修改
- [x] 全量 JVM 测试 / assembleDebug / lintDebug 通过，独立提交（不推送）

Final Gate **通过**，停止，等待 UX-03 执行指令。

---

## 后续结论指针（2026-12-14 更新）

- 旋转源「黑屏 + 底部蓝条」问题的最终定论见 [rotation-diagnosis.md](../../ux-02/rotation-diagnosis.md) §10 与 [UX-02-R2-final-acceptance.md](../../ux-02/UX-02-R2-final-acceptance.md)：**渲染链路无缺陷**，现象来自被持久化的极窄 `videoRegion`；R2 仅新增区域异常提示，渲染代码零改动。
- UX-02 最终状态：**CONDITIONAL PASS**（冻结）。
- 遗留 P1 验证项进展：
  - 第二台设备兼容性：**已执行并通过**（OPPO PGFM10 / Android 16 / `c2.mtk.avc.decoder`，R2 §8）。
  - 旧旋转夹具回归：**已执行并通过**（8 组合 `failures=0`，R2 §10）。
  - 自定义区域 Fit/Crop 导出对照：**已执行并通过**（R2 §9）。首轮「导出无视频层」为误判：当时导出模式是「纯弹幕」（产品上不读取视频素材）；切到「完整合成」后 Fit/Crop 两组均与预览一致。
  - 独立缺陷（**已修复**）：项目恢复后导出模式回落为 `PureDanmu`，导致重开项目导出不含视频，易被误判为导出丢帧（R2 §9.5）。修复点为 `EditorViewModel.restoreVideo()`，并补两条单元测试；随后按用户要求将导出模式随草稿持久化，重开项目保留用户手动选择（`ProjectDraft.exportMode` / `ProjectDraftStore.updateExportMode` / `EditorViewModel` 写盘与恢复）；更换相册/回放底片时也保持用户手动选择（仅当该模式对新素材不可用时回落默认值），旧草稿无记录仍取默认值；新增 7 条 ViewModel 单测与草稿存储往返/兼容断言。真机复测因设备安装需锁屏密码确认，待补做。
- UX-03 不依赖上述 P1 项（UX-03 仅改工作台结构与导出浮层，不触碰媒体链路与区域几何）。
