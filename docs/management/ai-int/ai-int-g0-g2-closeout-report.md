# AI-INT G0–G2 最终收尾报告（2026-12-19）

关联 Issue：#46；收尾范围：#42、#44、#51、#52、#53、#54、#50。本阶段仅做研发管理、文档同步与验收收尾，未开发新功能、未修改生产代码、未部署、未触发真实模型调用。

## 0. 最终结论摘要

| 项 | 结论 | 说明 |
|---|---|---|
| G0 准备 | **PASS WITH NOTES** | Android 796 JVM + Lint + 构建、Backend 765 passed、真实进程信号测试通过；生产内部状态核验 NOT TESTED |
| G1 鉴权/Capability | **PASS WITH NOTES** | 隔离 API 15/15 PASS（历史执行基线已合并入 main）；G1 UI 真机沿用历史证据 |
| G2 OSS 上传 | **PASS WITH NOTES（历史真实 OSS 流程；风险接受）** | 历史真实 OSS 18 项流程 PASS；本轮真实 OSS 重跑 NOT TESTED；OSS 最小权限技术门禁 FAIL/NOT VERIFIED，但 #50 已按所有者风险接受关闭 |
| G3 / G4 真实付费链路 | **未在本轮放行** | 真实云服务验证未执行；仍遵循原授权、费用、单任务与安全门禁 |
| #42 / #44 / #51 | **已修复、已合并、验收关闭** | Android PR #78（main `15afad7`）、Backend PR #6（main `3842395`） |
| #50 | **CLOSED（所有者风险接受）** | 不重新要求更换 Access Key；不构成最小权限技术 PASS |
| #52/#53/#54 | 已修复/证据完整（GitHub 仍 OPEN） | 历史与当前设备/日志证据保留 |
| 本阶段费用 | **CNY 0.00** | 真实 ASR/LLM/OSS 调用 0 次；历史 G4-B-R3 0.175221 为既有记录 |

## 1. 最终基线与合并记录

| 仓库 | 最终 main | 合并/提交 | CI |
|---|---|---|---|
| Android | `15afad7773f75f55d701bbcd98c7e46ef4b73317` | PR #78（含测试 `2e5b36c`、设备/报告 `eade4f1`）；P1 最终报告修正 `165a2c2` 随本文档分支同步至 main | main run `50493029924` success；PR run `50491986590` success |
| Backend | `384239586d8d16b1a26d5c1121b85fb704fdb715` | PR #6 已合并，包含 `3d2666b`（DNS/pre-send 分类）与 `25cd160`（P1 测试）；此前 PR #5 合并为 `0049b2b` | PR #6 run `50493241830` success；main 合并后 run `50494116205` **success** |
| 本文件分支 | `docs/ai-int-g0-g2-closeout` | 从最新 main 创建的文档分支（仅管理文档/证据索引） | 新建 PR，待 Review，不自动合并 |

## 2. 验收结果分类（严格区分证据性质）

| 类别 | 结论 | 证据 |
|---|---|---|
| 代码与自动化测试（Mock/Fake，隔离） | **PASS** | Android JVM 796 / 0 failed / 0 skipped；Lint 0 errors；Debug + AndroidTest APK 构建成功；Backend 全量 765 passed / 4 skipped / 0 failed；P1 定向 98 passed；ASR 分类/核销子集 21 passed；DashScope 分类 9 passed |
| 真实设备测试 | **PASS（本轮覆盖）** | HUAWEI NOH-AN00 / Android 12：`AiWorkspaceScreenTest` Compose 23/23；此前同源构建 aiInt 离线缓存结果与 9:16 预览证据保留 |
| Worker 进程信号 | **PASS（隔离 Mock 供应商 + 真实 OS 进程）** | 4 passed：2 个进程内协程测试（范围已注明）+ 2 个真实子进程 SIGTERM/SIGKILL；重启恢复 UNKNOWN、供应商调用 1 次、预算 `reserved=0 / unknown=原预留 / spent=0` |
| 日志安全检查 | **PASS** | `tests/test_logsafe.py` 通过；真实 G4-B-R3 运行日志签名 URL/AccessKey/Token 命中 0；新增 pre-send 异常不含 URL/密钥/供应商正文 |
| OSS 权限安全 | **FAIL / NOT VERIFIED（所有者风险接受）** | 现用主账号 AccessKey 权限超出 `mobile/v1/audio/`；#50 已关闭为风险例外，不等于最小权限 PASS；未来生产前仍需最小权限 |
| 真实云服务验证（本阶段） | **NOT TESTED** | 本阶段 0 次真实 ASR/LLM/OSS 调用；历史 G2 真实 OSS 证据与 G4-B-R3 真实任务证据单独归档，不冒充本轮新验证 |
| 生产部署核验 | **NOT TESTED** | 公网健康端点 release `77c3e013…` 不在仓库历史；无授权 SSH，未核对生产内部状态 |

## 3. 测试与 CI 结果

### Android（最终 main + 本轮证据）
- `./gradlew :app:testDebugUnitTest`：**796 tests（108 类）/ 0 failed / 0 skipped**；协调器 **34 tests**。
- `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest`：成功；`lintDebug`：**0 errors, 120 warnings, 1 hint**。
- `./gradlew :app:connectedDebugAndroidTest ...AiWorkspaceScreenTest`：**23 tests / 0 failed / 0 skipped**（NOH-AN00 / Android 12）。
- main CI run `50493029924` success。

### Backend（最终 main）
- 全量 `env -i pytest -q`：**765 passed, 4 skipped, 0 failed**（145.64s，2 warnings）。
- P1 定向：**98 passed**；ASR/分类/核销/联合：**21 passed**；DashScope 分类：**9 passed**；Worker 信号：**4 passed**。
- `python -m compileall -q src` 通过；生产 Web DB SHA-256 不变（`6c612aec…`）。
- PR #6 CI run `50493241830` success。

### #51 错误分类最终口径
- **明确未受理并释放队列**：provider 4xx 白名单（无 task id）→ `rejected:<status>:<code>`；`ConnectError`（DNS/连接建立失败）、`ConnectTimeout`、`PoolTimeout`、`UnsupportedProtocol` → `ProviderRequestNotSentError` → `rejected:not_sent`；任务 `asr_submit_rejected`（retryable=false），预算 `settled(0)`，后续 queued 任务继续，重启不重投。
- **保持 UNKNOWN（fail-closed）**：`ReadTimeout`、`RemoteProtocolError`、`WriteError`、`ReadError`、429、5xx、未列入白名单 4xx、非 JSON、带 task id、200 无 task id、响应解析失败。
- **人工核销**：仅接受 provider 4xx 白名单 + 精确 job/stage/attempt + 终态 + 无 remote_id；单事务、只追加审计，不支持批量/自动。

## 4. Issue 状态

| Issue | 状态 | 依据 |
|---|---|---|
| #42 | **CLOSED（验收通过）** | PR #78 已合并 `15afad7`；协调器并发/隔离/丢失响应/恢复测试 + Android 796 JVM + 23 真机通过 |
| #44 | **CLOSED（验收通过）** | PR #78 + PR #6 已合并；门禁/恢复/未知计费测试、真实子进程信号、预算断言通过 |
| #51 | **CLOSED（验收通过）** | PR #5 `0049b2b` + PR #6 `3842395`；DNS/pre-send 分类与 765 全量测试通过；文档已同步 |
| #50 | **CLOSED（所有者风险接受）** | 沿用现有 AccessKey 隔离使用，接受风险；不重新开启，非技术最小权限 PASS |
| #52 | OPEN（已修复证据完整） | 日志脱敏与真实运行日志扫描证据保留；本轮不关闭 |
| #53 | OPEN（已修复，PASS WITH NOTES） | 离线缓存/标签与 Worker 停止语义已修复；原片重新关联缺口备注保留 |
| #54 | OPEN（已修复，PASS WITH NOTES） | 9:16 真机预览 + JVM 比例/旋转测试通过 |
| #46 | **OPEN** | G0-G2 收尾完成并记录；G3/G4 与生产发布门禁仍由后续授权控制 |

## 5. 尚未解决的验证/风险

1. 真实云服务（ASR/LLM/真实 OSS 写入）本阶段未执行；G3/G4 真实付费链路仍需所有者授权、预算与单任务门禁，不自动放行。
2. 生产部署内部状态（Release SHA、Web/Worker 同版本、迁移、备份回滚、容量、配置一致性）未核验；公网 release 与仓库不一致。
3. `deploy-common.sh` 切槽 drain 仍未包含 mobile 任务；正式部署前需修复/人工门禁。
4. #50 风险接受不等于最小权限 PASS；正式部署前仍建议独立 Bucket / 前缀限定 RAM 用户与 AccessKey 轮换。
5. Backend 全量 4 条 skipped 为既有环境依赖；Android G1 真机 UI 流程沿用历史证据，本轮未逐项重跑。
6. 历史 G2 OSS 账单与 G4-B-R3 最终 BSS 账单仍 pending；本阶段新增费用为 0。

## 6. 证据索引

- 最终 P1 报告：`P1-issue-42-coordinator-fix-report.md`、`P1-issue-44-paid-gate-fix-report.md`、`P1-issue-51-worker-queue-fix-report.md`、`P1-joint-regression-report.md`
- G0/G1/G2 报告：`G0-preparation-report.md`、`G1-authentication-report.md`、`G2-upload-validation-report.md`、`issue-fix-summary.md`
- #46 验收状态与统一索引：`G0-G2-acceptance-status-and-evidence-index.md`
- 最终测试证据：`evidence/P1-closeout/`
- 历史 G0/G1/G2/设备证据：`evidence/G0-G2-closeout/`、`evidence/G1/`、`evidence/G2/`、`G1-report.md`、`G2-report.md`
- 历史 G4 真实运行/日志安全/OSS 权限证据：`G4-B-R3-execution-report.md`、`evidence/G4B-real-run-20261219/`、`G4-report.md`、`G4-B-final-paid-gate-report.md`、`evidence/G4/oss-scope-probe-current-key.json`
