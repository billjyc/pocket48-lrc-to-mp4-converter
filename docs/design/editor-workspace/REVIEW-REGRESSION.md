# UE-101 评审修复与二次验收

[合并前终审、1 项 P1 和 4 项 P2 修复、最终隔离包复验](MERGE-REVIEW.md) · 以下为此前记录。

2026-12-24 · 分支 `codex/ue-101-editor-workspace` · 交接提交 `78c303ab7b5765d39f366e82df53c68f9f90dfbf` 与本机工作树

本轮按[上一轮的失败断言](evidence/review-regression/before.tsv)复测。七条探针覆盖的行为均已加入项目测试，其中部分用例更名并扩充反例。清单提交后的索引失败沿用既有设备故障用例，更新了提交结果断言，并保留清单写入前失败的独立断言。原 [12 项需求验收表](FINAL-REVIEW.md#需求第-7-节逐项核对) 和 [ISSUE-01 首轮诊断](ISSUE-01.md) 供对照。

## 四项 P1

|问题|修复与关键结果|复验位置|
|---|---|---|
|覆盖模板保存了未见样式|取消冲突试用后首次保存先显示外部修订，不写模板。再次确认才把行高从 34 更新到 57。|EditorViewModelTest 的「取消冲突试用后须重新确认最新预览才能覆盖模板」|
|换片后重试误写旧高光|在提交和冲突重放两条路径核对草稿素材 ID、当前预览和指纹。冲突后重新校验原片。换片、同修订移除的连续三次尝试都未更新草稿。手动新建片段同样核验，纯弹幕项目仍可新建。|EditorViewModelTest 的原片更换、移除及手动片段用例|
|忽略尚未保存时返回可导入|本地审核写完前拦截离开审核页和导入。保存失败保留输入，重试成功后导入已保存区间。新版结果同步等待本地写入，避免旧回调留下永久保存中状态。|AiWorkspaceViewModelTest 的 backDuring 系列与 newerSnapshotDuringRejectWaitsForLocalSaveAndKeepsReviewNavigable，设备 AiWorkspaceScreenTest 的 resultImportStaysDisabledDuringReviewSaveAndAfterRejection|
|旧草稿已提交却提示失败|条件提交以清单为准。索引失败仍发布已提交的修订和项目图片，保留日志补建索引。未提交的条件编辑不在重启时重放。|ProjectDraftStoreRecoveryTest 的 v1BackgroundCommitSurvivesIndexFailureAndReopensAfterRepair、failedConditionalCommitIsNotAppliedByRestart|

二审补查了三类迁移故障。首次恢复在锁内先重放，旧日志引用缺失的背景或弹幕文件时保留可读的 v1 清单。同进程重试替换日志时，先核对其他清单、备份、待重放日志的引用，再清理无主副本。故障注入在存储层执行，模板界面的提交与取消另有 ViewModel 用例，尚未在真机上通过弹窗操作同时触发索引故障。

## 其他修复

- 画幅变化或从填充切换到适应时，按原片显示尺寸检查内容交集，仅对完全不可见的轴居中。试用期间原片元数据晚到时，先刷新预览再允许确认。覆盖初始 1280×720、下移 75%、切换 720×1280 的复现条件。
- 帧率按顺序写入。连续失败回到最后持久化的值，帧率重试成功保留待处理的样式错误。帧率与样式的失败顺序和恢复顺序均有测试。
- 无本地素材或同指纹旧素材不可用时，重关联后保留符合账号、项目、直播和任务约束的云结果，导入仍单独检查素材。取消失败后返回与轮询保留失败原因和重试能力，过期响应不能倒退任务状态。
- 为横向片段卡片的编辑、删除操作补齐带标题的读屏描述。窄屏测试按布局像素反算密度，先断言 360 和 390dp，再点击真实画面面板。工作台横版试用进入全屏、旋转返回后保留候选与原工具。此项使用真实界面、试用控制器及本地状态夹具，实际视频表面和播放另测。

## 合成样片和音频边界

所有输入均来自仓库合成素材。09–12 仅调整副本的 MP4 元数据，不改写源文件及原有 AAC 样本。下表 06–12 均按正常播放和忽略编辑列表解码。07 的双模式校验由设备测试执行，宿主 JSON 仅记录其正常播放结果。下表为华为 API 31 正常播放结果，功率比以接缝两侧较低的一侧为基准。

|场景|结果|
|---|---|
|06 非整帧短尾|三轮均为 91 帧，末段脉冲位于 [3005, 3020) ms，保留能量比 0.998286，1ms 保护窗后越界能量比 0.00000002|
|07 长尾、08 提前截止|三轮分别为 100ms 和无尾部脉冲，08 的尾部能量比为 0|
|09 原片编辑止于 1950ms|保留中间 25ms 静音，静音窗功率比 0.00066804|
|10 两条音轨分别延迟 1024、4095 帧|仅出现 [1015, 1115) ms 同步脉冲，正常和忽略编辑列表两次解码的越界能量比均为 0|
|11 整包跨入空编辑|静音窗功率比 0.00021049，首个超过阈值的采样在第 9 帧（48kHz）|
|12 长裁切首包|静音窗功率比 0.00053349，首个超过阈值的采样在第 17 帧，约 0.35ms|

同一原片中源时间和输出时间都连续的段共用音频解码窗口，保留视频、弹幕、重叠和乱序语义。`reviewProbeAdjacentCuts` 对比实际分段入口的完整 48,510 个源帧索引，包含原先遗漏的 443425。它验证源帧选择，未逐字节截取编码器输入。绕开该入口各建一个独立窗口不具备连续性保证。

API 36 的长裁切首次测得首个有效采样在第 1507 帧。仅修复负时间戳后提前到第 560 帧，仍未达 5ms 限制。最终让 AAC 保留重叠窗所需的前置包，再按原轨道的编辑区间取 PCM，测得第 17 帧。空编辑测试第一次因夹具的 free 长度错误无法导入，修正夹具后复现冷启动延迟，最终通过。上述开发失败均不计入正式复验数。

`Mp4AudioEdits` 依赖 Media3 1.11.1 的 MP4 叶节点读取方式。对可处理的单段 AAC 及尾部空编辑，先保存轨道时序，仅在音频提取器的私有缓冲区使用恒等编辑。其他编辑列表仍由 Media3 解析。升级 Media3 时需复测 06–12，尤其是编辑表结构、预卷和轨道选择。未穷举所有封装、编码器和多段编辑组合。

[华为首轮](evidence/review-regression/phone31.json) · [第二轮](evidence/review-regression/phone31-repeat2.json) · [第三轮](evidence/review-regression/phone31-repeat3.json) · [API 36](evidence/review-regression/avd36.json)

## 构建与隔离

工作树运行以下离线检查。普通 Debug 产物仅做构建验证。安装包来自临时副本，将 Debug 后缀设为 `.ue101rev`，独立构建主程序和测试包。安装前逐文件比对源码，校验包名、目标包、签名一致、AI_USE_FAKE 为 true、AI_PRODUCTION_ENABLED 为 false。华为 NOH-AN00 使用 API 31、1344×2772、560dpi、字号 1.0。仅全新安装，保留既有应用和数据。真实 AI 费用为 0 元。

```sh
./gradlew --offline --max-workers=1 :app:testDebugUnitTest :app:assembleDebug :app:compileDebugAndroidTestKotlin
./gradlew --offline --max-workers=1 :app:lintDebug
# 仅在已变更后缀的构建副本执行
./gradlew --offline --max-workers=2 -PaiDebugProduction=false :app:assembleDebug :app:assembleDebugAndroidTest
# 从 Ue07ProjectExportDeviceTest 指定样片的取证目录复算
python3 docs/design/editor-workspace/verify_audio_tail.py DIR --require-before --review-edits
python3 docs/design/editor-workspace/verify_audio_tail.py REPEAT_DIR --require-before --tail-only
```

本机为 macOS 27.2 arm64、OpenJDK 20、Gradle 9.6.0。项目构建与仪器测试编译通过，[155 个测试类的 1,293 项 JVM 用例](evidence/review-regression/jvm.tsv) 全部通过，失败、错误、跳过均为 0。相对上轮 1,265 项净增 28 项。Lint 为 0 错误、273 警告、2 提示。未用普通 Debug 产物连接生产服务。

## 设备记录与范围

华为真机共 226 次通过，去重 219 项，其中上一轮 208 项全部覆盖，新增 11 项。失败、错误、忽略、跳过均为 0。包含 48 项离线 AI 界面用例，39 项片段与草稿恢复用例，以及输入法、模板、画面、播放、方向、导出与错误恢复等场景。真机第一轮使用与临时副本逐文件核对的源码。此后仅为 API 28 修改了仪器测试的故障注入方式，未替换真机安装包。

本次截取 19 张测试界面，选取三张合成场景留档。[横屏剪辑](evidence/review-regression/844x390-landscape-dark-panel-clips.png)中预览与片段工具并排，定位、预览、编辑、删除均可见。[双倍字号](evidence/review-regression/360x740-dark-font2-panel-clips.png)下时长和片段区间需横滑。[高光审核](evidence/review-regression/390x844-dark-font1-ai-review.png)中忽略和保留操作固定在底部，剪辑范围通过滚动访问。截图来自测试宿主，画面底色和原片预览占位符为夹具。

[逐项记录](evidence/review-regression/tests.tsv) 按设备和运行批次分列，保留重复执行。API 36 一批验证 4 项新音频场景与 16 项草稿恢复，另一批验证全部 10 项导出场景，两批共 30 次，去重 26 项。API 28 的 16 项草稿恢复均通过。API 28 首次无法通过阻断 .new 文件模拟失败，旧式 AtomicFile 使用 .bak，改为仅在该测试创建的临时目录限制改名和覆盖。真机及 API 36 采用 .new 路径，旧系统兼容调整仅在测试端，生产代码相同。API 28 未复测已知的软件 AVC 编码器崩溃。两个一次性模拟器均已关闭。

## 二审和合并建议

多 Agent 按编辑器、AI、草稿、界面和音频分别复核，修复新增发现后，再由独立审查者对四项 P1 和音频边界做终审。四项原始 P1 可关闭，所测路径未发现新的 P0 或 P1 阻断。P2 补充项的范围及对照见上表。此前 [OBS-02 与 OBS-01](DEFECTS.md#尚未解决) 仍单列，旧系统编码影响范围按潜在 P1 跟踪，双倍字号的精确时间需横滑查看按 P3 跟踪。未验证真人读屏、真实扬声器听感、系统分屏、真实账号或私人项目升级。

建议经授权后创建草稿 PR，暂缓合并。已核对交接提交的 GitHub Actions，push 和 pull_request 均无运行记录。本轮本地修改尚未提交、推送或触发远端 CI。优先用旧系统真机复核编码器，再结合 PR 的 CI 和人工体验决定是否合并。
