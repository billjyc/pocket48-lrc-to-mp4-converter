# G4 执行进度（当前状态）

更新时间：2026-12-18（CST）。本文件是当前交接入口；早期 G4 运行记录仅作为历史证据，不代表当前进程或实例仍存在。

## 1. 当前阶段状态

| 阶段 | 状态 | 说明 |
|---|---|---|
| G4-A 无付费准备 | **PASS WITH NOTES** | 费用账本、API CLI 入口、隔离环境修复完成；Backend 修复提交见下文 |
| G4-B 授权 | **PASS** | 项目所有者已明确批准 |
| G4-B 前置检查 | **NOT TESTED** | 需 TRAE CN 在真实执行环境重新检查 |
| G4-B 真实分析 | **AUTHORIZED / NOT STARTED** | 最多一个新 job、一次完整分析、新增累计费用不超过 CNY 5.00 |
| G4-B 结果与真机验收 | **NOT TESTED** | 等真实执行后提交证据 |
| G4-C 缓存与安全复验 | **NOT STARTED** | 不属于本次授权 |

## 2. 所有者已冻结的执行约束

- 样本：设备上的 `12min.mp4`；SHA-256：`e4d8939f402772275cdc7adfd0d12e2e15a8486ae919ac30797d06c1e6381812`；大小 261,476,002 bytes；时长 732.405 s。
- 设备基线：HUAWEI NOH-AN00 / Android 12 / API 31；执行时必须重新确认设备、系统、APK 和连接状态。
- 模型：ASR `paraformer-v2`；LLM `qwen3.7-plus`。
- 最多一个新 G4-B job；ASR 最多一次真实提交；最多一次端到端分析。
- 本次新增费用上限 CNY 5.00；ASR、总结、高光共用 Backend migration 043 的同一全局账本。
- 未知、超时、断连、5xx、usage 缺失、Worker 中断等一律冻结预算并停止；不自动重试、不换幂等键、不建第二个 job、不手工核销。
- 沿用主账号 AccessKey 是所有者接受的安全例外；不得创建 RAM 用户或修改 Bucket/IAM/ACL。秘密只能存在于权限 0600 的本机文件中。
- 豁免事前人工独立标注；只做事后单样本人工定性评价，不计算 Precision/Recall/F1 或宣称客观准确率。
- 不授权生产部署、main 合并、发布、生产 Web 数据库操作、代码修改或 G4-C。

## 3. 必须使用的代码基线

Backend 仓库 `billjyc/pocket48-summarizer`：

- 分支：`chore/ai-int-g0-prep`
- 必须包含提交：`c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0`
- 修复内容：migration 043、统一 CNY 预算账本、调用前原子预留、unknown 冻结、重启恢复、fail-closed、标准 API CLI 导入修复。
- API 与 Worker 必须使用同一个 Backend commit、同一隔离环境和同一 SQLite 账本。
- 如果当前远端分支或实际部署实例不包含该提交，停止，不允许付费。

Android 仓库：`billjyc/pocket48-lrc-to-mp4-converter`。执行前记录实际分支、HEAD、工作区状态、aiInt APK 版本及 SHA-256；不得覆盖或丢弃用户改动。

## 4. G4-B 执行前门禁（零付费）

TRAE CN 必须逐项提供证据：

1. 不复用旧 `/tmp/p48-g3`、旧数据库、旧进程、旧端口或旧 `g4guard.py`；重新创建隔离实例。
2. 独立目录/数据库/维护目录/端口/日志；目录 0700、秘密 env 0600；旧 Web 功能关闭；API 不隐式启动第二个 Worker。
3. migration 043 已应用；预算账本恰有一行、limit=5,000,000 micros、guard_state=ok、pricing version 一致。
4. 调用表为空，spent/reserved/unknown 均为 0，账本聚合一致；不得通过清空账本释放额度。
5. `scripts/mobile-preflight.sh` 通过，无活动任务、租约、calling/unknown 调用。
6. LLM 单次 billable output cap、ASR/LLM 单价和计费口径已核验；自动付费 retry 已禁用。
7. 设备/aiInt/HTTPS 精确主机核验通过；样本大小、时长、SHA-256 与批准值一致。
8. 主账号凭据仅在本机权限 0600 的秘密文件中；不输出、不提交、不截图。
9. 不满足任一条件则停止并报告，禁止真实模型调用。

完整检查清单、执行步骤和停止条件见 `G4-B-execution-prompt.md`。

## 5. 真实执行后的交付

提交 `G4-B-execution-report.md`，包含：

- 设备、OS、APK、Android/Backend commit 和实际部署版本。
- 隔离环境、migration 043、preflight、预算账本初始/最终快照。
- 唯一 job 的创建、上传、ASR、总结、高光时间线与各阶段真实调用次数。
- 供应商状态、ASR 时长、LLM usage、预留/实际费用；未出账费用标为 pending，不得记作 0。
- 脱敏日志、关键截图、失败证据、原片定位与结果恢复证据。
- 章节/高光的单样本事后人工定性评价。
- OSS 本次任务对象范围与清理证据；不得操作其他前缀对象。
- 结论 PASS / PASS WITH NOTES / FAIL / NOT TESTED，区分事实、声明、推断、未验证。

任务完成后停止，等待 ChatGPT 审核；不得自行开始 G4-C、部署、合并或发布。

## 6. 历史快照说明（不可作为当前运行状态）

早期 `G4-progress.md` 曾记录 2026-12-18 17:51 的 `/tmp/p48-g3` 实例、旧 Backend `d22c89b`、旧 API/Worker/guard 进程及历史 job。后续 G4-A 最终核查明确：该临时实例、数据库、日志与进程已不存在；旧 G4 的最终任务状态无法恢复，但其费用已通过只读 BSS 核对，归属 qwen 实付约 ¥0.089864。

因此：
- 不要执行旧进度中的 pkill 命令，不要尝试连接旧数据库或旧端口。
- 不要把旧 job 当作本次获批的 G4-B job。
- 不要复用旧守护阈值替代 migration 043 的后端账本。
- 不要删除历史 OSS 对象或清理 unknown 账目，除非有单独授权和可核验对象归属。

## 7. 最新证据索引

- `G4-A-preparation-report.md`：G4-A 最终准备与 §12 阻塞修复记录。
- `evidence/G4/g4a-blocker-fixes-evidence.md`：预算账本/API 入口/隔离环境修复证据。
- `evidence/G4/g4-bss-daily-bill-verification.md`：历史费用只读 BSS 对账。
- `G4-B-execution-prompt.md`：本次唯一有效的 G4-B 执行提示词。
- `G4-report.md`：联合验收总报告与当前门禁。
