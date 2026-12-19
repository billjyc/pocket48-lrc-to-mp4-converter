# AI-INT G4-B 真机真实联调执行报告

日期：2026-12-19（CST）  
关联：#46、#50、#51、#52、#53、#54  
执行依据：`docs/management/ai-int/G4-B-execution-prompt.md`、`docs/management/LEAN-DELIVERY-MODE-V2.md`  
授权：所有者已确认“确认执行本次 G4-B 真实联调”（最多 1 个真实分析任务、累计新增费用上限 CNY 5.00、unknown 不自动重试）。  
说明：本报告替代 2026-12-18 的前置门禁阻断版 `G4-B-execution-report.md`；该历史报告已归档至 `evidence/G4B-final-gate/G4-B-execution-report-blocked-20261218.md`。

## 1. 执行结论

**FAIL（真实链路已执行并到达终态，但“总结 + 高光 + 结果返回”核心验收未通过）。**

- 本次真实 job 数：**1**（无第二个任务，未更换幂等键/未 forceNew）。
- 本次真实供应商调用：**4 次** — `paraformer-v2` ASR **1 次**、`qwen3.7-plus` 总结 LLM **3 次**、高光 LLM **0 次**。
- 实际账本费用：**CNY 0.104301**（预算上限 CNY 5.00，未超限）。
- 成功部分：Android 登录/能力查询、本地音频提取（12:12 视频→5,256,348 bytes m4a）、OSS 直传与服务端核验、ONEJOB 单任务消费、ASR 转写完成、任务状态回传 Android、失败态真实展示、冷启动恢复。
- 失败部分：总结阶段 3 个分片中 2 个失败（`summary_invalid`），job 终态 `partial_failed`，`result_version=0`，无可用总结/章节/高光结果；高光阶段未启动（`pending`，供应商调用 0 次）。
- 未出现 `unknown` 冻结，`guard_state=ok`、`reserved=0`、`unknown=0`；未重试、未创建第二任务、未修改生产代码/生产数据库/生产 `.env`、未部署/合并/发布。

## 2. 基线、设备与版本

| 项 | 值 |
|---|---|
| Backend | `billjyc/pocket48-summarizer` `main` @ `e04fbcb886fefcfd68141f74a7791de6d48475b5`（含 ONEJOB Migration 044 与测试隔离修复），工作区干净 |
| Android/文档仓库 | `billjyc/pocket48-lrc-to-mp4-converter` `main` @ `478eb11059761d9942482c214b96065067535d20`，未修改源码；仅既存未跟踪 `data/` 未触碰 |
| 设备 | HUAWEI `NOH-AN00`，Android 12 / API 31，构建 `NOH-AN00 4.2.0.196(C00E182R6P6)` |
| 安装 APK | `com.pockt48.lrc_to_cc_video.aiint`，`versionName=1.0-aiint`，`versionCode=1`，安装/更新时间 `2026-12-18 20:34:41` |
| APK SHA-256 | `51fa9df75e9a5178c7e018ed012ed19accd33c3332b8ae9fa6f92be66e986922`（设备安装包与本地 `app/build/outputs/apk/aiInt/app-aiInt.apk` 一致） |
| 样本 | `/sdcard/DCIM/Camera/12min.mp4`，`261,476,002` bytes，SHA-256 `e4d8939f402772275cdc7adfd0d12e2e15a8486ae919ac30797d06c1e6381812`；App 读取为 `12:12 · 540×960`，AAC |
| 样本声明时长 | 源视频 `duration_ms=732,405`；提取音频 `duration_ms=732,334`，`audio_offset_ms=0`，`m4a / audio/mp4 / AAC / 44100 Hz / 2 ch` |
| 服务入口 | `https://127.0.0.1:18770`（本地 TLS 终止代理 → API `127.0.0.1:18771`，证书 SHA-256 与 APK 内置测试证书一致）；`adb reverse tcp:18770 tcp:18770` |
| 测试账号 | 专用隔离账号 `g4b`（密码/令牌未写入报告与证据） |
| 隔离目录/DB | `/tmp/p48-g4b-run`（0700）；DB `data/mobile-g4b-run.sqlite3`；API 与 MobileWorker 共用同一 DB/配置；`ENABLE_WORKER=false`、`WORKER_MODE=mobile`、单 Worker 实例锁 |
| 生产 Web DB | `/Users/jiayicong/PycharmProjects/pocket48-summarizer/data/pocket48.sqlite3`，执行前后 SHA-256 均为 `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d`（size `3,424,256`，mtime `1797610917` 未变） |

## 3. 隔离环境、Migration 与 Preflight

- 隔离库迁移 **44** 个，包含 `043_mobile_budget.sql` 与 `044_mobile_g4b_one_job_gate.sql`；`MOBILE_SINGLE_JOB_GATE_ENABLED=true`、`MOBILE_BUDGET_CNY=5`、`MOBILE_BUDGET_PRICING_VERSION=cn-2026-12`、`DASHSCOPE_ASR_MODEL=paraformer-v2`、`LLM_MODEL=qwen3.7-plus`、`MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false`。
- 执行前 `mobile_g4b_authorization` 为单行 `available`；`mobile_jobs=0`、`mobile_uploads=0`、`mobile_budget_calls=0`、`mobile_stages=0`、`mobile_summary_nodes=0`、`mobile_highlight_calls=0`、`mobile_tokens=0`。
- 执行前账本：`currency=CNY, limit_micros=5,000,000, spent_micros=0, reserved_micros=0, unknown_micros=0, guard_state=ok, pricing_version=cn-2026-12`；执行前 `scripts/mobile-preflight.sh` **exit 0**（全零）。
- 执行前 in-process capability：`upload_enabled=true, analysis_enabled=true, highlights_enabled=true`，支持 `m4a/audio/mp4/AAC/44100-48000Hz/1-2ch`、`max_bytes=268,435,456`、`max_duration_ms=18,000,000`、`features=["inline_danmaku","highlights"]`。
- 执行后 `scripts/mobile-preflight.sh <隔离DB>` → **exit 0**：
  `mobile_jobs_active=0 mobile_jobs_leased=0 mobile_stages_in_flight_or_unknown=0 mobile_summary_nodes_calling_or_unknown=0 mobile_highlight_calls_calling_or_unknown=0 mobile_budget_calls_calling_or_unknown=0`（`preflight-after.txt`）。
- 生产 DB/生产 `.env` 未被连接或修改；所有真实操作仅针对 `/tmp/p48-g4b-run` 隔离库与 `mobile/v1/audio/` 本次上传对象。

## 4. 唯一 Job 时间线、调用次数与唯一性证据

- **Job ID**：`job_f427485cbcea1a5beb48297a4480d092`
- **Upload ID**：`up_e081f0377a4d2d2a9a159f37d2bb51b0`（`grant_count=1`，仅一次授权/一次 PUT）
- **OSS 对象**：`mobile/v1/audio/20261219/984a5322fe996f1cdb14ff5536571900`
- **ONEJOB 授权**：`mobile_g4b_authorization` 由 `available` → `consumed`，绑定上述 job，`claimed_ms=1797651080594`（与 job `created_ms` 相同，位于同一事务）；execution 后无第二行、无重置、无重放创建。
- **Job 终态**：`state=partial_failed`，`failed_stage=summarizing`，`modules={"transcript":"completed","summary":"failed","highlights":"pending"}`，`result_version=0`，`revision=8`，`error={"code":"summary_invalid","message":"分析阶段失败","request_id":"684dc2fe0002eaba0dc3f3d4439fbcea","retryable":false}`，lease 已释放（`lease_owner=null`）。
- **供应商调用计数**：ASR 提交 `1` 次（`mobile_stages.transcribing.attempt=1, submit_state=completed`，`remote_id` 脱敏为 `6604f361-****-****-****-77da1696abf6`）；总结 LLM `3` 次（3 个 `level=0` 分片，各 `calls=1`）；高光 LLM `0` 次（`mobile_highlight_runs=0, mobile_highlight_blocks=0, mobile_highlight_calls=0`）；重试/自动重试 `0` 次。
- **ASR 警告**：`["asr_may_be_inaccurate","channel_0_only"]`（原音频 2 声道由 ASR 仅处理通道 0，属服务端已知告警；转写阶段本身返回成功）。

### 4.1 时间线（CST，2026-12-19）

| 时间 | 事件 |
|---|---|
| 11:29:30 | Android 登录 `POST /api/mobile/v1/auth/login` → 200；随后 `GET capabilities` → 200 |
| 11:31:08 | 在“分析授权”页勾选同意并点击“开始分析”；App 开始本地音轨提取 |
| 11:31:19.311 | `POST /uploads/audio` → 200，创建唯一上传授权（`grant_count=1`） |
| 11:31:20.528 | `POST /uploads/audio/up_e081f0377a4d2d2a9a159f37d2bb51b0/complete` → 200；服务端核验对象（`actual_bytes=5,256,348`） |
| 11:31:20.594 | `POST /analysis-jobs` → 202；创建唯一 job，ONEJOB 授权原子转为 `consumed` |
| 11:31:21.812–11:31:32.975 | ASR `transcribing` 阶段 attempt 1，`submit_state=completed`；ASR 调用结算 `58,593 micros` |
| 11:31:32.978–11:31:33.000 | `normalizing` 完成（80 个转写片段） |
| 11:31:33.004 | 进入 `summarizing`，并行发起 3 个分片 LLM 请求（各预留并由账本管理） |
| 11:31:41.069 | 分片 `n2`（724,160–729,080 ms）完成：prompt 166 / completion 569 tokens，结算 `4,884 micros` |
| 11:32:01.297 | 分片 `n0`（7,280–359,000 ms）失败：prompt 2,188 / completion **2,046** tokens，结算 `20,744 micros` |
| 11:32:06.733 | 分片 `n1`（361,960–720,520 ms）失败：prompt 1,848 / completion **2,048** tokens，结算 `20,080 micros` |
| 11:32:06.735 | Job 进入终态 `partial_failed`；`summary_invalid`、`retryable=false`；高光阶段未启动 |
| 11:32:09 | Android 最后一次状态轮询 200 后停止轮询 |
| 11:32:40–43 | 强杀并冷启动 App；登录态保持，`GET capabilities` 200；首页/详情恢复显示该任务终态 |

- 总耗时：job 创建至终态 **46.141 s**；其中 ASR 从 job 创建至结算约 **12.119 s**，总结阶段约 **33.731 s**。
- 接口请求统计（会话期代理日志）：`auth/login` 1 次、`uploads/audio` 1 次、`uploads/audio/{id}/complete` 1 次、`analysis-jobs` 创建 1 次（202）、`analysis-jobs/{job_id}` 查询 17 次（200）；无重复创建/重复提交请求。
- 证据：`db-evidence.json`（授权、job、upload、账本、calls、stages、summary nodes、计数；已移除转写内容）、`logs/https-proxy.log`（脱敏）、`logs/run-api.log`（脱敏）。

### 4.2 失败原因分析

- 代码路径：`src/pocket48_summarizer/mobile/summary.py` 在 `summarizing` 阶段把 LLM 限制设为 `llm_max_output_tokens=2048`、`llm_token_limit_field="max_completion_tokens"`、`external_retry_attempts=1`，对每个分片要求 `Outline` JSON 通过 Pydantic 校验；校验失败按非重试 `StageFailure(False, code="summary_invalid")` 处理。
- 事实依据：`n0` `completion_tokens=2046`、`n1` `completion_tokens=2048`，均贴近/等于请求上限 `2048`，结果为非法/不完整 JSON 并触发 `summary_invalid`；`n2` 仅消耗 569 completion tokens，正常返回并校验通过。
- `qwen3.7-plus` 的 `max_completion_tokens` 包含思维链与回答（官方文档见 `evidence/G4B-final-gate/vendor-billing-evidence.md`），在当前 2048 上限下长分片更易被截断。由于响应 `finish_reason` 与原始响应体未落库/落日志，**截断是高度可能原因但非直接记录证据**；可确认事实是“2/3 分片输出校验失败 → 总结阶段不可重试失败 → 任务部分失败、高光未执行”。
- 未自动重试、未改库、未调整 token 上限：遵守本任务边界，保留失败现场与账本。

## 5. 预算账本与实际费用

| 账本字段 | 执行前 | 执行后 |
|---|---:|---:|
| currency | CNY | CNY |
| limit_micros | 5,000,000 | 5,000,000 |
| spent_micros | 0 | **104,301** |
| reserved_micros | 0 | **0** |
| unknown_micros | 0 | **0** |
| guard_state | ok | **ok** |
| pricing_version | cn-2026-12 | cn-2026-12 |

调用明细（4 笔，均 `settled`）：

| 阶段 | Call Key | 预留 micros | 实际 micros | usage |
|---|---|---:|---:|---|
| ASR（`paraformer-v2`） | `asr:job_f427…:transcribing:1` | 1,440,000 | 58,593 | 音频 732.334 s × 0.00008 元/秒 |
| 总结 n0（`qwen3.7-plus`） | `summary:job_f427…:v1:l0:n0:c1` | 46,542 | 20,744 | prompt 2,188 / completion 2,046 |
| 总结 n1（`qwen3.7-plus`） | `summary:job_f427…:v1:l0:n1:c1` | 44,640 | 20,080 | prompt 1,848 / completion 2,048 |
| 总结 n2（`qwen3.7-plus`） | `summary:job_f427…:v1:l0:n2:c1` | 33,966 | 4,884 | prompt 166 / completion 569 |
| 高光 | — | 0 | 0 | 未执行 |

- **实际记账费用合计：CNY 0.104301**（约 0.1043 元），占 CNY 5.00 预算约 **2.09%**；无任何调用超出预留，无 `fail_closed`，无 `unknown`。
- 费用复核：ASR `732.334 × 0.00008 = 0.05858672` → 账本记 `0.058593`；LLM `2188×2e-6 + 2046×8e-6 = 0.020744`、`1848×2e-6 + 2048×8e-6 = 0.020080`、`166×2e-6 + 569×8e-6 = 0.004884`，与 `mobile_budget_calls.actual_micros` 全部一致。
- 阿里云 BSS 侧最终账单：本次未查询，状态 **pending（尚未出账/未核对）**，不写作 0 元；上述为按供应商响应 usage 与已核验单价计算的账本费用。详见 `vendor-billing-pending.md`。

## 6. 真机步骤、截图与脱敏日志

1. 登录：首页“登录”→ 输入 `https://127.0.0.1:18770`、`g4b` 与密码，点击登录 → 返回首页且“分析任务”显示空态；设置页显示“已登录 · g4b”。
2. 能力确认：设置 →“AI 服务”显示“已登录 · https://127.0.0.1:18770”及“服务能力：上传、分析、高光与重新推荐可用”；截图 `04-ai-service.png`，UI 树 `ui/window-ai-service.xml`。
3. 选择素材：首页“导入本地视频”→ 系统文件选择器选择 `12min.mp4` → “确认素材”显示 `12min.mp4`、`12:12 · 540×960`、相册视频、音轨 AAC、相册原文件、未关联弹幕。
4. 授权确认：“下一步”→“确认 AI 分析/分析授权”仅勾选音频（原始视频不上传）；未勾选同意时“开始分析”禁用，勾选后启用；截图 `07-upload-auth.png`、`08-upload-auth-checked.png`。
5. 开始分析：点击“开始分析”→ “正在上传音频”本地提取（约 11 秒）→ “正在识别语音/模型正在处理”→ “正在生成直播总结”→ 出现终态页面。
6. 失败展示：终态页显示“部分分析已完成 / 结果版本 0”、“音频上传与核验 已完成”、“语音识别 已完成”、“内容总结 处理失败”、“提取高光 等待处理”、“同步分析结果 已完成”、“部分模块未完成 / 分析阶段失败 / 本次没有可展示的分析结果；不会用示例数据代替真实结果。”截图 `09-after-start.png`、`10-progress2.png`、`11-partial-failed.png`。
7. 任务列表与详情：返回创作首页，任务卡显示该任务及“查看”；点击后进入同一终态详情页（无额外创建任务请求）。截图 `12-home-tasklist.png`、`13-task-detail.png`。
8. 状态恢复：11:32:40 `am force-stop` 后冷启动 App；登录态保持，启动仅请求 `GET capabilities`（200，无新 job/无上传/无付费请求）；首页任务卡仍在，详情页显示“已恢复上次任务记录”与相同失败态。截图 `14-recovery-home.png`、`15-recovery-detail.png`，UI 树 `ui/window-recovery-home.xml`、`ui/window-recovery-detail.xml`。
9. 日志：`logs/run-api.log`（API 访问日志，脱敏）、`logs/https-proxy.log`（代理请求日志，脱敏）、`logs/run-worker.log`（仅 3 条清理循环 INFO 记录，无阶段失败日志，见 Issue I-04）、`logs/logcat-app-post-restart.redacted.txt`（冷启动进程 logcat，仅系统启动日志、无业务日志，已脱敏）。未将密码、Cookie、Token、AccessKey 或签名 URL 写入任何证据文件。

## 7. AI 结果单样本人工定性评价

**评价范围声明：单样本事后人工定性审核，非独立标注基准；不计算、不宣称 Precision / Recall / F1 或客观准确率。**

- 用户可见结果：**无**（`result_version=0`，`mobile_results=0`）。Android 明确展示“分析阶段失败/本次没有可展示的分析结果”，未用示例数据冒充真实结果，符合失败态真实性要求。
- 总结质量：**无法完成整体评价**。3 个分片中 n0/n1 失败且未保存通过校验的 payload，无法评估其覆盖、事实一致性、章节完整性或可读性；因此不能宣称总结质量通过。
- 高光质量：**NOT TESTED**。高光阶段未启动（0 次调用、0 次结果），无时间戳/高光可验证；Android 无高光结果展示属预期失败态。
- 仅作诊断的未发布中间节点 `n2`（不在 App 展示）：时间范围 `724,160–729,080 ms` 满足 `0 ≤ start < end ≤ 732,405`，overview 为“直播结束道别”概述、章节标题“直播结束道别”，evidence 引用同一分片内 `s79`，时间落在录制末尾，语义与直播道别场景不冲突。但单个中间分片不构成完整结果，不据此判定整体质量通过。
- 质量阻塞根因：见 §4.2 与 Issue I-01（输出 token 上限 2048 与长分片/推理模型不匹配，导致截断并 `summary_invalid`）。

## 8. OSS 对象范围与清理结果

- 仅操作本次上传对象：`mobile/v1/audio/20261219/984a5322fe996f1cdb14ff5536571900`（前缀 `mobile/v1/audio/`；未列举/删除其他对象，未做 Bucket ACL/管理操作，未修改 OSS/SDK 长期配置）。
- 对象声明与核验：`size_bytes=actual_bytes=5,256,348`，`audio_sha256=b22a37c817ea3624707a9e7f63fed4d696c61c3e197b9b6d686b30d7747eaf21`，`ETag="96481664E23E3944DA23B7FA6A041377"`，`crc64=11244244257588105583`，`state=bound`，`verified_ms=1797651080528`（`complete` 返回 200，服务端 head 校验通过）。
- 清理策略：Worker 在上传授权过期（`grant_until_ms=1797651979311` → 11:46:19.311）后再加 5 分钟安全缓冲（最早 11:51:19.311）执行对象删除；`cleanup_after_ms=1797651093000`。
- **清理结果**：**已完成**。`mobile_g4b_authorization` 无影响；隔离 Worker 在达到清理窗口后的清理周期内调用对象存储删除成功，`mobile_uploads.state` 由 `bound` → **`deleted`**，`delete_attempts=1`，随后写入 24 小时复查时间 `cleanup_after_ms=1797739077603`（2026-12-20 11:57:57.603 CST）。Worker 日志保留清理循环记录 `Mobile objects state=bound count=1 bytes=5256348`；代码仅在 `store.delete` 无异常返回时将状态置为 `deleted`。清理后 Preflight 再次 **exit 0**（`preflight-after-cleanup.txt`、`oss-cleanup.txt`）。
- 说明：对象删除为隔离 Worker 自动执行，未额外执行桶列举、批量删除、其他前缀操作或 Bucket ACL/配置变更；本报告和证据未记录任何签名 URL 或 OSS 凭据。

## 9. 偏差、未知状态、风险与遗留 Issue

### 9.1 本次执行偏差与边界确认

- 未重试失败任务，未创建第二个任务；未改幂等键/未 forceNew/未清空或编辑 job ID；未手工改账本或清除保护记录。
- 未出现供应商超时/5xx/断连/缺 usage/Worker 崩溃等未知状态；4 笔调用均为明确 `settled`，因此未触发 unknown 冻结。
- 未修改生产代码、未修改 Android 媒体导出链路、未做 AI-03 剪辑联动/字幕/重设计、未扩大预算、未部署/发布/合并/推送、未触碰生产数据库与生产 `.env`。

### 9.2 遗留 Issue

1. **G4B-RUN-I01（P1，验收阻塞）**：总结 `llm_max_output_tokens=2048` 对 `qwen3.7-plus`（推理 token 计入 `max_completion_tokens`）与约 6 分钟分片不足；本次 n0 2046 / n1 2048 completion tokens 后输出校验失败并 `summary_invalid`，job `partial_failed`，高光未执行。建议后续单独修复：提高总结单次输出上限并同步预算上限/预留模型，或关闭/限制思考模式、调整分片与重试策略（需保持单次调用与预算安全门禁），并补充返回 `finish_reason` 的失败诊断。该修复需单独立项，不在本次执行范围。
2. **G4B-RUN-I02（P3，UI 文案）**：任务列表中把 `summary=failed, highlights=pending` 显示为“部分完成 · 高光待重试”。实际失败阶段为总结，且 `retryable=false`，文案易让用户误以为高光可重试；建议按真实 `failed_stage`/`retryable` 映射文案。
3. **G4B-RUN-I03（P3，状态恢复展示）**：冷启动恢复后，同一失败任务在首页/详情由“12min.mp4”变为通用标题“直播回放”，源文件名未持久化恢复；建议在任务快照/本地展示状态保留源标题。
4. **G4B-RUN-I04（P3，可观测性）**：`run-worker.log` 无阶段失败日志，`error_json`/DB 未保存供应商 `finish_reason` 或 HTTP 状态，导致截断只能根据 token 用量推断；建议在不记录敏感内容前提下补充结构化诊断字段。
5. **G4B-RUN-I05（信息项）**：阿里云 BSS 账单尚未查询/出账，费用证明现阶段以供应商响应 `usage` + 已核验单价 + 账本为准，账单金额保持 pending。

### 9.3 后续修复（2026-12-19，Issue #56 收尾）

- **G4B-RUN-I01 修复**：Backend `669dbb2` 将 `summary.py` 的 `SUMMARY_MAX_OUTPUT_TOKENS` 提升至 8192，并同步节点预算预留公式（`payload 字节 + 8192 + 2048`）及 `test_mobile_budget.py`、`test_paid_call_safety.py`、`test_mobile_summary.py` 断言；`docs/phase-11.3/implementation.md` 同步说明单次输出上限与单次调用语义。
- **G4B-RUN-I04 修复**：Backend `d118d70` 在失败/未知节点的 `mobile_summary_nodes.error_code` 记录安全诊断码（`llm_output_truncated`、`llm_invalid_json`、`schema_invalid`、`evidence_invalid`、`timeout`、`transport`、`http_429`、`http_503` 等，不保存供应商原始响应），并在 worker 记录 `Mobile stage failed: stage=... code=... retryable=...` 警告日志；`test_paid_call_safety.py` 已对 summary 各失败模式断言诊断码与日志。
- **验证**：`test_paid_call_safety.py` 33 passed；Backend 完整 pytest **744 passed / 0 failed / 0 skipped**（本地）；生产 Web DB SHA-256 仍为 `6c612aec...`；CI：`669dbb2` run `50442860047` success，`d118d70` run `50443866770` success。
- **边界**：本轮修复不改动任何已发生真实调用的记录/账本/隔离库，不创建新 job、不调用真实供应商；原 ONEJOB 授权保持已消费，下一次真实联调需所有者重新授权并使用全新隔离环境。

## 10. 交付证据清单

证据目录：`docs/management/ai-int/evidence/G4B-real-run-20261219/`

- `device-baseline.txt`：设备、APK、样本、仓库 commit、生产 DB 未变基线
- `db-evidence.json`：隔离库结构化证据（授权、job、upload、账本、调用、阶段、总结节点、产物元数据、计数；已脱敏/移除转写原文与原始 ASR 载荷）
- `preflight-after.txt`、`preflight-after-cleanup.txt`：执行后与对象清理后 Preflight exit 0 原样输出
- `oss-cleanup.txt`：OSS 对象范围、核验元数据、清理时间线与最终 `deleted` 状态
- `vendor-billing-pending.md`：用量、单价、账本费用与 BSS pending 说明
- `logs/https-proxy.log`、`logs/run-api.log`、`logs/run-worker.log`、`logs/logcat-app-post-restart.redacted.txt`
- `screenshots/`：关键界面截图（服务能力、授权勾选、上传进度、部分失败、任务列表/详情、冷启动恢复）
- `ui/`：对应界面 UI 树 XML（已核对不含密码/签名 URL 等敏感信息）

## 11. 最终声明

本次 G4-B 真实联调**最多且仅创建了 1 个 job**；**没有第二次真实分析**；**没有自动重试未知或失败付费请求**；**没有生产部署/合并/发布**；**没有修改生产代码、生产数据库、生产 `.env` 或 Android 媒体导出链路**；**没有提高预算或手工修改账本**；**没有进行超出 `mobile/v1/audio/` 本次上传对象的 OSS 操作**。G4-B 验收结论为 **FAIL**（总结失败、高光未执行、无结果返回 Android），等待后续决定修复方案及是否另行授权新的真实联调；本任务终止后不自动重试。
