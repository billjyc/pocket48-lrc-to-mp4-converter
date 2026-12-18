# Qwen3.7-plus 供应商计费与输出上界核验证据

核验日期：2026-12-18（CST）。仅公开文档检索，无真实供应商调用、无新增费用。

## 1. 官方文档来源

1. qwen3.7-plus 模型信息（更新时间 2026-12-08 20:45:52）
   https://help.aliyun.com/zh/model-studio/qwen3-7-plus
2. 深度思考（更新时间 2026-12-17 19:09:11）
   https://help.aliyun.com/zh/model-studio/deep-thinking
3. DashScope API 参考（更新时间 2026-12-17 16:58:15）
   https://help.aliyun.com/zh/model-studio/qwen-api-via-dashscope
4. OpenAI 兼容 - Chat
   https://help.aliyun.com/zh/model-studio/qwen-api-via-openai-chat-completions

## 2. 关键原文摘录

### 2.1 qwen3.7-plus 模型能力与上限（官方模型页）

```text
最大输出长度 | 131072
上下文长度 | 1000000
最大输入长度（思考模式下） | 983616
最大输出长度（思考模式下） | 131072
最大思维链长度 | 262144
```

华北2（北京）输入 <= 256k 的计费项：

```text
输入 | 2 元 / 每百万 tokens
输出 | 8 元 / 每百万 tokens
输入（缓存命中） | 0.4 元 / 每百万 tokens
```

> `MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS=65536` 是应用侧上限（ceiling），
> 不是供应商硬性上限；官方模型页给出的供应商最大输出长度是 **131072**。
> 应用实际移动请求仅发送 `max_completion_tokens=2048`（summary）与
> `1536`（highlight），远低于供应商最大值，并在 `<=256k` 输入价位内。

### 2.2 思考/推理 Token 计费（官方深度思考页）

```text
思考内容按输出 Token 计费。
部分混合思考模型在思考与非思考模式下价格不同。模型输出了思考过程时，
所有输出 Token（包括思考 Token 和回复 Token）均按思考模式的输出价格计费。
```

官方返回示例（`usage`）：

```json
{"prompt_tokens":10,"completion_tokens":360,"total_tokens":370,
 "completion_tokens_details":{"reasoning_tokens":286}}
```

> `completion_tokens` 已包含 `reasoning_tokens`；qwen3.7-plus 北京输出价为
> 8 元/百万 token。因此应用按 `usage.prompt_tokens * 2 + usage.completion_tokens * 8`
> （每百万 token 单价换算为 micro-CNY）结算，与官方计费口径一致。

### 2.3 max_completion_tokens 语义（官方 API 参考）

```text
max_completion_tokens（可选）
模型输出的最大长度，包含思维链和模型回答。模型输出超过此值时生成将提前停止，
返回的 finish_reason 为 length。
GLM 模型的默认值与最大值见 max_tokens 参数中的表格，
其他模型的默认值与最大值均为模型的最大输出长度。
与 max_tokens 的区别：max_completion_tokens 始终限制模型完整输出（思维链 + 回答）；
max_tokens 的具体限制范围随模型及 thinking_budget 设置而异。
```

> 对 qwen3.7-plus：`max_completion_tokens` 单次请求硬限制思维链 + 回答总和，
> 最大可设值为模型最大输出长度 131072。应用移动到 summary/highlight 请求均
> 显式使用 `max_completion_tokens` 且 `external_retry_attempts=1`，预算报价
> 仅在该前提下放行。

## 3. 10-token 容差说明

截至 2026-12-18 的公开官方文档检索中，**未能取得**“实际输出可比所设
`max_completion_tokens` 多最多 10 个 Token”的原文或独立权威来源。
原先 G4-B remediation 已保留的 `+10` token 预留（2058 / 1546）继续作为
**防御性保守上界**；官方文档同时声明超过 `max_completion_tokens` 会停止生成。
若该 10-token 容差不存在，预留略偏保守；若存在但超过 10，则供应商声明与
实际不一致，需要重新评审。该细节标记为 **NOT VERIFIED**，不得将其作为
供应商硬性承诺。

## 4. 结论与阻断状态

- 供应商计费口径、最大输出长度、`max_completion_tokens` 上限语义已取得官方文档证据；
  应用移动请求参数与预算结算公式与官方口径一致。
- “+10 token 容差”原文未取得，保留保守预留并标注未证实。
- **G4-B 仍为 BLOCKED / NOT VERIFIED**：本轮零真实供应商调用，G4-B 真实分析未执行、
  未验收；即使供应商计费规则已核验，也必须等待 ChatGPT 审核与项目所有者重新放行，
  本报告不得被解读为 G4-B 已解锁。

## 5. G4-C-R-VERIFY 复核（2026-12-19 CST）

合并后复验重新只读抓取 qwen3.7-plus 官方模型页（更新时间仍为 2026-12-08 20:45:52）：
最大输出长度 131072（思考模式 131072）、最大思维链 262144、上下文 1000000、
华北2（北京）输入≤256k 输入 2 元/百万 token、输出 8 元/百万 token，与上表一致。
`MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS=65536` 仍为应用 ceiling 而非供应商硬上限；
10-token 容差原文仍未检索到，维持 **NOT VERIFIED** 与保守 `+10` 预留，未降低安全门禁。
