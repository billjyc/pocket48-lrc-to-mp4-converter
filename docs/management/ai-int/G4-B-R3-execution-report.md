# AI-INT G4-B-R3 真实端到端联调执行报告

日期：2026-12-19（CST）  
关联：#46、#50、#51、#52、#53、#54、#56  
执行依据：项目所有者指令「执行G4-B-R3」；沿用 G4-B-R2 的付费安全边界（最多 1 个真实任务、CNY 5.00 预算、无自动重试、unknown 立即停止、新隔离环境与全新 ONEJOB 授权、沿用 OSS 主账号风险例外）。

## 1. 执行结论

**PASS（ASR、总结、高光、结果持久化、Android 展示、冷启动恢复、付费安全、OSS 清理全部通过）。**

- 本次真实 job 数：**1**（无第二个任务；未更换幂等键、未 forceNew、未点击重试）。
- 本次真实供应商调用：**7 次** — `paraformer-v2` ASR **1 次**、`qwen3.7-plus` 总结 LLM **4 次**、`qwen3.7-plus` 高光 LLM **2 次**；每个逻辑调用键均仅 1 次请求，无自动重试。
- 实际账本费用：**CNY 0.175221**（预算 CNY 5.00，占 3.50%，未超限）。
- ASR：1 次提交成功，80 个片段（`7,280–729,080 ms`）。
- 总结：4 个节点全部 `done`，`completion_tokens` 最高 3,581（上限 8,192，未截断），结果版本 1 发布，3 个章节。
- 高光：2 个分块全部 `done`（HTTP 200，`completion_tokens` 1,954 / 3,127，上限 8,192，未截断；R2 的 `llm_output_truncated` 问题已修复），发布结果版本 2，2 条合法候选高光。
- Android：结果页正常展示总结（3 章）与高光（2 候选、证据摘录、推荐分/时间区间）；首页/详情正确；强杀冷启动后源文件名 `12min.mp4` 保持不变（I-03 修复生效），结果完整恢复。
- 付费安全：`reserved=0`、`unknown=0`、`guard_state=ok`；无重试、无未知冻结、无第二任务；ONEJOB 已消费。
- OSS：仅操作本次 1 个授权对象，由隔离 Worker 自动清理为 `deleted`。
- 未修改生产代码/生产数据库/生产 `.env`，未部署/合并/发布；首次 G4-B 与 G4-B-R2 隔离库/账本未触碰。

## 2. Git 与 CI 基线

| 项 | 值 |
|---|---|
| Backend main | `billjyc/pocket48-summarizer` `main` @ `ff078acc72341f6ca740dcbfb85ff86652972a74`（本地 = `origin/main`，工作区干净） |
| Backend 包含提交 | `6321e42`、`48a7264`、`e04fbcb`、`669dbb2`、`d118d70`、`ff078ac` 均为 `origin/main` 祖先 |
| Backend CI | `ff078ac` run `50450038748` **success** |
| 本轮修复 | `ff078ac`：高光 `llm_max_output_tokens=8192`、`HIGHLIGHT_MAX_RESERVED_TOKENS=1_200_000`、预算报价/测试/文档同步 |
| Android main | `billjyc/pocket48-lrc-to-mp4-converter` `main` @ `cd909e16a8274792d820ed4d9d309f89c552a105`（本地 = `origin/main`，工作区干净） |
| Android 包含提交 | `7624654`、`8f245e7`、`cd909e1` 均为 `origin/main` 祖先；`cd909e1` 含 I-02 文案与 I-03 冷启动标题修复 |
| 测试 | Backend 完整 pytest 745 passed / 0 failed / 0 skipped（ff078ac 上本地运行）；Android 758 JVM tests 全部通过、`assembleDebug` 成功、`lintDebug` 0 error（120 warning + 1 hint） |
| 静态契约审计 | 19/19 通过（总结/高光 8192、token limit = max_completion_tokens、external_retry=1、无 safe_to_repeat/重试循环、高光单次 dispatch、预算要求与 10-token 容差、诊断与不可重试语义等） |

### 2.1 aiInt APK 构建与安装

- 构建命令：`./gradlew :app:assembleAiInt -PaiIntProductionEnabled=true -PaiIntServerHost=127.0.0.1`
- 为保证 aiInt 信任本次本机 HTTPS 测试证书，构建时临时将 `/tmp/p48-g4/tls/cert.pem` 写入 `app/src/aiInt/res/raw/ai_int_local_cert.pem`；构建完成后已逐字节还原仓库原证书（SHA-256 `0a34c821...`），Android 工作区保持干净。
- 构建产物：`app/build/outputs/apk/aiInt/app-aiInt.apk`，SHA-256 `7f0956b8b86574631d43ae0c414f3d6817c9997e82ecfaa3f2c953bba3d9270b`；APK 内嵌证书 SHA-256 `8191b4b7...` 与 R3 HTTPS 代理证书一致。
- 通过 `adb install -r` 覆盖安装到原测试设备（保留本地数据）；设备安装包 SHA-256 与本地新 APK 完全一致（旧 R2 APK `51fa9df7...`）。

## 3. 真机设备信息

| 项 | 值 |
|---|---|
| 设备型号 | HUAWEI NOH-AN00（adb 序列号 `PQY5T20B19007228`） |
| Android 版本 / API | Android 12 / API 31 |
| 构建版本 | `NOH-AN00 4.2.0.196(C00E182R6P6)` |
| 屏幕 | 1344×2772，density 560 |

## 4. APK 信息

| 项 | 值 |
|---|---|
| 包名 | `com.pockt48.lrc_to_cc_video.aiint` |
| versionName / versionCode | `1.0-aiint` / `1` |
| 安装更新时间 | 2026-12-19 13:46:58 |
| 本地/设备 APK SHA-256 | `7f0956b8b86574631d43ae0c414f3d6817c9997e82ecfaa3f2c953bba3d9270b` |
| APK 内嵌测试证书 SHA-256 | `8191b4b719a484893b3f7b96dc42c68aeab5b710baa8ada33ec162c317d36e39` |

## 5. 样本信息

| 项 | 值 |
|---|---|
| 样本路径（设备） | `/sdcard/DCIM/Camera/12min.mp4` |
| 大小 | `261,476,002` bytes |
| SHA-256（设备重新核验） | `e4d8939f402772275cdc7adfd0d12e2e15a8486ae919ac30797d06c1e6381812` |
| App 元数据 | `12min.mp4`、`12:12 · 540×960`、AAC、相册原文件 |
| 提取音频声明 | `m4a / audio/mp4 / aac / 44100 Hz / 2 ch / duration_ms=732334 / size_bytes=5256348 / audio_sha256=7d9f511d...32fe833`（上传并服务端核验 `actual_bytes=5256348`） |

## 6. 隔离环境信息

| 项 | 值 |
|---|---|
| 隔离目录 | `/tmp/p48-g4b-r3`（0700）；`data/`、`run/`、`logs/`、`tls/`、`evidence/` 独立 |
| 环境文件 | `/tmp/p48-g4b-r3/.env`（0600）；密钥仅从所有者受保护 `.env` 注入，未打印；日志/证据密钥扫描 0 命中 |
| 数据库 | `/tmp/p48-g4b-r3/data/mobile-g4b-r3.sqlite3`；正式迁移 44 个，含 `043_mobile_budget.sql` 与 `044_mobile_g4b_one_job_gate.sql` |
| 服务入口 | API `127.0.0.1:18791`（`ENABLE_WORKER=false`、`WORKER_MODE=mobile`）；本地 TLS 终止代理 `127.0.0.1:18790`；`adb reverse tcp:18790 tcp:18790` |
| 账号 | 专用隔离账号 `g4r3`（密码仅存 `/tmp/p48-g4b-r3/device-login.txt`，0600，未写入证据） |
| 配置关键值 | `MOBILE_BUDGET_CNY=5`、`MOBILE_SINGLE_JOB_GATE_ENABLED=true`、`MOBILE_ANALYSIS_ENABLED=true`、`MOBILE_HIGHLIGHTS_ENABLED=true`、`MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false`、`DASHSCOPE_ASR_MODEL=paraformer-v2`、`LLM_MODEL=qwen3.7-plus`、`MOBILE_BUDGET_PRICING_VERSION=cn-2026-12` |
| 生产 Web DB | `/Users/jiayicong/PycharmProjects/pocket48-summarizer/data/pocket48.sqlite3` 执行前后 SHA-256 均为 `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d`（size `3424256`，mtime `1797610917` 未变） |
| 历史隔离库 | `/tmp/p48-g4b-run` 与 `/tmp/p48-g4b-r2` 未连接/未修改（R2 DB mtime 仍为 2026-12-19 13:21:52） |

### 6.1 Preflight（执行前）

`preflight-before-run.txt` → **exit 0**（全零）；账本 `CNY / 5,000,000 / 0 / 0 / 0 / ok / cn-2026-12`；ONEJOB `available`；`mobile_jobs=0`。

## 7. ONEJOB 授权状态

- 执行前：`mobile_g4b_authorization` 单行 `policy=g4b-one-job-v1`、`state=available`、`job_id/owner_id/claimed_ms=NULL`。
- 执行后：`state=consumed`、绑定 `job_id=job_31d915f42041e51f12396f92aec59f9c`、`owner_id` 已脱敏、`claimed_ms=1797659493447`（2026-12-19 13:51:33.447 CST，与 job `created_ms` 相同，同一事务原子消费）。
- 无第二行、无重置、无重放创建；未更换幂等键、未新建上传重试。

## 8. 完整任务时间线（CST，2026-12-19）

| 时间 | 事件 |
|---|---|
| 13:50:41 | Android 登录 `POST /api/mobile/v1/auth/login` → 200；`GET capabilities` → 200（上传/分析/高光可用） |
| 13:51:18 | 分析授权页勾选同意并点击「开始分析」；App 开始本地音频提取 |
| 13:51:31.584 | `POST uploads/audio` → 200（`grant_count=1`） |
| 13:51:33.387 | `POST uploads/audio/up_68fb7390cb23d37570f4776ee579bf3e/complete` → 200（服务端核验 `actual_bytes=5,256,348`） |
| 13:51:33.447 | `POST analysis-jobs` → 202；ONEJOB `available → consumed` |
| 13:51:33.545–13:51:45.060 | ASR `transcribing` attempt 1 `submit_state=completed`（结算 58,593 micros） |
| 13:51:45.066–13:51:45.107 | `normalizing` 完成（80 个转写片段） |
| 13:51:45.111–13:52:56.962 | `summarizing`：3 个 L0 分片并行（n2 13:51:55.193、n0 13:52:20.337、n1 13:52:37.196 完成），L1 归并 13:52:56.954 完成；发布结果版本 1 |
| 13:52:56.970–13:53:48.202 | `highlighting`：2 个分块并行各 1 次请求（块 0 13:53:25.463 完成、块 1 13:53:48.176 完成），发布结果版本 2 |
| 13:53:48.202 | Job 进入终态 `completed`，`modules={"transcript":"completed","summary":"completed","highlights":"completed"}`，`error=null`，`result_version=2` |
| 13:54:41 | `am force-stop` 强杀 App，随后冷启动恢复（登录态保留、首页标题 `12min.mp4`、结果版本 2 与 2 条高光完整恢复） |

- 总耗时：job 创建至终态 **134.755 s**（ASR 11.5s；总结 71.9s；高光 51.2s）。
- 请求统计（代理日志，`request-stats.txt`）：登录 1、capabilities 4、上传 1、complete 1、创建 job 1、状态查询 48、结果查询 2；无重复创建/重复提交/重试请求。
- 证据：`db-evidence.json`、`timeline.txt`、`result-v1.json`、`result-v2.json`、`logs/https-proxy.log`、`logs/run-api.log`、`logs/run-worker.log`。

## 9. ASR 调用证据

- 提交：`paraformer-v2`，`mobile_stages.transcribing` `attempt=1`、`submit_state=completed`、`remote_id` 已脱敏；提交次数 **1**，轮询仅针对同一远端任务。
- 结算：`asr:job_31d915f42041e51f12396f92aec59f9c:transcribing:1`，预留 `1,440,000` micros，实际 `58,593` micros（732.334 s × 0.00008 元/秒，`ceil` 后 0.058593 元）。
- 转写：80 个片段，时间范围 `7,280–729,080 ms`（原片 `732,405 ms` 内）；告警 `["asr_may_be_inaccurate","channel_0_only"]`。未将转写原文写入证据。

## 10. 总结调用证据

- 生效配置：`external_retry_attempts=1`、`llm_token_limit_field=max_completion_tokens`、`llm_max_output_tokens=8192`；每节点逻辑键固定 `summary:{job}:v1:l{level}:n{index}:c1`，每节点 `calls=1`。
- 4 个节点全部 `done`，无 `summary_invalid` / `llm_output_truncated`：

| 节点 | state | calls | prompt | completion | 结算 micros |
|---|---|---:|---:|---:|---:|
| L0 n0 | done | 1 | 2,190 | 2,113 | 21,284 |
| L0 n1 | done | 1 | 1,846 | 3,581 | 32,340 |
| L0 n2 | done | 1 | 168 | 558 | 4,800 |
| L1 n0 | done | 1 | 352 | 1,312 | 11,200 |
| 总结合计 | — | 4 | 4,556 | 7,564 | 69,624 |

- 校验：`Outline` JSON Schema 校验通过；3 个章节时间边界合法（`7,280–359,000`、`361,960–720,520`、`724,160–729,080`，均 ≤ `732,405 ms`）；L0 节点引用 segment ID 均存在（L1 按设计引用父节点 ID）。
- 结果发布：版本 1 于 13:52:56.962 发布，版本 2 于 13:53:48.202 发布（含高光）；`result-v2.json` 为最终返回 Android 的快照。

## 11. 高光调用证据

- 阶段于 13:52:56.970 启动并正常完成；`mobile_highlight_runs`：`run_no=1, base_version=0, published_version=2, paid=1`。
- 2 个分块各 1 次请求（`attempt=1`），逻辑键固定：

| 块 | 逻辑键后缀 | state | 预留 tokens | 预算预留 micros | prompt | completion | 实际 micros | HTTP / 诊断 |
|---:|---|---|---:|---:|---:|---:|---:|---|
| 0 | `:b0:a1:r1` | done | 15,049 | 95,202 | 1,707 | 1,954 | 19,046 | 200 / failure_code=NULL |
| 1 | `:b1:a1:r1` | done | 14,243 | 93,590 | 1,471 | 3,127 | 27,958 | 200 / failure_code=NULL |

- 移动 highlight 生效配置：`external_retry_attempts=1`、`llm_token_limit_field=max_completion_tokens`、`llm_max_output_tokens=8192`（`ff078ac`）；本次 completion 最高 3,127，未触发截断；R2 的 `llm_output_truncated` 已消除。
- 结果：`mobile_highlight_blocks` 两块 payload 均已写入；结果版本 2 含 **2 条合法高光**：
  1. `h_7b4db62e04123e5a7a8e10c977648f4c`：`emotion`，标题「吐槽新发型不佳并坦言容貌焦虑」，`540,440–617,620 ms`（09:00–10:17，77.18 s），score 85，证据片段 `s61–s67`，`needs_review=true`。
  2. `h_1d08c12e081994aa8c7e029ec3d1d3d3`：`announcement`，标题「讨论明日北京行程与休息安排」，`324,823–366,520 ms`（05:24–06:06，41.70 s），score 71，证据片段 `s40–s44`，`needs_review=true`。
- 校验：`0 ≤ start_ms < end_ms ≤ duration_ms(732,405)` 全部满足；证据 segment ID 全部存在于 `mobile_segments`；无自动重试、无第二次调用。

## 12. 费用账本

| 账本字段 | 执行前 | 执行后 |
|---|---:|---:|
| currency | CNY | CNY |
| limit_micros | 5,000,000 | 5,000,000 |
| spent_micros | 0 | **175,221** |
| reserved_micros | 0 | **0** |
| unknown_micros | 0 | **0** |
| guard_state | ok | **ok** |
| pricing_version | cn-2026-12 | cn-2026-12 |

调用明细（7 笔，均 `settled`）：

| 阶段 | 逻辑调用键（节选） | 预留 micros | 实际 micros | usage（prompt / completion） |
|---|---|---|---:|---|
| ASR | `asr:{job}:transcribing:1` | 1,440,000 | 58,593 | 732.334 s × 0.00008 元/秒 |
| 总结 L0 n0 | `summary:{job}:v1:l0:n0:c1` | 95,694 | 21,284 | 2,190 / 2,113 |
| 总结 L0 n1 | `summary:{job}:v1:l0:n1:c1` | 93,792 | 32,340 | 1,846 / 3,581 |
| 总结 L0 n2 | `summary:{job}:v1:l0:n2:c1` | 83,118 | 4,800 | 168 / 558 |
| 总结 L1 n0 | `summary:{job}:v1:l1:n0:c1` | 84,668 | 11,200 | 352 / 1,312 |
| 高光块 0 | `highlight:{job}:{digest}:b0:a1:r1` | 95,202 | 19,046 | 1,707 / 1,954 |
| 高光块 1 | `highlight:{job}:{digest}:b1:a1:r1` | 93,590 | 27,958 | 1,471 / 3,127 |

- 实际记账合计 **CNY 0.175221**；复核：`58593 + 21284 + 32340 + 4800 + 11200 + 19046 + 27958 = 175221`，与 `spent_micros` 一致；无调用超预留、无 `fail_closed`、无 `unknown`。
- 高光单次预留 micros（95,202 / 93,590）对应新上限 8,192 + 10 容差与输入 token 上界，与 `budget.llm_quote_micros` 一致。
- 阿里云 BSS 账单尚未查询，状态 **pending**（见 `vendor-billing-pending.md`）。

## 13. 结果质量评价（单样本事后定性，非独立标注基准）

**声明：以下仅为单样本事后人工定性审核，不计算、不宣称 Precision、Recall、F1 或客观准确率。**

### 13.1 总结

- **内容覆盖**：概览覆盖健康近况、头发断裂/发际线后移及容貌焦虑、次日与三名同伴赴北京行程（行李/保暖/住宿）、演出趣事、圣诞祝福与道别，覆盖主要话题。
- **事实准确性**：对照本地转写片段，头发/发际线/容貌焦虑（s2–s16、s61–s67）、四人同行与北京行程（s28–s44）、广州寒冷与剧场冷气（s49）、圣诞祝福与工作安排（s52–s55）、找秋裤（s75）、晚安道别（s79）均有对应；概览「感冒即将痊愈」源于 s20「已经好的差不多了……会流鼻涕，偶尔咳嗽」的合理概括（转写未出现「感冒」字样，属推断性表述）。
- **章节完整性/时间线**：3 章区间合法且与片段边界一致、无重叠；第 2 章涵盖天气/圣诞/发型/行李/互动，主题略杂；第 3 章 4.92 秒但准确。
- **可读性**：中文通顺、标题清晰，整体定性评价为**可用**。

### 13.2 高光

- **用户可见结果**：2 条候选，均 `needs_review=true`，Android 结果页可展示证据摘录、推荐分与时间区间。
- **候选 1（情绪，85，09:00–10:17）**：覆盖 s61–s67，主播吐槽今日新发型师、头发太丑/红皇后/调整镜头不给看头发、坦言容貌焦虑，与转写事实一致、情绪明确，具有观看价值。
- **候选 2（公告，71，05:24–06:06）**：覆盖 s40–s44，说明日到北京后休息（店员活动在后天）、是否回酒店、酒店小、太冷且没钱不想出门，与转写一致；事件性偏弱、推荐分较低，可作备选。
- **事实错误/无意义片段**：未发现明显虚构事件或无意义片段；未发现严重遗漏（单样本、非独立基准，不外推）；时间戳满足 `0 ≤ start < end ≤ duration_ms` 且证据片段存在。
- 结论：单样本定性为**基本可用**；不计算 Precision/Recall/F1。

## 14. Android 页面截图与证据

截图目录：`evidence/G4B-R3/screenshots/`；UI 树：`evidence/G4B-R3/ui/`。

1. `04-ai-service.png`：设置 → AI 服务「已登录 · g4r3」「服务能力：上传、分析、高光与重新推荐可用」。
2. `05-confirm-sample.png`：确认素材 `12min.mp4 / 12:12 · 540×960 / AAC / 相册原文件`。
3. `06-upload-auth.png` / `07-upload-auth-checked.png`：分析授权页，勾选「我已知晓并同意本次上传与分析」后启用「开始分析」。
4. `08-progress-transcribing.png`、`09-progress-summary.png`、`10-progress-highlight.png`：ASR/总结/高光进度页。
5. `11-result-highlights.png`：结果页高光标签「已完成 / 2 个候选 / 2 条候选卡片（标题、分类·待审核、推荐分、时间区间、说明、证据摘录、预览原片）」。
6. `12-result-summary.png`：结果页总结标签「内容概览 + 直播章节 3 章」。
7. `13-home-tasklist.png`：首页任务列表 `12min.mp4 / 分析已完成 / 查看`。
8. `14-task-detail.png`：任务详情进入结果页（同结果版本 2，无新任务请求）。
9. `15-recovery-home.png`、`16-recovery-detail.png`：强杀冷启动后首页/详情（见 §15）。

## 15. 冷启动恢复证据

- 2026-12-19 13:54:41 执行 `am force-stop com.pockt48.lrc_to_cc_video.aiint` 后重新启动。
- 结果：登录态保留；首页任务卡标题为 **`12min.mp4`**、状态「分析已完成」（**I-03 修复生效**，不再回退为「直播回放」）；点击「查看」进入详情，结果版本 2 的总结（3 章）与高光（2 条候选、证据摘录）完整恢复；代理日志仅新增 `GET capabilities` 与 `GET analysis-jobs/{id}`，无新 POST 创建/上传/付费请求。
- 截图：`15-recovery-home.png`、`16-recovery-detail.png`；UI 树：`ui/window-15-recovery-home.xml`、`ui/window-16-recovery-detail.xml`。
- I-02（失败文案按模块/retryable 映射）本次运行任务整体成功（completed），未出现失败态；由 `cd909e1` 单测覆盖（`AiWorkspaceRulesTest` / `AiWorkspaceViewModelTest`）。

## 16. 失败问题及风险

- 本次核心链路无失败；未发现 P0/P1 问题。
- 既有非阻塞/未验证项：
  1. BSS 最终账单 pending（账本按 usage 与单价计算 CNY 0.175221）。
  2. I-02 仅单测与构建验证，真机失败路径未在本次成功任务中出现。
  3. OSS 仍使用所有者既有主账号 AccessKey 风险例外（仅访问 `mobile/v1/audio/` 本次对象，非技术最小权限 PASS）。
  4. 总结/高光单次输出上限均为 8,192、高光单任务预留上限 1,200,000 tokens；更长直播需关注单任务预算容量。
  5. aiInt APK 构建时为匹配本机 TLS 测试证书临时替换了证书资源，已还原且工作区干净；APK 仅用于本次隔离联调，不代表发布包。

## 17. Preflight 最终结果

- 执行后：`preflight-after-run.txt` → **exit 0**（六项计数全 0）。
- 清理后：`preflight-after-cleanup.txt` → **exit 0**（六项计数全为 0）。

## 18. OSS 对象清理证据

- 本轮仅操作 1 个授权对象：`mobile/v1/audio/20261219/63c7c51208def9755fc21810e0ae4bf8`（upload `up_68fb7390cb23d37570f4776ee579bf3e`，`grant_count=1`、单次 PUT、单次 complete；`size_bytes=actual_bytes=5,256,348`；`verified_ms=1797659493387`）。
- 清理前（只读审计，`oss-audit-before-cleanup.txt`）：`db_uploads=1 states=['bound']`，对象存在（`oss_bytes=5256348`），`objects_present_for_db_rows=1`，`listed_under_prefix=1 unknown_to_db=0`。
- 清理窗口：`grant_until_ms=1797660391584`（14:06:31.584 CST），`grant_until + 300000` → 最早 14:11:31.584 CST；`cleanup_after_ms=1797659505107`。
- 清理结果：Worker 在 2026-12-19 14:19:40 CST 的清理周期调用 `store.delete()` 成功，`mobile_uploads.state` 由 `bound → deleted`、`delete_attempts=1`，`cleanup_after_ms` 更新为 24 小时复查时间 `1797747578632`（2026-12-20 14:19:38.632 CST）；清理后只读审计 `oss-audit-after-cleanup.txt`：`db_uploads=1 states=['deleted']`、`objects_present_for_db_rows=0`、`listed_under_prefix=0 unknown_to_db=0`；完整证据见 `oss-cleanup.txt`。
- 未执行手工对象删除、桶范围外列举/批量删除或 Bucket ACL/配置操作；仅由隔离 MobileWorker `due()`/`store.delete()` 自动删除本任务对象。

## 19. BSS 账单核验状态

- 状态：**pending（尚未出账/未查询核对）**。
- 账本按已核验单价与供应商响应 usage 计算：**CNY 0.175221**；不写作 0 元。详见 `vendor-billing-pending.md`。

## 20. 最终验收结论

| 验收项 | 结果 | 说明 |
|---|---|---|
| 代码基线 | PASS | Backend `ff078ac`（含高光 8192 修复）；Android `cd909e1`（含 I-02/I-03） |
| CI | PASS | Backend `ff078ac` run `50450038748` success；本地 Backend 745 passed、Android 758 passed/lint 0 error |
| 预算安全 | PASS | 实际 CNY 0.175221 ≤ 5.00；reserved=0、unknown=0、guard ok |
| ONEJOB | PASS | 唯一 1 个真实任务；无第二任务、未重置授权 |
| ASR | PASS | 1 次提交成功，80 段转写 |
| 总结 | PASS | 4 节点全部成功，无截断/无 `summary_invalid`，3 章返回 Android |
| 高光 | PASS | 2/2 分块成功（completion 1,954/3,127 < 8192），2 条合法候选，结果返回 Android |
| 数据持久化 | PASS | 结果版本 1/2 已持久化；最终版本 2 可恢复 |
| Android 展示 | PASS | 总结与高光候选完整展示（含证据摘录/推荐分/时间区间） |
| 冷启动恢复 | PASS | 结果完整恢复；标题保持 `12min.mp4`（I-03 修复） |
| 付费安全 | PASS | 7 次调用均单次；无自动重试；无 unknown；未点击重试 |
| 账本 | PASS | 7 笔均 settled，实际合计与 ledger 一致 |
| OSS | PASS | 仅操作授权对象；自动删除为 `deleted`，清理前后审计完整 |

**最终状态：PASS。** 真实端到端链路（Android 登录/能力 → 上传授权/OSS 上传核验 → ASR → 总结 → 高光 → 结果持久化 → Android 展示 → 强杀冷启动恢复）完整通过；付费安全门禁保持有效。等待 ChatGPT 源码/证据复核与项目所有者决定后续阶段（不自动进入 G4-C、不自动部署/合并/推送）。

## 附：范围与偏差确认

- 仅使用 `/tmp/p48-g4b-r3` 新隔离环境与全新预算账本、全新 ONEJOB 授权；未复用/重置 G4-B、G4-B-R2 数据库或授权。
- 未修改 Backend/Android 生产源码（沿用已提交 `ff078ac` / `cd909e1`）；构建 aiInt 时临时替换的测试证书已还原，工作区干净。
- 未修改生产 Web DB、生产 `.env`；未部署/发布/合并/推送。
- 未创建第二个 job、未更换幂等键、未手工核销/释放 unknown、未点击重试；未扩展 AI-03、字幕、缓存重排或重新推荐。
- 证据目录：`docs/management/ai-int/evidence/G4B-R3/`。
