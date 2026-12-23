# Issue #171 问题复现记录

## 1. 复现基线

- 仓库：`https://github.com/billjyc/pocket48-lrc-to-mp4-converter`
- 基线：`origin/main` @ `afbd5cd`（已包含提交 `994dc5b`）
- 分支 / worktree：`fix/171-compose-cross-api-tests`（独立 worktree，未改动 `main` 与其他 worktree）
- 构建：`./gradlew :app:assembleDebug :app:assembleDebugAndroidTest`（debug APK + debug androidTest APK）
- 测试包：`com.pockt48.lrc_to_cc_video.debug.test`
- 测试 Runner：`androidx.test.runner.AndroidJUnitRunner`

| 环境 | 设备 | 系统 / API | 分辨率 | 密度 | 系统语言 | 字体比例 | 备注 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| A | `UE10_API28`（`DEVICE-API28-01`） | Android 9 / API 28 | 1080×2340 | 420 dpi | zh-CN | 1.0 | 非 edge-to-edge（root 高度 2151px） |
| B | `UE10_API36`（`DEVICE-API36-01`） | Android 16 / API 36 | 1080×2340 | 420 dpi | zh-CN | 1.0 | edge-to-edge，`-no-window -feature -Vulkan` 启动 |
| C | NOH-AN00（`DEVICE-API31-01`） | Android 12 / API 31 | 1344×2772 | 560 dpi（约 384dp） | zh-Hans-US | 1.0 | 真机，未清除/卸载用户正式应用 |

说明：两个模拟器均使用无窗口 headless 启动（`-no-window -no-audio -no-boot-anim -no-snapshot-save`），仅用于自动化测试，未修改模拟器区域设置（已为 zh-CN）；未修改真机系统语言。仓库中的设备标识均为匿名别名；复现命令里的 `<API28_DEVICE_SERIAL>` 等为真实 adb 序列号占位，不写入仓库。

## 2. 问题一：API 28 时间同步 Tab 点击失败

- 目标测试：`UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen`
- 原失败位置：约第 332 行（`clip.offset.input` 查找）
- 复现命令（修复前）：

```sh
adb -s <API28_DEVICE_SERIAL> shell am instrument -w \
  -e class 'com.pockt48.lrc_to_cc_video.ui.editor.UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen' \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
```

- 失败堆栈摘要（完整输出见 [evidence/baseline-api28-unified-workspace.txt](evidence/baseline-api28-unified-workspace.txt)）：

```text
java.lang.AssertionError: Action performScrollTo() failed.
Reason: Expected exactly '1' node but could not find any node that satisfies: (TestTag = 'clip.offset.input')
  at ...ActionsKt.performScrollTo(Actions.kt:81)
  at ...UnifiedWorkspaceTest.temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen(UnifiedWorkspaceTest.kt:332)
```

- 语义树 / 布局探针摘要（完整日志见 [evidence/probe-api28-tab-bounds.txt](evidence/probe-api28-tab-bounds.txt)）：

```text
# 初始状态
root      = Rect(0, 0, 1080, 2151)
panel     = Rect(0, 1193, 1080, 1990)  # editor-parameters 滚动视口
title     = Rect(42, 1906, 210, 1968)  # 时间设置，可见
tab       = boundsInRoot=Rect(0,0,0,0) positionInRoot=Offset(561, 2000) size=498x126  # 完全被裁剪
# 对 editor-parameters 调用 performScrollToNode(tab) 后：tab bounds 仍为 0（实际滚动的是最近的内层横向 Row）
# 点击后：clip.offset.input 不存在
```

- 根因：
  - 二级 Tab `editor-secondary-tab-时间同步` 位于横向滚动容器 `editor-secondary-tabs`（`WorkspaceTabs.kt` 的 `horizontalScroll`）内，而该横向容器又位于纵向滚动容器 `editor-parameters`（`EditorWorkspaceScreen.kt`）内。
  - Compose 测试的 `performScrollTo()` 只查找目标最近的、带 `ScrollBy` 的滚动父节点，即只驱动横向 `Row`，不会滚动外层纵向面板。
  - API 28 非 edge-to-edge 下可用高度更小（root 2151px，参数面板视口 1193–1990），Tab 初始位于纵向视口之外，`boundsInRoot` 为空；`performClick()` 无法命中目标，面板没有切到「时间同步」，`clip.offset.input` 因此不存在。
  - 对 `editor-parameters` 调用 `performScrollToNode(tab)` 同样无效：该 API 会对匹配到的 Tab 节点调用其自身的最近滚动父节点（仍是横向 Row），不会滚动外层纵向容器。

## 3. 问题二：API 36 时间设置节点不可见

- 目标测试：同上
- 原失败位置：约第 347 行（`onNodeWithText("时间设置").performScrollTo().assertIsDisplayed()`）
- 复现命令（修复前）：

```sh
adb -s <API36_DEVICE_SERIAL> shell am instrument -w \
  -e class 'com.pockt48.lrc_to_cc_video.ui.editor.UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen' \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
```

- 失败堆栈摘要（完整输出见 [evidence/baseline-api36-unified-workspace.txt](evidence/baseline-api36-unified-workspace.txt)）：

```text
java.lang.AssertionError: Assert failed: The component with Text + InputText + EditableText contains '时间设置' (ignoreCase: false) is not displayed!
  at ...AssertionsKt.assertIsDisplayed(Assertions.kt:34)
  at ...UnifiedWorkspaceTest.temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen(UnifiedWorkspaceTest.kt:347)
```

- 语义树 / Insets 探针摘要（完整日志见 [evidence/probe-api36-ime-layout.txt](evidence/probe-api36-ime-layout.txt)）：

```text
# 输入 "1.." 后（软键盘弹出）
imeBottomPx = 883
root        = Rect(0, 0, 1080, 2340)
preview     = Rect(0, 213, 1080, 820)   size=1080x607
toolbar     = Rect(0, 2116, 1080, 2277) size=1080x161
panel       = boundsInRoot=Rect(0,0,0,0) positionInRoot=Offset(0,1233) size=1080x0   # editor-parameters 高度塌缩为 0
title(pos)  = Offset(42, 623)  size=168x61   # 被 0 高度视口裁剪
input(pos)  = Offset(42, 1212) size=996x225
focused     = clip.offset.input

# 切回剪辑面板后（焦点恢复异步拉起 IME）
imeBottomPx = 883
panel       = size=1080x0
# 对标题执行 performScrollTo 后 viewport 仍为 0，目标无法显示
# 收起软键盘后
imeBottomPx = 0
panel       = Rect(0, 1256, 1080, 2116) size=1080x860
title       = 滚动后可完整进入视口；input 可见且保持焦点
```

- 根因：
  - 输入框获得焦点后，API 36 edge-to-edge 模拟器弹出软键盘（IME inset 883px）。`EditorWorkspaceScreen` 内容区使用 `BoxWithConstraints(Modifier.fillMaxSize().padding(insets).imePadding())`，IME padding 压缩可用高度后，竖屏固定高度的预览、播控条、时间轴与顶/底栏占满剩余空间，使 `weight(1f)` 的参数面板（`editor-parameters`）高度塌缩为 0。
  - 切回剪辑面板时，`SyncTool` 通过 `LaunchedEffect` 依据 `rememberSaveable` 的 `offsetFocused` 调用 `requestFocus()` 恢复焦点；系统随后异步重新弹出软键盘，面板再次塌缩为 0。此时任何 `performScrollTo` / 可见性断言都无法让「时间设置」显示。
  - 该现象暴露出真实的竖屏 IME 布局问题（详见 [remaining-issues.md](remaining-issues.md) 的 NEW-01），本次按 Issue #171 范围只修复测试夹具，不修改生产布局。

## 4. 问题三：API 36 大字体作品库条目未进入组合

- 目标测试：`D3ReviewFix390DpUiTest#galleryReachableAt390DpAllFontScalesAndThemes`
- 原失败位置：约第 230 行（查找 `已失效的超长回放作品名称_需要用户确认后再处理.mp4`）
- 复现命令（修复前）：

```sh
adb -s <API36_DEVICE_SERIAL> shell am instrument -w \
  -e class 'com.pockt48.lrc_to_cc_video.ui.reviewfix.D3ReviewFix390DpUiTest#galleryReachableAt390DpAllFontScalesAndThemes' \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
```

- 失败堆栈摘要（完整输出见 [evidence/baseline-api36-gallery.txt](evidence/baseline-api36-gallery.txt)）：

```text
java.lang.AssertionError: Action performScrollTo() failed.
Reason: Expected exactly '1' node but could not find any node that satisfies:
  (Text + InputText + EditableText contains '已失效的超长回放作品名称_需要用户确认后再处理.mp4' as substring)
  at ...ActionsKt.performScrollTo(Actions.kt:81)
  at ...D3ReviewFix390DpUiTest.galleryReachableAt390DpAllFontScalesAndThemes(D3ReviewFix390DpUiTest.kt:230)
```

- 语义树摘要：
  - 作品库列表为 `LazyColumn`（`works-list`）。在 390dp、`fontScale=2.0`、浅色主题下，搜索框与筛选、已完成卡片、未完成分组标题已占满视口，失效作品条目尚未进入 `LazyColumn` 的组合范围，因此语义树中不存在该文本节点。
  - `performScrollTo()` 要求目标节点已经存在于语义树中；节点未组合时直接抛出「could not find any node」。
  - 同配置 `1.0`、`1.5`、`2.0` 深色下条目恰好被预取/组合，因此仅在 `2.0 + 浅色` 复现，与视口高度细微差异一致。
- 对照：同一方法在 API 28 模拟器（`DEVICE-API28-01`）修复前通过（`OK (1 test)`）；修复前 API 28 日志见 `baseline-api28-gallery.txt`（未提交，结果已记录于本报告）。

## 5. 复现结论

| 问题 | 复现环境 | 结果 | 根因归类 |
| --- | --- | --- | --- |
| 问题一 | API 28 模拟器 | FAIL（与 Issue 描述一致） | 嵌套滚动容器的 `performScrollTo` 只驱动最近滚动父节点 |
| 问题二 | API 36 模拟器 | FAIL（与 Issue 描述一致） | IME inset 导致面板高度塌缩 + 焦点恢复异步拉起 IME 与滚动断言竞争 |
| 问题三 | API 36 模拟器 | FAIL（与 Issue 描述一致） | `LazyColumn` 目标条目未组合即调用 `performScrollTo` |

三处问题均已复现，且均属于测试夹具对语义树/滚动范围/IME 状态假设不稳健；其中问题二的 IME 塌缩同时暴露了一个独立的竖屏生产布局问题（NEW-01），见 [remaining-issues.md](remaining-issues.md)。
