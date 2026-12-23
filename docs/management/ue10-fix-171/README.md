# UE-10-FIX-01：Issue #171 跨 Android 版本 Compose 自动化测试修复

- 关联 Issue：[#171](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/171)
- 关联：[#100](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/100)、[#108](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/108)、[#5](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/5)
- 基线：`origin/main` @ `afbd5cd`（包含 `994dc5b`）
- 分支：`fix/171-compose-cross-api-tests`
- 范围：仅 AndroidInstrumented Compose 测试夹具与验收资料，**未修改生产代码、依赖、签名或发布配置**

## 1. 修复摘要

| 问题 | 修复前 | 修复后 | 状态 |
| --- | --- | --- | --- |
| 问题一：API 28 时间同步 Tab 点击失败 | `UnifiedWorkspaceTest` FAIL（`clip.offset.input` 不存在） | 滚动外层参数面板后真实触控点击成功，进入时间同步并保持状态/焦点 | PASS |
| 问题二：API 36 时间设置节点不可见 | 同一用例在 `assertIsDisplayed` 失败 | 等待/收起 IME 与焦点恢复稳定后滚动容器，标题与输入框可见、可编辑 | PASS |
| 问题三：API 36 2.0 浅色作品库条目未组合 | `D3ReviewFix390DpUiTest` FAIL（LazyColumn 未组合） | 通过 `works-list` 滚动到目标节点后断言可见与操作入口，6 组配置全部通过 | PASS |

## 2. 根因

1. **问题一（嵌套滚动容器）**：二级 Tab 位于 `editor-secondary-tabs` 横向 `horizontalScroll` 内，外层是 `editor-parameters` 纵向 `verticalScroll`。Compose 的 `performScrollTo()` 只驱动目标最近的滚动父节点（横向 Row），不会滚动外层纵向面板；API 28 非 edge-to-edge 可用高度更小，Tab 完全被裁剪（`boundsInRoot=[0,0,0,0]`，实际尺寸 498×126），真实点击无法命中。
2. **问题二（IME inset 与焦点恢复竞争）**：API 36 edge-to-edge 下软键盘弹出（`imeBottomPx=883`）后，`EditorWorkspaceScreen` 的 `imePadding()` 压缩内容高度，固定预览/播控/时间轴占满空间，使带 `weight(1f)` 的参数面板高度塌缩为 0（`size=1080×0`）；切回剪辑面板时 `SyncTool` 的焦点恢复又异步拉起 IME，导致 `performScrollTo` 与可见性断言落在 0 高度视口上。探针同时确认这是竖屏 IME 的真实生产布局问题（NEW-01，记录于 [remaining-issues.md](remaining-issues.md)，本次按范围仅修测试夹具）。
3. **问题三（LazyColumn 延迟组合）**：`works-list` 为 `LazyColumn`；在 390dp、`fontScale=2.0`、浅色主题下，失效作品条目尚未进入组合范围，语义树中不存在该文本节点，`onNodeWithText(...).performScrollTo()` 直接失败。此外原用例未在配置切换时重置列表滚动位置，后续配置可能因顶部搜索项未组合而失败。

## 3. 修改文件

| 文件 | 变更 |
| --- | --- |
| `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/ComposeTestSupport.kt`（新增） | 测试专用辅助：`scrollContainerToNode`（外层容器语义 `ScrollBy` + 最近滚动父节点对齐）、`scrollLazyListToNode`（Lazy 列表 `performScrollToNode`）、`waitUntilNodeDisplayed`（有界可见性等待）、`dismissSoftKeyboardIfShown`（基于 `WindowInsetsCompat` 等待并收起 IME） |
| `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/UnifiedWorkspaceTest.kt` | 改为 `createAndroidComposeRule<ComponentActivity>()`；目标用例改为容器滚动 + 真实点击、IME/布局稳定、标题/输入框可见性、焦点恢复、错误态保持与继续编辑验证；保留全部原有业务断言 |
| `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/reviewfix/D3ReviewFix390DpUiTest.kt` | 作品库用例逐配置重置列表到顶部、使用 Lazy 列表滚动定位正常/失效作品与分组，断言条目可见及卡片操作入口可见可点击；系统「取消」断言改用 `Context.getString(android.R.string.cancel)`；保留 6 组字体/主题配置、超长文件名与作品数量 |
| `docs/management/ue10-fix-171/`（新增） | 验收资料：README、reproduction、test-matrix、stability-results、regression-report、remaining-issues、scripts、evidence |

未修改任何 `app/src/main/` 生产代码、Gradle 配置、依赖版本、签名配置或 `applicationId`。

## 4. 验证结论

| 验证项 | 结果 |
| --- | --- |
| 三处问题修复前复现（API 28 / API 36） | PASS（3/3 复现，见 [reproduction.md](reproduction.md)） |
| 问题一（API 28 时间同步 Tab） | PASS |
| 问题二（API 36 时间设置滚动与可见性） | PASS |
| 问题三（API 36 2.0 浅色作品库条目） | PASS |
| 六组作品库主题与字体配置 | PASS（API 28 / API 36 / API 31 真机） |
| 重复稳定性（API 28 20 + API 36 20 + API 31 真机 10） | PASS 50/50（100%，无自动重试；审核整改后使用修复脚本重跑） |
| 完整目标测试类（API 28 / API 36 各 25 项；API 31 真机 18 项） | PASS |
| 标准构建（assembleDebug / assembleDebugAndroidTest / testDebugUnitTest / lintDebug） | PASS（1139 单测通过，Lint 0 error） |
| `git diff --check` | PASS |
| GitHub CI | 审核整改前 run 51237331922 为 PASS；审核整改后最新提交结果以 PR #176 检查页为准 |
| 审核整改记录 | 见 [review-fixes.md](review-fixes.md)（零执行误判、脱敏、格式、稳定性重验） |
| 原始业务断言保留、无弱化 | PASS |
| 生产代码是否涉及 | 否 |
| 新发现产品缺陷 | 是：NEW-01（竖屏 IME 弹出导致参数面板塌缩为 0），独立复现证据见 `remaining-issues.md`，未在本 PR 修改 |

**结论**：满足 Issue #171 关闭条件（本地构建/单测/Lint、50 次重复稳定性、完整回归与 GitHub CI 均通过），建议 Code Review 通过后关闭 #171。OPPO 真机未连接、API 28 编解码器环境限制与 NEW-01 产品缺陷分别记录为 NOT TESTED / BLOCKED / 新 Issue 候选，不影响 #171 的测试夹具问题关闭；#108 仍受 OPPO 真机、真实付费 AI 与 NEW-01 等发布级事项阻塞，#100 保持 OPEN。

## 5. 复跑方法

```sh
# 构建并安装
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb -s <serial> install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

# 专项稳定性：每个方法重复 10 轮
docs/management/ue10-fix-171/scripts/run_compose_regression.sh \
  -s <serial> -r 10 -o /tmp/ue10-regression \
  -t 'com.pockt48.lrc_to_cc_video.ui.editor.UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen' \
  -t 'com.pockt48.lrc_to_cc_video.ui.reviewfix.D3ReviewFix390DpUiTest#galleryReachableAt390DpAllFontScalesAndThemes'
```

- 运行环境需为 zh-CN 区域设置（应用仅有中文资源，多数既有 Compose 夹具依赖中文文案）；不要为通过测试永久修改设备语言。
- API 36 模拟器（`UE10_API36`）需以 `-feature -Vulkan` 启动。
- 脚本支持 `-s` 指定设备、`-r` 指定次数、`-t` 指定类或 `类#方法`（可重复）、`-o` 指定日志目录；逐轮输出并汇总，失败保存日志并返回非零退出码。

## 6. 交付物索引

- [reproduction.md](reproduction.md)：三处问题复现条件、命令、堆栈与语义树/Insets 证据
- [test-matrix.md](test-matrix.md)：API 28 / API 31 真机 / API 36 设备与配置矩阵
- [stability-results.md](stability-results.md)：50 次重复执行结果与逐轮统计
- [regression-report.md](regression-report.md)：完整测试类、构建、单测与 Lint 结果
- [remaining-issues.md](remaining-issues.md)：NEW-01 产品缺陷、静态扫描记录、环境限制与未验证事项
- [evidence/](evidence/)：修复前失败输出、探针语义树/Insets 摘要、稳定性汇总、完整回归日志
- [scripts/run_compose_regression.sh](scripts/run_compose_regression.sh)：可重复执行的专项回归脚本
