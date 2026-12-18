# G4-A 费用保护代码与测试审计

审计对象（后端）：`chore/ai-int-g0-prep` @ `d22c89baad23c003390438f3d979191edcc0a1dd`（工作区干净）。
审计日期：2026-12-18。本轮未发起任何模型调用；以下结论来自源码审查与离线测试（163 passed）。

## 结论

**未通过（FAIL）**：后端只有按任务/按阶段的 LLM token 与调用次数上限，没有把 ASR 与 LLM 统一折算成人民币 5 元预算的原子控制；最坏硬上限超过 5 元；外部守护脚本 `g4guard.py` 不在仓库且原临时文件已丢失，无法证明 fail-closed。按任务要求，单次预估虽低于 5 元，也不能视为费用硬门禁通过。

## 7 项检查

| # | 检查项 | 结论 | 证据与说明 |
|---|---|---|---|
| 1 | ASR 和 LLM 是否统一纳入费用统计 | **否** | 后端仅记录 LLM 用量：总结节点 `usage_json`（迁移 042，`mobile/summary.py:98-104`）与高光调用 `usage_json`（`mobile/highlights/scan.py:214-235`）。ASR 阶段 `mobile_stages` 不记录用量、分钟数或单价；`mobile/analysis.py` 无任何费用字段。后端 `src/` 中不存在人民币/单价/总预算核算模块（仅 Web 礼物价格表等无关代码） |
| 2 | 每次调用前是否进行费用预留 | **部分（ASR 否，LLM 是）** | 总结：`summary.py:56-91` 在事务内按 `len(SYSTEM+payload bytes)+4096` 增加 `reserved_calls/reserved_tokens`，并写节点 `calling` 后才请求；高光：`scan.py:194-212` 先插入 `mobile_highlight_calls`（含 `reserved`）再派发。ASR：`analysis.py:259-330` 只在提交前写 `submitting` 意图并登记 deadline，没有 token/时长/金额预留，也没有对累计 ASR 费用做任何检查 |
| 3 | 并发任务是否共享原子预算控制 | **否** | LLM 预留使用 `BEGIN IMMEDIATE` 事务（`repository.py` MobileRepository.transaction）保证单任务内原子；但预算是**每任务、分阶段**的：总结用 `mobile_analysis_plans`（`summary.py:75-79`），高光用 `mobile_highlight_calls` 按 `job_id` 聚合（`scan.py:104-109`），两者互不相通，也不包含 ASR。没有跨任务/跨阶段的共享预算表。运行层通过 `mobile_slots` 单槽位（`worker.py:209-236`）串行执行一个移动任务，隔离 profile 还设置 `ENABLE_WORKER=false` 让 API 不起 worker；但这只是并发限制，不是费用预算。`app.py:97-98` 在 `mobile_api_enabled && enable_worker` 时 API 也会启动移动 worker，若配置错误可能双进程 |
| 4 | Worker 重启后是否恢复预算状态 | **LLM 是，ASR 无预算状态** | LLM 预留计数/节点与调用状态在 SQLite 持久化：`mobile_analysis_plans.reserved_calls/reserved_tokens`（迁移 039:14-15）、`mobile_summary_nodes`（`calls/state/usage_json`）、`mobile_highlight_calls`（`state/reserved/usage_json`）。重启后 `summary.py:59-73` 对 `calling/unknown` 节点报 `summary_outcome_unknown`，不重发；`recovery.py:14-38` 将 `calling/unknown` 高光块冻结，`scan.py:104-109` 仍计入已预留总量。ASR 没有预算可恢复。另：预算完全依赖该 SQLite 文件存活，本次 `/tmp/p48-g3` 被删除即全部上下文丢失 |
| 5 | 是否存在单次调用突破剩余预算的可能 / 最坏情况 | **是（5 元不成立）** | 硬上限：总结 `reserved_calls<96`、`reserved_tokens<=600000`（`summary.py:74-80`）；高光每任务 `<=64` 次、`<=600000` 预留 token（`scan.py:104-109`），每块最多 2 次（`scan.py:205-207`）。两项合计最多 1,200,000 token，按输出原价 8 元/百万 token 约 9.6 元，加 ASR 0.06 元，已超过 5 元。且预留估算不是硬截断：G3 实测高光 `completion_tokens=2732` 超过代码设置 `llm_max_output_tokens=1536`（`scan.py:172`；G4 报告推断计入思考 token），实际 token 可能高于预留公式。ASR 无上限，只靠人工/外部守护控制提交次数 |
| 6 | 超时、未知结果及重复提交是否可能造成重复扣费 | **大部分受控，不能保证零重复** | ASR：先在事务写 `submitting` 再提交；仅白名单明确拒绝判失败，其余（超时/断连/5xx/未知）置 `remotely unknown` 并阻塞队列，不自动重投（`analysis.py:19-42,286-317`；`worker.py:364-384`；`repository.py` retry 逻辑）；高光：`calling/unknown` 冻结不重发（`recovery.py:14-38`，`scan.py:92-109,269-295`），429/格式错误重试重新预留且计入 2 次上限；总结：`unknown` 不重发，schema 失败最多 3 次且每次预留（`summary.py:59-91,129-137`）。无自动重复提交路径，但用户显式 retry、限流/格式补试仍可能产生第二次计费，且没有人民币层面的幂等对账 |
| 7 | 费用保护进程退出时是否 fail-closed | **无法证明（否）** | 此前 `G4-progress.md` 记录的 `g4guard.py` 位于已删除的 `/tmp/p48-g3`，不在任何仓库中，无法复核其逻辑。按交接描述它是监控数据库阈值后向 worker 发 SIGINT 的外部守护：守护自身退出/崩溃时 worker 不会被阻止，属于非 fail-closed；且停止瞬间的在途调用仍可能计费。后端内部也没有 5 元硬预算兜底 |

## 实际执行的测试（离线、无密钥）

命令在 `g4a-verification-log.txt` 中记录；以下 9 个测试文件共 **163 passed**：

- `tests/test_mobile.py`、`tests/test_mobile_asr.py`、`tests/test_mobile_summary.py`、`tests/test_mobile_highlights.py`
- `tests/test_highlight_budget.py`、`tests/test_highlight_evidence.py`、`tests/test_highlight_recovery.py`
- `tests/test_logsafe.py`、`tests/test_mobile_integration_profile.py`

覆盖范围：ASR 结构化拒绝与未知阻塞、总结/高光分块与每任务 token/调用上限、预留累计（含 unknown 块）、`calling/unknown` 冻结、缓存复用、日志脱敏、隔离 profile 与 preflight。
**未覆盖（因为功能不存在）**：ASR 费用预留、ASR+LLM 统一人民币预算、跨任务共享预算、5 元最坏情况硬门禁、外部守护 fail-closed。因此这些测试通过不能作为 5 元费用门禁通过的依据。

## 与 5 元预算的差距（需所有者方向，不在 G4-A 自行实现）

1. 需要统一的费用账本：ASR 按实际提交音频时长/供应商用量，LLM 按 input/output token 与单价，在**同一事务**中预留并累计，超限拒绝。
2. 需要把单任务最坏硬上限压到 5 元以内（或明确接受更低预算上限的保守参数），并明确“结果未知”预留的释放规则。
3. 需要可信的 fail-closed 预算执行者（后端内部或受监督的外部进程），不能只依赖临时脚本。
4. 本轮按任务要求仅审计与记录，不修改生产代码。
