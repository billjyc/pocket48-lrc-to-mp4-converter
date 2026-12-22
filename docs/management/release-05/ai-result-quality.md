# RELEASE-05 AI 结果解析、证据校验与质量边界

- 日期：2026-12-22
- 环境：真实 `MobileAnalysis` / 摘要与高光校验 / Android 结果模型解析；供应商为 MockTransport（输出固定受控样例）。**不代表真实大模型语义质量。**
- 结论：解析、证据绑定、弹幕时间映射、审核字段在 Mock 供应商输出下全部按契约工作；真实供应商结果质量待 Phase B 授权后人工评阅。

## 1. 真实后端 E2E 结果（Mock 供应商 → 真实协议/校验）

- ASR：Mock 返回 2 句（1000–5000ms、12000–17000ms）；真实 `normalize` 生成分段 `s0`/`s1`；1 声明的 2 声道音频触发 `channel_0_only` 与 `asr_may_be_inaccurate` 提示（真实规则）。
- 摘要：真实 `summary.summarize` 调用 LLM（Mock）并校验 `Outline` 模型与 evidence ID：
  - `overview`：非空中文概述；2 个章节，`start_ms/end_ms` 由证据分段计算（1000–5000、12000–17000）；
  - 证据非法（`s999`）场景：`summary_invalid`，不发布错误章节（D19）。
- 高光：真实 `highlight` scan（indexed-v2）、证据校验、融合/排序/20% 审阅预算选择：
  - Mock 返回 2 个事件，最终发布 1 条高光（标准审阅预算 20%×30s=6s，4s 事件入选）；
  - 字段：`title=观众问答`、`category=interaction`、`start_ms=1000`、`end_ms=5000`、`evidence_segment_ids=[s0]`、`evidence_danmaku_ids`（弹幕 2500ms 落在事件范围且 lag 规则内；受控样例中为 0 条或按窗口收集）；
  - 证据越界场景：`highlight_invalid`，摘要仍可发布（partial_failed，result 200）；
  - 无候选场景（早期 10s 音频/20%预算=2s 小于最小 3s 事件）：真实规则返回 `no_candidates`/`review_budget_too_small`；切换 30s 受控素材后正常产出高光（说明校验/预算规则真实生效而非被绕过）。
- Android 侧解析：`HttpAiMobileApi.jobResult` → `AiAnalysisResult`：摘要/章节/高光/模块状态/来源与版本成功解析；设备端断言 `summary.overview` 非空、chapters≥1、highlights≥1、时间范围有效且 `evidenceSegmentIds` 非空；重开恢复后 resultVersion 一致。

## 2. 质量与边界

| 项 | 结论 |
| --- | --- |
| 协议/结构/证据 ID 严格校验 | PASS（真实校验代码；非法 JSON/语义/越界/重复引用等由 faults 与后端 pytest 覆盖） |
| 时间基准（source_video_ms）与弹幕偏移一次应用 | PASS（Android JVM/设备导出测试 + 集成 E2E 弹幕时间在范围内） |
| 摘要章节去重/时间排序/上限 | 由后端 `test_mobile_summary.py`、`test_mobile.py` 覆盖（本轮 pytest 通过） |
| 高光类别/主题/冲突合并/排序/20% 审阅预算 | 由后端 `test_mobile_highlights.py` 与本轮 30s 选择结果验证 |
| 真实模型中文质量、召回率、误报、长直播语义 | **NOT TESTED**（Mock 供应商；需 Phase B 授权真实调用并人工评阅） |
| 真实转写准确度/说话人/方言/噪音 | **NOT TESTED**（Mock ASR） |
| 真实供应商限流/长尾错误码 | 部分通过故障注入（429/5xx/超时），真实供应商错误码与账单映射待 Phase B |

## 3. 证据

- `evidence/backend-e2e/backend-e2e-main.json`（happy_path）、`backend-e2e-rest.json`（faults）。
- `evidence/device-e2e/device-evidence.json`（设备端解析结果字段）。
- 本轮不保存真实转写文本或隐私内容；受控样例仅为合成中文短句。
