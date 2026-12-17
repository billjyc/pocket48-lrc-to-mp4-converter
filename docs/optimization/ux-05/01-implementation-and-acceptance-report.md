# UX-05 作品管理、模板管理及默认设置：实施与验收报告

- 基线：main `35f3cdf8`（含 UX-04 实现 `63179d12`）。
- 实现提交：`08bae22a`（用户已批准，未推送）。
- 证据等级：源码审计、JVM、构建、Lint、真机定向仪器化（华为 NOH-AN00 / Android 12）、真机导出加 ffprobe、真机截图。
- iQOO Neo 10 本阶段未连接，相关项全部 NOT TESTED。

## 1. 需求差距清单

| 区域 | 设计要求 | 现状（源码 + 真机） | 结论 |
|---|---|---|---|
| T12 | 搜索、无结果 | `ExportHistoryScreen` 搜索、`phase8_no_matching_works` | 满足 |
| T12 | 全部 / 生成中 / 已完成 | `WorkFilter` 三项；生成中显示当前 `ExportState.Working` | 满足 |
| T12 | 文件缺失不静默删除 | `MediaStoreVideos.list` 把消失文件标 `available=false` 保留；只有“仅移出历史”，无删除文件 | 满足 |
| T12 | 重命名、分享、删除确认、取消 | 菜单 + `AlertDialog`；删除只对可用文件开放 | 满足 |
| T12 | **未完成记录单独分组** | 失效记录混在“全部”列表中 | **差距 W1，已实施** |
| T12 | 失败、已取消的历史记录 | 只持久化最新任务（`ExportJournal`），作品页通过 `TaskSummary` 显示最近一次失败或取消；没有多条失败记录的存储 | 需新增持久化，**待决 D3**，未实施 |
| T13 | 空态、新建、图片选择、区域拖动与精确调整、规格、预览 | `MyTemplatesScreen`、`CustomTemplateEditorScreen` | 满足（真机截图 11–13） |
| T13 | 保存、应用、复制、重命名、删除、放弃确认 | 已有 | 满足 |
| T13 | **另存为** | 编辑已有模板时只能覆盖保存 | **差距 T1，已实施** |
| T13 | 应用前说明覆盖字段 | 快速应用和完整应用各有一句说明 | 文字已存在；完整应用说明“会使用模板的尺寸和时间设置”，与设计稿“不默认重置时间”冲突，**待决 D2** |
| T13 | 历史模板兼容 | `CustomTemplateStore` version 1，本次未改格式 | 满足 |
| T14 | 主题、默认样式（复用 `DanmuStyleEditor`）、恢复出厂、存储、清理封面、教程、关于 | `AppSettingsScreen`、`DefaultStyleScreen` | 满足（截图 02–09） |
| T14 | 默认设置与项目隔离 | `ApplyDefaultTextStyle` 只拷贝 text；默认值只在新素材时生效；既有测试 `applyingGlobalDefaultsCopiesOnlyTextIntoCurrentProject`、`globalDefaultsApplyOnlyOnNewSource…` | 满足 |
| T14 | 不恢复全局 FPS | 默认导出页仅提示“帧率在工作台顶栏设置” | 满足 |
| T14 | 默认画布与导出分辨率入口 | **两页都能编辑同一字段 `ProjectDefaults.size`**（比例 + 分辨率 + 自定义）。默认画面需点“保存”；默认导出点选即保存（`changeOutputSize`） | 语义重复且保存方式不一致，**待决 D1**，未改 |

## 2. 实际修改（`08bae22a`）

| 文件 | 内容 |
|---|---|
| `ui/gallery/ExportHistoryScreen.kt` | W1：全部筛选在出现失效记录时分为“已完成作品”与“未完成记录”两组，显示条数，并说明不会自动删除。数据和操作不变。 |
| `ui/editor/CustomTemplateViewModel.kt` | T1：`Save(name, asNew)`；`asNew` 时以 `id = null` 调用已有 `CustomTemplates.save`，仓库照旧复制一份独立图片，原模板不变。 |
| `ui/editor/CustomTemplateEditorScreen.kt` | T1：编辑已有模板时显示“另存为新模板”，默认名称为“<原名> 副本”。 |
| `res/values/ux05_strings.xml` | 新增文案。 |
| `test/.../CustomTemplateViewModelTest.kt`（新） | 另存为不覆盖原模板，之后的普通保存写回副本；普通保存仍覆盖原模板。 |
| `test/.../EditorViewModelTest.kt` | 非法偏移输入保留上一个有效偏移，重置后错误清除、时间线恢复。 |
| `androidTest/.../EditorWorkspaceScreenTest.kt` | 修正 `ux04StylePresetAndRatioChangesDoNotTouchUnrelatedFields`：实际切换到 16:9，断言只变 `size`，偏移、选区、区间不变。 |
| `androidTest/.../ExportHistoryScreenTest.kt`（新） | 分组、失效记录只能“仅移出历史”、已完成筛选、搜索无结果。 |
| `androidTest/.../Ux05OffsetClipExportTest.kt`（新） | 非零起点 + 非零偏移的纯弹幕和完整合成真实导出（见第 5 节）。 |

未改媒体引擎、导出链路、产物验证、VerifiedOutputRegistry、项目 FPS 规则、草稿和模板存储格式。

## 3. 构建与测试

| 项目 | 结果 | 证据 |
|---|---|---|
| `:app:testDebugUnitTest` | 558 项，0 失败、错误、跳过（统计自 XML） | `evidence/gradle/unit-assemble-lint.log`、`evidence/jvm-xml/` |
| `:app:assembleDebug :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL | 同上 |
| `:app:lintDebug` | 0 error，105 warning | `evidence/gradle/lint-results-debug.sarif` |

真机定向仪器化（NOH-AN00，Android 12，原始 XML 在 `evidence/xml-device/`）：

| 测试类 | XML 结果 |
|---|---|
| EditorWorkspaceScreenTest | 8/8 |
| ExportHistoryScreenTest | 2/2 |
| CustomTemplateEditorScreenTest | 1/1 |
| MyTemplatesScreenTest | 1/1 |
| OutputSettingsTest | 1/1 |
| DanmuStyleEditorTest | 1/1 |
| ExportRangeControlsTest | 2/2 |
| Ux05OffsetClipExportTest | 2/2 |

以上合计 18 项，0 失败、错误、跳过，结论按 XML 的用例数和失败数判断，没有只看 BUILD SUCCESSFUL。

## 4. T12–T14 验收矩阵

| 项 | 证据 | 状态 |
|---|---|---|
| T12 搜索、无结果、筛选 | ExportHistoryScreenTest；截图 01、10、19 | 通过（空库真机截图；有数据列表只在测试夹具中验证） |
| T12 文件失效不自动删除、只移出历史 | ExportHistoryScreenTest | 通过 |
| T12 生成中、取消、失败 | 源码审计；当前任务 `TaskSummary` | 只审计源码，真机 NOT TESTED |
| T12 多条失败记录分组 | — | 待决 D3 |
| T13 空库、新建、选图、区域、规格、预览 | 截图 11–13；CustomTemplateEditorScreenTest | 真机通过 |
| T13 保存、另存为 | CustomTemplateViewModelTest；截图 14–16（真机存出“UX05A”和“UX05A 副本”两个模板） | 真机通过 |
| T13 复制、重命名、删除、放弃 | MyTemplatesScreenTest；源码审计 | 通过（测试夹具） |
| T13 应用说明与字段隔离 | 截图 17；既有 `quickTemplateKeepsProjectOffsetAndDuration`、`templateAppliesItsTimeline…` | JVM 通过；真机在项目中应用 NOT TESTED（无直播链接可导入）；文案与设计冲突，见 D2 |
| T13 旧模板兼容 | 格式未改；既有 `CustomTemplateStoreTest` 本次未跑 | 源码审计 |
| T14 主题深浅、存储、教程、关于、默认样式 | 截图 02–09、18 | 真机通过 |
| T14 默认与项目隔离 | 既有 JVM 测试 | 通过 |
| T14 默认画布、导出入口重复 | 截图 03、04 | 待决 D1 |
| 360dp、390dp、大字体 | EditorWorkspaceScreenTest 的 360/390dp 大字体用例；真机 font_scale 1.3 截图 18–20 | 部分；作品、模板页 360dp 未单独测 |
| 横屏 | — | NOT TESTED |

## 5. UX-04 遗留联合回归

| 项 | 结果 |
|---|---|
| 比例变更字段隔离测试 | 已修正并在真机通过 |
| 偏移重置、错误输入恢复 | JVM 通过 |
| HEX 键盘遮挡、错误校验 | 真机通过：键盘弹出时 HEX 输入框、错误提示、取消和应用按钮都可见（截图 21，默认样式页的同一组件） |
| 图片背景、模板应用真机 | 模板创建、保存、另存为在真机完成；在项目中应用 NOT TESTED（需要直播链接） |
| 深浅主题、大字体 | 真机截图通过；横屏 NOT TESTED |
| 非零起点 + 非零偏移真实导出 | 真机通过，见下表 |

真实导出（生产 `Media3ExportEngine`，NOH-AN00）：
- 留言原始时间 5.6s，偏移 +0.7s，导出区间 [5.0s, 8.0s)，不保留起点前留言。
- 留言应在成片 1.3s 出现。如果偏移没有应用，会在 0.6s 出现；如果重复应用，会在 2.0s 出现。

| 检查 | 纯弹幕 | 完整合成 |
|---|---|---|
| ffprobe 视频 | h264 1280×720，30/30fps，90 帧，3.000s | 同左 |
| ffprobe 音频 | 无音轨 | AAC，start 0.0155s，2.995s（AAC 编码起始延迟） |
| 生产 `inspectContainer` | passed，PTS 严格递增，0 缺帧/多帧 | passed |
| 主机 ffmpeg 完整解码 | 0 错误输出 | 0 错误输出 |
| 1.0s 帧红字像素 | 0（偏移已应用） | 0 |
| 1.7s 帧红字像素 | 555（未重复应用） | 555 |
| 末帧（2.966s）红字像素 | 554 | 554 |
| 视频图层 | 绿幕（无视频，正确） | 素材蓝底出现在左上区域 |

两种模式的弹幕像素数相同，说明两条路径的弹幕渲染一致。

关于音画同步：夹具的同步标记在 0s、10s、20s，不在本次导出区间内，所以只核对了音视频轨时长和起点（偏差小于 20ms），没有做标记级同步检查。

证据位于 `evidence/export/`：产物 mp4、ffprobe 输出、解码日志、抽帧 png 和 `am instrument` 原始输出。

## 6. 截图

`evidence/screenshots/`，全部为 NOH-AN00 真机截图：

| 截图 | 内容 |
|---|---|
| 01 | 作品空态 |
| 02–08 | 设置、默认画面、默认导出、默认样式、存储、教程、关于 |
| 09–11 | 浅色主题 |
| 12–17 | 模板创建、保存、另存为、应用说明 |
| 18–20 | 深色主题、字号 1.3 |
| 21 | HEX 输入与键盘 |

缺少修改前的截图：作品分组只在有失效记录时出现，真机上没有这类数据，所以分组效果只有测试夹具证据。

## 7. 待用户决策

以下事项都涉及既有产品决策，本阶段没有自行裁决：

- **D1** 默认画面和默认导出两页都编辑 `size`，前者手动保存、后者即时保存。设计要求“画面管比例，导出管分辨率”。是否按设计拆分？拆分会改变这两页现有的交互。
- **D2** 模板编辑页“完整应用”会使用模板的尺寸和时间设置，设计要求“不默认重置时间”。是否改为保留项目的时间设置？这会改变已有行为，也会影响现有测试 `templateAppliesItsTimeline…`。
- **D3** 设计中的“未完成记录”包含多条已取消和导出失败的记录，现有存储只保留最新一次任务。是否新增失败和取消历史的持久化？这是新的数据存储。

## 8. 缺陷、风险与未验证

- 本阶段没有发现阻塞缺陷，没有新建 GitHub Issue。D1–D3 属于产品决策，不是缺陷。
- 设备断开或安装失败时，Gradle 仍然报告 BUILD SUCCESSFUL（UX-04 已记录，P3），本阶段一律以 XML 为准。
- 测试过程中卸载并重装了 NOH-AN00 上的 debug 包。为测试推送到相册的图片已删除，字号已恢复为 1.0，深色主题已恢复。
- 以下项目 NOT TESTED：
  - iQOO Neo 10 全部项目；
  - 在真实项目中应用模板；
  - 有数据的作品列表真机截图、生成中、取消、失败的真机流程；
  - 横屏；
  - 作品页和模板页的 360dp；
  - TalkBack；
  - 相册和剪映人工播放；
  - 标记级音画同步。

## 9. 建议

**PASS WITH NOTES**。功能缺口 W1、T1 已补齐，UX-04 遗留的代表性导出已在真机验证。D1–D3 需要用户决定，iQOO 验证仍然缺失。
