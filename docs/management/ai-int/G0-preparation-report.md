# AI-INT G0 准备报告（2026-12-19，最终收尾同步）

关联 Issue：#46（总任务）、#42、#44、#51、#52、#53、#54、#50。

结论：**PASS WITH NOTES**。Android 与 Backend 的本地隔离测试、构建、Lint、真机 Compose 回归与真实子进程信号测试均已通过；生产服务器内部状态核验因本环境无授权 SSH 访问而 **NOT TESTED**，生产只读健康端点显示的 Release SHA 也不在当前仓库历史中，不能视为部署核验通过。

> 历史证据保留说明：首次 G0 执行日志仍保存在 `evidence/G0-G2-closeout/`（对应 Android 792 JVM / Backend 750 passed 的历史窗口）；最终收尾结果以 `evidence/P1-closeout/` 与下文为准。

## 1. 最终基线与 CI

| 项 | 值 |
|---|---|
| Android 最终 main | `15afad7773f75f55d701bbcd98c7e46ef4b73317`（PR #78 已合并，包含测试提交 `2e5b36c` 与设备证据 `eade4f1`） |
| Android main CI | run `50493029924` **success**（6m14s） |
| Android 本轮文档分支 | `docs/ai-int-g0-g2-closeout`（仅管理文档与证据同步，未改 Android 生产代码） |
| Backend 最终 main | `384239586d8d16b1a26d5c1121b85fb704fdb715`（PR #6 已合并，包含 `3d2666b` / `25cd160`） |
| Backend PR #6 CI | run `50493241830` **success**（3m24s） |
| Backend main CI（合并后） | run `50494116205` **success**（合并后触发） |

## 2. 测试环境与隔离

- 主机 macOS；Android 本地 JDK 20（CI 使用 JDK 25）；Python `3.14.5`（仓库 `.venv`）。
- Backend 测试均使用 `env -i` 清理环境后运行，不读取真实生产凭据；生产 Web 数据库 `data/pocket48.sqlite3` 测试前后 SHA-256 均为 `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d`，未触碰。
- G1 使用独立临时目录 `/tmp/p48-g0-g2/g1`（0700，`.env` 0600），独立 SQLite 与端口 18780，密钥字段全部为空；G4-B 历史隔离库未触碰。
- 本阶段真实 ASR/LLM/OSS 云调用 **0 次**，费用 **CNY 0.00**。

## 3. Android 实际执行（最终）

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --console=plain` | **BUILD SUCCESSFUL**；JVM **796 tests（108 类）/ 0 failed / 0 skipped**；协调器 34 tests 全通过 |
| `./gradlew :app:lintDebug` | `0 errors, 120 warnings, 1 hint`；Debug APK 与 AndroidTest APK 构建成功 |
| `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreenTest` | **BUILD SUCCESSFUL**（HUAWEI NOH-AN00 / Android 12）：**23 tests / 0 failed / 0 errors / 0 skipped** |
| `./gradlew :app:assembleAiInt -PaiIntProductionEnabled=true -PaiIntServerHost=127.0.0.1 --console=plain`（#53/#54 真机复验） | **BUILD SUCCESSFUL**；APK SHA-256 `6460f573…9167` |
| Android main CI `50493029924` | **success** |

证据：`evidence/P1-closeout/`（JVM、协调器、Compose 设备、Lint、测试摘要）与 `evidence/G0-G2-closeout/`（历史 G0 日志、#53/#54 真机截图）。

## 4. Backend 实际执行（最终，隔离 Mock/Fake，无真实凭据）

| 范围 | 命令 | 结果 |
|---|---|---|
| 全量测试 | `env -i ... .venv/bin/python -m pytest -q` | **765 passed, 4 skipped, 0 failed**，2 warnings，145.64s |
| P1 定向集 | `pytest -q tests/test_worker.py tests/test_mobile_worker_cli.py tests/test_mobile_asr.py tests/test_dashscope.py tests/test_logsafe.py tests/test_paid_call_safety.py tests/test_mobile_budget.py` | **98 passed**，27.27s |
| ASR/分类/核销/联合子集 | `pytest -q tests/test_mobile.py -k "request_definitely_not_sent or uncertain_asr_outcomes or definite_asr_refusal or allowlisted_asr_refusals or manual_reconcile or reconcile_refuses or p1_joint_regression"` | **21 passed**，13.27s |
| DashScope 传输错误分类矩阵 | `pytest -q tests/test_dashscope.py` | **9 passed**，1.08s |
| Worker 信号测试 | `pytest -q tests/test_paid_call_safety.py -k "worker_process_signal_during_asr_submit or worker_graceful_stop_during_asr_submit or worker_killed_during_asr_submit"` | **4 passed**，5.41s（2 进程内 + 2 真实子进程 SIGTERM/SIGKILL） |
| 编译检查 | `python -m compileall -q src` | 通过 |

说明：
- DNS/ConnectError/ConnectTimeout/PoolTimeout/UnsupportedProtocol 在 ASR 提交阶段按“请求确定未发出”归类为 `rejected:not_sent`，任务明确失败并释放队列；ReadTimeout/RemoteProtocolError/WriteError、429、5xx、未列入白名单的 4xx 等仍保持 `remote_outcome_unknown` fail-closed。
- 4 条 skipped 为既有环境依赖用例（历史记录为 FFmpeg / Noto Color Emoji 等），未修改跳过逻辑或放宽断言。`ruff` 未安装于 `.venv`，未执行 Ruff。
- 证据：`evidence/P1-closeout/backend-full.log`、`backend-p1-targeted.log`、`backend-asr-refusal-unknown-subset.log`、`backend-dashscope-classification.log`、`backend-worker-signal-tests.log`、`test-summary.txt`。

## 5. 生产部署状态只读核验

| 项 | 结果 |
|---|---|
| 公网只读健康检查 | `GET https://p48.ruokezhang.com/healthz` → HTTP 200，`release=77c3e013d3861ae4c7b7b7fbc0e0d6c63e4d7c56`，`worker_enabled=false`，`missing_configuration=[]` |
| 当前仓库 Release 映射 | `77c3e013…` 不在本地 Backend 仓库历史中，与最终 main `3842395` 不一致；不能映射当前代码 |
| Web 与 Worker 一致版本 | **NOT TESTED**：无授权生产 SSH 访问；`worker_enabled:false` 不代表独立 Worker 版本 |
| 数据库迁移 038–041、备份与回滚、磁盘/CPU/内存、配置一致性 | **NOT TESTED**（无 SSH / 生产库只读访问；未读取/输出 `app.env`、Token、OSS URL、密钥、音频正文） |
| Deploy production 工作流记录 | 未查到该仓库 `deploy-production.yml` 运行记录 |

### ASR 模型配置不一致（仅隔离联调配置处理）

- `deploy/app.env.example:78` 为 `DASHSCOPE_ASR_MODEL=fun-asr`（共享 Web 模板）。
- `MobileAnalysis` 强制要求 `paraformer-v2`；`deploy/mobile-integration.env.example:63` 已设置 `paraformer-v2`。
- API 与 Worker 通过同一 `Settings`/`.env` 路径加载配置；隔离联调必须两者一致。**未修改共享 Web 模型或生产配置**，生产实际值待有授权后只读核对。

### Worker 停止与部署排空

- 真实子进程测试已覆盖 ASR 提交在途时 OS `SIGTERM` 与 `SIGKILL`：重启后恢复为 UNKNOWN、供应商只调用 1 次、预算 `reserved=0 / unknown=原预留 / spent=0`。
- `deploy-common.sh` 的 `switch_worker_release` 仍未把 `mobile_jobs`/`mobile_stages`/在途未知调用纳入 drain；正式部署前必须补齐或人工门禁，避免切槽误重投。
- Worker systemd 使用 `KillSignal=SIGINT`、`TimeoutStopSec=30`；`worker_cli` 处理 SIGINT/SIGTERM 并移除 ready 标记。

## 6. 风险与未验证事项

1. 生产内部状态（Release SHA、Web/Worker 同版本、迁移、备份、资源、配置一致性）未验证。
2. `deploy-common.sh` 未纳入 mobile 任务排空；正式部署前需修复并评审。
3. #50 已按所有者风险接受决定关闭，但 OSS 仍使用主账号 AccessKey，**不满足最小权限技术门禁**；不得改写为最小权限 PASS，正式部署前仍建议专用 RAM 用户/独立 Bucket。
4. 真实云服务 ASR/LLM/OSS 验证未在本阶段执行（禁止真实调用）；历史 G2/G4 证据与 Mock 测试明确区分。
5. 全量测试 4 条 skipped 原因未逐条展开。

## 7. 费用

本阶段真实 ASR、LLM、OSS 调用均 0 次，新增费用 **CNY 0.00**。历史 G4-B-R3 付费联调费用 CNY 0.175221 为既有记录，不计入本轮。
