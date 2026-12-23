# PR #178 第二轮整改记录（同步 main、滚动位置恢复、API 28 MediaStore 权限）

- 分支：`fix/editor-ime-viewport-collapse`
- 关联 Issue：#177
- PR：#178（Draft，保持 Draft，不自动合并/关闭）

## 1. 同步 main 与 #176 合并验证

- `git fetch origin` 后合并 `origin/main`（合并提交：`merge: sync latest main including PR #176`），PR #176（Issue #171 测试兼容性修复）已包含在 main。
- 合并结果：无冲突；保留 PR #178 全部 IME 布局修复与 PR #176 全部测试修复（`ComposeTestSupport`、`UnifiedWorkspaceTest`、`D3ReviewFix390DpUiTest`、回归脚本等）。
- 原失败项复验（独立 instrumentation 进程，无自动重试）：
  - API 36 `D3ReviewFix390DpUiTest#galleryReachableAt390DpAllFontScalesAndThemes`：**5/5 PASS**（证据：[evidence/d3-gallery-api36-repeat5.txt](evidence/d3-gallery-api36-repeat5.txt)）。
  - API 28 `UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen`：**5/5 PASS**（证据：[evidence/unified-workspace-api28-repeat5.txt](evidence/unified-workspace-api28-repeat5.txt)）。
- 结论：#176 合并后两项历史失败均消失，无需额外归类或修复。

## 2. IME 滚动位置恢复验证（任务 B）

### 2.1 行为分析与设计

阅读 `EditorWorkspaceScreen.kt` 的参数面板滚动容器（`rememberScrollState` + `verticalScroll` + `SaveableStateProvider`）、`ImeFocusSupport.kt`、`EditorImeLayoutTest.kt` 后确认三个阶段：

1. 聚焦前：测试主动向下滚动使输入框靠近视口顶部，ScrollState 处于非零位置（远离顶部）。
2. IME 弹出稳定后：面板高度压缩，为保持聚焦输入框与错误提示可见，`BringIntoViewRequester` 触发必要向下滚动；`maxScrollValue` 随视口缩小而增大。
3. IME 收起后：面板视口恢复，`maxScrollValue` 收缩；ScrollState 保留必要滚动后的位置并在新范围内合法 clamp；输入框、错误提示、焦点与值保持。

在测试实现过程中发现并修复了一个真实滚动跳跃：

- 第一轮实现中，IME 收起时 `rememberImeAwareBringIntoView` 会因 `imeVisible` 变为 false 再次触发 `bringIntoView`，导致字体 2.0 下收起后额外向上滚动 63px；已改为仅在“首次/重新聚焦”或“IME 刚弹出”时触发。
- 底部面板栏在 IME 可见时移除了 `navigationBarsPadding()`，收起时该 padding 恢复造成一帧视口高度瞬变，使 ScrollState 被提前 clamp 到 1748 而非最终 1811；已改为底部面板栏始终保留 `navigationBarsPadding()`，视口高度随 IME inset 单调变化，收起后合法 clamp 至 1811。

### 2.2 实测滚动数据（`value/maxValue`，px）

| API | 字体 | 宽度 | 弹出前 | 弹出后（IME 可见+错误） | 收起后 | 结果 |
| --- | --- | --- | --- | --- | --- | --- |
| 36 | 1.0 | 默认 411dp | 909 / 1232 | 1114 / 1599 | 1114 / 1190 | PASS |
| 36 | 2.0 | 360dp 窄宽 | 1487 / 1979 | 1880 / 2427 | 1811 / 1811 | PASS |
| 35 | 1.0 | 默认 411dp | 914 / 1237 | 1113 / 1598 | 1113 / 1195 | PASS |
| 35 | 2.0 | 360dp 窄宽 | 1492 / 1984 | 1880 / 2426 | 1816 / 1816 | PASS |
| 28 | 1.0 | 默认 411dp | 980 / 1303 | 1122 / 1607 | 1122 / 1261 | PASS |
| 28 | 2.0 | 360dp 窄宽 | 1572 / 2067 | 1898 / 2451 | 1898 / 1899 | PASS |

说明：
- 弹出前均 >0；收起后均 >0，未重置到顶部。
- 收起后位置等于“IME 阶段必要滚动值”在恢复后 `maxValue` 内的合法 clamp（容差 1px）；无额外滚动跳跃。
- 错误提示由两行说明变为单行提示使内容高度合法缩短，`maxValue` 可小于弹出前（差值非任意放宽，测试断言 `restoredMax <= preMax + 2f`）。
- 原始记录：[evidence/scroll-restoration-data-api36.txt](evidence/scroll-restoration-data-api36.txt)、[evidence/scroll-restoration-data-api28.txt](evidence/scroll-restoration-data-api28.txt)、[evidence/scroll-restoration-data-api35.txt](evidence/scroll-restoration-data-api35.txt)。

### 2.3 新增既有测试

- `EditorImeLayoutTest#dismissImePreservesParameterPanelScrollPosition`（字体 1.0）
- `EditorImeLayoutTest#dismissImePreservesParameterPanelScrollPositionAtLargeFont`（字体 2.0、360dp）
- 覆盖：主动滚动非零位置、非法值 `1..` 错误态、IME 实际弹出/收起、错误提示可见、改 `2.5` 解除错误、连续 2 次通过面板切换触发焦点恢复的 IME 往返；均无固定 sleep、无主动关闭键盘伪造弹出、无收起后再滚动断言。
- `EditorImeLayoutTest` 总计 13 项，在 API 28 / API 31 真机 / API 35 / API 36 全量通过（13/13）。
- API 36 核心滚动恢复测试独立重复 **10/10 PASS**（[evidence/api36-scroll-restore-repeat10.txt](evidence/api36-scroll-restore-repeat10.txt)）。

## 3. API 28 MediaStore 测试权限问题（任务 C）

### 3.1 复现与根因

- 复现环境：API 28 模拟器，全新安装 debug + androidTest APK。
- 第一阶段失败：`MediaStore` `ContentResolver.insert` 抛出 `SecurityException: Permission Denial: writing ... requires android.permission.WRITE_EXTERNAL_STORAGE`。原因：API 28 及以下写入 MediaStore 需要运行时存储权限；主 Manifest 已声明 `WRITE_EXTERNAL_STORAGE`（`maxSdkVersion=28`），但测试从未授予运行时权限，导致失败发生在测试数据创建阶段。
- 第二阶段（仅授予 WRITE 后）：insert 与 `openOutputStream("w")` 成功，但 `checkTaskVideo` 执行 `openFileDescriptor(uri, "r")` 再次抛出 `SecurityException`（read 权限拒绝）。原因：debug APK 未声明 `READ_EXTERNAL_STORAGE`（主 Manifest 仅声明 WRITE），API 28 `openFileDescriptor("r")` 需要 READ 权限。
- 生产影响：主 Manifest 仅保留原有 `WRITE_EXTERNAL_STORAGE maxSdkVersion=28`；生产业务使用 SAF/应用私有文件，不依赖 MediaStore 读取；该问题属于测试夹具权限配置不足，不是生产功能缺陷。

### 3.2 最终方案

- `app/src/debug/AndroidManifest.xml`（仅 debug）：新增 `READ_EXTERNAL_STORAGE`（`maxSdkVersion=28`）；不进入 release。
- `TaskCenterScreenTest.kt`：新增测试级 `TestRule`，仅当 `Build.VERSION.SDK_INT <= 28` 时通过 `InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(...)` 为目标应用包授予 `READ_EXTERNAL_STORAGE` 与 `WRITE_EXTERNAL_STORAGE`；API 29+ 不授予任何存储权限。
- 未使用 `@Ignore` / `assumeTrue` / `@SdkSuppress`，未吞掉 `SecurityException`，未删除或弱化任何业务断言，未用 Mock 替换真实 MediaStore 测试，未删除任何非测试创建的媒体。
- 原测试逻辑完整保留：真实 MediaStore 创建 → 确认存在 → 删除 → 任务中心识别不存在 → 不启动播放器 → UI 断言 → finally 清理。

### 3.3 验证

- API 28 全新安装（卸载 debug + test 后安装）连续运行目标方法 **5/5 PASS**（[evidence/taskcenter-api28-repeat5.txt](evidence/taskcenter-api28-repeat5.txt)）。
- API 28 完整 `TaskCenterScreenTest`：`OK (9 tests)`（[evidence/taskcenter-api28-full.txt](evidence/taskcenter-api28-full.txt)），无残留 test media（MediaStore 查询无测试条目）。
- API 36 / API 31 真机 / API 35 的完整回归均包含 `TaskCenterScreenTest`（9 项）并全部通过。
- Release 权限：未新增任何权限；`app/src/main/AndroidManifest.xml` 无改动，无 `MANAGE_EXTERNAL_STORAGE`。

## 4. 完整测试矩阵与回归

- 10 类回归（含 `EditorImeLayoutTest`）合计 **102 项**：
  - API 36：`OK (102 tests)`
  - API 28：`OK (102 tests)`
  - API 31 真机 NOH-AN00：`OK (102 tests)`
  - API 35：`OK (102 tests)`
- 原 9 类回归（不含 EditorImeLayoutTest）为 89 项，本轮全部通过（含 #171 历史用例与 API 28 MediaStore 用例）。
- 标准质量检查：`assembleDebug`、`assembleDebugAndroidTest`、`testDebugUnitTest`（1139 项 0 失败）、`lintDebug`（0 error）全部通过。

## 5. 环境调整与恢复

- API 36 `UE10_API36`：为在模拟器上真实弹出软键盘，验收期间将 AVD `hw.keyboard` 临时设为 `no`（原值 `yes`，配置已备份）；验收完成后恢复原配置。
- API 28 `UE10_API28`：A/B/C 验证使用其软件键盘环境（配置在上一轮已恢复，本轮未修改其 AVD 配置；`show_ime_with_hard_keyboard=1`）。
- API 35 `P4_API35`、API 31 真机 NOH-AN00：未修改系统输入法/语言设置；未清除真机应用数据或正式包。
- 所有日志/文档无真实设备序列号、无本机绝对路径、无用户隐私。

## 6. 剩余风险与未验证

- API 35 为模拟器验证，未接 API 35 真机；OPPO 真机未测。
- 折叠屏 / 多窗口 / 极窄窗口未逐一覆盖。
- 截图仍为 API 36 原始缺陷前后；新增滚动恢复数据以实测日志与断言为准。
- API 28 MediaStore 权限为 debug/测试层解决；release 中 API 28 若未来需要读取历史 MediaStore 媒体，仍需单独评估 READ 权限，但当前产品范围不涉及。
- Draft PR 保持 Draft，不自动合并或关闭 Issue。
