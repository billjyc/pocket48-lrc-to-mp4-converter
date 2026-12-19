# 当前有效状态补充（2026-12-19，精简研发模式 V2）

本节优先于下方较早的 G4 阶段快照；旧记录保留历史证据，不再作为重复准备阶段的当前任务。

- **Issue #56 已核验收尾并关闭（2026-12-19）**：Backend main 已包含付费单次化整改（PR #1）、G4-C-R 运行安全整改（PR #2）、ONEJOB 硬门禁（PR #3）；整改项 1–8 及第 8 项执行提示词/G4 验收门禁文档已更新核验。最新全量 pytest **744 passed / 0 failed / 0 skipped**。
- **G4-B 2026-12-19 真实联调已执行，结论 FAIL**：已用 ONEJOB 创建唯一 1 个真实 job，终态 `partial_failed` / `summary_invalid` / `result_version=0`，高光未启动；无自动重试、无 unknown 冻结、无第二任务；实际记账 CNY 0.104301。详见 `G4-B-execution-report.md` 与 `evidence/G4B-real-run-20261219/`。
- **失败根因已修复**：G4B-RUN-I01（总结输出 2048 上限截断）由 Backend `669dbb2` 提升至 8192 并同步预算预留/测试；G4B-RUN-I04（诊断可观测性）由 `d118d70` 补充 `mobile_summary_nodes.error_code` 安全诊断码与 worker 阶段失败日志。`669dbb2` CI run `50442860047` success；`d118d70` CI run `50443866770` success。
- 原 ONEJOB 授权已消费、隔离账本保留；新的真实联调需所有者另行决定与授权，不得重置账本或更换幂等键绕过。
- OSS 主账号凭据沿用所有者既有风险例外；执行摘要必须披露其不是技术最小权限 PASS。
- 不扩展 AI-03 剪辑联动、字幕或媒体导出架构。Android 工作区误生成的未跟踪 `data/` 已按 G4-C 复核 P2 备注清理。

执行规则见 [精简研发模式 V2](../LEAN-DELIVERY-MODE-V2.md)。
---

# G4 执行进度（当前状态）

更新时间：2026-12-19（CST）。本文件为当前交接入口；历史执行快照不得当作当前运行状态。

## 1. 当前阶段状态

| 阶段 | 状态 | 说明 |
|---|---|---|
| G4-A | **PASS WITH NOTES** | Backend 费用账本与隔离准备已完成；保留主账号凭据安全例外、事前人工标注豁免 |
| G4-B 所有者授权 | **PASS** | 最多一个新 job/一次完整分析；新增累计预算 CNY 5.00 |
| G4-B 自动付费重试门禁 | **PASS（已修复并复验，Issue #56 已关闭）** | PR #1 已合入 Backend main `6321e42`；G4-C-R 独立复核全部移动付费路径并新增语义失败/手动恢复调用键用例（33 passed）；Issue #56 整改项 1–8 已核验关闭（含执行提示词/G4 门禁文档更新） |
| G4-B 供应商计费上界 | **PASS（官方原文已核验）** | 2026-12-19 官方文档核定：`qwen3.7-plus` 输入 2/输出 8 元/百万 token（北京≤256k）、最大输出 131072、最大思维链 262144；`max_completion_tokens` 含思维链+回答且超限停止，支持 Qwen3.5-Plus 及之后；官方原文明确“实际输出 Token 数与设置的 max_completion_tokens 值之间最多可能存在 10 个 Token 的误差”；硬上界=请求值+10；`65536` 仅应用 ceiling |
| G4-B 真实分析 | **FAIL（2026-12-19 已执行唯一 1 个 job；根因已修复，待新授权复验）** | 唯一 job 到达 `partial_failed`：总结 2/3 分片在 2048 输出上限下 `summary_invalid`，高光未启动、`result_version=0`；无自动重试、无 unknown、无第二任务；记账 CNY 0.104301；G4B-RUN-I01 由 `669dbb2`（8192 上限）修复，I-04 诊断由 `d118d70` 补强；原授权已消费，账本保留 |
| G4-B 最终付费前置门禁（FINAL GATE） | **FAIL / NOT READY（历史快照；其中一次性任务保护已修复）** | A 供应商计费 PASS、B Backend 基线 PASS、C 隔离环境 PASS、D Android/样本 PASS；**E OSS 主账号凭据为所有者接受的风险例外**；一次性任务保护当时 NOT VERIFIED，其后已由 PR #3 Migration 044 一次性授权硬门禁修复并覆盖测试；实际新增费用 ¥0 |
| G4-C 联合联调（零付费） | **PASS WITH NOTES** | 已完成并合入 Android main（PR #57）；登记 3 个后端问题已在 G4-C-R 整改 |
| G4-C-R 后端运行安全整改 | **PASS（已合并）** | G4CR-01/02/03 + 付费安全复验全部 PASS；Backend PR #2 已合并 main `48a7264`；CI success |
| G4-C-R 合并后零付费复验（G4-C-R-VERIFY） | **PASS WITH NOTES** | 基于 Backend main `48a7264` 独立复验：27/27 运行时检查、Preflight 45、Worker 14、HTTPS 15、付费安全 65、完整 722 passed、CI 50331703392 success；非阻塞 VERIFY-F01 日志可观测性问题；G4-B 仍 BLOCKED |
| G4-C 真实缓存重排 / 真实业务验收 | **NOT STARTED / BLOCKED** | 依赖 G4-B 真实结果缓存、G4-C-R/VERIFY 文档审核与所有者单独授权；本阶段未获准启动 |
| G4-D | **NOT STARTED** | 未启动 |

## 2. 历史执行事实（G4-C-R 阶段快照，2026-12-18；已被 PR #2 合并与 §2A 合并后复验取代，仅作历史记录）

- Android（历史快照）：当时 main `509c1eca9bc4d604ba01fe97f7b2101ee2c4a640`；文档分支 `docs/ai-int-g4c-r-remediation`；未修改 Android 生产代码。**当前基线见 §2A。**
- Backend（历史快照）：当时基线 main `6321e42844afde631bab2b0d712d01a305aa8fd3`；整改分支 `fix/ai-int-g4c-r-runtime-safety` @ `8617532b8455889609b6fd82e45a5e3c172bfa4f`（含 `965af67` 整改、`3be0a1e` CI、`8617532` BUGFIX-01）；PR <https://github.com/billjyc/pocket48-summarizer/pull/2> 当时状态 OPEN/未合并——**后续已合并 Backend main `48a7264bfd7cdd5d396eafb8ddec5c043ff4840b`，当前状态见 §2A。**
- G4CR-01：新增 `WORKER_MODE=all|web|mobile` 与 `pocket48-mobile-worker`；API 进程永不启动 `MobileWorker`；独立移动 Worker 使用同一配置/数据库/预算账本；维护目录单实例 `flock`；ready 仅真实启动后写入并清理；SIGINT/SIGTERM 优雅退出 0，启动失败/意外退出非零；重启冻结遗留 calling 调用。
- G4CR-02：`TRUSTED_PROXY_IPS` 显式 IP/CIDR 白名单（默认空）；uvicorn `proxy_headers=False`；`TrustedProxyMiddleware` 仅信任白名单来源的单个转发头，重复/多值 fail closed；`TRUSTED_HOSTS` 禁止 `*`；Cookie Secure 行为有测试覆盖；示例配置与部署文档已更新。
- G4CR-03：`mobile-preflight.sh` 委托 `mobile_preflight.py` 使用 `mode=ro` + `query_only` + 单一只读快照读取 WAL（不删 WAL、不强制 checkpoint）；新增预算账本一致性/guard/calling-unknown 与实例 schema 检查；`Database.initialize()` 显式关闭迁移连接、`busy_timeout` 前置；旧 G4-C 隔离库复验 exit 0 且主库哈希不变。
- **G4-C-R-BUGFIX-01（commit `8617532`）**：Preflight 从 `schema_migrations` 强制校验 043 已应用；仅 042 旧库/缺 043 一律 exit 3 fail closed，禁止用缺少预算表推断预算为零；043 后账本表和一致性检查保留；无自动迁移。新增 7 个临时 SQLite 用例（042 阻断、缺 043 表缺失/存在阻断、043 标记但表缺失阻断、043 账本不一致阻断、043 正常通过、043 原有活动检查）。
- 测试（BUGFIX-01 后）：`722 passed, 0 failed, 0 skipped, 2 warnings`（86.50s，exit 0）；`test_mobile_preflight_wal.py` 16 passed、`test_mobile_integration_profile.py` 29 passed；此前全套：`715 passed`。新增/受影响：`test_proxy_https.py` 15、`test_mobile_worker_cli.py` 6、`test_paid_call_safety.py` 33。
- 质量：变更文件 `ruff check` All checks passed；新增/修改预检文件 `ruff format` 已执行；`compileall`/`node --check`/`bash -n`/部署文件检查通过。
- CI：GitHub Actions run `50330939619` 对应 BUGFIX-01 提交 `8617532` **success**（2m25s，722 passed）；历史 run `50328737085` success（715 passed）。证据：`evidence/G4CR/G4-C-R-BUGFIX-01-ci.txt`。
- 零付费与生产保护：真实 ASR/LLM 0 次、新增费用 ¥0、无上传/OSS 操作、生产 Web 数据库未连接/修改、未合并 main、未部署、未发布。
- 完整报告：`docs/management/ai-int/G4-C-R-implementation-report.md`；证据：`docs/management/ai-int/evidence/G4CR/`。

## 2A. 最新执行事实（G4-C-R-VERIFY，2026-12-19 CST）

- Backend 已合并 main：`48a7264bfd7cdd5d396eafb8ddec5c043ff4840b`（PR #2，合并树与审核头 `8617532` 完全一致）；Android main：`b445c4007af0aca940c8b26f26cd63e2d8f2b82e`（PR #59 已合并）；Backend 工作区干净，Android tracked 干净，既存未跟踪 `data/` 未触碰。
- 合并后 main CI：run `50331703392` **success**（722 passed in 93.85s，Python 3.12.16）。
- 门禁测试：Preflight 相关 45 passed（`test_mobile_preflight_wal.py` 16 + `test_mobile_integration_profile.py` 29）；Worker 生命周期 14 passed；HTTPS 15 passed；付费安全 65 passed（`test_paid_call_safety.py` 33 + budget/recovery）；完整 pytest **722 passed, 0 failed, 0 skipped, 2 warnings**（87.28s）；变更范围 Ruff All checks passed、compileall/bash/node 通过。
- 独立运行时复验（临时 SQLite/目录/端口 18775–18777，Mock/Fake，无真实凭据）：**27/27 PASS** —— 042/缺 043/缺表/账本不一致/锁定/损坏/不可读 fail closed，043 正常、WAL 读取且不修改、不自动迁移；Worker 专用入口/单实例/ready/SIGTERM/SIGINT/启动失败/重启 calling→unknown、API 不启动 Worker、同配置同库；可信代理 HTTPS、直接 HTTP 阻断、重复头忽略、非法 Host 400、Cookie Secure、非可信伪造无效、默认不信任任何代理、uvicorn 隐式信任关闭。
- 生产 DB 未连接/未修改：SHA-256 前后均为 `240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c`，mtime 不变；新增费用 **¥0**。
- 新发现：VERIFY-F01（非阻塞：Worker 启动失败日志显示 `ConfigurationError: configuration_error` 隐藏具体原因，exit1/无 ready 行为正确）；V-Note-1（043 前缀识别建议收紧精确匹配，无实际误放行路径）；供应商 10-token 容差仍 NOT VERIFIED。
- 报告：`docs/management/ai-int/G4-C-R-merge-verification-report.md`；证据：`docs/management/ai-int/evidence/G4CR/verify/`。**结论 PASS WITH NOTES；G4-B 仍 BLOCKED / NOT VERIFIED；G4-C 真实重排未启动；不代表真机/生产 VERIFIED。**

## 2B. 最新执行事实（G4-B FINAL GATE，2026-12-19 CST）

- 基线：Backend main `48a7264bfd7cdd5d396eafb8ddec5c043ff4840b`（合并后 CI 50331703392 success，722 passed）；Android main `a90db260cc77446deb82336db4221d4c7d447f83`（PR #60 已合并）；Backend 工作区干净，Android tracked 干净（既存未跟踪 `data/` 未触碰）。
- 结论：**FAIL / NOT READY（不建议进入真实分析）**；严格零付费，真实 ASR/LLM 0 次、真实任务 0、上传 0、OSS 写入/删除 0、新增费用 **CNY 0.00**；未修改生产 DB/配置、未部署/合并/发布。
- A 供应商计费依据 **PASS**：官方原文已取得（2026-12-19 获取，qwen3.7-plus，北京≤256k 输入 2/输出 8 元/百万 token；reasoning 按输出 Token 计费且计入 `completion_tokens`；最大输出 131072、最大思维链 262144；`max_completion_tokens` 含思维链+回答、支持 Qwen3.5-Plus 及之后、最大值=模型最大输出长度；官方明确最多 10 token 容差 → 单次计费输出硬上界 = 请求值 + 10；应用 summary 2048→2058、highlight 1536→1546 tokens）。
- B Backend 安全基线 **PASS**：main 含 G4-C-R 合并；migration 043 已应用；Preflight exit 0；Worker 单实例（第二实例 exit 1，SIGTERM 清理 ready）；HTTPS 可信代理限制有效（proxy_headers=False、白名单单值头、默认不信任）；付费请求单次执行（33 paid-safety / 65 含 budget/recovery）；429/5xx/超时/unknown 不自动重投；账本发送前阻止超预算（独立验证 3×1,440,000 后第 4 次及 800,001 均 `budget_exceeded`）；完整 pytest **722 passed / 0 failed / 0 skipped / 2 warnings**（88.90s）。
- C 隔离环境 **PASS**：全新 `/tmp/p48-g4b-paid-gate/isolated`（0700），env 0600 且敏感字段为空，全新 DB migration 43、账本 `CNY/5,000,000/0/0/0/ok/cn-2026-12`、Preflight 0；API/Worker 同配置同 DB；API health 200、明文 HTTP capabilities 403、可信代理 HTTPS 401；生产 DB 前后 SHA-256 `240e43d9...9e2c` 且 mtime 不变。
- D Android 与样本 **PASS**：HUAWEI NOH-AN00 / Android 12 / API 31；aiInt `1.0-aiint`；本地与设备安装 APK SHA-256 均为 `51fa9df7...6922`；APK 内嵌证书与 `/tmp/p48-g4/tls/cert.pem` 一致；`AI_ALLOWED_HOST=127.0.0.1` 精确门禁、无明文、仅附加测试证书；`12min.mp4` 261,476,002 bytes / SHA-256 `e4d8939f...6381812` 匹配；生产代码相对 `e702fc5` 0 变更。
- E OSS 权限 **FAIL / NOT VERIFIED**：只读探测确认身份为主账号 `Account`（`is_root_account=true`，非 RAM）；`mobile/v1/audio/` HEAD 404 allowed、List 200 allowed；但 `pocket48-summarizer/`、`pocket48-clips/`、桶根 HEAD 均 allowed，GetBucketAcl/Info allowed 200；Put/Delete 无法无写入/删除探测；最小权限不满足；历史 2026-12-18 所有者风险例外不构成技术 PASS。
- 一次性任务保护 **NOT VERIFIED（技术缺口）**：同幂等键并发/重放返回同一 job，同上传二次绑定 409；但 `check_queue` 仅限制 own active<2，无全局单 job 硬限制，不同幂等键+新上传可创建第二个任务（Mock 测试存在同 owner 两 queued job），一次性限制依赖流程控制与前后计数核对。
- 报告：`docs/management/ai-int/G4-B-final-paid-gate-report.md`；证据：`docs/management/ai-int/evidence/G4B-final-gate/`。**等待 ChatGPT 审核与所有者确认，不自动启动真实分析。**

## 2C. G4-B 20261219 真实联调与 Issue #56 收尾（当前事实，2026-12-19 CST）

- 代码基线：Backend main `e04fbcb`（含 PR #1/#2/#3）→ 本轮修复 `669dbb2`（总结输出上限 8192）→ `d118d70`（安全诊断与阶段失败日志）；Android main 文档证据提交 `1d16c18`。
- 真实联调：按所有者确认执行，最多且仅创建 1 个 job：`job_f427485cbcea1a5beb48297a4480d092`，upload `up_e081f0377a4d2d2a9a159f37d2bb51b0`（grant=1 / put=1），ONEJOB 授权 `available → consumed`。结果 **FAIL**：ASR 1 次成功，总结 3 次 LLM 调用中 n0（completion 2046）与 n1（completion 2048）触及上限后 `summary_invalid`，job `partial_failed`、`result_version=0`、高光 0 次未启动；4 笔调用全部 `settled`，无 unknown、无自动重试；记账 CNY 0.104301（预算 CNY 5.00）。
- 证据：`G4-B-execution-report.md`、`G4-B-execution-report-blocked-20261218.md`、`evidence/G4B-real-run-20261219/`；OSS 仅操作 `mobile/v1/audio/20261219/984a5322fe996f1cdb14ff5536571900` 且 Worker 自动清理为 `deleted`；Preflight 执行后与清理后均 exit 0；生产 Web DB 前后 SHA-256 一致。
- 失败修复：`669dbb2` 将 `SUMMARY_MAX_OUTPUT_TOKENS` 提升到 8192、同步 `cost` 预留公式与测试（`test_mobile_budget.py`、`test_paid_call_safety.py`、`test_mobile_summary.py`）；`d118d70` 在 `mobile_summary_nodes.error_code` 记录安全诊断码（`llm_output_truncated`、`timeout`、`http_429`、`schema_invalid`、`evidence_invalid` 等）、worker 增加无敏感内容的阶段失败警告日志，并更新 `docs/phase-11.3/implementation.md` 为每节点单次调用语义。
- 测试：`test_paid_call_safety.py` 33 passed；Backend 完整 pytest **744 passed / 0 failed / 0 skipped**（本地 92.58s / 93.20s）；`compileall` 通过；本地 `.venv` 未安装 Ruff（`uvx ruff check` 变更文件通过；`uvx ruff format` 差异仅命中既有旧行，本轮未批量改写）；生产 DB SHA-256 `6c612aec...` 前后一致；CI：`669dbb2` run `50442860047` success，`d118d70` run `50443866770` success。
- Issue #56：整改项 1–8 全部完成；第 8 项执行提示词（`G4-B-execution-prompt.md` 修订说明）与 G4 验收门禁（本文件/CURRENT_STATUS/G4-report）已更新；已发布核验评论并关闭 issue。
- G4-C 复核 P2 备注：Android 工作区误生成的未跟踪 `data/`（`pocket48.sqlite3`、`pocket48.sqlite3.migrate.lock` 及空子目录）已确认仅含后端生成物并清理；未删除其他 `data/` 内容。

## 3. ChatGPT 源码复核（历史快照）

ChatGPT 曾通过 GitHub 只读获取 Backend `c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0`，确认高光 429 `safe_to_repeat`、worker requeue、scan 多轮 cycle 等 P1 缺陷。上述问题已由 PR #1（`19ff52b`/`6321e42`）修复，并由 G4-C-R 独立复验（Mock 测试与源码复核）；历史记录保留于 `G4-B-preflight-blocker-report.md` 与 Issue #56。

## 4. 下一步（等待所有者决定，不自行推进）

1. **Issue #56 已关闭**：自动付费重试门禁、供应商上界、ONEJOB 硬门禁、单次付费 MOCK/真实联调验证均已有证据；执行提示词与 G4 门禁文档已更新。
2. **G4-B 2026-12-19 真实联调结论 FAIL**，根因 G4B-RUN-I01 已由 `669dbb2` 修复、诊断 I-04 由 `d118d70` 补强；原 ONEJOB 授权已消费、账本保留。是否另行授权一次新的隔离 G4-B 真实联调由所有者决定（需新建隔离库/新授权记录，不得重置旧账本）。
3. 非阻塞遗留（记录不阻断）：G4B-RUN-I02（任务列表失败文案映射）、I-03（重启后源标题丢失）、I-05（BSS 账单 pending）、VERIFY-F01（Worker 启动失败日志隐藏原因）、G4-C 复核 P2 清理已完成。
4. 禁止部署生产、修改生产 `app.env`、修改生产 DB、合并代码或启动真实付费任务；生产环境变量 `TRUSTED_PROXY_IPS`/`WORKER_MODE` 仍未修改。
5. G4-C 真实缓存重排/真实业务验收仍未启动、未获准，需另行安排；G4-D NOT STARTED。

## 5. 重新进入 G4-B / G4-C 真实流程的条件

G4-B 真实分析必须全部满足：

1. P1 自动付费重试缺陷修复并通过源码审查 —— ✅ 已修复、合并 Backend main `48a7264`，并完成合并后零付费复验（G4-C-R-VERIFY PASS WITH NOTES，待 ChatGPT 文档审核确认）。
2. Mock 测试证明 429/schema/语义/truncation/unknown/restart/recovery/手动恢复均不会产生第二次付费请求 —— ✅ 33 passed（连同 budget/recovery 共 65 passed）。
3. 供应商计费上界得到权威证据或可验证供应商侧硬限制 —— ✅ PASS（2026-12-19 官方文档原文：输入 2/输出 8 元/百万 token、reasoning 按输出计费含于 completion_tokens、最大输出 131072、`max_completion_tokens` 含思维链+回答且最多 10 token 误差 → 硬上界=请求值+10；`65536` 仅应用 ceiling）；仍需 ChatGPT/所有者确认。
4. API/Worker 版本、隔离 HTTPS 入口和单 Worker 运行方式验证 —— ✅ 合并后 main `48a7264` 零付费运行时复验 PASS；FINAL GATE 隔离环境/Worker 单实例/HTTPS 基线再次 PASS；⚠️ 真实放行前仍需按新隔离端口/反向映射再次核对。
5. 新隔离库账本初始状态正确、Preflight 通过 —— ✅ 全新临时 SQLite 复验 PASS（043、账本 5 CNY 全零、Preflight exit 0、超预算阻断独立验证）。
6. 设备、APK 构建属性和样本 hash 再次核验 —— ✅ FINAL GATE 已重新核验并通过（HUAWEI NOH-AN00/Android 12；APK `51fa9df7...6922` 本地=设备；`AI_ALLOWED_HOST=127.0.0.1`/仅 HTTPS；`12min.mp4` 261,476,002 / `e4d8939f...6381812` 匹配）；真实放行前若设备/APK/样本变化需重新核验。
7. 原有所有者授权仍适用：最多一个新 job、一次完整分析、累计新增 CNY 5.00；未知不重试 —— ✅ 授权仍在，仍需最终确认。

8. 新增阻塞（G4-B FINAL GATE）：OSS 最小权限 FAIL（主账号 AccessKey，跨前缀/ACL 访问；Put/Delete NOT VERIFIED）——需专用 RAM 或所有者书面例外确认；一次性任务保护 NOT VERIFIED（无全局单 job 硬限制，换幂等键+新上传可创建第二任务）——需代码门禁或明确流程接受。

G4-C 真实缓存重排/业务验收额外条件：G4-B 真实分析完成并产生真实结果缓存；G4-B FINAL GATE 阻塞项处理并经 ChatGPT/所有者确认；所有者单独授权；不得在未获准前启动。

任何条件未满足，继续 BLOCKED，不得付费调用。**当前 FINAL GATE 结论为 FAIL / NOT READY，不建议进入真实分析。**

## 6. 历史与安全说明

- 不复用旧 `/tmp/p48-g3`、旧数据库、旧进程、旧端口或旧 guard。
- 不清空账本、不释放 unknown、不手工核销、不扩大 ¥5 上限、不创建第二个 job。
- 不修改生产 Web 数据库，不部署、不合并 main、不发布（除所有者明确授权外）。
- G4-B 真实执行与 G4-C 真实重排仍为 NOT TESTED / BLOCKED；不得标记 VERIFIED。
