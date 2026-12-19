# AI-INT G4-B 最终执行提示词（所有者已授权）

日期：2026-12-18（CST）  
关联：#46、#50、#51、#52、#53、#54  
Android 仓库：`billjyc/pocket48-lrc-to-mp4-converter`  
Backend 仓库：`billjyc/pocket48-summarizer`  
授权状态：**所有者已明确批准启动 G4-B；仅限一个真实完整分析任务，新增累计费用上限人民币 5.00 元。**

> **2026-12-19 修订说明（Issue #56 第 8 项）**
> - 本提示词已用于 2026-12-19 的 G4-B 真实联调；执行结果（FAIL）与证据见 `G4-B-execution-report.md`。
> - Issue #56 的无付费自动重试不变量已由 Backend main 源码与测试证明：每个逻辑调用键最多 1 次供应商请求（429/JSON/schema/语义/截断终态；timeout/transport/5xx/缺 usage 未知冻结）；高光重试循环与 worker safe-to-repeat 自动 requeue 已删除；恢复/重启/租约/手动 retry 不产生第二次付费请求；Web 非移动行为不变。测试见 `tests/test_paid_call_safety.py`、`tests/test_mobile_budget.py`、`tests/test_mobile.py`、`tests/test_highlight_recovery.py`；最新全量 pytest 744 passed / 0 failed。
> - 若所有者另行授权新的真实联调，§1.1 的 Backend 基线须固定为包含 `6321e42`、`48a7264`、`e04fbcb`、`669dbb2`、`d118d70` 的 main 提交，并核对移动 summary/highlight 仅发送 `max_completion_tokens`（summary 8192、highlight 1536）、`external_retry_attempts=1`、`llm_token_limit_field=max_completion_tokens`。
> - §1.3 门禁补充：确认 `mobile_g4b_authorization` 与本轮授权状态一致（全新隔离库为 available；已消费库不得重置或复用）；确认总结失败时 `mobile_summary_nodes.error_code` 记录安全诊断码（如 `llm_output_truncated`、`timeout`、`schema_invalid`）。

## 0. 本次授权的精确定义

你是 TRAE CN 实施 Agent。请按本提示词执行 G4-B；不得把“已授权”扩大解释为部署、发布、合并、生产环境操作或第二次分析。

- 样本：设备已有的 `12min.mp4`，预期 SHA-256：`e4d8939f402772275cdc7adfd0d12e2e15a8486ae919ac30797d06c1e6381812`，大小 261,476,002 bytes，时长 732.405 s。
- 设备基线：HUAWEI NOH-AN00 / Android 12 / API 31；实际执行前重新读取设备信息，不得假定旧设备连接或 APK 仍在。
- 模型：ASR `paraformer-v2`；LLM `qwen3.7-plus`。
- 最多创建 **1 个新的 G4-B job**，最多完成 **1 次端到端分析**。
- 本次新增累计费用授权：**CNY 5.00（500 万微元）**，ASR、总结、高光共用同一账本。不是每阶段各 5 元。
- 禁止自动重试任何可能产生费用的 ASR/LLM 请求。未知结果必须冻结预留并停止；不得通过新 job、换幂等键、forceNew、手工改库或清理账本绕过。
- 事前人工独立标注已由所有者豁免；仅做结果出来后的单样本人工定性评价，不计算或宣称 Precision、Recall、F1、客观准确率/召回率。
- 所有者已接受继续使用现有阿里云主账号 AccessKey 的安全例外。不得创建 RAM 用户或更改 Bucket/IAM/ACL 策略；不得把凭据复制到仓库、日志、命令历史或报告。
- 本次不做 G4-C 缓存重排、不做 AI 功能扩展、不修改 Android/Backend 生产代码、不改生产 Web 数据库、不部署生产、不合并分支、不提交/推送代码、不创建第二个任务。

## 1. 输入、代码和部署基线核验（零付费）

### 1.1 先核验最新提交

1. Android 仓库检查当前分支、HEAD、工作区状态；保留现有用户改动，不 reset、不 checkout 覆盖、不 stash/drop。
2. Backend 仓库检查 `chore/ai-int-g0-prep` 当前远端 HEAD，确认包含费用账本修复提交：
   `c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0`。
3. 如果 Backend 远端分支不包含该提交，或实际部署服务运行的代码版本无法证明包含该提交：**停止，不能发起真实模型调用**。不要自行合并 main；向项目所有者报告缺口。
4. 确认 API 与 Worker 使用同一 Backend commit、同一隔离配置、同一 SQLite 数据库；严禁 API/Worker 指向不同账本。
5. 不得复用已删除的旧目录 `/tmp/p48-g3`、旧数据库、旧进程、旧 `g4guard.py` 或旧端口状态。此前 G4 进程与临时实例已被后续报告确认不存在；重新探测实际环境。

### 1.2 重建专用隔离实例

- 使用 Backend 仓库的 `deploy/mobile-integration.env.example` 和标准 API/Worker 入口。
- 创建新的、独立且权限受限的测试目录；目录权限 0700，秘密 env 文件权限 0600。
- 独立 `DATA_DIR`、`DATABASE_NAME`、`MAINTENANCE_DIR`、API 端口、日志和 Worker 运行目录。
- 旧 Web 功能、clipper、AI 封面、年报、翻牌、热词等全部关闭；API 不得隐式启动第二个 Worker，Worker 只运行一个实例。
- 使用受保护的本机秘密文件注入现有凭据。不得 cat/echo/打印秘密，不得把秘密放入命令行参数、shell history、Git、Issue、PR、截图或测试报告。
- 只启用本次必要的移动上传、分析、总结、高光能力；缓存重排/重新推荐保持关闭。
- 固定 ASR/LLM 模型与经核验的计费配置。价格、计费口径或供应商输出 token 上限不确定时，停止付费执行并报告。

### 1.3 数据库与预算账本门禁

1. 对隔离数据库执行正式迁移，确认 migration 043 已应用。
2. 确认 `mobile_budget` 恰有一条账本记录：币种 CNY、限额 5,000,000 micros、`guard_state=ok`、pricing version 与配置一致。
3. 确认 `mobile_budget_calls` 中没有旧任务、没有 calling/unknown 残留；预算 spent/reserved/unknown 与调用表聚合完全一致。
4. 若账本已有任何历史支出、未知占用、状态不一致、迁移不完整或数据库损坏：**停止**。不得清零、重建账本来释放额度；先提交证据并等待所有者决定。
5. 运行 `scripts/mobile-preflight.sh`，要求所有活动任务、租约、在途/未知 ASR、summary、highlight 调用均为 0。若 preflight 不通过，不允许付费。
6. 验证费用门禁的实际配置：`MOBILE_BUDGET_CNY=5`，ASR/LLM 单价与已确认账单口径一致；LLM 单次 billable output cap 必须覆盖所有配置的输出/截断重试上限。不能证明时 fail closed。
7. 用 Mock/只读方式确认超预算和 guard 异常会在 HTTP 请求发送前拒绝；禁止为了验证而调用真实供应商。

## 2. 真机与样本门禁（零付费）

1. 重新记录设备型号、Android 版本/API、构建版本、APK SHA-256、构建属性和 Git commit。
2. 确认安装的是 aiInt 构建，真实服务只允许访问本次隔离测试服务的精确 HTTPS 主机；不得开放任意主机。
3. 重新核验手机上的 `12min.mp4`：文件存在、大小与 SHA-256 完全匹配；核验失败不得换用其他样本。
4. 记录样本元数据：732.405 s、540×960、H.264、AAC 44.1 kHz 双声道；如实际元数据与归档不同，停止并报告。
5. 验证 USB/ADB reverse 或网络通道；若使用 `adb reverse`，记录并验证映射。网络失败可进行零付费连接排查，但不得触发第二个 job 或付费诊断请求。
6. 确认登录账号为专用测试账号、账号隔离条件可验证；不得在报告中记录密码或 Token。

## 3. 付费前最后检查点——必须停下来核对

只有以下条件全部满足，才可执行一次真实任务：

- [ ] Backend 运行版本明确包含 `c72c00f`，API/Worker 同版本。
- [ ] 隔离目录、数据库、端口、日志和 Worker 独立；生产 Web 数据库未被连接或修改。
- [ ] migration 043 已应用，预算账本完整且初始为零。
- [ ] preflight 通过，无活动/未知调用。
- [ ] 预算配置为 CNY 5.00，单次报价上界与供应商计费规则已核验。
- [ ] 主账号凭据只存在于权限 0600 的本机秘密文件中。
- [ ] 设备、aiInt、服务主机和样本 SHA-256 核验通过。
- [ ] 付费调用自动重试已禁用；未知状态不会自动重投；无诊断性付费调用。
- [ ] 本次 job 计数器为 0，且没有其他操作者同时使用该隔离实例/账本。

若有任何一项不满足，**不要开始付费调用**。提交阻塞报告，不得自行放宽门禁。

## 4. 唯一一次真实 G4-B 执行

全部前置门禁通过后：

1. 在 App 中仅创建一个新的 G4-B 分析任务，使用核验过的 `12min.mp4`。
2. 上传、complete、CreateJob 必须沿用同一任务身份与幂等键；不要重复创建任务。
3. ASR 只允许一次真实提交。不得因超时、断连、HTTP 5xx、轮询异常或状态未知而再次提交。
4. 总结与高光按现有工作流执行，但每个真实 LLM 请求都必须先在同一 SQLite 账本中原子预留费用。任何预留失败、预算不足或 guard 非 ok，立即拒绝后续请求。
5. 禁止付费请求自动 retry、schema retry、truncation retry、429 retry 或人工点击重试。若当前代码仍存在任何可能在一次失败后产生第二次供应商计费的自动重试路径，执行前先停止并报告；不要在本次临时修改代码绕过。
6. 任一供应商调用出现 timeout、连接中断、5xx、缺少 usage、响应无法确认、Worker 意外退出或状态不一致：将对应调用按 unknown 冻结，停止该任务所有后续付费阶段；不得再次调用、不得更换 call_key/job_id、不得手工核销或释放预留。
7. 若预算达到或将超过 5.00 元，账本必须在发送前拒绝请求。不得提高限额。
8. 仅在完整任务终态、没有 calling/unknown 残留、费用账本一致时，才算 G4-B 技术执行完成。任务失败或未知也必须如实报告，不得通过重跑获得成功结果。

## 5. 执行后核验与证据（必须）

### 5.1 服务端与费用

- job_id、匿名 upload_id、各阶段状态与时间、result_version。
- ASR 实际提交次数必须 ≤1；供应商 task_id（脱敏/匿名化后保存）、最终状态、计费时长。
- 总结/高光真实调用次数、每次 call_key（可脱敏）、模型、prompt/completion usage、预留/实际费用。
- 账本快照：limit、spent、reserved、unknown、guard_state、pricing_version；调用明细按阶段汇总。
- BSS 账单查询时间、计费项、用量、原价/实付；账单尚未出账时标为 pending，不得写成 0 元。
- OSS 上传对象的前缀范围、大小、创建时间和生命周期清理结果；只允许处理本次 job 对应对象。禁止列举/删除其他前缀对象、禁止批量删除、禁止 Bucket ACL/管理操作。
- 结束后运行 preflight；要求无活动任务、无租约、无调用中状态。unknown 仍存在时保留并报告，不做清理。

### 5.2 Android 真机

- 记录设备、系统版本、APK 版本/SHA、Backend commit、服务地址（脱敏）、样本 SHA。
- 记录开始分析、上传进度、任务状态、结果页面、章节和高光定位、9:16 预览、返回/重启恢复等步骤。
- 保存脱敏 logcat、关键截图、失败证据；签名 URL、Authorization、Cookie、AccessKey、Token、用户隐私一律不得进入证据。
- 检查原片关联与结果时间戳是否合理；不得仅凭任务 completed 判定 UX/内容质量通过。

### 5.3 AI 结果单样本定性审核

- 对章节摘要检查覆盖、事实一致性、时间顺序、重复/遗漏、可读性。
- 对高光检查时间范围、是否真正有看点、是否截断关键上下文、是否定位到原片正确位置。
- 可用结果播放/跳转验证；记录具体时间戳和问题样例。
- 明确标记为“单样本事后人工定性评价，非独立标注基准”；不计算、不宣称 Precision、Recall、F1 或客观准确率。

## 6. 停止条件（任一触发立即停止）

- 费用账本不存在、损坏、不一致、pricing version 不匹配或 guard_state 非 ok。
- 账本无法证明本次可用额度；累计预留+已花费+未知占用将超过 5 元。
- API 与 Worker 版本/数据库不一致。
- 检测到生产数据库或生产服务被连接。
- 发现第二个新 job、第二次 ASR submit 或付费自动重试。
- 供应商响应未知、usage 缺失、Worker 崩溃、网络中断导致付费结果未知。
- 日志出现凭据/签名 URL 泄露，或 OSS 操作超出 `mobile/v1/audio/` 本次任务对象范围。
- 样本 hash、设备、服务端或模型配置与批准值不一致。

停止后保留数据库、日志和 unknown 账本状态；不要手工修改数据库、清除保护记录、删除证据或重试。

## 7. 交付要求

请提交一份 `G4-B-execution-report.md`，至少包含：

1. 执行结论：PASS / PASS WITH NOTES / FAIL / NOT TESTED。
2. Android 与 Backend commit、部署版本、设备与 APK 信息。
3. 隔离环境和 migration 043/preflight 证据。
4. 唯一 job 的状态时间线、阶段提交次数与供应商状态。
5. 预算账本逐项数据及实际费用；未出账项目标为 pending。
6. 真机步骤、截图、脱敏日志与失败证据。
7. AI 内容质量单样本人工定性评价。
8. OSS 对象范围与清理结果。
9. 所有偏差、未知状态、风险与遗留 Issue。
10. 明确声明：本次最多一个 job；没有第二次真实分析；没有自动重试未知付费请求；没有生产部署/合并/发布。

**禁止事项：** 不修改生产代码、不擅自扩展范围、不合并/推送/发布、不操作生产数据库、不提高预算、不创建第二个任务、不手工核销 unknown、不把账单 pending 当作零费用。完成报告后停止，等待 ChatGPT 源码/证据审核及项目所有者后续决定。
