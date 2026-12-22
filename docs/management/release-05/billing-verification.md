# RELEASE-05 计费安全、预算账本与真实付费授权状态

- 日期：2026-12-22
- 授权状态：`REAL_PAID_TEST_AUTHORIZED=false`、`AUTHORIZED_JOB_COUNT=0`、`AUTHORIZED_BUDGET_CNY=0`
- 结论：
  1. 阶段 A 零费用计费安全链路 **PASS**：真实预算账本/预留/结算/unknown 冻结逻辑在跨进程 E2E、AI 矩阵、后端 pytest 中全部生效。
  2. 阶段 B 真实供应商计费 **BLOCKED**：真实供应商调用 **0 次**、真实费用 **0 元**、真实新增 Job **0 个**（真实账号/真实供应商）；本地隔离沙箱中新增 Job 仅用于零费用 Fake 验证，不计入真实 Job 数量。
  3. **禁止**将 Fake 账本数值当作真实供应商账单；本轮不宣称真实计费已核对。

## 1. 隔离环境账本实测（Fake 定价，非真实发票）

- 预算上限：`MOBILE_BUDGET_CNY=5`（5,000,000 micros，硬上限）；价格版本 `cn-2026-12`。
- 单价配置（隔离默认，非供应商现行报价承诺）：ASR 0.00008 CNY/秒；LLM 输入 2 CNY/百万 token、输出 8 CNY/百万 token，最大可计输出 65536 tokens。

| 场景 | 预留 reserve（micros） | 实际结算 spent（micros） | unknown 冻结（micros） | 剩余预算（limit−spent−reserved−unknown） | 说明 |
| --- | --- | --- | --- | --- | --- |
| 主链路（30s 音频、1 次 ASR + 1 次摘要 LLM + 1 次高光 LLM） | ASR 1,440,000；summary 83,366；highlight 84,352 | ASR **2,400**（30s×0.00008 CNY/s）；summary **560**；highlight **560**；合计 **3,520** | 0 | 4,996,480 | 全部 `settled`；无超限、无重复扣费；`guard_state=ok` |
| 4 次完成任务（ops 基线/API 重启/Worker 重启/取消前，含 llm_summary 被杀冻结） | 每任务预留同上 | 4×3,520 = 14,080（取消任务 0） | 83,366（被杀任务的 summary 调用） | 4,902,554 | 强杀后未自动重放收费调用；unknown 保持冻结 |
| ASR 429 / 5xx / 超时（3 个独立沙箱） | ASR 1,440,000 | 0 | **1,440,000** | 3,560,000 | 远端结果未知 → 预留冻结；调用次数均为 1；无自动重试 |
| LLM 超时 / usage 缺失 | ASR 1,440,000；summary 83,366 | ASR 2,400（+ 高光等已结算项） | **83,366** | 可见余额充足 | usage 无法确认时按未知冻结，而非按 0 结算；任务可按已有结果完成但不低估成本 |
| 摘要非法 JSON / 语义校验失败 | ASR 1,440,000；summary 83,366 | ASR 2,400 + summary 560 = 2,960 | 0 | 4,997,040 | 模型已返回（计入实际 token）；结果校验失败不重放收费调用 |
| 高光语义校验失败 | 三重预留 | 3,520 | 0 | 4,996,480 | 高光失败不发布假高光；摘要结果仍可用 |
| 预算不足（limit=100 micros） | 0 | 0 | 0 | 100 | 发送前 `budget_exceeded`；供应商调用 **0**；账本无脏预留 |

- 证据：`evidence/backend-e2e/backend-e2e-main.json`、`backend-e2e-rest.json`、`backend-e2e-ops.json`、`evidence/device-e2e/host-summary.json`（设备端真实链路账本 spent=3520，reserved=0，unknown=0）。
- 后端隔离矩阵 AI19/AI20：unknown 冻结 1,440,000 不重放；预算不足 0 供应商调用；一次性授权消费后 409；21 行 PASS（`evidence/ai-matrix/verify-ai-matrix.log`）。

## 2. 一次性任务门禁与真实付费门禁

| 机制 | 本轮实测 | 结果 |
| --- | --- | --- |
| `MOBILE_SINGLE_JOB_GATE_ENABLED=true` 一次性授权 | 主链路第 1 个 Job 成功消费 gate（`available→consumed`，绑定 job_id）；随后新 key/新上传创建 → 409 `one_job_limit_reached`，即使第一个任务已结束 | PASS |
| Android 设备真实链路 | 真机联调仅创建 1 个 Job，gate consumed 绑定该 job；重复提交同键不新增 Job | PASS |
| 预算超限 fail-closed | limit=100 micros 时创建后任务失败 `budget_exceeded`，供应商 0 调用 | PASS |
| 账本完整性 fail-closed / 损坏阻断 | 后端 `test_mobile_budget.py`（账本一致性/损坏/重启冻结/并发预留）、`test_mobile_preflight_wal.py` 16 项 | PASS（BE-PY） |
| 真实供应商门禁默认关闭 | `MOBILE_OSS_VERIFIED=false`、`MOBILE_ANALYSIS_ENABLED` 仅在隔离测试进程由测试替身接管；`DASHSCOPE_API_KEY/LLM_API_KEY/ALIYUN_*` 均为 `e2e-dummy-*` 或空 | 真实调用 0 |

## 3. 阶段 B：真实付费验收（BLOCKED）

- 未执行：项目所有者未授权，`REAL_PAID_TEST_AUTHORIZED=false`；本轮无真实付费 Job、无真实供应商调用、无真实账单。
- 未通过关闭预算限制、重置账本、删除任务记录或更换幂等键绕过授权。

### 首次真实验收申请模板（待所有者批准后填写并执行）

| 项 | 需提供/确认 |
| --- | --- |
| 授权状态 | 明确 `REAL_PAID_TEST_AUTHORIZED=true`、`AUTHORIZED_JOB_COUNT=1`、`AUTHORIZED_BUDGET_CNY≤5`（受项目 5 CNY 上限约束） |
| 独立测试账号 | 隔离后端临时库中创建的专用账号（不连接生产库/生产账号） |
| 测试音频 | 所有者指定并授权使用的短音频；记录时长、大小、SHA-256 |
| 模型与供应商 | 确认实际 ASR 模型（后端当前硬要求 `paraformer-v2`）、LLM 模型（当前默认 `qwen3.7-plus`）及官方地域/价格来源 |
| 费用估算 | ASR 最大预计费用 = 时长 × 单价；LLM 输入 × 输入单价 + 最大输出 token × 输出单价；给出合计上限并与 5 CNY 门禁核对 |
| 调用阶段/最大次数 | ASR 提交 1 次（+轮询不单独计费）、摘要 LLM 每节点 1 次、高光扫描 LLM 按块上限；总最大请求数及保守预留与 `budget` 报价一致 |
| 环境与隔离 | 独立 `DATA_DIR/MAINTENANCE_DIR/端口`、临时 SQLite、隔离 OSS 桶/前缀、Worker 单实例、禁止生产告警/监控修改 |
| Preflight | 运行 `scripts/mobile-preflight.sh <sqlite> --first-deploy` 确认无活跃/未决任务、账本一致、门禁可用、无供应商未决调用 |
| 异常停止/核销 | 远端未知立即停止后续付费操作，保留账本/请求标识/脱敏证据，使用 `mobile_reconcile_unknown.py` 人工核对，不创建第二个 Job、不擅自补预算 |

**在所有者明确授权并完成上述 preflight 前，真实付费验收保持 BLOCKED，不得提交真实付费任务。**
