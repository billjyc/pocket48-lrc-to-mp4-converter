# G4-B 最终门禁：Qwen3.7-plus 官方计费与输出上界证据

获取日期（CST）：2026-12-19
适用模型：`qwen3.7-plus`（阿里云百炼 / Model Studio，华北2 北京，输入 ≤ 256k 档）
获取方式：公开官方文档只读抓取（curl / 浏览器抓取），未调用任何真实供应商 API；未输出/保存任何凭据。

## 1. 官方来源与链接

| 编号 | 文档 | 链接 | 页面更新时间/抓取说明 |
|---|---|---|---|
| S1 | qwen3.7-plus 模型信息 | https://help.aliyun.com/zh/model-studio/qwen3-7-plus | 页面更新时间 2026-12-08 20:45:52；2026-12-19 抓取 |
| S2 | OpenAI兼容-Chat（max_completion_tokens / 10-token 容差） | https://help.aliyun.com/zh/model-studio/qwen-api-via-openai-chat-completions | 2026-12-19 抓取（页面更新时间未显示） |
| S3 | DashScope API 参考（max_completion_tokens / 10-token 容差） | https://help.aliyun.com/zh/model-studio/qwen-api-via-dashscope | 页面更新时间 2026-12-17 16:58:15；2026-12-19 抓取 |
| S4 | 深度思考（思考 Token 计费） | https://help.aliyun.com/zh/model-studio/deep-thinking | 页面更新时间 2026-12-17 19:09:11；2026-12-19 抓取 |

## 2. 官方原文摘录

### 2.1 模型最大输出与价格（S1）

```text
qwen3.7-plus
更新时间：2026-12-08 20:45:52
上下文限制
最大输入长度 991808        最大输出长度 131072
上下文长度 1000000        最大输入长度（思考模式下） 983616
最大输出长度（思考模式下） 131072    最大思维链长度 262144

模型价格（华北2 北京，输入<=256k）
计费项    价格（元）    单位
输入      2            每百万 tokens
输出      8            每百万 tokens
输入（缓存命中） 0.4     每百万 tokens
```

### 2.2 max_completion_tokens 语义与支持模型（S2、S3）

```text
max_completion_tokens integer（可选）
模型输出的最大长度，包含思维链和模型回答。模型输出超过此值时生成将提前停止，
返回的 finish_reason 为 length。
GLM 模型的默认值与最大值见 max_tokens 参数中的表格，其他模型的默认值与最大值均为模型的最大输出长度。
与 max_tokens 的区别：max_completion_tokens 始终限制模型完整输出（思维链 + 回答）；
max_tokens 的具体限制范围随模型及 thinking_budget 设置而异。思考类模型推荐使用 max_completion_tokens。
支持以下模型：
千问 Max：Qwen3.7-Max 及之后的模型
千问 Plus：Qwen3.5-Plus 及之后的模型
千问 Flash：Qwen3.5-Flash 及之后的模型
...
实际输出 Token 数与设置的 max_completion_tokens 值之间最多可能存在 10 个 Token 的误差。
```

- `qwen3.7-plus` 属于“千问 Plus：Qwen3.5-Plus 及之后”，受 `max_completion_tokens` 支持。
- 最大可设值/默认值为模型最大输出长度：S1 给出 `qwen3.7-plus` 最大输出长度 **131072**（思考模式同一数值）。
- 10-token 容差在 S2、S3 两份官方 API 参考中均有原文：实际输出 Token 数与所设 `max_completion_tokens` 最多可能存在 **10 个 Token** 的误差。
- 因此在请求设置 `max_completion_tokens = L` 时，可据官方文档证明的单次可计费输出上界为 **L + 10 tokens**（不再是无依据推断；此前“10-token 容差未找到原文”的疑问由此官方原文解决）。

### 2.3 思考/推理 Token 计费与 completion tokens 定义（S4）

```text
计费说明
思考内容按输出 Token 计费。
部分混合思考模型在思考与非思考模式下价格不同。模型输出了思考过程时，
所有输出 Token（包括思考 Token 和回复 Token）均按思考模式的输出价格计费。
若模型在思考模式下未输出思考过程，则按非思考模式价格计费。
```

官方返回示例（同页）：`usage` 中 `completion_tokens` 包含 `completion_tokens_details.reasoning_tokens`（示例 `completion_tokens=360`、`reasoning_tokens=286`）。

- qwen3.7-plus 北京输出价为 8 元/百万 tokens（S1 单档价格），输入/输出价格无思考模式差异档；
- `completion_tokens` 为计费输出 Token（含 reasoning tokens），按 8 元/百万 token；
- 输入 Token 按 S1 输入价 2 元/百万 token（输入 ≤ 256k 档；本次样本与移动 prompt 均远小于 256k）。

## 3. 应用参数与预算上界对照

- 应用配置 `MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS=65536` 仅为应用侧 ceiling（用于配置校验），不是供应商硬上限；供应商最大输出长度为 131072。
- 移动请求由 `mobile/summary.py` 与 `mobile/highlights/scan.py` 复制 settings：
  - summary：`llm_max_output_tokens=2048`、`llm_token_limit_field="max_completion_tokens"`、`external_retry_attempts=1` → 单次可计费输出上界 **2058 tokens**；
  - highlight：`1536`、`max_completion_tokens`、`external_retry_attempts=1` → 单次可计费输出上界 **1546 tokens**；
  - 两者均未发送 `max_tokens`（测试断言）。
- `mobile/budget.py::llm_quote_micros`：要求 `llm_token_limit_field=="max_completion_tokens"` 且 `external_retry_attempts==1`，输出部分按 `(request_limit + 10) * output_price` 预留，输入部分按 `(prompt UTF-8 bytes + 8192) * input_price` 预留；报价为单次调用上限。ASR 按协议最大时长 5 小时 × 0.00008 元/秒预留 1,440,000 micros。
- 全局账本限额 CNY 5.00（5,000,000 micros）；每次真实调用前同一事务原子预留，超限/guard 异常在发送前拒绝（Mock 与独立脚本验证）。
- 若供应商实际输出超过 `L+10` 或 usage 实际费用高于预留：`settle_key` 检测 `actual > reserved` 将账本置 `fail_closed`，拒绝后续付费调用。

## 4. 结论

- **供应商计费依据：PASS（官方文档，2026-12-19 获取）**。
- **输入/输出单价、reasoning/completion 计费口径、最大输出限制：PASS**。
- **请求参数硬上界：PASS WITH NOTE（官方文档声明）**：`max_completion_tokens` 限制思维链+回答，最大可设 131072；官方明确最多 10 token 误差；因此单次可计费输出上界 = 请求值 + 10。该证明来自官方文档，**未经真实付费调用实测**（本阶段严格零付费）。

## 5. 抓取文件指纹（原始 HTML 已只读保存于本机临时目录，未入库）

- official-qwen3-7-plus.html: 7669c95fbf5c406df270e330ac09ae5198b8cec71d2885a127152992e2a0cb74
- official-openai-chat.html: 369648de0dcca8893013d3ee4e7b900d545d576b749f3b75da7cc81fc8884e93
- official-dashscope-api.html: 5bdcf217d676ae74da714e749a5fb881872727f75af1d568e85169b2e46df6a0
- official-deep-thinking.html: 4eda5d8bec98a29e3764c0243b5a974e1409f1f91c6cac3dca6012033cb6da78
