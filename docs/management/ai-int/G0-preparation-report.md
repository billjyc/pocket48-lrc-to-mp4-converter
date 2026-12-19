# AI-INT G0 准备报告（2026-12-19）

关联 Issue：#46（总任务）、#51、#52、#53、#54、#50。

结论：**PASS WITH NOTES**。Android 与 Backend 的本地隔离测试、构建、Lint 均已实际执行并通过；生产服务器内部状态核验因本环境无授权 SSH 访问而 **NOT TESTED**，生产只读健康端点显示的 Release SHA 也不在当前仓库历史中，不能视为部署核验通过。

## 1. 基线与 CI

| 项 | 值 |
|---|---|
| Android main 基线 | `65416b157355bfde03c7c294bf053aeb93c237c5`（`Merge pull request #75`） |
| Android 本轮分支 | `fix/ai-int-g0-g2-closeout`（仅新增本目录文档/证据，未改生产代码） |
| Android main CI | run `50488166271` **success**（JVM 单测、Debug/AndroidTest APK、Lint 全部成功） |
| Backend main 基线 | `237a3d069a327795cb79a12404e5ef9874fc0dbf`（PR #4 合并） |
| Backend 本轮修复分支 | `fix/ai-int-g0-g2-closeout` @ `089bc06a4005a6faf9c39516e067ea2d183fadbe`（PR #5） |
| Backend main CI | run `50474473928` **success** |
| Backend PR #5 CI | run `50489316211` **success** |

## 2. 测试环境与隔离

- 主机 macOS；Android 本地 JDK 20（CI 使用 JDK 25）；Python `3.14.5`（仓库 `.venv`）。
- Backend 测试均使用 `env -i` 清理环境后运行，不读取真实生产凭据；生产 Web 数据库 `data/pocket48.sqlite3` 测试前后 SHA-256 均为 `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d`，未触碰。
- G1 使用独立临时目录 `/tmp/p48-g0-g2/g1`（0700，`.env` 0600），独立 SQLite 与端口 18780，密钥字段全部为空；G4-B 历史隔离库未触碰。
- 本阶段真实 ASR/LLM/OSS 云调用 **0 次**，费用 **CNY 0.00**。

## 3. Android 实际执行

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain` | **BUILD SUCCESSFUL**（2m54s，33 tasks executed） |
| `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --console=plain` | **BUILD SUCCESSFUL**；产物 `app/build/outputs/apk/debug/app-debug.apk`、`app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` |
| `./gradlew :app:lintDebug --console=plain` | **BUILD SUCCESSFUL**；`0 errors, 120 warnings, 1 hint` |
| `./gradlew :app:assembleAiInt -PaiIntProductionEnabled=true -PaiIntServerHost=127.0.0.1 --console=plain` | **BUILD SUCCESSFUL**（1m47s）；APK SHA-256 `6460f573b95015c8cd8507f7fb65cea0ab206e0b91cdd4a7937e2832f8fe9167` |

JVM 单测统计（`app/build/test-results/testDebugUnitTest/TEST-*.xml`）：**108 个测试类，792 tests，0 failures，0 errors，0 skipped**。

证据：`evidence/G0-G2-closeout/android-unit-tests.log`、`android-assemble.log`、`android-lint-results-debug.txt`、`android-test-summary.txt`、`android-aiint-build.log`。

## 4. Backend 实际执行（隔离、Mock OSS/HTTP）

| 范围 | 命令 | 结果 |
|---|---|---|
| 指定 G0 测试集 | `pytest -q tests/test_mobile.py tests/test_mobile_asr.py tests/test_mobile_summary.py tests/test_mobile_highlights.py tests/test_highlight_budget.py tests/test_highlight_evidence.py tests/test_highlight_recovery.py tests/test_oss_store.py` | **137 passed**，1 warning（70.97s） |
| 全量测试 | `pytest -q`（`env -i`，Mock/Fake，无真实凭据） | **750 passed，4 skipped，0 failed**，2 warnings（296.26s） |
| Worker / 日志安全定向 | `pytest -q tests/test_mobile_worker_cli.py tests/test_cli_entry.py tests/test_logsafe.py` | **20 passed** |
| 编译检查 | `python -m compileall -q src` | 通过 |

说明：全量日志未展开 4 条 skipped 的原因；历史报告记录为 FFmpeg / Noto Color Emoji 等环境依赖用例（见 G1/G2 报告），本轮未逐条复核。`ruff` 未安装于 `.venv`，未执行 Ruff。

证据：`evidence/G0-G2-closeout/backend-g0-targeted.log`、`backend-full.log`、`backend-worker-logsafe-tests.log`。

## 5. 生产部署状态只读核验

| 项 | 结果 |
|---|---|
| 公网只读健康检查 | `GET https://p48.ruokezhang.com/healthz` → HTTP 200，`{"status":"ok","release":"77c3e013d3861ae4c7b7b7fbc0e0d6c63e4d7c56","worker_enabled":false,"missing_configuration":[],"emoji_font":"Noto Color Emoji"}` |
| 当前仓库实际 Release 映射 | `77c3e013…` 不在本地 Backend 仓库历史中，与 main `237a3d0` 不一致；无法确认其代码内容 |
| Web 与 Worker 一致版本 | **NOT TESTED**：本环境没有授权的生产 SSH 访问；`worker_enabled:false` 仅反映 Web 进程健康响应，不能证明独立 Worker 版本 |
| 数据库迁移 038–041 | **NOT TESTED**（无 SSH / 生产库只读访问） |
| 备份与回滚、磁盘/CPU/内存 | **NOT TESTED**（无 SSH 访问，禁止读取/输出 `app.env`、Token、OSS URL、密钥、音频正文） |
| API 与 Worker 配置一致性 | **NOT TESTED**（无法读取生产配置；仅可核对仓库模板） |
| Deploy production 工作流记录 | 未查到该仓库 `deploy-production.yml` 的运行记录 |

### ASR 模型配置不一致（已确认，仅提出隔离修复方案）

| 位置 | 值 |
|---|---|
| `deploy/app.env.example:78`（共享 Web 模板） | `DASHSCOPE_ASR_MODEL=fun-asr` |
| `src/pocket48_summarizer/mobile/analysis.py:75` | `MobileAnalysis` 强制要求 `dashscope_asr_model == "paraformer-v2"` |
| `deploy/mobile-integration.env.example:63` | `DASHSCOPE_ASR_MODEL=paraformer-v2`（注释说明不得复制共享 Web 模型） |

API 与 Worker 通过同一 `Settings`/`.env` 路径加载配置；隔离联调必须保持两者都使用 `paraformer-v2`。**本轮未修改共享 Web 模型或生产配置**，生产实际取值待有授权后只读核对。

### Worker 停止与部署排空

- `deploy-common.sh` 的 `switch_worker_release` 仅等待 `jobs`、`room_voice_processing_jobs`、`messages_status`、`subtitle_translation_requests` 归零，**未纳入 `mobile_jobs` / `mobile_stages` / 在途未知调用**。正式部署前必须增加 mobile 租约/在途调用检查或人工门禁，避免切换槽位时误重投。
- `deploy/systemd/pocket48-worker.service` 使用 `KillSignal=SIGINT`、`TimeoutStopSec=30`；`worker_cli` 同时处理 SIGINT/SIGTERM 并清理 ready 标记。`test_mobile_worker_cli.py`（包含真实子进程 ready→SIGTERM exit 0→重启恢复→预算冻结）通过；G3-fix 报告记录 11 次 SIGTERM 模拟均在 1 秒内退出。

证据：`evidence/G0-G2-closeout/production-healthz-readonly.txt`。

## 6. 风险与未验证事项

1. 生产内部状态（Release SHA、Web/Worker 同版本、迁移、备份、资源、配置一致性）未验证，需所有者提供只读访问或代为核对。
2. `deploy-common.sh` 未纳入 mobile 任务排空；正式部署前需修复并评审。
3. 全量测试 4 条 skipped 原因未展开。
4. 本机并非 CI 的同版本 JDK，但 main CI 与 PR CI 会以 JDK 25 / Python 3.12 复验。

## 7. 费用

本阶段真实 ASR、LLM、OSS 云端调用均 0 次，新增费用 **CNY 0.00**。历史 G4-B-R3 付费联调费用 CNY 0.175221 为既有记录，不计入本轮。
