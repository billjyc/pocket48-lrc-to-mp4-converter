# UE-101 任务交接与后续执行

你是「幕刻」Android 项目的研发负责人、技术架构师、UI/UX 设计师及测试工程师。这是从另一台电脑交接的持续开发任务。请先读取远程仓库中的最新代码、需求、架构、实施计划和验收记录，建立完整上下文，然后直接执行剩余工作。用中文沟通，已批准的需求无需重新讨论。

## 一、仓库及代码状态

- [Android 仓库](https://github.com/billjyc/pocket48-lrc-to-mp4-converter)，开发分支 `codex/ue-101-editor-workspace`
- [Backend 仓库](https://github.com/billjyc/pocket48-summarizer)，本次暂不修改
- 开发起点 `b4947dfffbc5c0aadca9fa05bb032766b5d3d72c`
- 已推送的功能提交 `d62c74967f4c972bb6d16a978583c202c048af7c`
- 提交说明 `feat(editor): separate template, style and canvas tools in the video workspace (UE-101)`
- 功能提交涉及 110 个文件，新增 8390 行，删除 5074 行。交接时尚未创建 PR 或合并 main。

本文档在功能提交之后加入。请检查远端后续更新，确认当前分支包含上述功能提交，避免回退覆盖新工作。

## 二、环境初始化

1. 查找 Android 仓库，缺失时从上述地址 clone。不要假定两台电脑目录相同。
2. 检查 git status、当前分支、远程及提交历史。执行 git fetch origin，安全切换到开发分支，确认同步。保护未提交修改，必要时使用独立 git worktree；有分叉时先查明差异。
3. 检查 Android SDK、JDK、Gradle Wrapper、ADB、模拟器、ffmpeg、ffprobe 及 GitHub CLI 或 Connector 的可用性。
4. 执行 `adb devices -l`，核对远程 CI 实际状态。

## 三、优先阅读

以下路径从仓库根目录算起。

- 工程规范见 `AGENTS.md`、`PROJECT.md`、`README.md`、`app/build.gradle.kts`。检查子目录适用的 AGENTS.md。
- [已批准需求](../../superpowers/specs/2026-12-24-editor-workspace-design.md) 和 [实施计划](../../superpowers/plans/2026-12-24-editor-workspace.md)
- [原型说明](README.md)、[工作台](index.html)、[直播总结](summary.html)、[推荐高光](highlights.html)、[预览图](preview.png)、[AI 详情图](ai-details.png)
- [架构评审](ARCHITECTURE.md)、[验收记录](ACCEPTANCE.md)、[升级及媒体专项](UPGRADE-ACCEPTANCE.md)
- [新旧版测量数据](marker-measurements.json)、[同步标记复测脚本](probe_markers.py)

以源码、批准的需求和实际证据为准。需求文档中的早期「待实施」描述不代表当前开发状态。

## 四、项目背景

技术栈包括 Kotlin、Jetpack Compose、Material Design 3、MVVM、Clean Architecture、Coroutines / Flow、Hilt、Media3 / ExoPlayer、MediaCodec / MediaMuxer。

项目涵盖直播弹幕解析、回放下载、相册视频导入、弹幕视频编辑、AI 直播总结、高光推荐与审核、剪辑、导出、项目草稿、自定义模板及 AI 结果云端恢复。UE-101 重构视频编辑工作台。

## 五、已批准的产品需求

### 1. 底部导航

六个一级 Tab 按「视频 → AI → 模板 → 样式 → 画面 → 剪辑」排列。排列顺序与默认选中项分开处理。

### 2. 工作台布局

这是最重要的体验要求。同一窗口、系统边距与字号配置下，切换任何一级或二级页、试用模板、改变比例或进入错误态，预览容器位置和高度变化必须为 **0px**，过渡期间也不能先缩后恢复。不得遮挡播放控制和时间轴。

工具页不用上下滑动即可完成操作。放不下就拆页或同高度替换，去掉折叠、展开和拖高面板，禁止用滚动弹层规避要求。同类选项、片段及时间轴可以横向浏览。独立 AI 详情和片段管理页可纵向展示长内容。输入法关闭后恢复布局。

### 3. 模板

模板 Tab 只负责加载、连续实时试用、确认应用、取消、新建及选择已有模板覆盖。覆盖前确认目标，同名不自动覆盖。首页保留管理职责。

只应用视觉白名单，包括字号、历史字体、昵称和正文颜色与格式、行高、行数、滚动动画、背景、视频及弹幕区域、适配方式、画面比例。支持纯色无图模板。

保留视频、弹幕来源、项目和直播标识、AI 绑定与结果、原声、偏移、项目时长、导出区间、剪辑及选择、播放位置、分辨率档位、帧率和码率。试用不得提前写草稿。切换候选以原项目为基准，取消或切一级页放弃试用，确认才应用。兼容读取旧模板，只有主动覆盖才升级对应记录，失败不得损坏旧图或项目。

### 4. 样式

只编辑弹幕表现。六个二级入口为配色、字号、颜色、格式、排版、滚动。「字号」仅保留滑块和只读数值，不提供字体家族选择。「排版」仅保留显示行数和行高两个滑块，移除紧凑、舒适、宽松预设。

无用户默认配置的新项目采用 4 行、34px 行高、26px 字号。保留已有项目与历史自定义值。注意字号 40px 与行高 34px 组合的重叠和裁切风险。

### 5. 画面

只负责背景、布局、视频区域、弹幕区域、适配方式和画面比例。支持直接操作工作台预览选框。样式与画面均不放模板管理入口。

### 6. 全屏预览

手机编辑固定竖屏。按最终输出画布比例定向，含试用比例，依据与原片方向无关。16:9 等宽画布横屏，9:16 等高画布及正方形竖屏。

全屏只允许观看、播放暂停、拖动进度和退出，禁用布局编辑。往返及旋转保持播放状态、位置、当前工具、二级页和试用状态，避免重复加载和重复音轨。

### 7. 视频

保留回放下载、相册导入、更换素材、重新关联和原声控制。移除「从本地 LRC 文件新建且无直播来源」专用界面和死代码。兼容历史文件草稿，保留正常直播解析失败后的重试和补选素材路径。

### 8. AI

按状态提供操作。已完成结果可进入「直播总结」和「推荐高光」查看完整详情，正确处理高光数量和零条空态。支持审核、调整时间及加入剪辑。无本地视频仍可查看允许读取的云端结果。切 Tab、恢复和查询不得隐式创建付费任务。

### 9. 剪辑

统一管理手动与 AI 推荐片段。支持横向浏览、定位、预览、添加、编辑、删除撤销、选择、排序、独立管理、导出范围及时间同步。保持 AI 来源及项目持久化信息。

## 六、已经完成的阶段

需求和交互原型已批准。多 Agent 技术架构设计、评审、计划细化、Android 实现、独立代码复核、集成修复、JVM 测试、模拟器 UI 测试、升级验证、有声媒体专项、新旧版对照和功能提交推送已执行。请在此基础上验收、修复、复核，避免从头重写。

## 七、上一台电脑的实际结果

以下仅为交接历史，必须与本机运行结果分列。

- JVM 1242/1242 通过，Debug APK 和 AndroidTest Kotlin 编译成功。Lint 0 错误、281 警告、2 提示。
- Android 12 API 31 arm64 模拟器首轮分批去重 96 项通过，含工作台、模板、布局、输入法、全屏、播放、剪辑和部分导出。最后一个 APK 未整套重跑。
- 另执行 24 次专项测试，其中升级和新进程重开 7/7，带音轨播放、旋转和布局 10/10，混合导出、新旧版对照与复测 7/7。包含重复，不得与 96 项直接相加。
- 在隔离包 `com.pockt48.lrc_to_cc_video.ue101` 上完成同签升级，旧版 b4947df 使用测试 versionCode 100，新版 UE-101 使用 101。
- 已检查草稿、图片及纯色模板、旧行数和行高、手动和 AI 片段、素材文件、ID、指纹、回放记录、V2 快照、项目绑定、审核及待同步信息、合成账号隔离、历史导出。
- 以上为合成数据。真实用户全库、正式版升级、实体手机及扬声器体验尚未验证。上一台电脑 ADB 未发现真机。

## 八、未关闭问题 ISSUE-01

使用工程自带 drift_30s.mp4 导出并逐帧复核。旧版 b4947df 与 UE-101 均复现。

|样片|视频|音频|
|---|---|---|
|常规合并|9.500 秒，285 帧，红闪位于 1000、4000、9000ms|脉冲位于 1034、4041、9037ms，晚约 34–41ms|
|非整帧合并|逻辑 3.020 秒，实际 3.033333 秒，91 帧，末帧有红闪|ffprobe 报 2.982290 秒，短 51.043ms，未检出末尾应保留的 15ms 脉冲|

MediaExtractor 报音轨 3.018594 秒，与 ffprobe 口径不同。现有仪器测试按 150ms 轨道时长容差通过，无法证明尾音完整。

检查 Media3ExportEngine.kt、Ue07ProjectExportDeviceTest.kt 和上面链接的专项报告、测量数据及脚本。独立追踪，先在真机复现，对照较长尾音，分析音频裁切、AAC 编码延迟和容器时间轴。未充分验证前不要重写导出引擎或扩展 UE-101 范围。

## 九、后续工作顺序

### 阶段一　环境与仓库确认

按第二、三节操作，确认当前分支可构建，核对远程 CI，区分未触发、运行中、失败和通过。

### 阶段二　优先真机体验

检查设备型号、Android 版本、屏幕规格、字体缩放及正式版、Debug、隔离包的 applicationId、versionCode、versionName 和数据保护要求。多设备时显式指定序列号。

**默认 Debug 可能直连生产 AI。** 上一台电脑只在临时构建副本中将 Debug applicationIdSuffix 改为 `.ue101`，该配置未合入仓库。请在本机使用独立临时副本复现，显式构建离线包。

```sh
./gradlew --max-workers=2 -PaiDebugProduction=false :app:assembleDebug :app:assembleDebugAndroidTest
```

安装前核对实际 APK 包名为 `com.pockt48.lrc_to_cc_video.ue101`，对应 BuildConfig 中 AI_USE_FAKE=true、AI_PRODUCTION_ENABLED=false。确认目标设备和包名均正确。仅当目标包不存在时可在已授权测试机全新安装。已有包时保护数据，不直接覆盖。升级种子流程仅限一次性空白模拟器，见专项报告。

### 阶段三　实际 UI/UX 走查

- 遍历六个一级 Tab、所有二级页、空态、错误态。实测上下滑动依赖、预览边界、跳动、遮挡和裁切。
- 小屏、大字体、宽窗口、分屏、键盘弹出关闭和错误反馈。参照 320×568dp、360×640dp、800×480dp 和 1.0、1.3、2.0 倍字号的既有组合。
- 模板连续试用、取消、应用、新建、覆盖、旧模板项目保留项与背景所有权。
- 画布选框拖动和缩放，横竖素材与不同输出方向组合，正方形全屏，连续进出、旋转、前后台切换和原声连续性。
- 离线直播总结与推荐高光完整详情、审核和加入剪辑，手动及 AI 混合编辑、预览、排序和导出。
- 采集必要的脱敏截图、界面结构和测量证据。实际操作后再判定。用 UI/UX 设计师视角记录具体问题及建议。

### 阶段四　回归与修复

```sh
./gradlew --max-workers=2 :app:testDebugUnitTest :app:assembleDebug :app:compileDebugAndroidTestKotlin :app:lintDebug
```

此命令用于构建检查，默认产物不得直接用于离线设备验收。内存不足时拆分运行。仪器测试指定设备、类和方法，不无目标执行所有 connected 测试。单列需要独立 HTTP 夹具的 Release05BackendE2eDeviceTest，不使用生产凭据，不创建真实任务。

对明确的 UE-101 缺陷依次复现、定位根因、补失败测试、最小修复、定向与关联回归、独立复核。不得删除断言、扩大容差或跳过失败任务以取得通过。

### 阶段五　多 Agent 最终评审

由主 Agent 统一协调，按并发能力分批执行，独立审查并按 P0、P1、P2、P3 输出问题、复现与证据，避免并发修改同一宿主文件。

|Agent|职责|
|---|---|
|A|Android 架构、状态管理、生命周期、数据一致性|
|B|Compose、视觉交互、无障碍及多尺寸适配|
|C|模板兼容、草稿、图片生命周期和历史数据保护|
|D|视频播放、方向、音画同步、剪辑及导出|
|E|AI 结果、账号隔离、高光审核、防重复计费|
|F|独立测试、需求覆盖、发布风险|

### 阶段六　发布准备

更新验收记录，准备 PR 标题、描述、变更摘要、实际测试结果、截图与风险。新的提交、推送、创建 PR 和合并 main 均等待用户明确批准。

## 十、建议使用的 Skills

检查本机实际可用能力，有等价工具可替代，缺少单项 Skill 不阻塞整体任务。

- 开发流程包括 using-superpowers、brainstorming、writing-plans、executing-plans、dispatching-parallel-agents、subagent-driven-development、systematic-debugging、test-driven-development、requesting-code-review、receiving-code-review、verification-before-completion。
- Android 包括 android-kotlin-architecture、android-kotlin-compose、android-kotlin-testing、android-architecture-review、android-testing-quality、android-cli、compose-cmp-ui。
- UI/UX 包括 ui-ux-pro-max、impeccable、mobile-android-design、interaction-design、visual-design-foundations、design-system、accessibility-compliance。

## 十一、严格限制

**真实 AI 费用授权为 0 元。**

- 禁止创建真实 AI 分析任务、调用付费 ASR 或 LLM、重新分析生产高光或触发真实计费。
- 不修改生产数据库、服务器配置，不擅自使用真实账号。
- 不卸载、覆盖用户现有应用或清除其数据。不修改、删除原始视频，不 root、绕过沙箱或读取无关私人数据。
- 禁止提交密码、Token、OSS 签名链接、私人素材或未脱敏数据。
- 保留无关工作区修改。不得伪造测试结果、强制推送、自动合并或擅自扩大需求。
- 分开记录真机、模拟器、历史与本机结果，区分通过、失败、未执行与阻塞。

## 十二、交付要求

维护 [ACCEPTANCE.md](ACCEPTANCE.md)，按实际需要在同目录新增或更新 DEVICE-ACCEPTANCE.md、FINAL-REVIEW.md 和 DEFECTS.md。

最终报告包含分支与提交、本机环境及设备、实际测试、真机体验、需求第 7 节逐项核对、缺陷分级、修复及回归证据、历史音频问题、风险和阻塞、是否建议创建 PR、是否满足合并条件以及下一步建议。

## 十三、执行方式

请用中文持续执行，主 Agent 统一协调质量。复杂架构、媒体同步、历史兼容和疑难问题建议高或最高思考强度，常规构建、Git、ADB 与文档可用中等。

无需逐阶段等待确认。真机未连接、ADB 授权、必要登录或权限阻塞时及时告知，并继续不依赖该条件的工作。现在开始同步分支、阅读交接资料、核对环境，随后进入剩余验收。
