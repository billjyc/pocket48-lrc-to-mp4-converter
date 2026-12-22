# RELEASE-05 测试与质量门禁结果

- 日期：2026-12-22（Asia/Shanghai）
- 基线：Android `629c843`（分支 `fix/release-05-ai-e2e`）；后端 `c3fc00c`（分支 `fix/release-05-ai-integration`）
- 真实付费授权：`REAL_PAID_TEST_AUTHORIZED=false`（真实调用 0、真实费用 0 元）

## 1. Android

| 门禁/命令 | 结果 |
| --- | --- |
| `./gradlew :app:testDebugUnitTest --rerun-tasks` | **147 测试类 / 1139 tests / 0 failures / 0 errors / 0 skipped** |
| `./gradlew :app:assembleDebug` | **BUILD SUCCESSFUL**；`app-debug.apk` 112,035,804 bytes |
| `./gradlew :app:assembleDebugAndroidTest` | **BUILD SUCCESSFUL**；`app-debug-androidTest.apk` 11,978,662 bytes |
| `./gradlew :app:lintDebug` | **0 errors / 156 warnings / 1 hint**（本轮新增/修改文件无有效 Lint 告警；告警为既有/环境差异） |
| `./gradlew :app:lintRelease` | **0 errors / 154 warnings / 1 hint** |
| 合并命令日志 | `:app:testDebugUnitTest --rerun-tasks :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug :app:lintRelease` → **BUILD SUCCESSFUL in 9m 27s**（111 tasks；`evidence/test-logs/android-gate.log`） |

OPPO PGFM10（Android 16 / API 36）真机仪器化：

| 批次 | 用例数 | 结果 | 耗时 | 日志 |
| --- | ---: | --- | ---: | --- |
| 既有 AI 设备回归批次（Ai02*、AiWorkspaceScreenTest、AiServiceSettingsScreenTest、AiClipExportDeviceTest、AiClipBatchExportDeviceTest、AiPanelWorkflowTest、AiHomeIntegrationTest、D3AiRecoveryUiTest、Ai02PreviewDeviceTest） | **70** | OK (70 tests) | 116.183s | `evidence/test-logs/oppo-ai-device.log` |
| `Ai03CloseoutDeviceTest` 独立复跑（见 OBS-R05-01） | **1** | OK (1 test) | 8.921s | `evidence/test-logs/oppo-ai03-alone.log` |
| `Ai02EvidenceTest` / `Ai02HomeEvidenceTest` 截图夹具（含 `Ai03CloseoutDeviceTest` 批跑失败记录） | 17 成功 / 1 顺序敏感失败（见 OBS-R05-01） | 证据在 `evidence/test-logs/oppo-ai-evidence.log` 与 `evidence/ui-evidence/` | — | — |
| **真机真实后端 E2E** `Release05BackendE2eDeviceTest#realBackendEndToEndOnDevice` | **1** | OK (1 test) | 2.674s | `evidence/device-e2e/device-e2e.instrument.log`、`device-evidence.json`、`host-summary.json` |

- 真实后端 E2E 宿主核对（`host-summary.json`）：`jobs_count=1` (`completed`, `result_version=2`)、`uploads=1`、`actions: create=1, grant=1`、`gate=consumed` 且绑定该 Job、`budget spent=3520 reserved=0 unknown=0`、`provider_calls: asr_submit=1, asr_task=1, asr_result=1, llm_summary=1, llm_highlight=1`、`proxy_mobile_creates=2`（首次创建 + 幂等重放，仅 1 个 Job）。
- 设备端证据（`device-evidence.json`）：提取 m4a/AAC ≈30s；无音轨 `no_audio_track`；上传 `verified`，重复声明 409 `already_verified`；分析 `completed`，摘要 2 章 + 1 条高光（1000–5000ms，`evidenceSegmentIds=[s0]`）；重建 Repository 后会话/结果恢复、账号 B 隔离。

## 2. Python 后端

| 门禁/命令 | 结果 |
| --- | --- |
| 隔离 venv（`/tmp/pocket48-release-05-python`，Python 3.12.12，`requirements.lock` + `-e . --no-deps`） | 已创建并安装 |
| `PATH=/tmp/pocket48-release-05-python/bin:$PATH python -m pytest -q tests` | **775 passed / 3 skipped / 0 failed**（258.95s；`evidence/test-logs/backend-pytest.log`） |
| 子集 `tests/test_mobile_preflight_wal.py`（PATH 含 venv） | **16 passed**（`test_mobile_preflight_wal` 需子进程 python 使用 venv，见 OBS-R05-02） |
| 隔离 AI 幂等/预算矩阵（AI01–AI20，`verify_ai_matrix.py` 针对 `c3fc00c`） | **21/21 PASS**（`evidence/ai-matrix/verify-ai-matrix.log`） |
| 跨进程后端 E2E（`scripts/mobile_e2e_fake/run_e2e.py`） | **5 组场景 PASS**（`evidence/backend-e2e/backend-e2e-main.json`、`backend-e2e-rest.json`、`backend-e2e-ops.json`） |

说明：本轮完整 pytest 首次以绝对 venv python 运行且 PATH 未包含 venv 时，`test_mobile_preflight_wal.py` 有 10 项因子进程调用系统 python 报错（OBS-R05-02）；将 venv `bin` 放入 PATH 后全量 775 passed / 3 skipped / 0 failed。

## 3. Git 检查

| 项 | Android | 后端 |
| --- | --- | --- |
| `git diff --check` | 通过 | 通过 |
| `git diff --cached --check` | 通过 | 通过 |
| `git diff --check origin/main...HEAD` | 通过（提交后） | 通过（提交后） |
| 提交 | 见 PR / `git log` | `0c27ddf` |
| PR | 见最终汇报 / PR 链接 | https://github.com/billjyc/pocket48-summarizer/pull/9 |
| CI | 以 PR 页面最新结果为准（等待完成并记录） | 以 PR 页面最新结果为准 |

## 4. 脱敏与边界

- 证据仅包含脱敏 JSON 摘要、测试日志摘要、UI 截图夹具（合成数据）；不包含真实密钥/Token、完整签名 URL、真实用户音频/转写、供应商真实响应、真实数据库、APK/AAB/大型 MP4。
- 本轮未连接生产数据库/生产服务/真实供应商；真实付费状态 BLOCKED（见 `billing-verification.md`、`remaining-issues.md`）。
