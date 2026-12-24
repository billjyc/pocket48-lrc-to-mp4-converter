# UE-101 合并前修复与复验

PR #185 已创建。[后续 OBS-02 对照与影响范围](OBS-02.md)单列，以下保留提交前的验收记录。

2026-12-24 · Android 仓库 `billjyc/pocket48-lrc-to-mp4-converter` · 分支 `codex/ue-101-editor-workspace`

交接提交和本地 HEAD 为 `78c303ab7b5765d39f366e82df53c68f9f90dfbf`。本轮保留交接之后未提交的源码、用例和取证材料。此前四项 P1 的修复记录见[前一轮复验](REVIEW-REGRESSION.md)。本页单独记录此后一次合并评审发现的 1 项 P1、4 项 P2 及复核扩展。

**建议提交完整改动后创建 PR，暂缓直接合并。** 本轮 1 项 P1、4 项 P2 和独立复核补充项均已修复，终审未发现本轮新增的 P0 或 P1。合并候选已通过本地检查。仍需在远端 CI 核实提交内容，并确认 [OBS-02](DEFECTS.md#尚未解决) 在旧系统真机上的影响。该问题在交接版和此前修复版的 API 28 模拟器上都出现过，本轮未重新验证该编码器。

## 缺陷、修复前证据与复验入口

|级别与场景|修复前观察|保护措施及项目内回归测试|
|---|---|---|
|P1 可读旧稿无法保存|API 28 截断迁移日志后，连续两次重启保存均报无法核对迁移日志，行高停在 34，预期 57|ProjectDraftStoreRecoveryTest.mergeGateLegacyCanRetryAfterTornJournal 验证保留损坏原文、旧版备份、索引完成、两次可保存。先通过 AtomicFile 恢复备份，写新日志前隔离确认损坏的内容，不能证明归属的文件不按残缺清单回收|
|P2 试用模板与视频恢复交错|JVM 中试用仍为纯弹幕，实际已为合成，确认失败，行高仍为 34|EditorViewModelTest.mergeGateSlowTemplateDuringVideoVerification。加载后按项目、序号和最新模式重新投影。恢复、回放、手选素材路径统一，真实外部冲突仍拒绝覆盖|
|P2 审核写入中会话过期|JVM 中保存标志一直为真，重登后无法进入审核，已忽略的结果仍显示待处理|AiWorkspaceViewModelTest.mergeGateSessionExpiresWhileSaving 和 reloginWaitsForPendingReviewSaveBeforeReopeningAndEditing 同时覆盖登录先完成及保存先完成。同账号先等本地写完，再读取审核决定，加载期间禁用操作|
|P2 重开终态结果仍读旧版|JVM 中重开查询次数为 0，预期 v3，实际 v2|AiWorkspaceViewModelTest.mergeGateReopenResultsObservesUpdatedVersion。隐藏后显式重开才补一次结果查询，保留当前标签，不创建分析任务、不重复声明或完成上传。进入审核后丢弃这次刷新|
|P2 导入成功回执打断后续审核|API 28 用户编辑另一条高光时导航计数为 1，预期 0。进入审核再返回也复现|ClipsPanelWorkflowTest.delayedAiClipSuccessAcknowledgesSaveWithoutLeavingAnotherReview 等。项目与请求号相符才确认回执。只有一直留在原版本的高光列表才跳转，切审核、总结或结果升版都保留当前页面|

### 多 Agent 复核补充

- 数据恢复。API 28 的空对象日志保存失败、缺少名称的待迁移清单覆盖可读旧稿均已在修复前复现。现在重放前完整解码候选，拒绝异项目或不支持的版本。覆盖只剩 `.bak`、备份与半写基底共存、空备份、短备份、缺字段和无效画幅。原子写入 v1 备份后回读核验，保留首份有效备份。隔离失败或 I/O 错误时不强行重写。
- AI。重开后立即进入审核，原实现把审核依据从 v2 换到 v3，JVM 已复现。结果仅在仍处于对应结果页时接收。API 28 上审核加载中的两个提交按钮原先仍可点击，已验证禁用语义。预览与批量导出返回审核入口也遵循相同条件。
- 模板。增加尺寸查询中、预览后绑定回放、相册导入未完成时开始试用、绑定写入尚未返回时立即确认等时序。绑定写入与本地修订更新和模板确认共用互斥锁，单独检验外部修改不会被覆盖。
- 工作台。无效的导出范围不会因宿主重建而打断普通播放和独立片段定位。方向用例执行生产的区间同步逻辑。先应用模板后载入不同画幅的原片，若 Fit 留白使内容完全落在画布外，在「画面 → 视频区域」提示重置，仅用户点击后才修改样式。用例验证重置后的导出计划。
- 媒体。复核累计帧、末段脉冲、提前截断和源音轨编辑。此前的软件 AVC 崩溃仍按 [OBS-02](DEFECTS.md#尚未解决) 独立跟踪。

## 验收方式

普通 Debug 仅用于本地构建检查。设备使用独立临时副本，分别改 Debug 后缀为 `.ue101final` 与 `.ue101accept`，均在 `com.pockt48.lrc_to_cc_video` 下。前者是首轮，后者包含空尺寸保护、结果升版回执和绑定写入同步。安装前逐文件比对 main、test、androidTest，检查应用和测试 APK 的包名、签名一致性、测试目标、Fake 开启和生产服务关闭。真机按设备型号及 API 限定目标，检查新后缀未被占用，并用拒绝替换的安装方式。未卸载或清空已有应用，未读私人项目，未使用生产账号、真实分析或付费服务。真实 AI 费用 0 元。

```sh
./gradlew --offline --max-workers=2 --build-cache :app:testDebugUnitTest --rerun :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --continue
# 以下设备构建命令仅在已更改 applicationIdSuffix 的副本中执行
./gradlew --offline --max-workers=2 --build-cache -PaiDebugProduction=false :app:assembleDebug :app:assembleDebugAndroidTest
# 导出证据通过宿主复算，重复批次只核对 06–08
python3 docs/design/editor-workspace/verify_audio_tail.py DIR --require-before --review-edits
python3 docs/design/editor-workspace/verify_audio_tail.py DIR --require-before --tail-only
```

仪器测试按清单的批次通过 AndroidJUnitRunner 的 class 参数指定到类或方法。逐项配对开始与结束状态码，校验批次总数，将失败、错误、忽略和假设跳过与通过分开。未运行需要独立 HTTP 夹具的 Release05BackendE2eDeviceTest。此前的隔离升级、HTTP 端到端和人工走查证据沿用[上轮说明](FINAL-REVIEW.md)，不计入本轮。

## 本机证据与覆盖范围

[修复前的失败断言](evidence/merge-regression/before.tsv) 记录了最初 4 条失败探针、5 条 API 28 失败断言，以及一次中间版本的 JVM 失败。用例已放入项目的 `app/src/test` 和 `app/src/androidTest`，保留现有断言和精度阈值。首轮与最终包由同一台华为 NOH-AN00、Android 12 / API 31 执行。两个临时模拟器版本为 API 28 和 API 36。

[安装包摘要](evidence/merge-regression/builds.tsv) 中的源文件摘要按 `app/src` 下相对路径排序，每行记录文件 SHA-256、两个空格、相对路径和换行，排除 Finder 的 `.DS_Store`，对 UTF-8 清单再次计算 SHA-256。构建副本只调整了 Debug 后缀并通过 Gradle 参数启用 Fake。工作树中的构建配置未切换到隔离包。

|轮次|JVM|华为 API 31|API 28|API 36|
|---|---|---|---|---|
|[首轮 .ue101final](evidence/merge-regression/initial-tests.tsv)|1,301|240 次，去重 233 项，含前一轮全部 219 项|31 项|31 项专项与 10 项导出|
|[最终 .ue101accept](evidence/merge-regression/final-tests.tsv)|1,303|243 次，去重 236 项，含首轮全部 233 项|27 项|27 项|

两轮记录均无失败、错误、忽略或跳过。最终包独立覆盖上次验收的 219 项真机测试，增加 17 项。JVM 较此前 1,293 项增加 10 项。首轮包含两种模拟器的跨页审核、旋转和画布恢复，最终包在两种模拟器上各执行 25 项草稿恢复和 2 项结果升版回执测试。模拟器已关闭。两套真机隔离包均保留，未覆盖旧应用。

抽查最终包的 19 张夹具截图中的三张。[横屏剪辑](evidence/merge-regression/844x390-landscape-dark-panel-clips.png)的预览和操作分栏，第一条片段的定位、预览、编辑、删除可见。[双倍字号](evidence/merge-regression/360x740-dark-font2-panel-clips.png)下这四个操作仍可见，完整毫秒区间和总时长需横滑查看，沿用 OBS-01 的 P3 记录。[高光审核](evidence/merge-regression/390x844-dark-font1-ai-review.png)的忽略与保留片段固定在底部，区间输入通过滚动访问。绿色画布与黑色原片占位为测试夹具。未实测真人读屏。

### 非整帧合并音频

首轮的[真机第一批](evidence/merge-regression/initial-phone31.json)、[第二批](evidence/merge-regression/initial-phone31-repeat2.json)、[第三批](evidence/merge-regression/initial-phone31-repeat3.json)及 [API 36 导出](evidence/merge-regression/initial-avd36.json)均通过。最终包的[真机第一批](evidence/merge-regression/final-phone31.json)、[第二批](evidence/merge-regression/final-phone31-repeat2.json)、[第三批](evidence/merge-regression/final-phone31-repeat3.json)各自复算，06 均为 91 帧，短尾位于 [3005, 3020) ms，长度 15 ms，能量比 0.998286。越过 1 ms 保护窗后，区间外能量比 0.00000002。07 的长尾为 [3005, 3105) ms，08 未引入下一段脉冲。仅使用合成测试素材，未以软件波形代替真人听感结论。

### 需求第 7 节核对

沿用[批准的验收清单](../../superpowers/specs/2026-12-24-editor-workspace-design.md#7-验收清单)和[历史分项说明](FINAL-REVIEW.md#需求第-7-节逐项核对)。以下是本轮证据的适用边界。

|编号|结论与限制|
|---|---|
|UI-01|所测配置通过。工作台几何测试按帧检查预览位置与高度，仍采用 0 px 容差。|
|UI-02|部分覆盖。真机验证输入法、窄窗口、大字号，未在系统分屏及折叠屏走查。|
|TPL-01|隔离项目中的模板管理、编辑与重开通过，未接触私人模板。|
|TPL-02|试用前后自动恢复原片、绑定回放、导入视频、确认、取消与外部冲突有定向用例，绑定写入与确认并发由 JVM 控制调度。|
|TPL-03|模板兼容和草稿恢复有回归证据，未执行真实私人历史库迁移。|
|STYLE-01|参数编辑、工作台切页与输入法回归通过。旧项目和默认值保留的 JVM 测试继续执行。|
|CANVAS-01|视频与弹幕区域、Fit 画外恢复和重置后的导出计划通过。画外时需用户主动选择重置或调整。|
|FULL-01|部分覆盖。补测无效导出区间下横竖屏重建、普通播放和独立片段预览。未验证全部厂商策略或真人听感。|
|VIDEO-01|部分覆盖。素材绑定、视频面板和项目切换有隔离回归。未连接生产回放或真实相册。|
|AI-01|仅离线范围。重开同步、同账号重登、结果身份与迟到回执使用 Fake 或可控仓库，真实账号及付费链路未运行。|
|CLIP-01|手动和 AI 片段、保存回执、编辑、预览、删除撤销、导出与尾音复算有覆盖。|
|REG-01|部分覆盖。通过本地构建及合并候选测试，未执行正式发布签名升级、远端 CI 或整套后端测试。|

### 合并候选

关联分支与远端开发分支提交一致。远端 `main` 为 `dfdf3e4ff90010f566fa09a190f35c0267cf932a`，两侧各有 2 个独立提交。主线自共同祖先只改动 `.github/workflows/android.yml`。以 `git merge-tree --write-tree origin/main HEAD` 创建无冲突候选，在临时目录加入当前源码、测试与文档，核对主线工作流文件和应用源码。未切换分支、更新索引或合并本地分支。

- 候选按 `.github/ci/smoke-tests.txt` 筛选的 57 项测试全部通过。独立全量执行与工作树的 [155 个测试类](evidence/merge-regression/jvm.tsv)统计一致，1,303 项通过，无失败、错误和跳过。冒烟测试包含在全量用例中。
- 两处均完成 `assembleDebug`、`assembleDebugAndroidTest`、`lintDebug`。Lint 无错误，273 条警告，2 条提示。与上一轮候选按检查 ID、严重性和消息对比，增加的 7 条均为依赖可升级提醒。未更改依赖或压制检查。
- 本地使用 JDK 20、离线依赖和 Gradle 缓存，工作流指定 JDK 25。截至核对时，开发分支没有关联 PR，交接提交没有 PR 工作流运行记录。工作树修改未提交，远端代码不含本轮修复。
- 候选包含 8 个未跟踪的源文件与测试，涵盖合并 AAC、MP4 音轨编辑、样片和画布用例。后续提交应包含这些文件与验收文档，单独提交已跟踪差异会遗漏实现。工作区原有 JVM 崩溃与回放日志未包含在候选中。

### PR 准备

建议标题为「UE-101 重构编辑工作台，修复草稿恢复、AI 审核竞态和非整帧尾音」。沿用[变更摘要](FINAL-REVIEW.md#pr-草稿)，补充本页五项修复、模拟器边界、真机报告与截图。按交接授权范围，仅评估合并条件，未提交、推送、创建 PR 或合并。
