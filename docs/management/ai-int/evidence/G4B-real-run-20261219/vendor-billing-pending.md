# G4-B 计费与账单状态（2026-12-19 CST）

## 1. 本次调用用量（来自供应商响应 usage，保存于隔离库）

| 阶段 | 调用/Key | 模型 | 状态 | 输入 tokens | 输出 tokens | 计费单价 | 记账费用（micros CNY） |
|---|---|---|---|---:|---:|---|---:|
| ASR | `asr:job_f427485cbcea1a5beb48297a4480d092:transcribing:1` | `paraformer-v2` | settled | — | — | 0.00008 元/秒 × 732.334 秒 | 58,593 |
| 总结 n0 | `summary:job_f427485cbcea1a5beb48297a4480d092:v1:l0:n0:c1` | `qwen3.7-plus` | settled | 2,188 | 2,046 | 输入 2 元/百万；输出 8 元/百万 | 20,744 |
| 总结 n1 | `summary:job_f427485cbcea1a5beb48297a4480d092:v1:l0:n1:c1` | `qwen3.7-plus` | settled | 1,848 | 2,048 | 同上 | 20,080 |
| 总结 n2 | `summary:job_f427485cbcea1a5beb48297a4480d092:v1:l0:n2:c1` | `qwen3.7-plus` | settled | 166 | 569 | 同上 | 4,884 |
| 高光 | — | — | 未执行 | 0 | 0 | — | 0 |

- 总调用数：**4**（ASR 1 次 + LLM 3 次）；高光供应商调用 **0** 次。
- 账本累计：`spent_micros = 104,301`，`reserved_micros = 0`，`unknown_micros = 0`，`guard_state = ok`。
- 折算实际记账费用：**CNY 0.104301**（约 0.1043 元），预算上限 CNY 5.00（5,000,000 micros），占比约 2.09%。
- 每次调用后账本按供应商返回 `usage` 结算；未出现 `unknown` 冻结或缺少 `usage`。

## 2. 供应商账单（BSS）状态

- 本次会话未执行阿里云 BSS 账单查询，因此**供应商侧出账金额/开票金额状态为 pending**，未将其写成 0 元。
- 上述费用为按供应商响应 `usage` 与已核验单价（见 `evidence/G4B-final-gate/vendor-billing-evidence.md`）计算得到的账本费用；最终以阿里云账单为准。
- 未修改任何预算限额、未手工核销或释放预留、未提升 `MOBILE_BUDGET_CNY=5`。
