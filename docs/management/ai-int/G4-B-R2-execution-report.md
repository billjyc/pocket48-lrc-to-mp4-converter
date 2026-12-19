# AI-INT G4-B-R2 真实端到端联调执行报告

日期：2026-12-19（CST）  
关联：#46、#50、#51、#52、#53、#54、#56  
执行依据：G4-B-R2 任务提示词（Lean Delivery Mode V2）  
授权：所有者已确认「设备已连接，请继续执行 G4-B-R2 真实端到端联调」（最多 1 个真实分析任务、累计新增费用上限 CNY 5.00、unknown 不自动重试、使用新隔离环境与 ONEJOB 授权、沿用 OSS 主账号风险例外）。

## 1. 执行结论

**FAIL（真实链路已执行并到达终态；ASR、总结、结果发布与 Android 展示/恢复通过，但高光阶段 2/2 分块均触发输出截断失败，无高光结果）。**

- 本次真实 job 数：**1**（无第二个任务；未更换幂等键、未 forceNew、未点击重试）。
- 本次真实供应商调用：**7 次** — `paraformer-v2` ASR **1 次**、`qwen3.7-plus` 总结 LLM **4 次**、`qwen3.7-plus` 高光 LLM **2 次**；全部为各自逻辑调用键的**唯一一次**请求（无自动重试）。
- 实际账本费用：**CNY 0.154017**（预算上限 CNY 5.00，占 3.08%，未超限）。
- 通过部分：Android 登录/能力查询、本地音频提取、OSS 单次上传与服务端核验、ONEJOB 单任务消费、ASR 转写（80 段）、总结全部 4 节点成功（`completion_tokens` 最高 2,775，未截断）、总结结果版本 1 发布、任务状态回传 Android、Android 总结/章节展示、强杀冷启动恢复。
- 失败部分：高光阶段 `highlighting` 真实启动，2 个分块均返回 HTTP 200 且 `completion_tokens=1536`（等于请求上限），`mobile_highlight_diagnostics.failure_code=llm_output_truncated`；2 个调用均终态 `failed`，无高光 payload；job `partial_failed`、`failed_stage=highlighting`、`error.code=highlight_invalid`、`retryable=false`；结果版本 2（仅总结，`highlights=[]`）。
- 未出现供应商超时/5xx/断连/缺 usage/unknown；`reserved=0`、`unknown=0`、`guard_state=ok`；未重试、未创建第二任务、未修改生产代码/生产数据库/生产 `.env`、未部署/合并/发布/推送。
- OSS 对象已由隔离 Worker 于 2026-12-19 13:21:57 CST 自动清理为 `deleted`；清理后只读审计确认对象不存在（见 §18）。

## 2. Git 与 CI 基线

| 项 | 值 |
|---|---|
| Backend main | `billjyc/pocket48-summarizer` `main` @ `d118d70158353db216ae1a75a6d71a019314da0a`（本地 = `origin/main`，工作区干净） |
| 祖先关系 | `6321e42`、`48a7264`、`e04fbcb`、`669dbb2`、`d118d70` 均为 `origin/main` 祖先 |
| Backend CI | `669dbb2` run `50442860047` success；`d118d70` run `50443866770` success；PR #1/#2/#3 合并 CI success |
| Android 文档仓库 | `billjyc/pocket48-lrc-to-mp4-converter` `main` @ `7624654e59139865e97e288b4189e3834316f82c`（本地 = `origin/main`，工作区干净） |
| Android 文档祖先 | `7624654`、`1d16c18`、`478eb11` 均为 `origin/main` 祖先 |
| 基线/测试/静态审计证据 | `evidence/G4B-R2/phaseA/`（git 基线、26/26 静态契约检查、定向 71 passed、完整 pytest 744 passed、Ruff 相关范围通过、compileall 通过） |

说明：本轮未修改任何 Android/Backend 生产代码；G4-B-R2 阶段 A（零付费准备）在 `d118d70` 与 `7624654` 基线上完成。Android `7624654` 为文档提交，无新 workflow run 触发；最近 Android CI run 均为 success。

## 3. 真机设备信息

| 项 | 值 |
|---|---|
| 设备型号 | HUAWEI NOH-AN00（adb 序列号 `PQY5T20B19007228`） |
| Android 版本 / API | Android 12 / API 31 |
| 构建版本 | `NOH-AN00 4.2.0.196(C00E182R6P6)` |
| 屏幕 | 1344×2772，density 560 |
| 连接方式 | USB + `adb reverse tcp:18780 tcp:18780` |

## 4. APK 信息

| 项 | 值 |
|---|---|
| 包名 | `com.pockt48.lrc_to_cc_video.aiint` |
| versionName / versionCode | `1.0-aiint` / `1` |
| 安装/更新时间 | 2026-12-18 20:34:41 |
| 本地 APK | `app/build/outputs/apk/aiInt/app-aiInt.apk` |
| APK SHA-256（本地 = 设备安装包） | `51fa9df75e9a5178c7e018ed012ed19accd33c3332b8ae9fa6f92be66e986922` |
| APK 内置测试证书 SHA-256 | `8191b4b719a484893b3f7b96dc42c68aeab5b710baa8ada33ec162c317d36e39` |
| R2 HTTPS 代理证书 SHA-256 | `8191b4b7...`（与 APK 内置证书一致） |

## 5. 样本信息

| 项 | 值 |
|---|---|
| 样本路径（设备） | `/sdcard/DCIM/Camera/12min.mp4` |
| 大小 | `261,476,002` bytes |
| SHA-256（设备重新核验） | `e4d8939f402772275cdc7adfd0d12e2e15a8486ae919ac30797d06c1e6381812` |
| App 元数据 | `12min.mp4`、`12:12 · 540×960`、AAC、相册原文件 |
| 提取音频声明 | `m4a / audio/mp4 / aac / 44100 Hz / 2 ch / duration_ms=732334 / size_bytes=5256348 / audio_sha256=5c0ef2be...71a7f7`（上传并服务端核验通过，`actual_bytes=5256348`） |

## 6. 隔离环境信息

| 项 | 值 |
|---|---|
| 隔离目录 | `/tmp/p48-g4b-r2`（0700）；`data/`、`run/`、`logs/`、`tls/`、`evidence/` 均为 0700 |
| 环境文件 | `/tmp/p48-g4b-r2/.env`（0600）；密钥仅从所有者受保护 `.env` 注入，未打印；日志/证据密钥扫描 0 命中 |
| 数据库 | `/tmp/p48-g4b-r2/data/mobile-g4b-r2.sqlite3`；正式迁移 44 个，含 `043_mobile_budget.sql` 与 `044_mobile_g4b_one_job_gate.sql` |
| 服务入口 | API `127.0.0.1:18781`（`ENABLE_WORKER=false`，`WORKER_MODE=mobile`）；本地 TLS 终止代理 `127.0.0.1:18780`；`adb reverse tcp:18780` |
| 账号 | 专用隔离账号 `g4r2`（密码仅存 `/tmp/p48-g4b-r2/device-login.txt`，0600，未写入任何证据） |
| 配置关键值 | `MOBILE_BUDGET_CNY=5`、`MOBILE_SINGLE_JOB_GATE_ENABLED=true`、`MOBILE_ANALYSIS_ENABLED=true`、`MOBILE_HIGHLIGHTS_ENABLED=true`、`MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false`、`DASHSCOPE_ASR_MODEL=paraformer-v2`、`LLM_MODEL=qwen3.7-plus`、`MOBILE_BUDGET_PRICING_VERSION=cn-2026-12` |
| 生产 Web DB | `/Users/jiayicong/PycharmProjects/pocket48-summarizer/data/pocket48.sqlite3`：执行前后 SHA-256 均为 `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d`（size `3424256`，mtime `1797610917` 未变） |
| 首次 G4-B 隔离库 | `/tmp/p48-g4b-run/data/mobile-g4b-run.sqlite3` 未连接/未修改（mtime 仍为 2026-12-19 11:29:30，早于本轮） |

### 6.1 Preflight（执行前）

`preflight-before-run.txt`：Preflight **exit 0**（全零）。运行前账本：`currency=CNY, limit_micros=5,000,000, spent=0, reserved=0, unknown=0, guard_state=ok, pricing_version=cn-2026-12`；ONEJOB `available`；`mobile_jobs=0`。

## 7. ONEJOB 授权状态

- 执行前：`mobile_g4b_authorization` 单行 `policy=g4b-one-job-v1`、`state=available`、`job_id/owner_id/claimed_ms=NULL`。
- 执行后：`state=consumed`、绑定 `job_id=job_13cd7b347cca1882623831494604cf37`、`owner_id` 已脱敏、`claimed_ms=1797656032335`（2026-12-19 12:53:52.335 CST，与 job `created_ms` 相同，同一事务内原子消费）。
- 无第二行、无重置、无重放创建；未更换幂等键、未新建上传重试。

## 8. 完整任务时间线（CST，2026-12-19）

| 时间 | 事件 |
|---|---|
| 12:52:25 | Android 登录 `POST /api/mobile/v1/auth/login` → 200；随后 `GET capabilities` → 200（上传/分析/高光可用） |
| 12:53:39 | 分析授权页勾选同意并点击「开始分析」；App 开始本地音频提取 |
| 12:53:50.918 | `POST uploads/audio` → 200（`grant_count=1`） |
| 12:53:52.281 | `POST uploads/audio/up_2f74d3b788e22b08fe2f6218d5f1cbc9/complete` → 200（服务端核验 `actual_bytes=5,256,348`） |
| 12:53:52.335 | `POST analysis-jobs` → 202；ONEJOB `available → consumed` |
| 12:53:52.970–12:54:04.135 | ASR `transcribing` attempt 1，`submit_state=completed`（结算 58,593 micros） |
| 12:54:04.138–12:54:04.167 | `normalizing` 完成（80 个转写片段） |
| 12:54:04.172–12:54:58.951 | `summarizing`：3 个 L0 分片并行（n2 12:54:14.926、n0 12:54:39.139、n1 12:54:40.737 完成），随后 L1 归并节点 12:54:58.948 完成；发布结果版本 1 |
| 12:54:58.955–12:55:24.771 | `highlighting`：2 个分块并行各 1 次请求；块 1 于 12:55:18.465 失败（截断），块 0 于 12:55:24.767 失败（截断）；阶段终态失败 |
| 12:55:24.771 | Job 进入终态 `partial_failed`，`summary=completed, highlights=failed, transcript=completed`，`result_version=2`；lease 释放；无 unknown/无重试 |
| 12:55:27 | Android 获取 `/result` → 200，展示总结与高光失败状态 |
| 12:56:34 | `am force-stop` 强杀 App，随后冷启动恢复（登录态保留、任务与总结内容恢复） |

- 总耗时：job 创建至终态 **92.436 s**。
- 请求统计（代理日志，`request-stats.txt`）：上传 1、complete 1、创建 job 1、状态查询 35、结果查询 2、登录 1（另有准备阶段冒烟登录/登出各 1）、无重复创建/重复提交。
- 证据：`db-evidence.json`、`timeline.txt`、`logs/https-proxy.log`、`logs/run-api.log`、`logs/run-worker.log`。

## 9. ASR 调用证据

- 提交：`paraformer-v2`，`mobile_stages.transcribing` `attempt=1`、`submit_state=completed`、`remote_id` 已脱敏；提交次数 **1**，轮询仅针对同一远端任务。
- 结算：`asr:job_13cd7b347cca1882623831494604cf37:transcribing:1`，预留 `1,440,000` micros，实际 `58,593` micros（732.334 s × 0.00008 元/秒，`ceil` 后 0.058593 元）。
- 转写：80 个片段，时间范围 `7,280–729,080 ms`（原片 `732,405 ms` 内）；告警 `["asr_may_be_inaccurate","channel_0_only"]`。
- 端点/凭据/签名 URL 未写入证据；未下载/保存音频至服务端（仅使用签名 GET 读取转录结果）。

## 10. 总结调用证据

- 移动 summary 生效配置：`external_retry_attempts=1`、`llm_token_limit_field=max_completion_tokens`、`llm_max_output_tokens=8192`；每节点逻辑键固定 `summary:{job}:v1:l{level}:n{index}:c1`，每节点 `calls=1`。
- 4 个节点全部 `done`，无 `summary_invalid` / 无 `llm_output_truncated`：

| 节点 | state | calls | prompt | completion | 结算 micros |
|---|---|---:|---:|---:|---:|
| L0 n0 | done | 1 | 2,190 | 2,122 | 21,356 |
| L0 n1 | done | 1 | 1,846 | 2,775 | 25,892 |
| L0 n2 | done | 1 | 168 | 613 | 5,240 |
| L1 n0 | done | 1 | 346 | 1,414 | 12,004 |
| 总结合计 | — | 4 | 4,550 | 6,924 | 64,492 |

- 校验：`Outline` JSON Schema 校验通过；3 个章节时间边界均满足 `0 ≤ start_ms < end_ms ≤ 732,405 ms`（`7,280–359,000`、`361,960–720,520`、`724,160–729,080`）；L0 节点引用的 segment ID 全部存在于 `mobile_segments`；L1 节点按设计引用父节点 ID。
- 结果发布：版本 1 于 12:54:58.951 发布，版本 2 于 12:55:24.771 发布（`highlights=[]`，总结内容一致）；`result-v2.json` 为最终返回 Android 的结果快照。

## 11. 高光调用证据

- 高光阶段于 12:54:58.955 真实启动；`mobile_highlight_runs`：`run_no=1, base_version=0, paid=1`；**2 个分块**，每块仅 1 次供应商请求（`attempt=1`），逻辑键固定：
  - `highlight:{job}:{scan_digest}:b0:a1:r1`（预留 41,954 micros → 实际 15,706 micros）
  - `highlight:{job}:{scan_digest}:b1:a1:r1`（预留 40,342 micros → 实际 15,226 micros）
- 移动 highlight 生效配置：`external_retry_attempts=1`、`llm_token_limit_field=max_completion_tokens`、`llm_max_output_tokens=1536`。
- 两次请求均 HTTP 200，但输出触顶截断：

| 块 | state | prompt | completion | total | 诊断（`mobile_highlight_diagnostics`） |
|---:|---|---:|---:|---:|---|
| 0 | failed | 1,709 | **1,536**（=上限） | 3,245 | `http_status=200`, `failure_code=llm_output_truncated` |
| 1 | failed | 1,469 | **1,536**（=上限） | 3,005 | `http_status=200`, `failure_code=llm_output_truncated` |

- `mobile_highlight_blocks` 两行均 `payload_json IS NULL`；阶段终态失败 → job `partial_failed`、`error={"code":"highlight_invalid","message":"分析阶段失败","retryable":false}`；无高光结果。
- 无自动重试、无第二次高光调用、未手动点击重试；高光结果不存在，因此高光内容质量 **NOT TESTED**。

## 12. 费用账本

| 账本字段 | 执行前 | 执行后 |
|---|---:|---:|
| currency | CNY | CNY |
| limit_micros | 5,000,000 | 5,000,000 |
| spent_micros | 0 | **154,017** |
| reserved_micros | 0 | **0** |
| unknown_micros | 0 | **0** |
| guard_state | ok | **ok** |
| pricing_version | cn-2026-12 | cn-2026-12 |

调用明细（7 笔，均 `settled`）：

| 阶段 | 逻辑调用键（节选） | 预留 micros | 实际 micros | usage（prompt / completion） |
|---|---|---|---:|---|
| ASR | `asr:{job}:transcribing:1` | 1,440,000 | 58,593 | 732.334 s × 0.00008 元/秒 |
| 总结 L0 n0 | `summary:{job}:v1:l0:n0:c1` | 95,694 | 21,356 | 2,190 / 2,122 |
| 总结 L0 n1 | `summary:{job}:v1:l0:n1:c1` | 93,792 | 25,892 | 1,846 / 2,775 |
| 总结 L0 n2 | `summary:{job}:v1:l0:n2:c1` | 83,118 | 5,240 | 168 / 613 |
| 总结 L1 n0 | `summary:{job}:v1:l1:n0:c1` | 84,686 | 12,004 | 346 / 1,414 |
| 高光块 0 | `highlight:{job}:{digest}:b0:a1:r1` | 41,954 | 15,706 | 1,709 / 1,536 |
| 高光块 1 | `highlight:{job}:{digest}:b1:a1:r1` | 40,342 | 15,226 | 1,469 / 1,536 |

- 实际记账合计 **CNY 0.154017**；复核：`58593 + 21356 + 25892 + 5240 + 12004 + 15706 + 15226 = 154017`，与 `spent_micros` 一致；无调用超出预留，无 `fail_closed`，无 `unknown`。
- 阿里云 BSS 账单尚未查询，状态 **pending**（见 `vendor-billing-pending.md`）。

## 13. 结果质量评价（单样本事后定性，非独立标注基准）

**声明：以下仅为单样本事后人工定性审核，不计算、不宣称 Precision、Recall、F1 或客观准确率。**

### 13.1 总结

- **用户可见结果**：有（结果版本 2，3 个章节 + 概览），Android 总结页与高光失败页均可展示；未用示例数据代替真实结果。
- **内容覆盖**：概览覆盖健康状态、明日北京出行、穿搭/行李/交通、广州寒冷天气、圣诞祝福、发型/容貌焦虑、找秋裤与道别，覆盖直播主要话题，无明显遗漏主题。
- **事实准确性**（对照本地转写片段核对）：头发断裂/发际线/容貌焦虑（s2–s16、s64）、明日北京与四人同行/交通/U 型枕（s28–s30、s37–s39）、广州冷与剧场冷气（s49）、平安夜/圣诞节祝福与工作安排（s52–s55）、整理行李找秋裤（s56–s75）、晚安道别（s79）均能在转写中找到对应内容。概览/第 1 章「感冒好转」属对 s20「已经好的差不多了……会流鼻涕……偶尔咳嗽」的合理概括，转写未出现「感冒」字样，建议后续提示词避免推断具体病名。
- **章节完整性/时间线**：3 章时间区间合法（`00:07–05:59`、`06:01–12:00`、`12:04–12:09`），与转写片段边界一致、无重叠；第 2 章同时涵盖天气、圣诞、发型、行李与互动，主题略杂；第 3 章仅 4.92 秒但内容准确。
- **可读性**：中文表述通顺，标题清晰，具备事实摘要价值；整体定性评价为**基本可用**。

### 13.2 高光

- **用户可见结果**：无（`highlights=[]`，无高光 payload）。
- **结论**：**NOT TESTED / 无法评价**。高光阶段真实启动并消费 2 次供应商调用，但两块均因 `max_completion_tokens=1536` 触发 `llm_output_truncated` 失败，`highlight_invalid` 终态、`retryable=false`。
- 因此不能宣称高光内容质量、时间戳准确性、覆盖面或遗漏情况通过；根因见 §16。

## 14. Android 页面截图与证据

截图目录：`evidence/G4B-R2/screenshots/`；UI 树：`evidence/G4B-R2/ui/`。

1. `03-login-form.png`：AI 服务登录表单（服务器地址 `https://127.0.0.1:18780`）。
2. `04-ai-service.png`：设置 → AI 服务显示「已登录 · g4r2」「服务能力：上传、分析、高光与重新推荐可用」。
3. `05-confirm-sample.png`：确认素材显示 `12min.mp4 / 12:12 · 540×960 / AAC / 相册原文件`。
4. `06-upload-auth.png` / `07-upload-auth-checked.png`：分析授权页，仅勾选音频上传，未勾选时不启用「开始分析」，勾选后启用。
5. `08-after-start.png`：开始分析后本地提取阶段「正在上传音频」。
6. `09-progress-summary.png`、`10-progress-highlight.png`：总结/高光进度。
7. `11-partial-failed.png`（terminal）：终态「部分分析已完成 / 12min.mp4 · 结果版本 2 / 内容总结 已完成 / 提取高光 分析阶段失败 / 同步分析结果 已完成」。
8. `12-result-summary.png`：结果页「部分完成」，显示 3 个章节（概览 + 章节列表）。
9. `13-result-highlights-failed.png`：高光标签「高光生成失败 / 总结仍可查看……原因：分析阶段失败」。
10. `14-home-tasklist.png`：返回首页任务列表，显示 `12min.mp4 / 部分完成 · 高光待重试`。
11. `15-task-detail.png`：从任务列表进入同一终态详情（无新任务请求）。
12. `16-recovery-home.png`、`17-recovery-detail.png`：强杀冷启动后的首页/详情（见 §15）。

## 15. 冷启动恢复证据

- 2026-12-19 12:56:34 执行 `am force-stop com.pockt48.lrc_to_cc_video.aiint` 后重新启动。
- 结果：登录态保留（冷启动后代理日志记录 `GET capabilities` 200、`GET analysis-jobs/{id}` 200）；首页显示该任务卡片（标题回退为「直播回放」，属既有 G4B-RUN-I03）；点击「查看」进入详情，显示相同 `partial_failed` 状态与结果版本 2，总结概览与 3 个章节内容完整可用；无新任务/新上传/新供应商请求（代理日志无新增 POST，DB 计数未增加）。
- 截图：`16-recovery-home.png`、`17-recovery-detail.png`；UI 树 `ui/window-16-recovery-home.xml`、`ui/window-17-recovery-detail.xml`。

## 16. 失败问题及风险

### 16.1 本轮新发现

1. **G4B-R2-I01（P1，验收阻塞）**：高光输出上限 `llm_max_output_tokens=1536` 对 `qwen3.7-plus`（思维链计入 `max_completion_tokens`）不足。本次 2/2 分块均恰好以 `completion_tokens=1536` 截断（`llm_output_truncated`，HTTP 200），触发 `highlight_invalid`、`retryable=false`，高光阶段无结果、任务 `partial_failed`。对比总结将上限提高到 8192 后 4 节点全部成功（completion 最高 2,775），证明 8192 修复对总结有效，但高光仍停留在 1536。
   - 建议后续单独修复：提高高光单次输出上限（并同步 `budget.llm_quote_micros` 预留/测试与单任务 600000 reserved tokens 上限评估），完成后重新执行全新隔离的真实联调；本轮未修改任何代码，未重试、未创建第二任务。
2. **G4B-R2-I02（P3，既有 UI 文案残留）**：任务列表/结果页显示「高光待重试 / 可重试失败模块」，但本次错误 `retryable=false`，且后端 `/retry` 会拒绝；文案仍易误解为可重试（与 G4B-RUN-I02 相同）。
3. **G4B-R2-I03（P3，既有冷启动标题）**：冷启动后任务标题由 `12min.mp4` 回退为「直播回放」（与 G4B-RUN-I03 相同），总结内容本身完整恢复。

### 16.2 既有非阻塞风险

- G4B-RUN-I04 已在 `d118d70` 补强：本次 `mobile_highlight_diagnostics.failure_code=llm_output_truncated` 与 worker 日志 `Mobile stage failed: stage=highlighting code=highlight_invalid retryable=False` 均成功落盘，直接定位截断原因。
- G4B-RUN-I05：BSS 账单 pending。
- 总结输出上限 8192 提高了单节点预留与每任务 600000 reserved tokens 消耗，更长直播可能更早触发 `summary_budget_exceeded`；本次 12 分钟样本仅 4 节点（约 70k reserved tokens），未触发。

## 17. Preflight 最终结果

- 执行后：`preflight-after-run.txt` → **exit 0**：`mobile_jobs_active=0 mobile_jobs_leased=0 mobile_stages_in_flight_or_unknown=0 mobile_summary_nodes_calling_or_unknown=0 mobile_highlight_calls_calling_or_unknown=0 mobile_budget_calls_calling_or_unknown=0`。
- 清理后：`preflight-after-cleanup.txt` → **exit 0**（同六项计数全为 0）。

## 18. OSS 对象清理证据

- 本轮仅操作 1 个授权对象：`mobile/v1/audio/20261219/fe04c144f9b474c14757d761ee04a8e4`（upload `up_2f74d3b788e22b08fe2f6218d5f1cbc9`，`grant_count=1`、单次 PUT、单次 complete；`size_bytes=actual_bytes=5,256,348`；`verified_ms=1797656032281`）。
- 清理前（2026-12-19 12:57 左右只读审计，`oss-audit-before-cleanup.txt`）：`db_uploads=1 states=['bound']`，对象存在（`oss_bytes=5256348`），`objects_present_for_db_rows=1`，`listed_under_prefix=1 unknown_to_db=0`。
- 清理窗口：`grant_until_ms=1797656930918`（13:08:50.918 CST），`grant_until + 300000` → 最早 13:13:50.918 CST；`cleanup_after_ms=1797656044167`。
- 清理结果：Worker 在 2026-12-19 13:21:57 CST 的清理周期调用 `store.delete()` 成功，`mobile_uploads.state` 由 `bound → deleted`、`delete_attempts=1`，`cleanup_after_ms` 更新为 24 小时复查时间 `1797744112677`（2026-12-20 13:21:52.677 CST）；清理后只读审计 `oss-audit-after-cleanup.txt`：`db_uploads=1 states=['deleted']`、`objects_present_for_db_rows=0`、`listed_under_prefix=0 unknown_to_db=0`；Worker 日志保留清理前 `Mobile objects state=bound count=1 bytes=5256348` 记录；完整证据见 `oss-cleanup.txt`。
- 未执行任何手工对象删除、桶范围列举外操作、批量删除或 Bucket ACL/配置修改；仅由隔离 MobileWorker `due()`/`store.delete()` 自动删除本任务对象。

## 19. BSS 账单核验状态

- 状态：**pending（尚未出账/未查询核对）**。
- 账本按已核验单价与供应商响应 usage 计算：`CNY 0.154017`；不写作 0 元。详见 `vendor-billing-pending.md`。

## 20. 最终验收结论

| 验收项 | 结果 | 说明 |
|---|---|---|
| 代码基线 | PASS | `d118d70`（含全部指定修复）；Android 文档 `7624654` |
| CI | PASS | `669dbb2` / `d118d70` run success |
| 预算安全 | PASS | 实际 CNY 0.154017 ≤ 5.00；reserved=0、unknown=0、guard ok |
| ONEJOB | PASS | 唯一 1 个真实任务；无第二任务/未重置授权 |
| ASR | PASS | 1 次提交成功，80 段转写 |
| 总结 | PASS | 4 节点全部成功，无截断/无 `summary_invalid`，结果返回 Android |
| 高光 | **FAIL** | 2/2 分块 `llm_output_truncated`（1536 上限），`highlight_invalid`，无高光结果 |
| 数据持久化 | PASS（部分） | 总结结果版本 1/2 已持久化并返回；高光无结果属高光失败 |
| Android 展示 | PASS（部分） | 总结/章节与失败态完整展示；高光无结果可展示 |
| 冷启动恢复 | PASS WITH NOTES | 总结与任务恢复正确；标题回退为通用文案（I-03） |
| 付费安全 | PASS | 无自动重试；7 次调用均单次；无 unknown；未点击重试 |
| 账本 | PASS | 7 笔均 settled，实际合计与 ledger 一致 |
| OSS | PASS | 仅操作授权对象；Worker 自动删除成功，清理前后只读审计与 DB `deleted` 证据完整（见 §18） |

**最终状态：FAIL。** 核心高光验收项失败（`G4B-R2-I01`），未运行任何自动/手动重试，ONEJOB 授权已消费、账本保留。按规则不得宣称 VERIFIED；本轮未修复代码、未创建第二任务、未进入 G4-C、未部署/合并/推送，等待 ChatGPT 源码/证据复核与项目所有者决定后续修复及是否重新授权新的隔离真实联调。

## 附：范围与偏差确认

- 仅使用 `/tmp/p48-g4b-r2` 新隔离环境与全新预算账本、全新 ONEJOB 授权；未复用/重置首次 G4-B 数据库或授权（首次 DB mtime 未变）。
- 未修改 Android/Backend 生产代码、未修改生产 Web DB、`生产 .env`、未部署/发布/合并/推送。
- 未创建第二个 job、未更换幂等键、未手工核销/释放 unknown、未点击重试。
- 未扩展 AI-03、字幕、缓存重排或重新推荐；`MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false`。
- 证据目录：`docs/management/ai-int/evidence/G4B-R2/`。
