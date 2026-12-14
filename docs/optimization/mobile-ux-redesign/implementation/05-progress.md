# 05 · 进度记录

> 每阶段完成后更新；未执行的测试明确标记。

| 阶段 | 状态 | 开始 | 完成 | 说明 / 遗留 |
|---|---|---|---|---|
| 源码审计 + 迁移矩阵 + 技术影响 + 计划 | ✅ 完成 | 2026-12-13 | 2026-12-13 | 见 01/02/03/04 |
| UX-01 首页与创作入口 | ✅ 完成 | 2026-12-13 | 2026-12-13 | 见 `UX-01-implementation-report.md`；JVM 单测 + assemble + Lint 通过；真机（NOH-AN00 / Android 12）已执行仪器化测试与 before/after 截图，结果见 06/07 |
| UX-01 缺陷修复 D1/D2/D3 | ✅ 完成 | 2026-12-13 | 2026-12-13 | 最近项目行副标题「今天 HH:mm · 比例」、当前项目与最近记录同名「直播回放」、导入失败提示中文化；189 JVM 用例 + `ImportScreenTest` 真机 3/3 通过；`after/` 相关截图已重采 |
| UX-01 收尾（入口收口 + 最近项目真实元信息） | ✅ 完成 | 2026-12-13 | 2026-12-13 | 导入弹窗标题改「导入直播链接」、输入框仅提示直播分享链接、主按钮改「开始创作」；正式入口只接受口袋48成员直播分享链接（debug 保留 localhost 测试夹具），独立 LRC 地址不再是用户创作入口；最近项目用视频占位图标替代「LRC」、真实标题/主播/开播日期入库并回退「直播回放」、⋯ 按钮改用来源稳定标识（`testTag`）不再依赖显示名称唯一；196 JVM 用例 + `ImportScreenTest`/`ImportScreenAccessibilityTest` 真机各 3/3 通过 |
| UX-02 前置：`NormalizedRect` 越界策略 + 手势几何单测 | ✅ 完成 | 2026-12-13 | 2026-12-13 | 视频区域改走 `pan`/`allowOverflow = true`（画布内每轴至少保留 8% 可触达边缘），弹幕/文字区域保持严格钳制；`NormalizedRectTest` 新增 6 例；195 JVM 用例 + assemble + Lint 通过。UI 手势接入仍属 UX-02 |
| UX-02 视频直接编辑 | ✅ 完成 | 2026-12-13 | 2026-12-13 | 见 `UX-02-implementation-report.md`；画布内点击选中/单指拖动/双指等比缩放/边角等比/中心边缘吸附/点空白取消，选中上下文条 Fit/Crop/重置/取消选中，全屏复用同一编辑态；删除 `VideoRegionScreen` 及入口并迁移测试。真机验证补全：`VideoRegionGestureTest` 8/8、`Ux02EvidenceTest` 6/6、`VideoRegionExportTest` 7/7、`EditorVideoRegionWalkthroughTest` 4/4、`ExoVideoPlayerTest` 8/8、`ProjectDraftStoreTest` 1/1；**修复真实入口编辑浮层 0 尺寸缺陷**（缺 `Modifier.fillMaxSize()`）；**修复越界导出失败**（`setBackgroundFrameAnchor` 仅接受 `[-1,1]`，改为在 `CompositionPlan` 内先裁到画布内、非对称 `Crop` 表达可见条带，引擎未改动）；旋转源与极窄条带导出抽帧验证通过；202 JVM 用例 + Lint 0 error |
| UX-02 Final Gate 补充验收 | ✅ 完成 | 2026-12-13 | 2026-12-13 | 见 `UX-02-final-gate.md`；Fit 越界专项审查确认 `CompositionPlan` 已按「内容∩画布」判空（仅补测试与报错文案），新增 5 JVM + 2 真实导出 + 2 媒体回归用例；设备级 `adb screencap` 采集 9 张含真实视频的全屏截图并与导出抽帧对照；快速拖动/冷启动/Fit-Crop 快照补充通过；207 JVM + Lint 0 error，Final Gate 通过，停止等待 UX-03 |
| UX-03 工作台重构 + 导出浮层 | ⏳ 待开始 | — | — | 决策已确认：帧率 24/25/30/50/60（未验证档位禁用）；480p 新增 854×480 |
| UX-04 编辑工具优化 | ⏳ 待开始 | — | — | — |
| UX-05 外围页面优化 | ⏳ 待开始 | — | — | — |
| UX-06 全局缺陷修复与验收 | ⏳ 待开始 | — | — | — |

## 已确认决策（全部锁定）

1. ✅ 帧率：UI 展示 24/25/30/50/60 全部档位，未通过媒体引擎验证的档位禁用并说明，不静默回退（50/60 输出能力单独验证）。
2. ✅ 480p：新增 854×480 作为 16:9 480p 预设（`VideoSize` 枚举新增），严格对齐设计稿。
3. ✅ 默认优先级：用户已保存的画面/导出默认优先；仅用户从未保存时新项目落到黑底 16:9；既有草稿不受影响。
4. ✅ 最近排序：给 `RecentImport` 加可选 `lastEditedAt`，打开后发生样式/区间/素材变更才更新（浏览不算编辑）；旧数据无时间戳按现有顺序回退。
5. ✅ 视频越界：允许局部越界，始终保留可触达边缘（最小区域）与重置入口兜底。

## 待确认决策（阻塞项）

（已全部确认，无阻塞项。UX-01 已完成；UX-02/UX-03 可直接按已锁定决策开工。）

## UX-01 落地要点

- 基础默认：`ProjectDefaults` = `LANDSCAPE_LARGE(1920×1080)` + `VideoStyle.BLACK`；`VideoStyle` 自身默认值不变（旧草稿/旧模板不受影响）。
- 默认优先级：用户主动保存的默认 > 升级前 last-style 迁移值 > 基础默认；`StyleStore.read()` 在 DataStore 完全为空时返回 null。
- 最近项目：`lastEditedAt` 仅在样式/区间/素材真实写盘成功后 `touch`，同一项目 60s 内合并；打开、切 Tab、播放不写时间；旧记录缺时间戳按原相对顺序排在后面。
- 最近项目元信息（D1）：`RecentImport.aspectLabel` 可选持久化，行内副标题「今天/昨天 HH:mm · 比例」，缺失字段自动省略，旧记录回退来源类型文案；仅比例变化不推进 `lastEditedAt`。
- 命名统一（D2）：链接项目默认名由 `LrcRepository` 统一生成「直播回放」，不再用 `URI.host`；当前项目行与最近行同名。
- 失败提示（D3）：`ImportFailure` 按异常类型映射中文文案，底层已是中文时保留原因，不再展示英文原始异常。
- 首页：唯一入口「导入直播链接」；模板区复用 `TemplateThumbnail`，含空态与虚线「新建模板」。
- 入口收口：`EditorViewModel.ImportLink` 先经 `SharedLink.urlIn` 提取链接，再校验为口袋48成员直播分享链接（`ReplayDownloads.downloadable`），非直播链接直接报错；`LrcSource.fetch` 的原始 LRC 直取路径保留给旧草稿兼容与 debug 本地夹具；debug 构建允许 `127.0.0.1`/`localhost` 注入本地 LRC 夹具（`BuildConfig.DEBUG`，release 无此入口）。
- 最近项目元信息：`RecentImport` 新增 `title/streamerName/startedAtMs` 可选字段并持久化；项目名优先真实标题、无则回退「直播回放」；副标题优先「主播 · 开播日期 · 比例」；真实缩略图暂未接入（需把视频缩略图引用持久化到最近记录，记为后续项），本轮用视频占位图标替代「LRC」。
- 稳定身份：⋯ 按钮新增 `testTag("project-menu-<source.stableKey()>")`，列表 `key(source)`；同名项目不再依赖显示名称唯一，测试改用 `onNodeWithTag`。
- 已知限制：最近记录只保存来源/名称/编辑时间与真实元信息，不具备独立草稿恢复能力（单活动草稿 `ProjectDraftStore`），本轮未扩展为多项目存储。
- 可访问性（D4）：1.5 字体下导入弹层主按钮贴窗口底边，已改为全展开 sheet + 内容列 20dp 底部间距；TalkBack 以合并语义树验证，首页可点击节点全部有朗读文本、最近项目行合并为一项（含名称/编辑时间/比例）；⋯ 按钮 40dp 为 M3 标准语义尺寸，不需修改。

## 交付物目录
- `before/`：改造前真机截图（来源：改造前提交 `26ab063` 的 worktree 构建产物，`pm clear` 后采集）。
  `home-360dp.png`、`home-390dp.png`、`import-link-360dp.png`、`import-error-360dp.png`
- `after/`：改造后真机截图（本轮 `app-debug.apk`）。
  `home-360dp.png`、`home-390dp.png`、`home-360dp-light.png`、`import-link-360dp.png`、`import-share-copy-360dp.png`、`import-loading-360dp.png`、`import-cancelled-360dp.png`、`import-error-360dp.png`、`home-recent-360dp.png`、`home-recent-two-360dp.png`、`opened-recent-360dp.png`、`home-after-open-360dp.png`（其中 `import-error`、`home-recent`、`home-recent-two`、`home-after-open` 为 D1/D2/D3 修复后重采）
  大字体补充（font_scale 1.5、D4 修复后）：`home-large-font-360dp.png`、`import-sheet-large-font-360dp.png`、`import-sheet-large-font-420dp.png`
- 采集环境：`HUAWEI NOH-AN00`，Android 12；应用侧 `displayMetrics.density = 3.0`（2026-12-13 仪器化实测），故 `wm size 1260x2730` = 420dp、`wm size 1080x2340` = 360dp（旧文档按 `wm density 560` 记为 360dp 有误，文件名为历史保留）；浅色主题经应用内「设置 → 主题模式 → 浅色」切换。采集后已 `wm size reset`、`font_scale 1.0`（详见 07）。

## UX-02 最终状态（2026-12-14 冻结）

- 结论：**CONDITIONAL PASS**，实现冻结，不再修改 `VideoSurfaceLayer` / `videoPreviewMatrix` / `CompositionPlan` / Media3 解码链路。
- 旋转源「黑屏 + 底部蓝条」已定论：渲染链路正确，现象来自被持久化的极窄 `videoRegion`（见 `docs/optimization/ux-02/rotation-diagnosis.md` §10 与 `UX-02-R2-final-acceptance.md`）。
- 本轮唯一生产改动：区域可见宽/高 < 0.2 时的提示与「恢复全画面」入口（`NormalizedRect.videoRegionLooksDegenerate` + `VideoRegionWarning`），不静默修改任何合法配置。
- 遗留 P1：
  1. 第二台 Android 设备兼容性验证 —— **已执行并通过**（2026-12-14，OPPO PGFM10 / Android 16 / `c2.mtk.avc.decoder`；8 组合渲染矩阵 + 42 项仪器化用例，见 `docs/optimization/ux-02/UX-02-R2-final-acceptance.md` §8）；
  2. 自定义区域 Fit/Crop 导出对照 —— **已执行并通过**（R2 §9）；首轮误判源于导出模式为「纯弹幕」。附带修复：项目恢复后导出模式回落为 `PureDanmu`（R2 §9.5，已修复并补单测）；并按用户要求将导出模式随草稿持久化，重开项目及更换底片都保留手动选择（旧草稿无记录取默认值；已补单测与仪器化用例，真机复测待设备确认安装后补做）；
  3. 旧旋转夹具（`rotation_90.mp4`、`region_marks_rotated.mp4`）回归验证 —— **已执行并通过**（8 组合 `failures=0`，R2 §10）。
- UX-03 不依赖以上三项，可直接开工。
