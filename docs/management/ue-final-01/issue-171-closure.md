# Issue #171 最终复核与关闭建议

- 复核日期：2026-12-23
- 基线提交：`f3ab729`（PR #176 合并 `98b5bb4`；PR #178 合并 `f3ab729`）
- 本轮提交：`ec35868`（删除测试中未使用变量）、`ddd3033`（无引用代码清理，不涉及测试夹具行为）

## 1. 原问题、根因与修复提交

| 原问题 | 根因 | 修复提交 / 位置 |
| --- | --- | --- |
| API 28 `UnifiedWorkspaceTest#temporaryTiming...`：二级 Tab 点击后 `clip.offset.input` 不存在 | 嵌套滚动容器：`performScrollTo()` 只滚动最近的横向 Tab 行，不滚动外层纵向 `editor-parameters`；API 28 可用高度更小导致 Tab 被完全裁剪（bounds=0） | PR #176（`d66f138` 等，合并 `98b5bb4`）：`ComposeTestSupport.scrollContainerToNode` + 真实点击/稳定等待 |
| API 36 同一用例：`时间设置` `assertIsDisplayed` 失败 | edge-to-edge IME 弹出后参数面板高度塌缩为 0（产品缺陷 NEW-01），切面板时焦点恢复异步拉起 IME 与可见性断言竞争 | PR #176 修复测试等待/IME 收起；NEW-01 由 Issue #177 / PR #178（合并 `f3ab729`）修复生产布局 |
| API 36 `D3ReviewFix390DpUiTest#galleryReachable...`：2.0 浅色时找不到失效作品 | `works-list` 是 `LazyColumn`，条目未进入组合时 `performScrollTo()` 无效 | PR #176：`scrollLazyListToNode`（`performScrollToNode`）+ 各配置重置滚动位置 |
| 脚本可能将零测试/异常退出判为成功（验收要求） | 仅检查文本 `OK` 不足以识别 `OK (0 tests)`、adb 非零退出、超时、全跳过 | PR #176：`run_compose_regression.sh` 严格解析 + `test_compose_regression.sh` 24 项夹具自测 |

## 2. 修复完整性核查（A-01）

| 检查项 | 结果 | 证据 |
| --- | --- | --- |
| `ComposeTestSupport.kt` | 存在 `scrollContainerToNode`、`scrollLazyListToNode`、`waitUntilNodeDisplayed`、`waitUntilNodeFocused`、`dismissSoftKeyboardIfShown`，均有界等待并保留原始异常 | 源码；`UnifiedWorkspaceTest`/`D3ReviewFix390DpUiTest` 引用 |
| `UnifiedWorkspaceTest.kt` | `createAndroidComposeRule<ComponentActivity>()`；目标用例覆盖滚动+点击、IME/布局稳定、焦点恢复、错误态保持与继续编辑；保留原业务断言 | 7/7 本轮通过（API28/36/31） |
| `D3ReviewFix390DpUiTest.kt` | 6 组字体/主题配置；Lazy 列表逐个滚动定位；系统“取消”使用 `android.R.string.cancel`；保留超长文件名与数量断言 | 11/11 本轮通过（API28/36/31） |
| `EditorImeLayoutTest.kt` | 13 项真实 IME 场景（竖屏/横屏/字体 1.0/1.3/2.0/360dp/滚动恢复/连续往返/单播放器） | 13/13 本轮通过（API28/36/31） |
| 滚动辅助方法 | 无固定坐标、无固定像素滚动、无 `Thread.sleep`，超时有诊断输出 | 源码 |
| 焦点恢复机制 | 焦点断言 `assertIsFocused` 覆盖面板切换与全屏返回 | `UnifiedWorkspaceTest`、`EditorImeLayoutTest` |
| IME 等待机制 | 基于 `WindowInsetsCompat.Type.ime()` 有界等待与收起；不弹出时明确失败（IME 用例） | `ComposeTestSupport.kt`、`EditorImeLayoutTest.kt` |
| 结果判定脚本 | 零执行、失败标记、异常退出、超时、缺摘要、全跳过、单方法多执行均判失败；序列号脱敏到匿名别名 | 脚本自测 **24/24 PASS**（`evidence/compose-script-selftest.txt`） |
| 脱敏 | 本轮新增日志仅匿名标识，无真实序列号；脚本默认别名并用 `--device-alias` 覆盖 | `grep` 校验无真实序列号；见 `README.md` §5 |
| #176/#178 合并后回归 | 本轮已在 API28/36/31 重跑并通过；无相关阻塞缺陷 | 见 §3 |

补充：本轮删除了 `EditorImeLayoutTest` 中未使用的局部变量 `expectedRestoredValue`（`ec35868`，P3 清理，未改变断言）。

## 3. 回归验证（A-02，本轮实际执行）

| 环境 | 用例 | 结果 | 日志 |
| --- | --- | --- | --- |
| API 28 模拟器 | `UnifiedWorkspaceTest`(7) + `TaskCenterScreenTest`(9) + `EditorImeLayoutTest`(13) | `OK (29 tests)` | `evidence/api28-a.txt` |
| API 28 稳定性 | 原失败方法 `UnifiedWorkspaceTest#temporaryTiming...` ×5 | PASS 5/5 | `evidence/stability-api28-unified.txt` |
| API 28 稳定性 | `D3ReviewFix390DpUiTest#galleryReachable...` ×5 | PASS 5/5 | `evidence/stability-api28-gallery.txt` |
| API 36 模拟器 | `EditorImeLayoutTest`(13) + `D3ReviewFix390DpUiTest`(11) + `UnifiedWorkspaceTest`(7) | `OK (31 tests)` | `evidence/api36-b.txt` |
| API 36 稳定性 | 上述两个关键失败方法各 ×5 | PASS 10/10 | `evidence/stability-api36.txt` |
| API 31 真机 | `UnifiedWorkspaceTest`(7) + `D3ReviewFix390DpUiTest`(11) + `EditorImeLayoutTest`(13) + `TaskCenterScreenTest`(9) | `OK (40 tests)` | `evidence/api31-a.txt` |
| 脚本自测 | `test_compose_regression.sh` | 24/24 PASS | `evidence/compose-script-selftest.txt` |

说明：API 36 首次运行 `EditorImeLayoutTest` 13 项因 AVD `hw.keyboard=yes` 不弹键盘而失败；按既有约定临时 `hw.keyboard=no` 后重跑通过并恢复配置（见 `device-matrix.md` §5）。API 28 编解码器不可用仅影响导出/解码类用例，与本 Issue 无关。稳定性 ×5 为重复执行次数，不另计为独立用例。

## 4. 剩余限制

- API 28 模拟器无可用 H.264 编解码器（环境），不影响 Compose 夹具验证。
- API 36 需 `-feature -Vulkan` 且真实 IME 测试需临时 `hw.keyboard=no`（环境约定）。
- 既有硬编码中文系统文案的测试文件仍在（`docs/management/ue10-fix-171/remaining-issues.md` §2），属区域假设风险，不阻塞本 Issue。
- 历史证据中个别旧文档含真实设备序列号（非本轮引入），见 `defect-register.md` OBS-02。

## 5. 验收结论（A-03）

| 项 | 结论 |
| --- | --- |
| 原问题 | API28 嵌套滚动点击失败；API36 时间设置不可见；API36 LazyColumn 作品库条目失败 |
| 根因 | 嵌套滚动/IME 布局塌缩 + LazyColumn 未组合；脚本结果判定不严 |
| 修复提交 | PR #176（`98b5bb4`）、PR #178（`f3ab729`）；本轮 P3 测试变量清理 `ec35868` |
| 自动化测试 | API28 29 + 稳定性 10；API36 31 + 稳定性 10；API31 真机 40；脚本自测 24；全部通过 |
| 实际验证结果 | 三处原始失败在 API28/36/31 全部修复且连续 5 次稳定；无新增回归 |
| 剩余限制 | 环境配置限制（见 §4），无产品阻塞 |
| **是否满足关闭条件** | **满足**：原始失败修复、API28/36 通过、脚本可识别异常结果、无新增阻塞缺陷 |

## 6. #171 关闭评论草稿（本轮不直接关闭）

> ## #171 验收复核通过，建议关闭
>
> 已在 `main` @ `f3ab729`（含 PR #176、PR #178）复核三处原失败项与验收要求：
>
> - API 28：`UnifiedWorkspaceTest`(7) + `TaskCenterScreenTest`(9) + `EditorImeLayoutTest`(13) → `OK (29 tests)`；原失败方法连续 5 次 PASS（5/5），`D3ReviewFix390DpUiTest#galleryReachable...` 连续 5 次 PASS。
> - API 36（`UE10_API36`，`-feature -Vulkan`，真实 IME 测试需临时 `hw.keyboard=no` 后恢复）：`EditorImeLayoutTest`(13) + `D3ReviewFix390DpUiTest`(11) + `UnifiedWorkspaceTest`(7) → `OK (31 tests)`；两个关键方法各 5 次 PASS（10/10）。
> - API 31 真机 NOH-AN00：上述相关 4 类共 40 项 `OK (40 tests)`。
> - 回归脚本自测 `test_compose_regression.sh` 24/24 PASS：零执行 `OK (0 tests)`、失败标记、adb 非零退出、超时、缺失摘要、全跳过、单方法多执行均判失败；日志使用匿名设备标识，无真实序列号。
> - 全屏返回后焦点恢复、输入值/错误态保持、大字体 1.0/1.5/2.0 × 浅/深色作品库可访问均由上述用例断言覆盖；#176/#178 合并后未发现相关回归。
> - 生产缺陷 NEW-01（竖屏 IME 参数面板塌缩）已由 #177 / PR #178 修复并回归通过（`EditorImeLayoutTest` 各设备 13/13）。
>
> 环境限制（非产品缺陷）：API 28 模拟器 codec2 不可用（与 Compose 用例无关）；API 36 需关闭 Vulkan、IME 用例需 `hw.keyboard=no`。
>
> 证据：`docs/management/ue-final-01/issue-171-closure.md` 及 `evidence/`；原始修复资料见 `docs/management/ue10-fix-171/`。
>
> 建议关闭 #171。
