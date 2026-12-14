# UX-02-R2 项目状态恢复与最终真机验收

> 日期：2026-12-14　设备：HUAWEI NOH-AN00 / Android 12（SDK 31）　Media3：1.11.1
> 关联：[rotation-diagnosis.md](rotation-diagnosis.md)（R1 渲染链路诊断）、[UX-02-rotated-source-render-issue.md](../mobile-ux-redesign/implementation/UX-02-rotated-source-render-issue.md)

## 1. 根因结论

### 1.1 历史异常 `videoRegion` 是否找到了真实来源？

**没有找到原始会话值，但已用受控实验证明其机制与唯一来源。**

- 当前草稿（`no_backup/active-project/project.json`）中的区域是 `{0.0463, 0, 1.0463, 1}` + `Fit`，**不是** `(0.375, 0.92, 0.583, 1)`；历史截图对应的会话值已被后续导入与拖动覆盖，无法回溯。**该具体数值来源标记为未证实。**
- 但「异常区域会导致该现象」已被**反向证明**：把 `(0.375, 0.92, 0.583, 1)` + `Crop` 写入 `project.json`，重启应用后编辑器精确复现了历史截图的现象——画布大面积黑色、底部中央一条细窄画面（[02-anomalous-region-restored.png](r2/02-anomalous-region-restored.png)）。渲染代码没有改动。
- 该区域在 `NormalizedRect` 的约束内**完全合法**（宽 0.208、高 0.08，均 ≥ `MIN_SIDE=0.02`；可见高 0.08 ≥ `MIN_VISIBLE=0.08`），因此保存、恢复、渲染都不会报错，只会忠实显示。

### 1.2 是否存在项目状态保存或恢复缺陷？

**不存在。** 逐环节核对：

| 环节 | 实现 | 结论 |
|---|---|---|
| 新建项目默认值 | `readProjectDefaults() ?: VideoStyle()`，`VideoStyle.videoRegion = NormalizedRect.Full` | 默认 Full ✔ |
| 手势调整 | `onRegionCommit` → `EditorUiEvent.StyleChanged(style.copy(videoRegion = region))` | 更新即写状态 ✔ |
| 保存 | `ProjectDraftStore.encode` 写 `videoRegion`（四边）与 `videoFit` | 两字段同批写入 ✔ |
| 恢复 | `decode` → `NormalizedRect.fromEdges(..., allowOverflow = true)`，失败回落 `Full` | 越界值保持、非法值回落 Full ✔ |
| 视频更换 | `updateVideo` 只改 `video` 字段，样式保持不变 | 属预期（区域是版式而非素材属性）✔ |

真机验证：写入异常区域 → 冷启动 → 区域原样恢复（截图 02）；点「恢复全画面」后 `project.json` 立即变为 `{0,0,1,1}` + `Fit`，再冷启动仍保持（截图 04）。

唯一「静默变化」是**非法数据**（NaN/越界/过小）回落到 `Full`，这是 `fromEdges` 的既有设计，属于数据不可表示时的兜底，不构成缺陷。

### 1.3 是否存在视频更换时的状态继承问题？

**存在继承，但不构成缺陷，且现在有提示兜底。** 更换视频不会重置 `videoRegion`/`videoFit`——同一版式换素材是产品预期行为。风险在于：旧区域在新素材上可能只露出一条边，这与历史现象同源。本轮新增的区域异常提示会在此类情况下明确告知用户并可一键恢复（见 §2）。

### 1.4 是否需要修改生产代码？

- **渲染链路：不需要。** `VideoSurfaceLayer`、`videoPreviewMatrix`、`CompositionPlan`、Media3 解码链路、TextureView 架构本轮均**零改动**；R1 的结论在真机再次确认：rotation=90 在 Fit/Crop 下均正确（截图 05/06，导出首帧 07）。
- **需要修改的只有一项**：区域可见宽/高过小时给出提示与「恢复全画面」入口（P1 要求），不修改任何既有配置。

## 2. 修复内容

| 文件 | 修改 | 原因 | 影响范围 |
|---|---|---|---|
| `domain/model/NormalizedRect.kt` | 新增 `videoRegionLooksDegenerate`（可见宽或高 < `WARN_MIN_SIDE = 0.2`）与常量 `WARN_MIN_SIDE` | 需要一个纯函数判定「区域是否只露出一条边」 | 只读派生属性，不改变任何现有约束与行为 |
| `ui/editor/VideoAssetPanel.kt` | 新增 `VideoRegionWarning` Composable 与 `onRestoreFullFrame` 辅助函数；`VideoDisplayControls` 顶部调用提示 | 在「视频」页提供提示与恢复入口 | 仅新增 UI，异常区域之外不显示任何内容 |
| `ui/editor/EditorWorkspaceScreen.kt` | `VideoSelectionBar` 顶部复用 `VideoRegionWarning` | 画布选中视频调区域时同样能看到提示 | 同上 |
| `res/values/editor_workspace_strings.xml` | 新增 `video_region_degenerate_warning`、`video_region_keep` | 提示文案 | 无 |

行为约定：

- **不静默修改**任何合法配置；提示只在 `visibleWidth < 0.2 || visibleHeight < 0.2` 时出现。
- 「恢复全画面」= `videoRegion = Full` + `videoFitMode = Fit`（与既有重置按钮同一路径，走 `StyleChanged` → `queueStyle` → 写盘）。
- 「保留」只关闭本次提示（`remember(degenerate)`，区域再次变化会重新评估），不写盘、不改配置。
- 未引入任何新的区域限制：合法的自定义小区域（如 0.25–0.75）不会被判定为异常。

## 3. 测试结果

| 测试 | 类型 | 结果 |
|---|---|---|
| `./gradlew :app:testDebugUnitTest` | JVM | 通过（含新增 2 个 `NormalizedRectTest` 用例） |
| `./gradlew :app:assembleDebug` | 构建 | 通过 |
| `./gradlew :app:lintDebug` | Lint | 通过（0 error） |
| `NormalizedRectTest#thinBottomStripIsStillValidButFlaggedAsDegenerate` | JVM | 通过 |
| `NormalizedRectTest#fullAndReasonableCustomRegionsAreNotFlagged` | JVM | 通过 |
| `VideoRegionWarningTest`（4 例：提示出现/保留关闭/恢复回调/健康区域不提示） | 仪器化 | 4/4 通过 |
| `RotationSurfaceMatrixTest#regressionMatrix`（8 组合） | 仪器化 | 通过，`failures=0` |
| `RotationSurfaceMatrixTest#collectSurfaceGeometry`、`#compareStyleVariants` | 仪器化 | 通过 |
| `VideoRegionGestureTest`（9）、`VideoRegionEditorOverlayTest`（2） | 仪器化 | 通过（回归无破坏） |

合计：**18/18** 本次相关仪器化用例通过。

### 3.1 八组合回归矩阵（真机，生产 `VideoSurfaceLayer` + 真实解码）

| 组合 | 视图尺寸 | `TextureView.getTransform` | 内容占比 |
|---|---|---|---|
| rot0 / Fit / Full | 720×405 | identity | 0.983 |
| rot0 / Crop / Full | 1080×405 | scaleY 1.5, ty −101.25 | 0.988 |
| rot90 / Fit / Full | 228×405 | identity | 0.982 |
| rot90 / Crop / Full | 1080×405 | scaleY 4.74, ty −757.5 | 0.984 |
| rot0 / Fit / 自定义 | 504×284 | identity | 0.982 |
| rot0 / Crop / 自定义 | 648×284 | scaleY 1.29, ty −40.5 | 0.984 |
| rot90 / Fit / 自定义 | 159×284 | identity | 0.981 |
| rot90 / Crop / 自定义 | 648×284 | scaleY 4.06, ty −434.25 | 0.983 |

判定：8 组均无黑屏、无异常蓝色条带（内容占比 ≥ 0.98），视图尺寸与几何预期一致（如 rot90/Fit 宽 = 284 × 720/1280 ≈ 159.75）。截图见 `r2/matrix-*.png`。

## 4. 真机证据

| 证据 | 文件 |
|---|---|
| 项目列表（新建入口与最近项目） | [01-project-list.png](r2/01-project-list.png) |
| 冷启动恢复异常区域 → 现象复现 | [02-anomalous-region-restored.png](r2/02-anomalous-region-restored.png) |
| 区域异常提示与「恢复全画面/保留」 | [03-region-warning.png](r2/03-region-warning.png) |
| 恢复全画面后（区域与画布一致） | [04-restored-full-frame.png](r2/04-restored-full-frame.png) |
| rotation=90 预览（Fit / Full） | [05-rot90-fit.png](r2/05-rot90-fit.png) |
| rotation=90 预览（Crop / Full） | [06-rot90-crop.png](r2/06-rot90-crop.png) |
| 导出首帧（960×360，与预览同位置同尺寸） | [07-export-first-frame.png](r2/07-export-first-frame.png) |

预览与导出一致性：`05-rot90-fit.png` 中竖屏内容占画布宽约 21%、垂直铺满；`07-export-first-frame.png` 同样是 202×360 居中竖屏、蓝色弹幕板在上、人物在下、红色标记位置一致。导出文件 `幕刻_20261214_165457_507_cc5d19dc.mp4`（960×360、72 帧、24 FPS）。

## 5. 补充回归（真实竖屏录制 / 3 组预览导出对照 / 文案）

### 5.1 真实手机竖屏录制素材（1080×2340）

素材来自设备本机录制：`DCIM/ScreenRecorder/Screenrecorder-2020-05-13-00-14-26-18.mp4`，**1080×2340、H.264、23 fps、28.1s、4.2 MB、无 rotation 元数据**（真正的竖屏编码，而非容器旋转）。

真机结果：

- 预览（Fit / Full）：完整竖屏居中，宽度占画布 166/960 ≈ 17.3%（= 1080/2340 × 360），比例正确、无拉伸、无黑屏。
- 导出：960×360，竖屏内容位置与尺寸与预览一致。
- 该素材同时验证了「非旋转元数据的原生竖屏」路径：`displayedSize()` 不做交换、Fit 计算按 1080×2340 直接生效。

对照图：[08-parity-portrait-1080x2340-fit.png](r2/08-parity-portrait-1080x2340-fit.png)（上=预览，下=导出首帧）。

### 5.2 三组预览 vs 导出对照

| 组 | 素材 | 模式 / 区域 | 对照图 | 结论 |
|---|---|---|---|---|
| G1 | `real_portrait_1080x2340.mp4` | Fit / Full | [08](r2/08-parity-portrait-1080x2340-fit.png) | 位置、宽度占比、方向一致 |
| G2 | `gate_720p_rot90.mp4` | Fit / Full | [09](r2/09-parity-rot90-fit-full.png) | 202×360 居中、蓝板在上人物在下，一致 |
| G3 | `gate_720p_rot90.mp4` | Crop / Full | [10](r2/10-parity-rot90-crop-full.png) | 均为整幅铺满、蓝色条带高度与分界位置一致 |

G3 导出首帧单图：[11-export-rot90-crop-frame.png](r2/11-export-rot90-crop-frame.png)。三组均为真机 App 内导出（`幕刻_20261214_171010_946_*.mp4`、`幕刻_20261214_165457_507_*.mp4`、`幕刻_20261214_171341_374_*.mp4`），首帧由 ffmpeg 在 0.5s 抽取。

### 5.3 异常区域提示文案

改为更短的一行，保留「原因 + 后果 + 询问」三段语义：

> 视频显示区域过小，预览和导出可能看不全。要恢复全画面吗？

按钮仍为「恢复全画面 / 保留」，行为不变（不静默修改配置、不限制合法小区域）。

## 6. 最终验收结论

**PASS**

> **2026-12-14 晚更新**：导出模式持久化修复（§9.5）已在设备① HUAWEI NOH-AN00（Android 12 / SDK 31）完成新 APK 安装（`lastUpdateTime = 2026-12-14 20:15:55`）、仪器化测试（`ProjectDraftStoreTest` 通过）与 5 项真机功能验证，全部通过（详见 §9.5.1）。设备② OPPO PGFM10（ColorOS）本轮未连接，安装需锁屏密码人工确认，经确认不再复核，不影响本轮结论。整体结论更新为 **PASS**，遗留项 1–5 见下方说明。

已达成：

- rotation=0 / rotation=90 在 Fit 与 Crop 下预览正确、方向正确、区域正确，无黑屏与异常蓝条。
- 8 组合几何矩阵全部通过；预览与导出在验证组上一致。
- 项目保存、冷启动恢复、异常区域提示与「恢复全画面」写盘闭环完整。
- 未修改任何渲染代码；既有 UX-02 证据与测试全部保留。

遗留（不影响核心功能，但验收需知情）：

1. 八组合中的「自定义区域」四组仅有 androidTest 渲染证据（真实解码 + 真实 TextureView + 生产 Composable），未逐组补真机 App 截图。
2. `rotation_90.mp4`（320×240 别名素材）与 `region_marks_rotated.mp4` 本轮未在真机 App 中重新逐组合走查；后者的标记法证据（`ux02-rotated-fit.png`）仍有效。
3. 历史异常区域的**原始会话数值**未找到（已被后续操作覆盖），其来源以「机制复现」而非「取值溯源」定论。
4. 导出对照已覆盖 3 组（真实竖屏 Fit、rot90 Fit、rot90 Crop），自定义区域组合仍依赖共享的 `CompositionPlan` 几何一致性推理。
5. 真机复现与对照过程中临时在设备① `/sdcard/Movies/` 留有 `real_portrait_1080x2340.mp4`、`gate_rot90_r3.mp4`，在设备② 留有 `gate_720p_normal.mp4`、`gate_720p_rot90.mp4`、`gate_rot90.mp4` 及 `cache/` 下的同名诊断素材；均不影响应用行为，可手动删除。

## 6. 复现与数据留存

```sh
# 八组合矩阵（只读诊断，结果写 files/diag/matrix-report.txt）
adb shell am instrument -w -e class 'com.pockt48.lrc_to_cc_video.diagnostics.RotationSurfaceMatrixTest#regressionMatrix' \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner

# 区域异常提示交互
adb shell am instrument -w -e class 'com.pockt48.lrc_to_cc_video.ui.editor.VideoRegionWarningTest' \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner

# 构造异常区域（真机复现用；操作前先备份 project.json）
adb shell run-as <pkg> cp /data/local/tmp/anom.json no_backup/active-project/project.json
```

本轮结束后已把设备草稿恢复为操作前的原始内容（`{0.0463, 0, 1.0463, 1}` + `Fit`），并停止本地 LRC 服务、移除 `adb reverse`。

## 7. 验收收尾与后续 P1（2026-12-14 确认）

### 7.1 状态声明

- **UX-02 最终状态：PASS（2026-12-14 晚更新，见 §6 与 §9.5.1）。** 本轮为验收收尾，不新增功能、不修改渲染逻辑。
- **实现冻结**：不重构、不改动 `VideoSurfaceLayer`、`videoPreviewMatrix`、`CompositionPlan` 与 Media3 解码链路。这三者在本轮验收中零改动（R2 唯一生产改动为区域异常提示，见 §2）。
- **证据保全**：`app/src/test/`、`app/src/androidTest/`、`docs/optimization/ux-02/`（含 `r2/` 全部截图）与既往 UX-02 证据目录、验收 zip 均保持原样，不删除、不覆盖、不改写结论。
- **未执行的验证一律不标记为通过**：下表三项在本文档中仅登记为待办，均无执行记录与证据，不得被任何后续文档引用为「已验证」。

### 7.2 后续 P1 验证项（登记，未执行）

| # | 验证项 | 状态 | 未完成原因 | 执行入口 | 验收判据 |
|---|---|---|---|---|---|
| P1-1 | 第二台 Android 设备兼容性验证 | **已执行（2026-12-14）** | — | 见 §8 | 通过：8 组合 `contentRatio ≥ 0.9`、旋转方向一致、19 项真实导出用例通过 |
| P1-2 | 自定义区域 Fit/Crop 导出对照 | **已执行：通过**（2026-12-14 补测） | 首轮误判源于导出模式为「纯弹幕」（详见 §9.3） | 见 §9.4 | 通过：Fit/Crop 两组位置、尺寸、方向与预览一致 |
| P1-3 | 旧旋转夹具回归验证 | **已执行（2026-12-14）** | — | `RotationSurfaceMatrixTest#legacyFixtureMatrix` | 通过：8 组合 `failures=0`（详见 §10） |

三项均为**非阻塞**：不影响 UX-02 已交付功能，也不构成本轮结论的附加条件。

### 7.3 与 UX-03 的关系

UX-03 范围为「编辑工作台重构 + 顶部覆盖式导出浮层（四工具、二级 Tab、顶部滑条）」，属 UI 结构与交互层改动，**不触碰**媒体链路、`videoPreviewMatrix` 与 `CompositionPlan` 几何。因此：

- UX-03 不依赖 P1-1/P1-2/P1-3 中的任何一项，可直接按已锁定决策开工。
- 若 P1 项在 UX-03 期间被执行，其结果只补充 UX-02 的证据，不回灌 UX-03 的验收判据。

## 8. P1-1 第二台设备兼容性验证（已执行）

### 8.1 设备与解码器

| | 设备①（原验收机） | 设备②（本轮新增） |
|---|---|---|
| 型号 | HUAWEI NOH-AN00 | OPPO `PGFM10` |
| 系统 | Android 12（SDK 31） | **Android 16（SDK 36）** |
| 平台 | HiSilicon Kirin | **MediaTek mt6985** |
| 屏幕 / 密度 | 1344×2772 / 3.0 | 1240×2772 / 3.44 |
| Media3 选用解码器 | `OMX.hisi.video.decoder.avc`（OMX，硬解） | **`c2.mtk.avc.decoder`（Codec2，硬解）** |

两台设备的解码器分属**两套完全不同的实现**（OMX/HiSilicon vs Codec2/MediaTek），这正是 P1-1 要覆盖的差异面。

### 8.2 关键差异：`getOutputFormat()` 是否回显 rotation

| 项目 | 设备①（OMX hisi） | 设备②（c2 mtk） |
|---|---|---|
| configure 传入 | 1280×720，`rotation-degrees=270` | 1280×720，`rotation-degrees=270` |
| start 后 `getOutputFormat()` | 1280×720，crop 1280×720，**rotation=absent** | 1280×720，crop 319×239，**rotation=270** |
| `FORMAT_CHANGED` 后 | 1280×720，crop 1280×720，rotation=absent | 1280×720，crop 1280×720，**rotation=270** |
| `SurfaceTexture` 采样矩阵 | u/v 交换（旋转已生效） | u/v 交换（旋转已生效，见 §8.4） |
| Media3 `VideoSize` | 720×1280 | 720×1280 |

**结论**：`MediaCodec.getOutputFormat()` 是否携带 `rotation-degrees` **取决于解码器实现**，不能作为旋转行为的判据——这是 R1 §10.8 遗留问题的直接答案，也解释了为什么早期只看 outputFormat 会得出「解码器不旋转」的错误结论。两机最终像素方向一致。

### 8.3 八组合渲染矩阵（设备②）

| 组合 | 视图尺寸（1240 宽画布，高 465） | TextureView matrix | 内容占比 |
|---|---|---|---|
| rot0 / Fit / Full | 840×465 | identity | 0.982 |
| rot0 / Crop / Full | 1240×465 | scaleY 1.5, ty −118.1 | 0.984 |
| rot90 / Fit / Full | **266×465** | identity | 0.981 |
| rot90 / Crop / Full | 1240×465 | scaleY 4.741, ty −883.8 | 0.984 |
| rot0 / Fit / 自定义 | 588×331 | identity | 0.980 |
| rot0 / Crop / 自定义 | 756×331 | scaleY 1.286, ty −47.25 | 0.984 |
| rot90 / Fit / 自定义 | 186×331 | identity | 0.979 |
| rot90 / Crop / 自定义 | 756×331 | scaleY 4.063, ty −506.6 | 0.984 |

与设备①同构（`266/1240 = 21.45%`，`466*720/1280 ≈ 186`），**`failures=0`**。

### 8.4 像素与矩阵证据（设备②，rotation=90）

- `SurfaceTexture.getTransformMatrix` = `[0,1,0,0, 1,0,0,0, …]`（u/v 交换，与设备①一致）。
- `TextureView.getTransform` = identity。
- `TextureView.getBitmap()`（[device2-rot90-texture.png](r2/p1-1-device2/device2-rot90-texture.png)）：**竖屏**、蓝板在上、人物正立、红色标记在左下，与设备①逐区域一致。
- 真机 App 导入后预览（[device2-app-preview-rot90.png](r2/p1-1-device2/device2-app-preview-rot90.png)）：方向正确，无黑屏、无异常蓝条。

原始报告：[device2-matrix-report.txt](r2/p1-1-device2/device2-matrix-report.txt)、[device2-surface-report.txt](r2/p1-1-device2/device2-surface-report.txt)。

### 8.5 设备②上的测试执行结果

| 用例 | 结果 |
|---|---|
| `RotationSurfaceMatrixTest#regressionMatrix` | 8/8 组合通过（`failures=0`） |
| `RotationSurfaceMatrixTest#collectSurfaceGeometry` | 通过 |
| `VideoRegionWarningTest`（4） | 4/4 通过 |
| `VideoRegionGestureTest`（9）+ `VideoRegionEditorOverlayTest`（2） | 11/11 通过 |
| `VideoRegionExportTest`（9，真实编码） | 9/9 通过（含 `leftHalfCropFillsTheLeftHalfRegion`、`lowerCenterFitKeepsTheContentInsideTheRegion`） |
| `ExportEngineParityTest`（10，真实编码） | 10/10 通过 |

合计 **42 项**在 Android 16 / MediaTek 上通过，无设备相关失败。

### 8.6 本轮为兼容性做的诊断代码调整（仅 androidTest）

`RotationSurfaceMatrixTest` 的素材查找增加了回退路径（应用私有 `diag/` → `cacheDir` → 公共 `Movies/`），产物改写到应用自建的 `diag2/`。原因是 Android 13+ 作用域存储下，adb 在应用私有目录创建的 `diag/` 属 shell、应用无法遍历写入。**生产代码零改动。**

### 8.7 P1-1 结论

**通过。** 在两套不同厂商解码器（OMX/HiSilicon + Codec2/MediaTek）、两个 Android 大版本（12 / 16）上，rotation=0 与 rotation=90 的预览几何、纹理方向、Fit/Crop 行为、区域提示交互与真实导出结果一致，未发现设备相关缺陷。

说明：设备②的「导出」证据来自 19 项真实编码的仪器化用例，未再做一次手工 App 内导出对照（该对照已在设备①完成 3 组，见 §5.2）。

## 9. P1-2 自定义区域导出对照（已执行：未通过）

### 9.1 执行方式（设备② OPPO PGFM10 / Android 16）

1. 读取该机草稿 `project.json`，将 `style` 改为 `videoRegion = (0.2, 0.15, 0.8, 0.85)`、`videoFit = Fit`，冷启动恢复。
2. 打开最近项目，确认预览：视频正常显示在自定义区域内，竖屏方向正确（[d2-custom-fit-preview.png](r2/p1-2/d2-custom-fit-preview.png)）。
3. 走应用内导出：输出 `1920×1080 / 30fps / 202.5s`，产物 `幕刻_20261214_174613_680_576ddb20.mp4`。

### 9.2 结果：导出全程缺失视频层

- `blackdetect(d=0.4, pix_th=0.06)`：`black_start:0 black_end:202.466656 black_duration:202.466656` —— **整段无视频画面**。
- `cropdetect`：唯一非黑区域为 `322×168 @ (40,884)`，即弹幕文字块。
- 抽帧确认：2s / 5s 均只有弹幕文字与黑色画布（[2s](r2/p1-2/d2-custom-fit-export-frame-2s.png)、[5s](r2/p1-2/d2-custom-fit-export-frame-5s.png)）。

即：**预览有视频，导出无视频**，两者不一致。

### 9.3 根因（2026-12-14 补测后更新）

**上一版「导出无视频层」的结论作废。** 根因是导出模式：

- 该项目的 `exportMode` 为 **`PureDanmu`（纯弹幕）**。产品对纯弹幕模式的定义就是「只合成背景与弹幕，不读取视频素材，生成更快」，因此不出现视频层是**设计行为**，不是缺陷。
- 切到「完整合成」后重新导出，视频层正常出现（下方 9.4）。

验证方式：`ExportMode` → `ExportPlan.composition get() = mode == ExportMode.Composition`；`Media3ExportEngine.encode()` 在 `composition == false` 时走纯画布分支，这正是纯弹幕模式的实现。

### 9.4 修正后的通过证据

| 组 | 导出 | 体积 | 结果 |
|---|---|---|---|
| 自定义区域 + Fit + 完整合成 | `幕刻_20261214_175719_661` | 92.7 MB | 视频竖屏居中于区域（内容 x 747–1172、y 162–918，与区域 0.2–0.8 × 0.15–0.85 的 Fit 计算一致） |
| 自定义区域 + Crop + 完整合成 | `幕刻_20261214_180213_040` | 113.8 MB | 视频**填满**区域（x 384–1536、y 162–918），竖屏方向正确、裁边符合预期 |

截图：[Fit 合成帧 5s](r2/p1-2/d2-custom-fit-composition-5s.png)、[Crop 合成帧 5s](r2/p1-2/d2-custom-crop-composition-5s.png)；两者均 1920×1080 / 30 fps / 6075 帧 / 202.5s，`blackdetect` 无黑段。

**P1-2 判定：通过。** 自定义区域下预览与导出在位置、尺寸、方向上一致。

### 9.5 新发现的独立缺陷：项目恢复后导出模式回落

复现（设备②，两次均复现）：

1. 在某项目中选择「完整合成」，导出成功；
2. 关闭并重新打开该项目；
3. 导出页的按钮回到「导出弹幕视频」，模式为 `PureDanmu`。

原因：恢复路径（`EditorViewModel` 恢复到 `exportMode = ExportMode.PureDanmu`）未使用「有可用视频素材时默认 `Composition`」的规则；而视频导入路径用的是 `ExportMode.defaultFor(asset)`。

影响：用户重开项目后直接点导出，得到的是不含视频的弹幕视频，极易被误判为「导出丢失视频」——**本轮的 P1-2 误判正是由此产生**。

处理：**已修复**（2026-12-14）。`EditorViewModel.restoreVideo()` 改为在恢复素材后同步 `exportMode = ExportMode.defaultFor(asset)`，与导入路径（两处 `defaultFor(asset)`）保持一致；素材缺失时 `defaultFor(null)` 仍回落 `PureDanmu`。

配套单元测试（`EditorViewModelTest`，均通过）：
- `reopeningAProjectWithAnAvailableVideoRestoresCompositionExportMode`：草稿含可用素材 → `exportMode = Composition`；
- `reopeningAProjectWhoseVideoIsGoneKeepsPureDanmuExportMode`：素材已删除 → 保持 `PureDanmu`。

有效性验证：临时回退该行后前者失败、恢复后通过，说明用例确实约束了该行为。

影响范围：仅「重开项目后的默认导出模式」。用户仍可手工切回纯弹幕；草稿结构未变，不涉及序列化与历史数据。

补充（2026-12-14，记住用户手动选择）：上述修复只保证有可用素材时默认回到 `Composition`，不会保留用户手工切换后的模式。现已将导出模式随草稿持久化：
- `ProjectDraft.exportMode: ExportMode? = null`：只记录用户手动选择的模式；旧草稿缺省 `null`（未选择过），恢复或更换底片时按素材可用性取默认值；
- `ProjectDraftStore` 读写 `exportMode`（`replace` / `updateExportMode` / `restore`），不提升 `version`，旧 `project.json` 无该字段正常兼容；
- `EditorViewModel` 以 `manualExportMode` 记录草稿恢复或用户切换的手动选择，并在三条路径统一通过 `exportModeFor(asset)` 决定模式：恢复草稿、更换相册底片、回放下载落成底片。手动模式对新素材仍可用时保持不变；未手动选择过、旧草稿无记录或该模式对新素材不可用时，按 `ExportMode.defaultFor(asset)` 取默认值；切换底片不再把默认值写回草稿（避免把默认值误记为手动选择）。

配套单元测试（`EditorViewModelTest`，均通过）：
- `reopeningAProjectRestoresTheManuallyChosenExportMode`：草稿记录 `PureDanmu` 且有可用素材 → 恢复为 `PureDanmu`，且恢复过程不回写；
- `changingExportModePersistsTheManualChoice`：用户切换模式会调用 `updateExportMode`；
- `changingToAnUnavailableExportModeDoesNotPersist`：不可用模式被拒绝且不写盘；
- `replacingTheVideoKeepsTheManuallyChosenExportMode`：手动选择 `PureDanmu` 后更换相册底片仍保持 `PureDanmu`；
- `replacingTheVideoFallsBackToTheDefaultWhenTheChosenModeIsUnavailable`：手动 `Composition` 遇到不可用新素材回落 `PureDanmu`；
- `replacingTheVideoWithoutAManualChoiceUsesTheDefaultExportMode`：旧草稿（无 `exportMode`）更换底片后取默认值；
- `adoptingADownloadedReplayKeepsTheManuallyChosenExportMode`：回放下载成为新底片时同样保持手动选择。

`ProjectDraftStoreTest` 已补充 `exportMode` 写入 / 更新读回与旧草稿无字段兼容断言（已在设备①真机执行通过，见 §9.5.1）。

真机复核（设备②本次未复核）：设备②安装最新 Debug APK 时，ColorOS 安装向导要求输入锁屏密码确认，无法自动继续；未绕过系统验证。经确认设备②不再复核，以设备①真机复核结果为准（见 §9.5.1）。

真机复核（设备②，覆盖 PGFM10 / Android 16）：
1. 冷启动 → 打开最近项目 → 导出页「完整合成」已选中（[截图](r2/p1-2/d2-reopen-defaults-to-composition.png)），底部按钮为「开始合成导出」（修复前为「导出弹幕视频」）；
2. 直接导出：`幕刻_20261214_182003_895` / 113.8 MB / 1920×1080 / 30 fps / 00:03:22.5，`blackdetect` 无黑段；
3. 抽 4s 帧确认视频层存在且落在自定义区域内（[帧](r2/p1-2/d2-reopen-export-4s.png)）。

即修复前「重开项目直接导出得到无视频弹幕视频」的路径已消除。

#### 9.5.1 本轮补充验证（2026-12-14 晚，设备① HUAWEI NOH-AN00 / Android 12 SDK 31）

设备② OPPO PGFM10（ColorOS）本轮未连接（`adb devices` 仅设备①），ColorOS 安装向导仍要求锁屏密码人工确认，未绕过系统验证；经用户确认改在设备①完成验证，设备②不再复核。

**安装与构建**

- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest` → BUILD SUCCESSFUL（JVM 单元测试通过）。
- 设备①旧包与本地新 `app-debug.apk` 签名不一致（旧包证书 SHA-1 `66fadb16…`，新 debug 证书 SHA-1 `ead1f82e2e2b6996583cb8c5f85e16d1c992b9e1`），采用：备份 `files` / `no_backup` → 卸载旧包 → 安装新 `app-debug.apk` 与 `app-debug-androidTest.apk` → 恢复数据。`dumpsys package com.pockt48.lrc_to_cc_video.debug | grep lastUpdateTime` → `2026-12-14 20:15:55`（设备①此前为 2026-12-14 16:52:04 的旧签名包；文档更早记录的 2026-12-11 旧版本为设备②状态）。
- 仪器化测试（新 test APK，非设备上旧的同名用例）：
  `adb -s PQY5T20B19007228 shell am instrument -w -e class com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStoreTest com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner` → `OK (1 test)`，验证草稿 `exportMode` 写入 / 更新读回与旧草稿无字段兼容。

**5 项真机功能验证**

| # | 场景 | 操作与观察 | 结果 | 证据 |
|---|---|---|---|---|
| 5 | 旧草稿（`exportMode` 缺失）默认值 | 旧草稿无 `exportMode` 且原 video 已不在素材库 → 从相册导入 `gate_rot90_r3.mp4`（720×1280 / 10s）后草稿仍无 `exportMode` 字段，界面默认「完整合成」/「开始合成导出」；返回首页重开项目仍为完整合成 | 通过 | [d1-s5-old-draft-reopen-defaults-composition.png](r2/p1-2/d1-s5-old-draft-reopen-defaults-composition.png) |
| 1 | 切换导出模式 ↔ 退出重开保留 | 手动切「纯弹幕」→ 草稿 `exportMode = PureDanmu` → 返回首页重开仍为纯弹幕；切回「完整合成」→ 草稿 `exportMode = Composition` → 重开仍为完整合成 | 通过 | [d1-s1a](r2/p1-2/d1-s1a-manual-pure-danmu.png)、[d1-s1b](r2/p1-2/d1-s1b-reopen-stays-pure-danmu.png)、[d1-s1c](r2/p1-2/d1-s1c-reopen-stays-composition.png) |
| 2 | 更换相册底片保持手动选择 | 手动「纯弹幕」（`exportMode = PureDanmu`）→ 视频面板「更换视频」选 `real_portrait_1080x2340.mp4` → 导入成功后草稿仍 `exportMode = PureDanmu`，底部按钮仍为「导出弹幕视频」 | 通过 | [d1-s2-replace-album-keeps-manual-pure.png](r2/p1-2/d1-s2-replace-album-keeps-manual-pure.png) |
| 3 | 更换回放下载底片保持手动选择 | 新建项目导入真实分享链接 `https://h5.48.cn/2019appshare/memberLiveShare/?id=1337961670523031552` → 先从相册导入可用视频并手动选「纯弹幕」→「移除」视频 → 点「下载回放视频」→ 确认 → 允许通知权限 → 下载与封装完成（143 MB / 540×960 / 07:03，`sourceId = replay:1337961670523031552`）→ 落成底片后按钮仍为「导出弹幕视频」，草稿 `exportMode` 仍为 `PureDanmu` | 通过 | [d1-s3a](r2/p1-2/d1-s3a-manual-pure-before-replay.png)、[d1-s3b](r2/p1-2/d1-s3b-replay-downloading.png)、[d1-s3c](r2/p1-2/d1-s3c-replay-adopted-keeps-manual-pure.png)、[d1-s3d](r2/p1-2/d1-s3d-replay-adopted-export-settings-pure.png) |
| 4 | 手动「完整合成」后换入不可用素材回落「纯弹幕」 | 手动「完整合成」（草稿 `exportMode = Composition`）→「更换视频」选临时相册副本 `unavailable_probe.mp4`（复制自 `gate_rot90_r3.mp4`，MediaStore 扫描入库）→ 导入成功时仍为完整合成 → 删除 `/storage/emulated/0/Movies/unavailable_probe.mp4` 与 MediaStore 记录（`_id=116789`）→ 杀进程重开项目：视频卡片显示「已失效 / 无法访问该视频。文件可能已被删除，或访问权限已撤销。」，导出设置仅「纯弹幕」并提示「导入可用视频后才能切换到完整合成。」，底部按钮「导出弹幕视频」；草稿 `exportMode` 仍为 `Composition`（手动选择保留，回落仅体现在运行时状态，不写盘覆盖手动选择） | 通过 | [d1-s4a](r2/p1-2/d1-s4a-manual-composition-before-replace.png)、[d1-s4b](r2/p1-2/d1-s4b-replaced-probe-keeps-composition.png)、[d1-s4c](r2/p1-2/d1-s4c-unavailable-fallback-video-panel.png)、[d1-s4d](r2/p1-2/d1-s4d-unavailable-export-settings-pure.png) |

场景 4 补充观察：同一进程内返回首页再重开项目时，系统 `MediaDocumentsProvider` 仍可通过缓存读取已删除文件，素材仍显示可用；杀进程冷启动后重开项目才判定「已失效」并回落 `PureDanmu`。属系统 provider 的进程内缓存行为，本轮未改动代码。

**本轮观察项（未改动代码，不在导出模式范围内）**：从首页「导入直播链接」新建项目进入编辑器时，同一 Activity 复用的 `EditorViewModel` 内存中仍残留上一项目的 `video`（草稿 `video` 为 `null`），视频面板会短暂显示上一项目的视频卡片，「更换/移除」会丢弃上一项目的素材登记。此为既有的新建项目状态重置边界问题，建议在 UX-03 编辑器重构时处理。

### 9.6 原判定与限制（历史记录）

- **P1-2 判据未达成，本轮不通过。** 不得记为「已验证」。
- 尚未定位根因。已知与未排除的可能：
  1. 本轮通过**直接改写 `project.json`** 注入区域，属非受支持的项目状态构造方式，可能连带影响了视频片段字段；
  2. Android 16 上导出服务读取视频层失败（预览与导出走不同读取路径）；
  3. 导出区间（202.5s 全项目）与视频片段起点不匹配。
- 反证性事实：同一台设备上 `VideoRegionExportTest`(9) 与 `ExportEngineParityTest`(10) 共 **19 项真实编码用例全部通过**（含自定义区域 Crop/Fit），说明导出引擎与解码链路在该机可用。因此更倾向于会话/素材状态问题，而非导出引擎缺陷。
- 静态代码核对（2026-12-14）：`Media3ExportEngine` 的视频层入口是 `encodeComposition(..., CompositionVideo(uriOf(video.access), ...))`，且无视频轨道时会 `error("素材没有视频轨道：$uri")` **显式失败**而非静默跳过。而本次导出**成功产出** 202.5s 文件却无视频层，因此最可能的情况是导出快照中 `video == null`（或导出用的是导入前的旧快照），而不是「有素材但读不到」。这一推断需要在设备上核对导出时刻的 ViewModel 状态。
- 另一个待核对的异常量：本次导出时长 202.5s，而本地 LRC 只有 3 行（设备① 同一服务导出的项目长度为 3s），说明该项目的字幕/时间轴状态本身可能不是当前会话生成的，需一并核对。

### 9.4 后续定位步骤（建议，本轮未执行）

1. **排除注入因素**：在 App 内用「选择视频」正常导入后（不手改 json），立即以自定义区域导出一次，比对是否仍有视频层。
2. **缩短区间**：将项目区间设为 0–10s（覆盖视频全长）再导出，排除区间/起点问题。
3. **换素材**：同一流程改用 `gate_720p_normal.mp4`，区分「素材相关」与「会话相关」。
4. 若三步均可复现无视频层，按**导出缺陷**登记并定位导出服务的视频读取路径；届时 UX-02 状态应按 FAIL 处理。

## 10. P1-3 旧旋转夹具回归（已执行：通过）

用例：`RotationSurfaceMatrixTest#legacyFixtureMatrix`，设备②（Android 16 / `c2.mtk.avc.decoder`）。

| 夹具 | 显示尺寸 / 旋转 | 组合 | 视图 | 视图宽高比 | 内容占比 |
|---|---|---|---|---|---|
| `rotation_90.mp4` | 240×320 / 270 | Fit / Full | 354×465 | 0.761（期望 0.750） | 1.000 |
| | | Crop / Full | 1240×465 | — | 1.000 |
| | | Fit / 自定义 | 248×331 | 0.749 | 1.000 |
| | | Crop / 自定义 | 756×331 | — | 1.000 |
| `region_marks_rotated.mp4` | 960×540 / 270 | Fit / Full | 840×465 | 1.806（期望 1.778） | 1.000 |
| | | Crop / Full | 1240×465 | — | 1.000 |
| | | Fit / 自定义 | 588×331 | 1.776 | 1.000 |
| | | Crop / 自定义 | 756×331 | — | 1.000 |

`failures=0`。两个夹具的显示尺寸（240×320 竖屏、960×540 横屏）与视图宽高比一致（Fit 允许 ≤3% 舍入误差），说明旧夹具的旋转方向与区域几何在 Android 16 / MediaTek 上复现一致。

原始报告：[legacy-fixture-report.txt](r2/p1-3/legacy-fixture-report.txt)；截图：[rotation_90 Fit/Full](r2/p1-3/legacy-rotation_90-fit-full.png)、[rotation_90 Fit/自定义](r2/p1-3/legacy-rotation_90-fit-custom.png)、[region_marks_rotated Fit/Full](r2/p1-3/legacy-region_marks_rotated-fit-full.png)、[region_marks_rotated Fit/自定义](r2/p1-3/legacy-region_marks_rotated-fit-custom.png)。

说明：P1-3 采用 androidTest（生产 `VideoSurfaceLayer` + 真实 Media3 解码 + 真实 TextureView）而非手工 App 走查，以避免 UI 自动化误差；这与原定执行入口不同，特此记录。
