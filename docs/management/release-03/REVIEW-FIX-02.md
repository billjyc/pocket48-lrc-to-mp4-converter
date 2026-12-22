# RELEASE-03-REVIEW-FIX-02 定向修复报告

- 日期：2026-12-22（Asia/Shanghai）
- 关联 PR：[Android #162](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/162)、[Backend #8](https://github.com/billjyc/pocket48-summarizer/pull/8)
- 关联 Issue：`billjyc/pocket48-lrc-to-mp4-converter#159`、`#160`（保持 OPEN）
- 边界：仅处理外部状态门禁、`/proc` fail-closed、生产虚拟环境路径三个问题；未重构其他模块、未修改 Android 生产代码、未访问/修改生产服务器、未执行生产恢复/部署/付费调用、未自动合并 PR 或关闭 Issue。

## 1. 修复结果

| 问题 | 修复位置 | 测试证据 | 隔离结果 | 生产验证状态 |
| --- | --- | --- | --- | --- |
| P1-01 外部状态对账安全门禁 | Backend `scripts/ops_restore.py`：审计固定输出 `external_unverified`、`external_reconciliation_required=true`、`fully_verified=false`；本地无差异但外部未核实时生产恢复保留持久 `restore-safety-gate.json`（`reason=external_reconciliation_pending`），付费能力保持关闭；仅显式 `--confirm-external-reconciliation --external-reconciliation-reference <证据号>` 且本地无差异/无灾难时避免新门禁 | `tests/test_review_fix_restore.py::test_local_no_diff_with_unverified_external_state_keeps_gate` | **PASS** | **NOT TESTED / 待授权**：未对真实生产库执行恢复；真实供应商账单/OSS/在途调用对账仍未完成 |
| P1-02 `/proc` 进程扫描 fail-closed | Backend `scripts/ops_restore.py::_check_writers_stopped`：仅单个 PID 的 fd 目录或 FD 链接因 ENOENT/ESRCH 确认进程退出可忽略；EACCES、EPERM、EIO 及其他无法确认错误记录 `proc_unverifiable` 并拒绝恢复；**`/proc` 根目录枚举失败（含 FileNotFoundError/EACCES/EPERM/EIO）一律 `unverifiable` 并抛出 `VerifyError(stage="writer_check", outcome="pre_switch_failed")`** | `tests/test_review_fix_restore.py::test_proc_root_iterdir_failure_fails_closed`（FileNotFoundError/PermissionError）、`::test_proc_scan_unverifiable_errors_fail_closed`（PermissionError/EIO）、`::test_proc_scan_enoent_process_exit_is_ignored` | **PASS** | **NOT TESTED**：未在生产环境执行真实进程占用扫描 |
| P2-01 生产 Python 环境路径 | Backend `deploy/production-mobile/systemd/*.template`（`@VENV_DIR@`）、`scripts/install_mobile_ops.py`（默认 `--venv-dir /opt/pocket48-mobile/.venv`，校验其存在与 bin，不假设 `/opt/pocket48/source/.venv`）、`src/pocket48_summarizer/ops_preflight.py`、`scripts/mobile_prod_preflight.py`、`deploy/OPERATIONS-RUNBOOK.md`、`deploy/production-mobile/README.md`；Android `operations-runbook.md` 命令统一使用 `/opt/pocket48-mobile/.venv/bin/python` | `tests/test_review_fix_mobile_ops.py::test_preflight_isolated_mobile_layout_and_failure_gates`、`::test_install_mobile_ops_isolated_idempotent_and_rollback`；隔离演练 `review_fix_01.mobile_layout.preflight_status=ok`、`release_rollback` 全 true | **PASS** | **NOT TESTED / 待授权**：未在生产核对 `/opt/pocket48-mobile/.venv` 实际内容、systemd drop-in 与预检 |

## 2. 测试与演练

- Backend 全量（本轮定向修复前）：`851 passed / 3 skipped / 0 failed`（164.59s；上一轮 847，新增 4 项定向测试：1 项外部门禁 + 3 项 `/proc` 故障注入/忽略场景）。
- **最终定向修复验证**（`_check_writers_stopped()` `/proc` 根目录枚举失败 fail-closed）：
  - `tests/test_review_fix_restore.py -k proc`：**7 passed**（含新增参数化测试 `test_proc_root_iterdir_failure_fails_closed`：模拟 `proc_root.is_dir()=True` 且 `proc_root.iterdir()` 抛出 FileNotFoundError/PermissionError，断言 `VerifyError`、`stage="writer_check"`、详情含 `unverifiable`、原数据库字节不变、无 preserve/journal/temp、未发生数据库切换）。
  - `tests/test_review_fix_restore.py` 全部：**25 passed**（原 23 项 + 2 个参数化用例）。
  - `python -m py_compile scripts/ops_restore.py` 通过。
- 静态：`check_deployment_config.py` OK；`bash -n` 通过；`py_compile`/`compileall` 通过。
- 隔离演练：`scripts/ops_readiness_drill.py` rc=0；Mobile/Nginx 布局、独立 API/Worker、监控/死信、恢复差异与门禁、旧部署兼容、应用 Release 回滚、备份恢复等场景通过；证据见 [release-03-drill.json](evidence/release-03-drill.json)。
- Android：仅文档/证据改动，无生产代码回归；Android CI 见 PR #162 最新 head。

## 3. 状态标签与剩余阻塞

- **已实现 + 隔离已验证**：P1-01、P1-02、P2-01；上一轮 P1/P2 能力保持不变。
- **未完成/待所有者授权（不得标记 PASS）**：
  1. 生产真实数据库恢复演练、外部供应商账单/OSS/在途调用对账与门禁人工解除流程实测。
  2. 生产只读预检（实际数据库文件名、当前运行 Release、systemd drop-in、Nginx/cert、`/opt/pocket48-mobile/.venv` 实际内容）。
  3. 真实告警负责人/接收渠道/生产送达、阈值标定、`OPS_METRICS_ENABLED`/ops-monitor 配置与 timer 启用。
  4. 生产 root 下 `pocket48` 访问权限、真实备份恢复、应用 Release 回滚、外部 watchdog 渠道。
  5. #116 正式签名、设备矩阵等既有发布阻塞；正式发布结论继续保持 **BLOCKED**；Issue #159/#160 保持 OPEN。
