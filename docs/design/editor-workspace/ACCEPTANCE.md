# UE-101 · Android 实现与验收记录

PR #185 已创建。[后续 OBS-02 对照与影响范围](OBS-02.md)单列，以下保留提交前的验收记录。

[合并前终审、1 项 P1 和 4 项 P2 修复、最终隔离包复验](MERGE-REVIEW.md) · 以下为此前记录。

[四项 P1 修复、二次评审与新隔离包复验](REVIEW-REGRESSION.md) · 本页保留上一轮验收口径。

2026-12-24 · [需求基线](../../superpowers/specs/2026-12-24-editor-workspace-design.md) · [技术评审](ARCHITECTURE.md) · [实施计划](../../superpowers/plans/2026-12-24-editor-workspace.md)

## 最终合并前复验 · 2026-12-24

本轮 1 项 P1 和 4 项 P2 已关闭。[最终包 .ue101accept](evidence/merge-regression/final-tests.tsv) 在华为 API 31 上 243 次执行全部通过，去重 236 项。API 28 和 API 36 各 27 项专项通过。JVM 1,303 项、候选冒烟 57 项、构建与 Lint 通过。ISSUE-01 三轮保留 15 ms 尾音。建议进入 PR，远端 CI 和旧系统编码实际影响待确认。详见[合并前终审](MERGE-REVIEW.md)。

## 评审修复复验 · 2026-12-24

四项 P1 已关闭。华为 API 31 全新 .ue101rev 包 226 次通过，覆盖 219 项，包含上一轮全部 208 项。API 36 导出和草稿恢复共 30 次通过，API 28 草稿恢复 16 项通过。JVM 1,293 项通过，Lint 零错误。详见[二次验收报告](REVIEW-REGRESSION.md)及[逐项设备记录](evidence/review-regression/tests.tsv)。尚未验证旧系统真机编码、系统分屏及人工听感和读屏。

## 交接后复验 · 2026-12-24

华为 API 31 首轮 180/182，通过后续修复解决自定义分辨率输入遮挡与深色大字号取证失败。交接后在新的 `.ue101tail` 隔离包覆盖首轮全部 182 项和新增 26 项，去重 208/208 通过。非整帧合并短尾连续三轮保留 15ms，长尾和提前截止对照均通过。JVM 1265 项通过，Lint 零错误。仍需单独核对旧系统的模拟器视频编码限制、听感、系统分屏、读屏和远端 CI。以下未注明交接后复验的历史结果保留原口径。

- [ISSUE-01 定位、修复与真机复验](ISSUE-01.md)
- [新隔离包逐项结果](evidence/issue-01/tests.tsv)
- [本机设备、截图、升级和音画测量](DEVICE-ACCEPTANCE.md)
- [分级问题与回归依据](DEFECTS.md)
- [逐条需求、构建门禁、多 Agent 结论与 PR 草稿](FINAL-REVIEW.md)
- [逐用例设备结果](evidence/device-tests.tsv)

以下为交接机器的历史记录，环境、数量与结论均按当时状态保留。

## 交接前的范围和结论

在 Android 分支 `codex/ue-101-editor-workspace` 的工作树实施，起点为 `b4947df`。三组架构审阅完成后按修订计划编码，整合后再做独立代码复核。未改后端、数据库或生产配置，未操作用户手机，未发起真实 AI 分析，未提交或推送。原有历史恢复审计材料保持独立。

开发验证采用新建的 Android 12 API 31 arm64 模拟器，只复用已有模拟器的硬件配置，使用单独的可写数据目录。安装前确认专用包的 `AI_USE_FAKE=true`、`AI_PRODUCTION_ENABLED=false`。仅以已校验的模拟器序列号运行指定类。默认 Debug 包只参加构建与 JVM 门禁验证。

补充的[同签升级、带音轨旋转与导出对照](UPGRADE-ACCEPTANCE.md)单独计数。常规合并的音频标记晚 34–41ms，非整帧尾部声音问题在新旧两版均复现。真机验收仍未完成。

## 验收证据

|需求|证据与实际范围|
|---|---|
|UI-01 / UI-02|Ue101WorkspaceGeometryTest 在 320×568dp 的 1.0 和 1.3 倍字号、360×640dp 的 1.0 和 2.0 倍字号、800×480dp 的 1.0 倍字号，比较六面板、样式子页、画面子页及模板试用后的预览、时间轴和工具区矩形。各窗口内前后相等。测试比较稳定帧，未对所有业务状态逐帧录制。|
|TPL-01 / 02 / 03|CustomTemplateStoreCompatTest、CustomTemplateStoreTest、TemplatePanelTest 及 EditorViewModelTest 覆盖旧记录混存、缺图、失败保护、同名覆盖、迟到请求、项目版本冲突、快速确认和预选。ProjectDraftStoreTest 删除临时副本再重开，验证项目图及缩放基准仍在。|
|STYLE-01|WorkspaceDefaultsTest、EditorWorkspaceScreenTest 验证缺省 4 行、34px 和旧值保护，配色、字号、颜色、格式、排版、滚动分离。恢复导入设置在项目菜单。|
|CANVAS-01|VisualTemplateTest、OutputSpecPresentationTest、CanvasRegionTest、EditorVideoRegionWalkthroughTest 覆盖按短边换档、非标尺寸确认、文字比例、越界、拖动与全屏只读。缺少所有背景比例和导出帧的逐像素对照。|
|FULL-01|Ue101OrientationTest 在实际重建的测试 Activity 中检查横屏、竖屏、同一播放会话、暂停位置与播放意图。FullscreenPreviewZoomTest、PlaybackReviewRegressionTest 检查无布局写入、单次加载、错误重试。补测带音轨样片两次横竖往返、实际解码画面和前后台暂停。仍需真机核对可听连续性。|
|VIDEO-01 / AI-01|EditorViewModelTest、VideoPaneTest、AiWorkspaceViewModelTest、AiPanelStateTest、UnifiedWorkspaceTest 覆盖仅视频项目、原片校验、更换、查询迟到、账号和版本切换、历史结果入口。未登录真实账号，未做生产恢复。|
|CLIP-01|ClipsPanelWorkflowTest 覆盖手工与推荐片段、横向定位、撤销、批量排序、区间、预览切换及删除。项目导出队列单测核对冻结样式与剪辑顺序。两版各导出四份样片，尾部脉冲缺失仍待跟踪。|
|REG-01|独立包 100 → 101 同签升级，旧版写入、新版回读和新进程重开共 7 项通过。未覆盖真实历史全库及远端 CI。|

## 复测方法

在仓库根目录运行默认配置验证。设备 APK 必须另行构建，并核对 Fake 开关，用独立模拟器运行指定的 AndroidJUnitRunner 测试类。

```sh
./gradlew --max-workers=2 :app:testDebugUnitTest :app:assembleDebug :app:compileDebugAndroidTestKotlin :app:lintDebug
./gradlew -PaiDebugProduction=false :app:assembleDebug :app:assembleDebugAndroidTest
```

不使用无目标的 connected 任务，不运行依赖真实凭据的 Release05BackendE2eDeviceTest。完整升级、真机和发布验证应由隔离数据副本独立承接，不能将本地回归等同于生产验收。

## 运行结果

- 默认配置的 JVM 套件共 1,242 项，通过 1,242 项，失败、错误和跳过均为 0。Debug APK 和 Android 测试 Kotlin 编译通过。最后单独运行 `./gradlew :app:lintDebug --max-workers=1` 成功，0 个错误、281 条警告和 2 条提示。未将警告归因于本次变更，未做逐条消除。
- 模拟器分批验证，按测试类和方法去重，以最后一次执行为准。首轮下表 96 项均通过。期间修复后定向重跑，未在最后一个 APK 上整套重跑。所有模拟器运行均为离线 Fake AI。结束后关闭并清理本轮临时模拟器。
- 初次集成出现旧断言、工作台与全屏播放失败提示不同步、触摸阈值误判、拖动误触隐藏控件、浮动窗口键盘检测及窄分屏滑块问题。修复后核对实际断言与 AndroidJUnitRunner 状态。各轮失败数有重叠，不相加。

|模拟器测试类或方法|去重通过数|
|---|---:|
|Ue101WorkspaceGeometryTest、EditorWorkspaceScreenTest、UnifiedWorkspaceTest|26|
|EditorImeLayoutTest 中的小屏、大字号和关闭键盘恢复场景|3|
|TemplatePanelTest、ImportScreenHomeTemplatesTest、MyTemplatesScreenTest、CustomTemplateEditorScreenTest|15|
|CustomTemplateStoreTest、ProjectDraftStoreTest|5|
|Ue101OrientationTest、FullscreenPreviewZoomTest、EditorVideoRegionWalkthroughTest|10|
|PlaybackLifecycleTest、PlaybackReviewRegressionTest|16|
|ClipsPanelWorkflowTest|20|
|Ue07ProjectExportDeviceTest 的 sourceOnly1080p30AndPureDanmu720p30ExportRealFiles|1|

短窗口额外检查在两倍字号下依次切换 360×400、500×350 与 320×568dp。预览与播放区各至少 48dp，时间轴至少 70dp，两个排版滑块均有至少 48×48dp 的可操作区域。未验证可用高度低于 298dp 的窗口。键盘测试使用宿主窗口与当前焦点窗口共同核对真实输入法高度，并检查非法输入提示、取消和应用后的预览边界。样片测试用随工程提供的受控夹具，在模拟器内输出原片区间和纯弹幕视频并检查容器。未测有声混合片段成片的所有交界帧。

### 交接时待办（后续进展见顶部复验记录）

1. 在独立测试机复测非整帧合并尾部声音和常规合并标记延迟。保持个人设备与生产数据不变。
2. 使用带音轨测试素材在真机验证连续进出全屏、画面旋转、前后台切换、跨段合成与音画同步，补齐预览和成片的帧级比对。
3. 用独立 HTTP 夹具验证后端端到端套件，独立记录远端 CI。无需创建收费分析。
