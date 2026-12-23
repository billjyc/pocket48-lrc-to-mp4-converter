# 真实 AI 分析任务（任务 D-03/D-04 / 任务 E）

- 执行日期：2026-12-23（Asia/Shanghai）
- 结论：**PASS（真实任务唯一创建并完成，结果版本 2，3 条真实高光）**
- 设备：`DEVICE-API31-01`（HUAWEI NOH-AN00，Android API 31），aiInt 构建
- 后端 release：`2cfe1893fda1c9deb04b30224b99f834b6c92037`（服务恢复后）
- 证据：[evidence/real-result-redacted.json](evidence/real-result-redacted.json)、[evidence/real-upload-and-task-attempt.json](evidence/real-upload-and-task-attempt.json)、`evidence/screenshots/08-11-*`

## 1. 首次被阻塞与恢复（零费用 → 唯一任务）

| 时间（CST） | 事件 |
| --- | --- |
| 17:35–17:39 | 首次创建分析任务：生产旧授权门禁返回 409 `one_job_limit_reached`；本地保留待核验任务、原幂等键、已上传且服务端核验的音频（`verified=true`，24h 绑定），未创建任务、未产生模型费用 |
| 18:42 | 服务恢复：`/healthz` release `2cfe1893...`，`/capabilities` 为 upload/analysis/highlights=true（重新推荐未开放） |
| 18:43:31 | 在设备 AI 面板点击“核验原请求”并确认：复用**原幂等键与冻结请求**重放创建请求；未重新提取/上传音频 |
| 18:43:31 | `CreateJob` 成功，返回唯一真实任务（匿名摘要见证据 `job_id_digest`）；本地任务 `phase=completed`，`create_attempted=true`，`create_outcome_unknown=false`，`declare_attempt=1`、`upload_attempted=true`、`verified=true` |

客户端操作记录审计：`UploadGrant` 1 次 Succeeded、`CreateJob` 1 次 Succeeded，无重复上传、无重复创建、无自动重试。

## 2. 真实任务状态迁移（Android UI + 后端查询）

| 时间（CST） | 后端 status / revision | 前端阶段（Android AI 面板/主页） |
| --- | --- | --- |
| 18:43:31 | 创建成功 | “正在识别语音” / 语音识别“模型正在处理” |
| 18:43:46 | `summarizing` / rev 7，`transcript=completed`、`summary=running`、`highlights=pending` | 语音识别已完成，内容总结模型处理中 |
| 18:44–18:45 | 分析期间在 Android 上继续编辑（见 `concurrent-editing.md`）；主页/任务中心显示“进行中 / 云端 AI 分析中” | 切换面板、样式、剪辑、全屏、返回首页均正常 |
| 18:45:14 | `highlighting` / rev 9，`result_version=1`（总结先发布），`transcript/summary=completed`、`highlights=running` | 强杀冷启动后恢复“进行中”任务 |
| 18:45:30 | `completed` / rev 10，`result_version=2`，`modules={transcript:completed,summary:completed,highlights:completed}`，`error=null` | 首页显示“分析已完成”，结果页显示“已完成 · 结果版本 2” |

- `warnings=["asr_may_be_inaccurate","channel_0_only"]`（不再出现 `no_candidates`/`below_threshold`）。
- `provenance={"asr_model":"paraformer-v2","llm_model":"qwen3.7-plus","prompt_version":"mobile-summary-v1"}`。
- 分析总耗时约 2 分钟（18:43:31 → 18:45:30），期间应用经历强杀冷启动，Worker 正常完成，无重复任务。

## 3. 真实结果概览

- 内容概览：主播分享挑选与品尝零食/海带/汤/肉类等美食过程，期间闲聊发型偏好、展示新剪刘海，提及久坐不适，最后道别结束直播。
- 3 个章节（均在原片 964,063 ms 内）：
  1. `12020–362958 ms` 挑选零食与分享身体状况
  2. `362958–718820 ms` 品尝美食与展示新发型
  3. `728900–954720 ms` 闲聊发型与直播结束
- 3 条真实高光候选（详见 `real-highlights.md`），全部满足 `0 ≤ start < end ≤ duration_ms`。
- 结果无转写原文/全文证据保存（仅结构化摘要与高光元数据，标识匿名化）。

## 4. 任务终态与恢复

- 终态 `completed`，`result_version=2`，重复冷启动/重新进入只读取本地快照与 GET 结果，不会重建任务或发起新付费请求（操作记录仅 1 次 UploadGrant + 1 次 CreateJob）。
- 真实分析期间强杀冷启动恢复 PASS（见 `concurrent-editing.md`、`cross-route-recovery.md`）。
