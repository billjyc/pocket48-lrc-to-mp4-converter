# AI-INT G4-B FINAL GATE：最终付费执行前置门禁复核报告

日期：2026-12-19（CST）
关联：`billjyc/pocket48-lrc-to-mp4-converter`、`billjyc/pocket48-summarizer`、Issue #56、#50
证据目录：`docs/management/ai-int/evidence/G4B-final-gate/`

## 0. 结论摘要

**总体结论：FAIL（未满足全部付费执行前置条件；不建议现在进入真实分析）**

本阶段严格零付费：真实 ASR/LLM 调用 **0**、真实任务创建 **0**、上传 **0**、OSS 写入/删除 **0**、新增费用 **CNY 0.00**；未修改生产数据库/生产配置，未部署/合并/发布。

| 核验项 | 结论 | 说明 |
|---|---|---|
| A. 供应商计费依据 | **PASS**（文档依据；10-token 原文已找到） | input 2 元/百万、output 8 元/百万（北京 ≤256k）；reasoning 按 output 计费；`max_completion_tokens` 含思维链+回答，qwen3.7-plus 最大输出 131072；官方原文明确“最多可能存在 10 个 Token 的误差”，故单次可计费输出硬上界 = 请求值 + 10 |
| B. Backend 安全基线 | **PASS** | main 含 G4-C-R 合并 `48a7264`；migration 043 已应用；Preflight exit 0；Worker 单实例；HTTPS 可信代理限制有效；付费请求单次执行与无自动重投；账本发送前阻止超预算 |
| C. 隔离环境 | **PASS** | 全新 `/tmp/p48-g4b-paid-gate/isolated`（0700），env 0600、密钥字段为空，全新 DB migration 43、账本 5 CNY 全零、Preflight exit 0；API/Worker 同 `.env`/DB；生产 DB 未连接/未修改 |
| D. Android 与样本 | **PASS** | HUAWEI NOH-AN00 / Android 12 / API 31；aiInt `1.0-aiint`；安装 APK 与本地 APK SHA-256 一致；AI_ALLOWED_HOST=127.0.0.1 精确门禁；HTTPS 配置无明文、信任测试证书；12min.mp4 大小与 SHA-256 匹配 |
| E. OSS 权限 | **FAIL / NOT VERIFIED** | 当前凭据为阿里云**主账号 AccessKey**（非 RAM 用户）；可访问 `mobile/v1/audio/` 且同时可 HEAD `pocket48-summarizer/`、`pocket48-clips/`、桶根并读取 ACL/Info；不具备“最小权限/无多余 Web 数据访问”；Put/Delete 因禁止写入删除无法无破坏验证；所有者 2026-12-18 历史接受风险例外，不构成技术 PASS |
| 一次性任务保护（授权边界） | **NOT VERIFIED（存在技术缺口）** | 同一幂等键并发/重放与同上传二次绑定被阻止；但后端无全局“仅 1 个 job”硬限制（同 owner 活动任务上限 2，完成后无计数限制），更换幂等键+新上传仍可创建第二个任务；一次性限制依赖执行流程与监控，非代码强制 |

**是否满足付费执行前置条件：否（FAIL / NOT READY）。** 剩余阻塞项见 §10；**不建议现在进入真实分析**。

---

## 1. 实际 Git 基线

| 仓库/项 | 实际值 | 核验 |
|---|---|---|
| Backend main | `48a7264bfd7cdd5d396eafb8ddec5c043ff4840b`（PR #2 合并；树与审核头 `8617532` 完全一致） | ✅ 本地/远端一致，工作区干净 |
| Backend 合并后 CI | run `50331703392` **success**（722 passed in 93.85s，Python 3.12.16） | ✅ |
| Android main | `a90db260cc77446deb82336db4221d4c7d447f83`（PR #60 已合并） | ✅ tracked 干净；既存未跟踪 `data/` 未触碰 |
| 本报告分支 | `docs/ai-int-g4b-final-paid-gate`（基于 Android main `a90db260`） | 仅新增报告/证据/进度更新 |

证据：`evidence/G4B-final-gate/source-baseline.txt`、`ci-main.txt`。

## 2. 修改范围确认

- 本阶段**未修改 Backend 生产代码、Android 生产代码、导出链路、Registry、生产配置或生产数据库**。
- 仅生成零付费报告/证据与更新 `G4-progress.md`、`G4-report.md`；未合并 PR、未部署、未发布。
- 所有运行时检查均使用临时 SQLite/临时目录/独立测试端口；Mock OSS（Fake Store / `https://oss.invalid` 占位）与 Mock DashScope（`httpx.MockTransport`/Fake Adapter），未使用真实供应商凭据发送请求。
- OSS 权限检查按 §3E 要求执行**只读**探测（STS 身份、HEAD 不存在 key、List max 1、GetBucketAcl/GetBucketInfo）；未 Put/Delete/上传/改 ACL/RAM 策略；临时最小 OSS 探测秘密文件权限 0600 且探测后立即删除，未复制所有者完整 `.env`，未输出密钥/签名。

## 3. A. 供应商计费依据

完整原文摘录、链接、获取日期、适用模型与抓取指纹：`evidence/G4B-final-gate/vendor-billing-evidence.md`。获取日期 2026-12-19（CST），适用模型 `qwen3.7-plus`（阿里云百炼/Model Studio，华北2 北京）。

| 核验项 | 官方原文/事实 | 结论 |
|---|---|---|
| 输入 Token 单价 | `输入 2 每百万 tokens`（输入≤256k，北京） | **PASS** |
| 输出 Token 单价 | `输出 8 每百万 tokens`（输入≤256k，北京） | **PASS** |
| reasoning tokens 是否计费 | 深度思考页：“思考内容按输出 Token 计费…所有输出 Token（包括思考 Token 和回复 Token）均按思考模式的输出价格计费。” | **PASS** |
| completion tokens 实际计费定义 | 官方 `usage` 示例 `completion_tokens=360, completion_tokens_details.reasoning_tokens=286`；`completion_tokens` 含 reasoning tokens，按输出价计费 | **PASS** |
| 最大输出限制 | qwen3.7-plus 模型页：最大输出长度 `131072`（思考模式 `131072`）、最大思维链长度 `262144`、上下文 `1000000` | **PASS** |
| 请求参数强制硬上界 | OpenAI兼容-Chat 与 DashScope API 参考：`max_completion_tokens` 最大长度包含思维链和模型回答，超过时提前停止并返回 `finish_reason=length`；支持“千问 Plus：Qwen3.5-Plus 及之后”（含 qwen3.7-plus）；其他模型默认值与最大值为模型最大输出长度（131072） | **PASS** |
| 10-token 容差复核 | 两份官方 API 参考原文：**“实际输出 Token 数与设置的 max_completion_tokens 值之间最多可能存在 10 个 Token 的误差。”** 此前未找到原文的疑问已由官方来源证实 | **PASS（官方文档依据）** |

**硬上界结论**：对 `qwen3.7-plus` 设置 `max_completion_tokens = L` 时，按官方文档可证明的单次可计费输出上界为 **L + 10 tokens**，且 L 最大可设 131072。应用实际移动请求：
- summary：`max_completion_tokens=2048` → 单次可计费输出上界 **2058 tokens**；
- highlight：`max_completion_tokens=1536` → 单次可计费输出上界 **1546 tokens**；
- 请求均固定 `external_retry_attempts=1`，仅发送 `max_completion_tokens`（不发送 `max_tokens`）；
- 应用配置 `MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS=65536` 仅作为应用 ceiling，**不是**供应商硬上限；供应商硬上限为 131072，受请求参数 L 与官方 10-token 容差约束。

> 说明：该硬上界来自官方公开文档；本阶段严格零付费，未以真实调用实测供应商行为。

## 4. B. Backend 安全基线

基线固定于 Backend main `48a7264bfd7cdd5d396eafb8ddec5c043ff4840b`。

| 核验项 | 结果与证据 | 结论 |
|---|---|---|
| main 包含 G4-C-R 合并版本 | `48a7264` 为 PR #2 merge commit；`git diff --stat 8617532 48a7264` 为空；merge parents 为 `6321e42` + `8617532` | **PASS** |
| Migration 043 已应用 | `migrations/043_mobile_budget.sql` 存在；全新隔离库 `schema_migrations=43` 且含 043；账本表创建 | **PASS** |
| Preflight 正常 | 全新隔离库 `scripts/mobile-preflight.sh` exit 0，全计数 0；Preflight 测试 45 passed（`test_mobile_preflight_wal.py` 16 + `test_mobile_integration_profile.py` 29） | **PASS** |
| Worker 单实例 | `mobile/worker.py` 维护目录排他 `flock`；独立检查：第一实例 ready 成功、第二实例 exit 1（`Another MobileWorker instance is already running`）、首实例 SIGTERM exit 0 且 ready 移除；`test_mobile_worker_cli.py` + `test_worker.py` 14 passed | **PASS** |
| API 不启动 MobileWorker | API lifespan 已移除移动 Worker 启动；`test_proxy_https.py::test_api_lifespan_never_starts_mobile_worker` 通过；隔离 API health 200 且仅服务 HTTP | **PASS** |
| HTTPS 可信代理限制有效 | `cli.py` 传 `proxy_headers=False`；`TrustedProxyMiddleware` 仅白名单来源单值 `X-Forwarded-Proto` 生效，重复/多值忽略，默认空不信任；15 tests passed；隔离 API：明文 HTTP capabilities → 403 `https_required`，可信代理 `X-Forwarded-Proto: https` → 401 `authentication_required` | **PASS** |
| 移动端付费请求单次执行 | `highlights/scan.py` 固定 attempt=1/call_key、`summary.py` 固定 `:c1`；`test_paid_call_safety.py` 33 passed（连同 budget/recovery 65 passed）；Mock HTTP 断言每 call key 最多 1 次供应商请求 | **PASS** |
| 429、5xx、超时及 unknown 不自动重投 | 上述 Mock 覆盖 429/5xx/timeout/JSON/schema/语义/截断/usage 缺失/Worker 重启/Lease 过期/App 恢复/手动恢复；高光/总结 unknown 冻结且 `retry` 返回 409，不新增请求 | **PASS** |
| 账本阻止超预算请求 | `budget.py` 单次调用先原子预留且限额 5,000,000 micros；独立脚本：ASR 预留 3×1,440,000 成功，第 4 次 → `budget_exceeded`；单次 800,001 → `budget_exceeded`；既有 `test_mobile_budget.py` 覆盖 Mock 发送前拒绝与 guard fail-closed | **PASS** |
| 完整回归与 CI | 本地完整 `pytest -q`：**722 passed, 0 failed, 0 skipped, 2 warnings**（88.90s，exit 0）；GitHub Actions main CI run `50331703392` success（722 passed in 93.85s） | **PASS** |

源码证据：`evidence/G4B-final-gate/source-baseline.txt`；测试日志：`pytest.log`、`targeted-tests.log`、`worker-instance-check.log`、`budget-block-check.log`。

## 5. C. 隔离环境

- 全新临时目录：`/tmp/p48-g4b-paid-gate/isolated`，目录权限 `0700`；证据/日志保留在 `/tmp/p48-g4b-paid-gate/evidence/` 并归档到本文档证据目录。
- 隔离配置：`/tmp/p48-g4b-paid-gate/isolated/.env` 权限 `0600`，从 `deploy/mobile-integration.env.example` 的零密钥字段方案创建；**未复制所有者完整 `.env`**；四个敏感字段（`ALIYUN_ACCESS_KEY_ID`、`ALIYUN_ACCESS_KEY_SECRET`、`DASHSCOPE_API_KEY`、`LLM_API_KEY`）均为空。
- 隔离数据库：`/tmp/p48-g4b-paid-gate/isolated/data/mobile-paid-gate.sqlite3`（位于 0700 目录内），全新迁移 `schema_migrations=43` 且含 `043_mobile_budget.sql`。
- 初始预算账本（`budget.snapshot`）：

```json
{"id":1,"currency":"CNY","limit_micros":5000000,"spent_micros":0,
 "reserved_micros":0,"unknown_micros":0,"guard_state":"ok",
 "pricing_version":"cn-2026-12","calls":[],"available_micros":5000000}
```

- `mobile_jobs/mobile_uploads/mobile_budget_calls/mobile_stages/mobile_summary_nodes/mobile_highlight_calls` 均为 0；`mobile-preflight.sh` **exit 0**。
- API 与 Worker 使用同一隔离 `.env`/同一数据库路径（`Settings` 加载同一文件；`create_mobile_service` 共用路径；隔离 API 启动 health 200，HTTP capabilities 403、可信代理 HTTPS capabilities 401）；隔离环境无 OSS 凭据时 Worker 启动 fail-closed（exit 1、无 ready），不会发起真实供应商调用。
- 未连接/未修改生产 Web 数据库：SHA-256 前后均为 `240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c`，mtime `Dec 18 21:07:18 2026` 未变。
- 凭据边界：所有者 `.env` 权限 `0600`；OSS 只读探测所需最小凭据写入临时 `0600` 文件 `/tmp/p48-g4b-paid-gate/.oss-probe-secret.env`，探测结束立即删除；未复制完整 `.env`，证据/日志无密钥/签名。

结论：**PASS**（证据 `isolated-environment.log`）。

## 6. D. Android 与样本

| 核验项 | 实际值 | 期望/授权基线 | 结论 |
|---|---|---|---|
| 设备型号 | HUAWEI NOH-AN00 | NOH-AN00 | **PASS** |
| Android 版本 | Android 12 / API 31 / `NOH-AN00 4.2.0.196(C00E182R6P6)` | 原授权预期 | **PASS** |
| 已安装包 | `com.pockt48.lrc_to_cc_video.aiint`，versionName `1.0-aiint`，versionCode 1，安装/更新 `2026-12-18 20:34:41` | aiInt 构建 | **PASS** |
| 本地 APK SHA-256 | `51fa9df75e9a5178c7e018ed012ed19accd33c3332b8ae9fa6f92be66e986922`（`app/build/outputs/apk/aiInt/app-aiInt.apk`） | 期望一致 | **PASS** |
| 安装 APK 与本地构建产物一致性 | 设备 `base.apk` SHA-256 同为 `51fa9df7...6922` | 逐字节一致 | **PASS** |
| 生产代码相对 G4-B 基线变更 | `git diff e702fc5..a90db260 -- app build.gradle.kts settings.gradle.kts gradle` 为 0 行 | 未改 Android 生产代码 | **PASS** |
| AI_ALLOWED_HOST 与 HTTPS 配置 | `app/build.gradle.kts` 仅 aiInt 从 `-PaiIntServerHost` 注入 `BuildConfig.AI_ALLOWED_HOST`，正则 `[A-Za-z0-9.-]*` 排除通配符；同 SHA APK 的既建档记载 `-PaiIntServerHost=127.0.0.1`；`GatedAiMobileApi` 精确匹配 host（忽略大小写），否则返回 CapabilityDisabled；APK 含 `AI_ALLOWED_HOST` 与 `127.0.0.1`；`network_security_config` `cleartextTrafficPermitted=false` 且仅附加 `@raw/ai_int_local_cert`；APK 内置证书与 `/tmp/p48-g4/tls/cert.pem` SHA-256 同为 `8191b4b7...36e39` | 精确主机、仅 HTTPS、不放开明文 | **PASS** |
| 12min.mp4 大小 | 261,476,002 bytes | 261,476,002 bytes | **PASS** |
| 12min.mp4 SHA-256 | `e4d8939f402772275cdc7adfd0d12e2e15a8486ae919ac30797d06c1e6381812` | 同授权值 | **PASS** |
| adb reverse | 当前 `tcp:18770 tcp:18770` | 执行前需配置为本次隔离 HTTPS 端口 | 备注（非失败） |

结论：**PASS**（设备、APK 与样本均与原授权预期一致；证据 `device-sample.txt`）。

## 7. E. OSS 权限

只读探测脚本：`tools/ai-int/g4_oss_scope_probe.py`；仅执行只读调用（STS GetCallerIdentity、HEAD 随机不存在 key、ListObjectsV2 mobile 前缀 `max_keys=1`、GetBucketAcl、GetBucketInfo）；**未上传、未删除、未修改 ACL/RAM 策略、未读取/下载对象内容**。

| 核验项 | 实际结果 | 结论 |
|---|---|---|
| Bucket 名称及地域 | `pocket48-billjyc`；配置端点 `https://oss-cn-beijing.aliyuncs.com`（cn-beijing 地域；GetBucketInfo 只读查询允许 200） | 已确认 |
| RAM 身份 | `identity_type=Account`、`is_root_account=true`、`is_ram_user=false`（阿里云主账号 AccessKey，不是 RAM 用户） | **FAIL** |
| `mobile/v1/audio/` 前缀权限 | HEAD 随机 key → `allowed(404-no-such-key)`；ListObjectsV2 mobile 前缀 → `allowed(200)` | Get/List 允许 |
| Put / Get / Delete 权限 | Get 通过 HEAD 404 证明允许；**Put/Delete 无法在不写入/删除的前提下探测**（禁止上传/删除）；主账号身份下无 RAM 策略文档可核对 | **NOT VERIFIED** |
| 不具备不必要的 Web 数据访问权限 | HEAD `pocket48-summarizer/`、`pocket48-clips/`、桶根均 `allowed(404)`；GetBucketAcl/GetBucketInfo 均 `allowed(200)`；可触及非移动前缀与 Bucket 管理读接口 | **FAIL** |

- 历史所有者决定（2026-12-18）：已接受继续使用现有阿里云主账号 AccessKey 的安全例外，不创建 RAM 用户或变更 Bucket/IAM/ACL；该例外**不构成技术门禁 PASS**。
- E 总体：**FAIL / NOT VERIFIED**（最小权限未满足；Put/Delete 未被无破坏验证）。证据：`oss-probe.json`、`oss-config-and-probe-notes.txt`。

## 8. 一次性任务保护证明（固定授权边界）

| 保护机制 | 实际证据 | 结果 |
|---|---|---|
| 同一 Idempotency-Key 重放/并发 | `mobile/repository.py::action` 按 `(owner, operation, key)` 持久化 `request_digest/resource_id`；同键同请求返回原资源，同键不同 payload → 409 `idempotency_conflict`；`test_mobile.py::test_concurrent_submit_cancel_admin`：20 个并发同键创建均 202 且 `job_id` 同一；Mock 测试通过 | **PASS** |
| 同一上传复用 | `MobileRepository.create` 将 upload 置 `bound`，再次创建同 upload → 409 `upload_bound` | **PASS** |
| 预算累计硬限制 | 全局账本 5,000,000 micros，所有 ASR/LLM 调用共享；超限前拒绝；无法通过换 job/幂等键扩大 5 元额度 | **PASS（金额）** |
| 全局“仅 1 个 job”硬限制 | `repository.py::check_queue` 仅限制 `total >= 10 or own_active >= 2`；不存在按所有者/实例的“总 job 数 ≤1”限制，任务完成后活动计数归零；既有 Mock 测试 `test_definite_asr_refusal_fails_job_and_next_queued_job_runs` 显示同 owner 用不同幂等键创建了两个 queued job | **NOT VERIFIED / 技术缺口** |

**结论**：同一幂等键重复与同上传二次绑定被阻止；但**更换 Idempotency-Key + 使用新上传仍可在 API 层创建第二个任务**（同 owner 活动上限为 2），因此“不得通过更换幂等键绕过一次性限制”在纯后端代码层面**不能证明**。一次性任务限制目前依赖执行方严格流程控制（最多一次 CreateJob）、隔离实例独占与执行前后 job 计数/preflight 核对；若要求代码强制一次性，需在后续变更中新增单任务硬门禁或受控执行监督，并重新审核。本阶段零付费未创建任何真实任务。

## 9. 预算上界证明

1. **供应商单价与口径**（官方文档，§3）：输入 2 元/百万 tokens、输出 8 元/百万 tokens（北京 ≤256k）；reasoning tokens 按输出 Token 计费且计入 `completion_tokens`。
2. **单次 ASR 预留上界**：协议最大音频时长 `MAX_MS=18,000,000 ms`（5 小时）× `0.00008 元/秒` = **1,440,000 micros（CNY 1.44）**；ASR 提交单次化，不自动重投。
3. **单次 LLM 硬上界**：
   - 请求参数限制输出长度且官方 10-token 容差：输出上界 = `max_completion_tokens + 10`（summary 2058 / highlight 1546 tokens），输出单价 8 元/百万 tokens；
   - 输入预留 = `(系统+用户 prompt UTF-8 字节数 + 8192 固定开销) × 2 元/百万 tokens`（每 token 2 micros）；
   - 预算报价强制 `llm_token_limit_field=="max_completion_tokens"` 且 `external_retry_attempts==1`，否则 `budget_call_unbounded` 拒绝；报价与官方口径一致。
4. **账本失效保护**：每次发送前在同一 SQLite 事务原子预留；`spent + reserved + unknown + cost > limit` 即 `budget_exceeded` 拒绝发送；`guard_state != ok` 或账本不一致 fail closed；`actual > reserved` 将 guard 置 `fail_closed`。独立临时库验证：3 次 1,440,000 micros 预留后第 4 次及单次 800,001 micros 均被 `budget_exceeded` 拒绝；账本保持 `limit=5,000,000, reserved=4,320,000, spent=0, unknown=0, guard=ok`。Mock 测试同时证明 ASR/LLM 超预算在 HTTP 发送前被拒绝。
5. **结论**：账本可证明新增累计供应商费用不可超过 **CNY 5.00**；单次调用输出侧具备官方文档支持的强制参数上界（请求值 + 10 token 容差）。该结论为文档+Mock/独立账本验证，未经真实付费调用实测。

## 10. 剩余阻塞项与风险

1. **OSS 最小权限 FAIL（阻塞/需所有者确认例外）**：当前使用主账号 AccessKey（非 RAM），可访问非移动前缀与 Bucket ACL/Info；Put/Delete 无法无破坏验证。原授权记录所有者 2026-12-18 接受该风险例外；若要求技术门禁全部 PASS，需切换为仅 `mobile/v1/audio/*` 的专用 RAM 用户并复核，否则必须由所有者/审核方显式重申接受该例外。
2. **一次性任务缺少全局硬限制（阻塞/需流程接受或代码门禁）**：不同幂等键 + 新上传仍可创建第二个任务（同 owner 活动上限 2）；“更换幂等键不能绕过”未被代码强制。需后续增加单任务硬门禁，或由所有者/ChatGPT 明确接受“执行方流程+监控+前后计数核对”的控制方式。
3. **非阻塞说明**：
   - 供应商 10-token 容差与硬上界基于 2026-12-19 官方文档原文，未做真实付费调用实测；若供应商实际行为偏离文档，账本 `actual > reserved` 将 fail closed 拒绝后续调用；
   - adb reverse 当前映射为 `tcp:18770`，真实执行前需按新隔离 HTTPS 端口重新配置并验证；
   - 本报告仅覆盖零付费前置检查，**不代表真机或生产 VERIFIED**；G4-B 真实结果质量与费用账单尚未产生。

## 11. 实际新增费用证明

- 真实 ASR 提交：**0**；真实 LLM（总结/高光）调用：**0**；真实任务（CreateJob）：**0**；上传/OSS PUT/DELETE：**0**。
- OSS 仅执行只读探测调用（STS 身份、HEAD 不存在对象、List max 1、GetBucketAcl/Info），不产生对象费用；无供应商模型请求。
- 隔离账本：`spent=0, reserved=0, unknown=0, calls=[]`；隔离库业务表全 0。
- 生产 Web 数据库：前后 SHA-256 一致（`240e43d9...9e2c`），mtime 不变。
- **实际新增费用：CNY 0.00**。
- 未修改授权金额/范围，未触发 G4-B 真实分析授权。

## 12. 是否建议进入真实分析

**不建议现在进入真实分析（FAIL / NOT READY）。**

- 供应商计费依据（含 10-token 容差）、Backend 安全基线、隔离环境、Android/样本均已 PASS；
- 但 **OSS 最小权限 FAIL**（主账号 AccessKey，含不必要 Web 数据访问；Put/Delete NOT VERIFIED）与 **一次性任务保护技术缺口 NOT VERIFIED** 仍存在；
- 需先由 ChatGPT 审核本报告与证据、所有者明确决定上述两项：要么完成整改（专用 RAM 限定 `mobile/v1/audio/*`、后端单任务硬门禁）并重新复验，要么明确以书面风险/流程控制接受剩余项；
- 即使确认接受，执行前仍需按新的隔离环境/端口/反向映射重新做一次零付费门禁并核对 job 计数器=0；本阶段不启动、不触发真实分析。

## 13. 证据清单（`docs/management/ai-int/evidence/G4B-final-gate/`）

- `vendor-billing-evidence.md`：官方计费/模型上限/10-token 容差原文、链接、获取日期、适用模型、抓取指纹
- `source-baseline.txt`：Backend main 与源码安全基线摘录
- `pytest.log`、`targeted-tests.log`、`one-time-protection-tests.log`：完整与定向 Mock 测试真实输出与计数
- `isolated-environment.log`：全新隔离目录/配置/数据库/账本/Preflight/API/Worker 检查输出
- `worker-instance-check.log`：Worker 单实例/ready/SIGTERM 独立检查输出
- `budget-block-check.log`：独立账本超预算阻断输出
- `device-sample.txt`：设备、APK、证书、样本大小与 SHA-256 证据
- `oss-probe.json`、`oss-config-and-probe-notes.txt`：只读 OSS 权限探测与最小权限结论
- `ci-main.txt`：合并后 Backend main CI 结果

## 14. 停止声明

本阶段严格零付费，除只读 OSS 身份/权限探测外未发起任何外部供应商调用；未创建真实任务、未上传、未删除 OSS 对象、未修改 ACL/RAM、未修改生产 DB/配置、未部署/合并/发布。已创建报告并提交独立文档 PR；**本阶段完成后立即停止，不自动启动真实分析**，等待 ChatGPT 审核与所有者确认。
