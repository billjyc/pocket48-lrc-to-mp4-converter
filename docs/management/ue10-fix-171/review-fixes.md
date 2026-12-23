# PR #176 审核整改记录（Issue #171）

- 审查提交：`8712b8e`
- 整改分支：`fix/171-compose-cross-api-tests`
- 范围：自动化回归脚本、设备序列号脱敏、格式检查、专项稳定性重验；未修改生产代码

## A-01 自动化测试零执行误判

### 根因
原脚本仅使用 `grep -qE '^OK \([0-9]+ tests?\)'` 判定成功，`OK (0 tests)` 会被误判为通过；同时未校验失败的 instrumentation 标记、退出码、超时、全部跳过、缺失摘要等情况，也未区分单方法预期执行数量与类级别执行数量。

### 修改
- [scripts/run_compose_regression.sh](scripts/run_compose_regression.sh)
  - 抽取独立、可测试的 Shell 函数 `parse_instrumentation_result <log> <method|class>`，输出版本化结果行 `STATUS|executed|passed|failed|skipped|reason`。
  - 要求存在有效结果摘要且实际执行数量大于零；单方法目标要求恰好执行 1 项且无跳过；类目标要求至少执行 1 项有效测试。
  - 失败标记优先判定：`FAILURES!!!`、`INSTRUMENTATION_FAILED`、`INSTRUMENTATION_CODE: -1`、`shortMsg=...`、`Process crashed`、`ClassNotFoundException`、`NoSuchMethodException`、`Unable to find instrumentation/test`、`INSTRUMENTATION_STATUS: Error=`、`Test run failed`、`Expected N tests, received M`、`Error in ...`；成功与失败标记并存时判定失败。
  - `adb` 非零退出码、超时（`--timeout`）、缺失摘要、空输出、部分执行日志、全部跳过均判定失败；`OK (0 tests)` 判定失败。
  - 统一去除 `\r` 正确处理 CRLF 与 LF。
  - 每轮记录实际测试数量、成功/失败/跳过数量、匿名设备标识、目标、轮次、耗时与退出码；失败保存日志并返回非零退出码。
  - 修复验证过程中发现的多目标遗漏：目标列表改用独立 fd 读取（`read <&3`），并给 adb 子进程重定向 stdin，避免第二个 `-t` 目标被吞掉导致矩阵次数不足。
- 新增 [scripts/test_compose_regression.sh](scripts/test_compose_regression.sh)：通过固定输出夹具与模拟 adb 覆盖 24 个场景（单方法/整类成功、`OK (0 tests)`、单方法执行 2 项、`FAILURES!!!`、`INSTRUMENTATION_FAILED`、`Process crashed`、`shortMsg=`、`ClassNotFoundException`、全部跳过、空输出、部分日志、CRLF 成功、成功与失败并存、缺少 runner、用例未找到、`Tests run: 0`、adb 非零退出、超时、设备序列号脱敏、多目标多轮次）。

### 验证
- macOS 默认 Bash 3.2.57：`24 passed / 0 failed`（[evidence/script-selftest.txt](evidence/script-selftest.txt)）。
- 模拟输入 `OK (0 tests)` 判定 `FAIL`，退出码非零；其余表格场景全部按预期判定。
- 真实设备验证：修复脚本首次重跑在 API 36 捕获到一次真实失败（`scrollContainerToNode` 视口为 0，退出码 1），说明脚本已能正确识别 instrumentation 失败；该失败根因是测试夹具在重负载下等待 IME 出现的窗口不足，已另行修复（见 A-04），修复后 50 次矩阵全部通过。

## A-02 设备序列号脱敏

### 问题
公开仓库的验收文档与稳定性摘要中记录了 API 31 真机完整序列号；脚本摘要直接输出用户传入的序列号字符串。

### 修改
- 文档统一改用匿名设备标识：`DEVICE-API28-01`、`DEVICE-API36-01`、`DEVICE-API31-01`，保留设备型号、系统版本、API Level、分辨率、DPI、语言、字体比例等必要信息：
  - [test-matrix.md](test-matrix.md)、[stability-results.md](stability-results.md)、[reproduction.md](reproduction.md)、[regression-report.md](regression-report.md)
  - 重跑后的 [evidence/stability/api28-summary.txt](evidence/stability/api28-summary.txt)、[api36-summary.txt](evidence/stability/api36-summary.txt)、[api31-summary.txt](evidence/stability/api31-summary.txt) 由修复脚本生成，仅包含匿名标识。
  - 命令示例中的真实序列号替换为 `<APIxx_DEVICE_SERIAL>` 占位。
- [scripts/run_compose_regression.sh](scripts/run_compose_regression.sh)
  - 真实序列号仅用于 `adb -s` 选择设备；日志、摘要、终端输出统一使用 `--device-alias` 或按 API/型号生成的匿名标识。
  - 保存/打印日志前将序列号文本替换为匿名标识；失败、超时、异常路径不打印原始 `adb devices` 列表或包含序列号的 adb 输出。
  - 多设备或设备不可用错误仅提示使用 `-s`，不列出设备序列号。
- 敏感信息扫描（本次 PR 变更文件）：未发现真实设备序列号（整改后）、用户本地绝对路径、私人账号、Token、Authorization 请求头、密码、签名资料或非必要设备唯一标识。

### 历史暴露范围说明
- 在整改提交之前推送到 GitHub 的 PR #176 历史提交（至 `8712b8e`）中，下列文件曾包含一次 API 31 真机完整序列号：`test-matrix.md`、`stability-results.md`、`reproduction.md`、`regression-report.md`、`evidence/stability/api31-summary.txt`。
- 按约束不执行 force push、不重写远端历史；旧提交内容仍可能保留在 GitHub 的 PR 历史/缓存中。本次新提交已移除工作区中的完整序列号。仓库维护者可在合并时选择 squash 合并，或另行评估是否需要清理远端历史。
- 本整改记录不再重复打印真实序列号。

## A-03 代码格式检查

### 问题
`git diff --check origin/main...HEAD` 检出 7 个验收日志文件末尾存在多余空行。

### 修改
- 清理 `evidence/` 下文本日志末尾多余空行、行尾空格及 CRLF，保留原始测试输出与统计含义，未修改任何失败信息或测试统计数字。
- 检查 Markdown 文件无行尾空格与格式问题。
- 验证：`git diff --check origin/main...HEAD` 无输出（退出码 0）。

## A-04 专项稳定性重新验证

### 修改
- 由于脚本判定逻辑变化，使用修复后的脚本重新执行矩阵：API 28 ×10、API 36 ×10、API 31 真机 ×5，两个目标方法共 50 次。
- 重跑过程中 API 36 `UnifiedWorkspaceTest` 第 6 轮失败，根因是全屏返回后焦点恢复异步拉起软键盘，原 1.5s 等待窗口在重负载下不足，导致滚动断言遇到面板塌缩中间态。
  - 修复测试夹具：[ComposeTestSupport.kt](../../../app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/ComposeTestSupport.kt) 新增 `waitUntilNodeFocused`（有界等待焦点恢复完成），`dismissSoftKeyboardIfShown` 的 IME 出现等待窗口由 1.5s 调整为 3.5s；[UnifiedWorkspaceTest.kt](../../../app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/UnifiedWorkspaceTest.kt) 在切回面板与退出全屏后先确认焦点恢复再收起 IME。
  - 未弱化任何断言；失败已如实记录并修复。
- 最终 50 次执行：全部通过（API 28 20/20、API 36 20/20、API 31 真机 10/10），无跳过、无自动重试；每轮字段与耗时见 [stability-results.md](stability-results.md)。

### 完整测试类回归
- API 28：`UnifiedWorkspaceTest` 7 + `D3ReviewFix390DpUiTest` 11 + `ExportHistoryScreenTest` 7 = `OK (25 tests)`。
- API 36：同上 `OK (25 tests)`。
- API 31 真机：`UnifiedWorkspaceTest` 7 + `D3ReviewFix390DpUiTest` 11 = `OK (18 tests)`。
- 日志见 [evidence/regression-api28-target-classes.txt](evidence/regression-api28-target-classes.txt)、[regression-api36-target-classes.txt](evidence/regression-api36-target-classes.txt)、[regression-api31-target-classes.txt](evidence/regression-api31-target-classes.txt)。

## 剩余限制

- OPPO PGFM10 真机仍未连接（NOT TESTED）。
- API 28 模拟器编解码器已知环境问题与本 Issue 无关（BLOCKED）。
- API 28 / API 31 自动化夹具中未实际弹出软键盘；IME 生产布局问题另由 Issue #177（任务 B）独立跟踪与修复。
- `git diff --check` 与 GitHub CI 结果见 PR #176 最终检查。
