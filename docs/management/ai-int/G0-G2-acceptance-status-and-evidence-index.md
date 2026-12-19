# #46 AI-INT G0–G2 联合验收状态与证据索引（2026-12-19 最终）

总任务：[#46 AI-01/02 前后端联合验收](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/46)

## 1. 当前基线与合并状态

| 仓库 | 最终 main | 已合并内容 | 最新 CI |
|---|---|---|---|
| Android | `15afad7773f75f55d701bbcd98c7e46ef4b73317` | PR #78（`2e5b36c` 协调器测试、`eade4f1` 设备证据/报告） | main run `50493029924` success；PR run `50491986590` success |
| Backend | `384239586d8d16b1a26d5c1121b85fb704fdb715` | PR #6（`3d2666b` pre-send ASR 分类、`25cd160` P1 测试）；此前 PR #5 `0049b2b`（人工核销白名单收紧） | PR #6 run `50493241830` success；main 合并后 run `50494116205` **success** |
| 文档分支 | `docs/ai-int-g0-g2-closeout` | 本轮仅同步管理文档与证据索引，不提生产代码 | 新建 PR（不自动合并） |

## 2. G0–G2 验收状态

| 阶段 | 结论 | 已证明 | 未证明/限制 |
|---|---|---|---|
| G0 本地准备 | **PASS WITH NOTES** | Android JVM 796 / 0 failed / 0 skipped；Lint 0 errors；Debug/AndroidTest APK 成功；Backend 全量 765 passed / 4 skipped / 0 failed；P1 定向 98；ASR/分类 21；DashScope 分类 9；Worker 信号 4（含 2 真实子进程）；编译通过；生产 DB 未触碰；Backend main CI `50494116205` success | 生产服务器内部状态（Release SHA、Web/Worker 同版本、迁移、备份、资源、配置一致性）NOT TESTED |
| G1 鉴权/Capability | **PASS WITH NOTES** | 隔离 API 15/15 PASS（登录/错误密码/过期/撤销/会话隔离/Capability/无效配置/HTTPS 强制/日志无泄露）；无上传或任务创建 | 真机 G1 UI 流程沿用历史 `G1-report.md` / `G4-C-device-verification.md` 证据，最终 main 未逐项重跑 |
| G2 OSS 上传 | **PASS WITH NOTES（流程）；安全门禁 FAIL/风险接受** | 历史真实 OSS 18 项契约全部 PASS（60s 自制音频、直传、complete、MD5、断网、过期、取消、清理、跨账号 404、无任务/无模型调用）；最终代码 Mock 测试通过 | 本轮真实 OSS 重跑 NOT TESTED；OSS 最小权限 FAIL/NOT VERIFIED（主账号 AccessKey，超出 `mobile/v1/audio/`）；#50 已按所有者风险接受关闭，不等于最小权限 PASS |
| G3/G4 真实付费链路 | **未放行** | 历史 G3/G4 证据独立归档；本轮 0 次真实 ASR/LLM/OSS 调用 | 仍需所有者授权、预算、单任务硬门禁、生产只读核验与备份回滚确认；不因本轮测试或风险接受自动放行 |

## 3. 证据性质分层

- **Mock/Fake 自动化测试**：`evidence/P1-closeout/backend-*.log`、`android-*.log`、`test-summary.txt`（无真实网络/凭据，费用 0）。
- **真实设备测试**：`evidence/P1-closeout/android-compose-device.log`（HUAWEI NOH-AN00 / Android 12，23/23）；历史 #53/#54 真机截图见 `evidence/G0-G2-closeout/device-*.png`。
- **日志安全检查**：`tests/test_logsafe.py`（包含在 Backend 全量与定向）；历史真实运行日志扫描见 `evidence/G4B-real-run-20261219/logs/`。
- **真实 OSS（历史）**：`G2-report.md`、`evidence/G2/matrix-results.json`、`oss-audit-final.txt`、`db-upload-states.txt`（Backend `9e9f594` 基线，非本轮新执行）。
- **真实付费任务（历史）**：`G4-B-R3-execution-report.md`、`evidence/G4B-real-run-20261219/`（既有记录，费用 CNY 0.175221；不在本轮范围）。
- **OSS 权限风险证据**：`evidence/G4/oss-scope-probe-current-key.json`、`G4-report.md`、`G4-B-final-paid-gate-report.md`；#50 所有者风险接受记录见 Issue 评论与本目录 `G2-upload-validation-report.md`。

## 4. Issue 状态索引

| Issue | 状态 | 说明 |
|---|---|---|
| #42 | **CLOSED** | PR #78 合并；并发/幂等/账号隔离/未知恢复测试通过 |
| #44 | **CLOSED** | PR #78 + PR #6 合并；正式门禁/恢复/未知计费保护测试通过 |
| #51 | **CLOSED** | PR #5 + PR #6 合并；明确拒绝/pre-send 分类/UNKNOWN 保护与真实进程信号测试通过 |
| #50 | **CLOSED（所有者风险接受）** | 沿用现有 AccessKey 隔离使用；非最小权限技术 PASS；生产前仍建议整改 |
| #52 | OPEN（已修复证据完整） | 日志脱敏与真实日志扫描证据保留 |
| #53 | OPEN（PASS WITH NOTES） | 离线缓存/标签修复；原片重新关联缺口备注保留 |
| #54 | OPEN（PASS WITH NOTES） | 9:16 真机预览 + JVM 比例/旋转测试通过 |
| #46 | **OPEN** | G0-G2 收尾完成；G3/G4 及生产发布门禁后续跟踪 |

## 5. 最终收尾检查清单

- [x] Backend PR #6 已合并，main 包含 `3d2666b`，CI success。
- [x] Android PR #78 已合并，main 包含 `2e5b36c`，CI success。
- [x] P1 报告、联合回归报告、G0/G1/G2 报告与 #46 验收索引已同步至最终 main 事实。
- [x] #51 口径统一：DNS/ConnectError/ConnectTimeout/PoolTimeout/UnsupportedProtocol → `rejected:not_sent`；ReadTimeout/RemoteProtocolError/WriteError/429/5xx/未列入白名单 4xx → `remote_outcome_unknown`。
- [x] 测试数字统一：Android JVM 796；Android Compose 真机 23；Backend 全量 765 passed / 4 skipped / 0 failed；Worker 信号 4（2 进程内 + 2 真实子进程）。
- [x] #42/#44/#51 已按合并证据与文档同步关闭；#50 保持所有者风险接受关闭状态，不重复开启。
- [x] 区分 Mock、真实设备、历史真实 OSS/付费任务；未虚报真实云验证。
- [x] 未部署、未自动合并、未触发真实模型调用、费用 CNY 0.00。
