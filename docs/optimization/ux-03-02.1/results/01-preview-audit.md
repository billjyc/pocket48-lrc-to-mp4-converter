# UX-03-02.1-A 预览与默认值排查报告（V01/V02）

- 执行模型：TRAE CN（实际可用配置）
- 设备：NOH-AN00 / Android 12 / 深色主题
- 构建：`:app` debug（applicationId `com.pockt48.lrc_to_cc_video.debug`）
- 结论：**预览为空与绿色背景不显示，均为上一轮真机截图所用测试桩导致，不是产品渲染缺陷。新建项目默认黑色 + 16:9 已正确实现，无需修改产品代码。**

## 1. 工程审计结果

- 分支：`main`，工作区存在 UX-03-02 的未提交改动（5 个已修改文件 + 新增 `WorkspaceTabs.kt` + 新增 docs）。本轮阶段 A 未触碰这些既有改动，也未新增任何生产代码改动。
- 预览真实渲染链路已确认：
  `EditorWorkspaceScreen → WorkspaceMonitor → rememberProjectMonitorFrame → MainActivity.createPreview → MonitorCanvas`。
- `MainActivity.createPreview`（[MainActivity.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/MainActivity.kt#L94-L153)）是生产真实实现：
  - 纯色背景（无图片、非模拟）→ `canvas.drawColor(style.background)`。
  - 模拟模式 → `CommentRenderer.drawMockBackground`（深绿渐变）。
  - 图片背景 → `BackgroundComposition.drawBackground`。
  - 留言 → `CommentRenderer.drawPrepared`。

## 2. 问题复现条件

| 现象 | 复现条件 | 结论 |
|---|---|---|
| 九张截图预览均为空（黑） | 截图测试注入空 `PreviewFrame`（`draw`/`drawBackground` 空实现） | 测试桩，非产品问题 |
| 绿色背景配置未显示 | 同上，桩未执行 `drawColor(style.background)` | 测试桩，非产品问题 |
| 05 绿色、06 8:3(1280×480) | 截图测试用 `VideoStyle(durationMs = 10_000)` 默认构造（历史默认 green + `VideoSize.MEDIUM` 8:3） | 历史默认值，非新建默认 |

关键事实：九张截图由上一轮截图测试生成，其 `createPreview` 返回一个 `draw = Unit` 的假帧，因此预览区只显示监视器外壳底色（`ViewerMatte`）而画布为空。这与真实 App 无关。

## 3. 根因及证据

### V01 预览为空 / 绿色背景不显示

- **根因**：截图测试桩（`PreviewFrame.draw` 空实现），不是渲染管线缺陷。
- **证据**（真机像素级，非截图猜测）：
  - 新增 `CommentRendererAuditTest`（[CommentRendererAuditTest.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/CommentRendererAuditTest.kt)）直接调用生产渲染器 `CommentRenderer` 绘制到 `Bitmap` 并断言：
    - `blackBackgroundPaintsSolidBlackCorners`：黑色背景四角像素 == `#000000`。
    - `greenBackgroundPaintsSolidGreenCorners`：绿色背景四角像素 == `#00FF00`。
    - `commentsAreDrawnOverTheBackground`：1s 时刻画布内存在非背景像素（留言已绘制），0s 时刻为纯背景（无留言时刻背景仍显示）。

### V02 新建项目默认黑色 + 16:9

- **结论**：已正确实现，无需修改。
- **默认值来源**：`ProjectDefaults()`（[AppPreferences.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/AppPreferences.kt#L5-L12)）= `size = VideoSize.LANDSCAPE_LARGE`（1920×1080，16:9）+ `background = VideoStyle.BLACK`（`#000000`）。
- **证据**：`ProjectDefaultsTest.newProjectsStartOnBlackBackgroundAt1080pLandscape` 通过。
- **默认值优先级**（[AppPreferencesStore.loadDefaults](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/AppPreferencesStore.kt#L54-L62)）：
  1. 用户显式保存的项目默认（`workspace_preferences` 的 `default_font_px` 等键存在时）。
  2. 旧版最后一次样式（`video_settings`，经 `StyleStore.read`）。
  3. `ProjectDefaults()`（黑色 + 16:9）。
- **兼容性**：老用户若存在旧版 `video_settings` 或已保存默认，新建项目会沿用旧样式，这是设计要求的「旧项目/用户默认不受影响」，不做数据迁移（见下「未解决问题」）。

## 4. 修改文件清单

- **生产代码：无修改**（阶段 A 结论为测试桩问题，不触碰产品逻辑）。
- **新增测试**：
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/CommentRendererAuditTest.kt`（真实渲染像素验证 + 证据帧导出）。

## 5. 测试结果与真机截图

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest --tests ...ProjectDefaultsTest` | 通过 |
| `./gradlew :app:connectedDebugAndroidTest ... CommentRendererAuditTest` | 通过（4/4） |

- 生产渲染器直接输出证据图（1280×720，含真实留言，非 UI 合成）：
  - [黑色背景 + 留言](computer:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/ux-03-02.1/results/before/render-black-comments.png)
  - [绿色背景 + 留言](computer:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/ux-03-02.1/results/before/render-green-comments.png)

## 6. 未解决问题

1. **设备上 `createComposeRule` 出现 "No compose hierarchies"**：本轮尝试用 Compose UI 测试生成整屏 UI 截图时，连最小 `Text("smoke")` 都报该错误。这与阶段 A 的根因结论无关（阶段 A 改用非 Compose 的 `CommentRenderer` 像素验证绕过）。需在阶段 C 回归前排查（疑似设备临时状态或 `ui-test-manifest` 宿主 Activity 未启动），否则可能影响后续 UI 仪器化回归。
2. **老用户默认值优先级**：若设备存在旧版 `video_settings` 或用户显式保存过默认，新建项目会沿用旧样式（可能为绿色 + 8:3），而不是黑色 + 16:9。这是兼容性行为，按设计规范「不做数据迁移」；是否需要强制新默认由用户确认。

## 7. Git Diff 摘要

- 阶段 A 本身**未修改任何生产代码**，仅新增 1 个测试文件与 results 文档。
- 工作区既有未提交改动均为 UX-03-02（上一阶段）的产物，未在阶段 A 变更。

```text
?? app/src/androidTest/.../data/export/CommentRendererAuditTest.kt   (本轮新增)
?? docs/optimization/ux-03-02.1/                                     (交付包 + results)
（以下为 UX-03-02 既有未提交改动，非本轮产生）
 M app/src/androidTest/.../EditorWorkspaceScreenTest.kt
 M app/src/main/.../components/DanmuStyleEditor.kt
 M app/src/main/.../editor/EditorToolPanels.kt
 M app/src/main/.../editor/EditorWorkspaceScreen.kt
 M app/src/main/res/values/editor_workspace_strings.xml
?? app/src/main/.../components/WorkspaceTabs.kt
```

阶段 A 完成，停止，等待确认后再进入阶段 B（V03–V07 视觉组件统一）。
