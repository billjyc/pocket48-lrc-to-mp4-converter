# 幕刻 AI-INT：AI-01 / AI-02 真实服务联合验收报告（Phase 1 零费用准备）

日期：2026-12-20（CST）
总任务：[Issue #46](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/46)（关联 #25 / #26 / #42 / #44 / #50 / #51）
Android 基线：`main` @ `25845d4739c7d089d412d01ded59eec38ff8dcfb`
Backend 基线：`main` @ `384239586d8d16b1a26d5c1121b85fb704fdb715`（Merge PR #6）
设备：HUAWEI NOH-AN00 / Android 12 / API 31
证据目录：[evidence/ai-int-zero-cost-prep](evidence/ai-int-zero-cost-prep/)

## 0. 结论摘要

**本轮只完成第一阶段零费用准备，未获得本次真实服务执行授权；零费用门禁未通过，真实链路执行停止。**

| 维度 | 结论 | 说明 |
|---|---|---|
| 零费用准备门禁 | **FAIL（NO-GO）** | 触发“历史费用尚未核对”与“本次未获得所有者明确执行授权”等停止条件 |
| Mock 测试 | **PASS** | Backend 全量 pytest 765 passed / 4 skipped；Android 同 SHA CI success + 787 JVM passed |
| 真实 OSS 上传 | **NOT TESTED** | 本轮未执行；仅审计配置与历史 R3 证据 |
| 真实 ASR | **NOT TESTED** | 本轮未执行；未消耗模型费用 |
| 真实 LLM | **NOT TESTED** | 本轮未执行；未消耗模型费用 |
| 真实设备端到端 | **NOT TESTED** | 本轮未执行真实登录/上传/分析；设备当前为旧 aiInt 包且无本次代理 |
| 实际费用（本轮） | **CNY 0.000000** | 未发送任何真实付费请求 |
| 总体验收 | **BLOCKED** | 等待所有者先处理历史费用/数据库对账，并对本次执行计划单独批准 |

## 1. 执行前审计

### 1.1 仓库、PR 与 CI

| 项 | 结果 |
|---|---|
| Android 最新 main SHA | `25845d4739c7d089d412d01ded59eec38ff8dcfb`；CI run `50557888268` **success** |
| Backend 最新 main SHA | `384239586d8d16b1a26d5c1121b85fb704fdb715`；CI run `50494116205` **success** |
| Backend PR #6 | **MERGED**（2026-12-19T13:38:44Z，head `3d2666b8573a419f2d4d82cacb767227ef3ca31d`）；本地 checkout 该已合并 commit，工作区干净，与 origin/main 树内容一致 |
| 未合并 PR | Backend 无；Android 仅 #113（AI-03 验收测试/文档）与 #114（AI-02 验收测试/文档），不涉及 AI-INT 生产代码 |
| 关联 Issue | #46 OPEN；#25/#42/#44/#50/#51 CLOSED；#26 OPEN；#46 最新评论 2026-12-19T13:42:11Z（**无本次执行的新授权**） |
| 本地工作区 | Android/Backend 均无未提交业务改动；本轮未修改生产代码、生产 `.env`、生产数据库或 OSS |

### 1.2 本轮零费用自动化验证

- Backend（`env -i` 隔离环境，当前 main 树）：`765 passed, 4 skipped, 2 warnings in 136.98s`（含 Worker 启动/停止、SIGTERM/重启、预算 fail-closed、UNKNOWN 冻结、一次性门禁、OSS 安全删除等 Mock 测试）。日志见 [backend-pytest.log](evidence/ai-int-zero-cost-prep/backend-pytest.log)。
- Android：main CI success；同 SHA 上本会话已执行全量 JVM `787 passed / 0 failed / 0 skipped`（见 AI-02 验收报告）。
- R3 隔离库只读预检：六项未完成计数全 0，`exit=0`，见 [preflight-r3.txt](evidence/ai-int-zero-cost-prep/preflight-r3.txt)。

## 2. 零费用检查报告（10 项）

| # | 检查项 | 结果 | 证据与说明 |
|---|---|---|---|
| 1 | Android / Backend 最新 main SHA | PASS | Android `25845d4`；Backend `3842395`；本地树一致、工作区干净 |
| 2 | 相关 PR 是否全部合并 | PASS | Backend PR #6 已合并；Android 无未合并 AI-INT 生产 PR（#113/#114 为验收测试/文档） |
| 3 | CI 是否通过 | PASS | Android CI `50557888268` success；Backend CI `50494116205` success |
| 4 | 当前账号授权状态 | **FAIL / BLOCKED** | ① 所有者对**本次**真实调用未给出明确批准（Issue #46 最新评论仍是上一轮记录，且本任务要求单独批准）；② R3 隔离账号 `g4r3` 仅存在于 R3 隔离库及其 0600 凭据文件 `/tmp/p48-g4b-r3/device-login.txt`（未读取/未输出）；R3 ONEJOB 已 `consumed`，不可复用。现有 AccessKey/历史授权均不能解释为本次执行许可 |
| 5 | OSS 配置是否正确 | PASS WITH NOTES | R3 配置：endpoint `oss-cn-beijing.aliyuncs.com`、bucket `pocket48-billjyc`、region `cn-beijing`、`MOBILE_OSS_VERIFIED=true`；代码固定前缀 `mobile/v1/audio/`，R3 仅写入并已删除 1 个对象。目标 Bucket/前缀明确；但为共用 Bucket，非独立私有 Bucket，**不构成技术最小权限通过**（#50 已由所有者接受风险）。本轮未做真实 OSS 联网审计 |
| 6 | ASR / LLM 配置是否正确 | PASS WITH NOTES | R3 配置 `DASHSCOPE_ASR_MODEL=paraformer-v2`（与 main 强制校验一致）、`LLM_MODEL=qwen3.7-plus`、总结/高光单次 `max_output_tokens=8192`、`external_retry_attempts=1`、`MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false`；单价 ASR 0.00008 元/秒、LLM 输入 2 / 输出 8 元每百万 token；`MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS=65536`，8192+10 容差低于上限。密钥键在 R3 `.env` 与本地 `.env` 中均存在（值未输出），但未联网验证有效性。备注：`deploy/app.env.example` 仍示例 `fun-asr`，真实执行不得照搬示例配置 |
| 7 | Worker 是否可以正常启动 | PASS（Mock/历史证据）/ 实进程 NOT TESTED | 当前无运行中的 API/Worker、无 18790/18791 监听；当前 main 全量 pytest 含 `test_mobile.py::test_background_worker_starts_and_stops`、重启/冻结恢复等通过；R3 日志证明隔离 Worker 曾正常启动并完成清理。本轮不启动真实凭据进程，待授权后在新隔离环境启动并验证 ready 文件 |
| 8 | 数据库和任务状态是否一致 | **FAIL / STOP** | 隔离库 R3/R2/Run：`quick_check=ok`、迁移 44、无在途/UNKNOWN、账本 `reserved=0/unknown=0/guard_state=ok`、上传 `deleted`、ONEJOB 已消费绑定任务，一致。**但生产 Web 数据库 `data/pocket48.sqlite3`**：`quick_check=ok`、SHA-256 `6c612aec...` 未变；含 1 条 2026-12-18 20:37 completed 历史移动任务（`job_9d2471...`，上传 deleted），无预算账本行、`mobile_budget_calls=0`，且 `mobile_g4b_authorization` 仍为 `available`；迁移清单有 45 条，比当前 main 多出 `029_asr_provider.sql`。该库不属于干净的隔离执行基线，需所有者确认来源与处置（本轮未修改） |
| 9 | 是否存在未结算或 UNKNOWN 任务 | **FAIL / BLOCKED（历史核对未闭环）** | 所有已检查库中无 `calling/unknown` 状态行，隔离账本 unknown=0；但 G3 报告明确“总结调用缺少 usage、实际金额未从阿里云账单核实”，G4-B/R2/R3 的 BSS 最终账单均 pending，且生产 Web 库存在未入账的历史移动任务 → 无法证明历史任务与费用已全部清算 |
| 10 | 预算限制是否有效 | PASS（门禁实现与 R3 状态） | 代码硬限制 `MOBILE_BUDGET_CNY<=5`；每次付费调用在同一事务预留保守上限，UNKNOWN 冻结不自动释放，guard 异常 fail-closed；R3 账本 `limit=5,000,000 / spent=175,221 / reserved=0 / unknown=0 / guard=ok / pricing=cn-2026-12`，预检一致。新执行需新建独立账本并由所有者批准上限，不复用已消费门禁 |

完整证据：[01-baseline-and-ci.txt](evidence/ai-int-zero-cost-prep/01-baseline-and-ci.txt)、[02-config-audit-redacted.txt](evidence/ai-int-zero-cost-prep/02-config-audit-redacted.txt)、[03-db-audit-summary.txt](evidence/ai-int-zero-cost-prep/03-db-audit-summary.txt)、[04-device-and-billing-check.txt](evidence/ai-int-zero-cost-prep/04-device-and-billing-check.txt)。

## 3. 停止条件评估

| 停止条件 | 是否触发 | 说明 |
|---|---|---|
| 旧任务结果未知 | **未通过（无法确认已清零）** | 隔离库无 UNKNOWN 行；但 G3 缺少总结 usage/诊断任务历史未完整清算，生产 Web 库历史移动任务未入账，不能判定历史结果与费用已全部明确 |
| 历史费用尚未核对 | **是（触发）** | G3 未核对账单；G4-B / R2 / R3 的阿里云 BSS 最终账单 pending；隔离账本仅按 usage 与单价估算合计 CNY 0.433539；生产 Web 库历史移动任务无账本 |
| 供应商密钥无法确认 | **待所有者确认** | 配置键存在（值未输出），未联网验证可用性；历史 AccessKey 存在不等同本次许可 |
| OSS 目标 Bucket 或对象前缀不明确 | 否（目标明确） | bucket `pocket48-billjyc` + 代码固定前缀 `mobile/v1/audio/`；#50 风险已接受但非技术最小权限 |
| 预算门禁未生效 | 否（实现有效） | 代码/R3 账本/预检均有效；新账本尚未创建，需批准后才创建 |
| 真实服务执行未得到所有者本次明确授权 | **是（触发）** | Issue #46 无本次新批准；本任务要求 Phase 1 后单独批准执行计划 |

**门禁结论：NO-GO / BLOCKED。未进入第三、四、五阶段，未发起任何真实 ASR、LLM 或 OSS 请求。**

## 4. 历史费用与数据库核对摘要

- R3 隔离库：completed，7 笔调用全部 `settled`（ASR 1 / summary 4 / highlight 2），`spent=175,221 micros`（CNY 0.175221），`reserved=0`，`unknown=0`，`guard_state=ok`；上传 1 个对象已 `deleted`，preflight 六项计数全 0。
- R2 隔离库：partial_failed，spent=154,017 micros，reserved=0，unknown=0，ONEJOB consumed。
- G4-B 首跑隔离库：partial_failed，spent=104,301 micros，reserved=0，unknown=0，ONEJOB consumed。
- 已知隔离账本合计：**CNY 0.433539**（433,539 micros），**均未与阿里云 BSS 最终账单核对**。
- G3 报告：总结调用未记录 usage，实际金额未核实，需所有者核对 2026-12-18 14:20–15:05 账单。
- 生产 Web 数据库：历史移动任务 completed（2026-12-18 20:37），4 summary + 2 highlight 有 usage 字段，但 `mobile_budget` 无行、`mobile_budget_calls=0`；一次性门禁仍 `available`；迁移比 main 多 `029_asr_provider.sql`。主库 SHA-256 审计前后一致 `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d`，未修改业务数据。

## 5. 第二阶段执行计划（等待所有者单独批准，尚未执行）

> 以下为拟议计划；在所有者针对**本次**执行给出明确批准前，不创建付费任务、不调用真实服务。

### 5.1 隔离环境与账号

- 新建独立隔离目录（建议 `/tmp/p48-ai-int-<YYYYMMDD-HHMM>`，0700），独立 `.env`（0600）、独立 DB（从当前 Backend main 44 个正式迁移初始化）、独立日志/证据与 TLS 证书；**不复用 R3 已消费的 ONEJOB 或账本**，不触碰生产 Web DB / 生产 `.env` / 历史隔离库。
- 测试账号：新隔离账号（建议 `aiint01`，仅存在于新隔离 DB）；密码随机生成并只存 0700/0600 文件，不写入报告/证据。
- 账号授权状态：需所有者在确认历史费用/数据库问题后，对本次任务给出明确批准，并确认新隔离库 `mobile_g4b_authorization=available`（一次性、不可重置）。

### 5.2 测试视频与音频

- 视频来源：设备已存在的所有者测试样本 `/sdcard/DCIM/Camera/12min.mp4`（本轮核验：`261,476,002 bytes`，SHA-256 `e4d8939f402772275cdc7adfd0d12e2e15a8486ae919ac30797d06c1e6381812`）；不上传视频原片，仅本地提取音频。
- 预期音频参数（沿用 R3 声明并将在执行前重新计算核验）：`m4a / AAC / 44100 Hz / 2 ch / duration_ms=732,334 / size_bytes≈5,256,348`；实际提取 SHA-256 在执行时记录并与服务端核验字节数比对。
- 如所有者希望进一步降低费用，可在批准前指定已授权的 60–120 秒样本替代 `12min.mp4` 并同步调整本计划；当前设备仅核验了上述 `12min.mp4`。

### 5.3 外部服务与数据流

| 项 | 计划配置 |
|---|---|
| OSS | Bucket `pocket48-billjyc`，endpoint `oss-cn-beijing.aliyuncs.com`，region `cn-beijing`，对象前缀 `mobile/v1/audio/<yyyyMMdd>/<32hex>`；客户端经预签名 URL 单次 PUT 直传，服务端核验大小/哈希；仅 Worker 清理本任务对象；不进行桶级操作。沿用 #50 已接受风险的共用 Bucket，不宣称最小权限 |
| ASR | DashScope `paraformer-v2`；每任务 1 次提交、仅轮询同一 remote task，不自动重提；预期付费请求 1 次 |
| LLM | DashScope OpenAI 兼容 `qwen3.7-plus`；总结 L0 3 块 + L1 归并 1 次（合计 ≤4 次），高光 ≤2 个分块各 1 次；单次 `max_output_tokens=8192`、`max_completion_tokens`、`external_retry_attempts=1`、不自动重试/不自动重新推荐（`MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false`）；预期付费请求 ≤6 次 |
| 调用上限 | 总计 ≤7 次真实付费 HTTP（1 ASR + ≤6 LLM），无批量重跑、无重复验证同一结果 |
| 费用上限 | 申请预算账本上限 **CNY 5.00**（5,000,000 micros，与历史硬上限一致，不扩大）；按 R3 实际估算本次约 CNY 0.175，单任务保守预留峰值参考 R3 为 1,986,064 micros（CNY 1.986064），硬门禁在 5.00 处 fail-closed；所有实际费用以账本 usage 核算，并请求所有者协助核对阿里云 BSS 账单（未核对前不写作 0 元） |

### 5.4 执行步骤（获批后）

1. **前置复检**：确认所有者批准记录；新建隔离环境并运行 preflight（全零）；构建/安装当前 Android main `25845d4` 的 aiInt 包（临时写入本机 TLS 测试证书，构建后逐字节还原仓库证书），配置本地 HTTPS 代理与 `adb reverse`。
2. **第三阶段 AI-01 上传验收**：登录、capabilities、本地提取音频、校验、预签名上传、complete、创建任务、保存任务身份、重启恢复；核对无重复上传、无重复创建、无跨账号、无签名 URL 泄露（日志脱敏）、音频字节一致、无“上传成功但任务未创建”。
3. **第四阶段 AI-02 分析验收**：核对 ASR 完整性与时间戳、LLM 总结/章节/高光结果与证据、结果版本持久化、Android 展示、零候选合法性；仅做单样本定性评价，不宣称 Precision/Recall/F1。
4. **第五阶段联合恢复**：上传完成后退出、创建响应丢失/未知、分析中断网、Worker 重启、冷启动、账号切换、重复获取、重复打开、缓存恢复与版本更新；确认 UNKNOWN 不自动重投、不重复计费、不跨账号、不覆盖新版本。
5. **结果与费用核对**：记录供应商请求 ID、任务 ID、音频 SHA-256、ASR/LLM 状态、usage token、重试次数、账本明细与账单；结束后运行 preflight 与清理后只读 OSS 审计。

### 5.5 失败处理与清理策略

- 任何付费调用前必须先在预算账本完成保守预留；UNKNOWN 结果保留 `unknown/reserved` 冻结，不自动重投、不释放为已结算，人工停止并上报。
- 任一未授权调用迹象、预算触发 fail-closed、日志出现密钥/签名、或超出 ≤7 次/¥5.00 上限：立即停止 API/Worker/代理，保存只读证据，不自行扩大上限或重试。
- 上传对象仅由隔离 Worker 在授权窗口结束后清理本任务对象；清理后只读审计确认 `objects_present_for_db_rows=0 / listed_under_prefix=0 / unknown_to_db=0`；不删除生产对象、不做桶级清理。
- 结束后停止隔离 API/Worker、停止本地代理、移除 `adb reverse`、恢复临时替换的证书资源；保留隔离 DB/日志/证据与脱敏报告；不自动部署、不合并 PR、不改生产数据库。

### 5.6 需要所有者明确确认的事项（缺一不可）

1. 核对历史账单：G3、G4-B、G4-B-R2、G4-B-R3 的阿里云 BSS 最终账单及生产 Web 库历史移动任务未入账费用；确认无未清算费用或给出处置结论。
2. 确认生产 Web 库历史差异（额外迁移 `029_asr_provider.sql`、历史 completed 移动任务、`available` 一次性门禁）的处置方式；本项目只读审计，不修改。
3. 确认 R3 所用供应商密钥当前仍有效且授权用于本次真实调用（仅确认存在不足）。
4. 确认允许继续使用共用 Bucket `pocket48-billjyc` 与 `mobile/v1/audio/` 前缀（#50 接受风险，非最小权限）。
5. 明确批准本次执行计划：新隔离环境/账号、样本 `12min.mp4`（或指定的更短授权样本）、≤7 次付费调用、预算上限 CNY 5.00、一次性门禁策略与上述清理策略；请在 Issue #46 或本 PR 中以评论书面批准。
6. 确认本次执行后如何获取/核对阿里云 BSS 账单（若需要本机查询，请提供只读账单查看方式；本任务不自行扩大权限）。

## 6. 本轮变更与交付物

- 本报告：`docs/management/ai-int/AI-INT-real-service-joint-acceptance.md`
- 零费用证据：[evidence/ai-int-zero-cost-prep/](evidence/ai-int-zero-cost-prep/)（基线/CI、脱敏配置、数据库汇总、设备与账单核对、Backend 全量测试日志、R3 preflight 输出）
- 生产代码变更：**无**；Backend 仓库变更：**无**；生产数据库/OSS/`.env`：**未修改**
- 分支：`codex/ai-int-zero-cost-prep`；PR 等待项目负责人审核。

## 7. 最终结论分项

| 测试维度 | 结论 | 说明 |
|---|---|---|
| Mock 测试 | PASS | Backend 765 passed / 4 skipped；Android 同 SHA CI success + 787 JVM |
| 真实 OSS 上传 | NOT TESTED | 本轮未执行；无授权/零费用门禁未通过 |
| 真实 ASR | NOT TESTED | 本轮未执行；实际费用 0 |
| 真实 LLM | NOT TESTED | 本轮未执行；实际费用 0 |
| 真实设备端到端 | NOT TESTED | 本轮未执行；设备旧 aiInt 包，未建本次代理 |
| 实际费用 | CNY 0.000000 | 本轮零费用；历史隔离账本待 BSS 核对，生产库历史任务未入账 |
| 总体验收 | **BLOCKED** | 历史费用尚未核对 + 本次未获明确执行授权；等待所有者确认后再进入第二阶段 |

## 8. 2026-12-20 BSS 历史费用对账更新

- 已使用所有者本机受保护 `.env` 凭据在内存中签名，只读查询阿里云 BSS OpenAPI；明细与对账过程见 [bss-reconciliation-20261220.md](evidence/bss-reconciliation-20261220.md)。
- 2026-12-18 百炼折后 **CNY 0.3180384** + OSS 0.0053144018：与 G3、旧 G4、生产 Web 库历史移动任务 `job_9d247133059ae34d18956eed1ea1a618`（prompt 7,761 / completion 12,304，恰好匹配 BSS 明细）逐项闭合。
- 2026-12-19 百炼折后 **CNY 0.3554880** + OSS 0.007458384：与 G4-B `job_f427485c...`、R2、R3 合计 prompt 19,664 / completion 27,304 tokens 及三次 ASR 明细完全一致；实际账单低于三次隔离账本合计 CNY 0.433539（8 折与 ASR 计费时长口径差异），无超支/无未识别调用。
- 2026-12-20 百炼无调用（0 元）。三日合计实际出账约 **CNY 0.6863467908**（sfm 0.6735264 + OSS 0.0128203908）。
- 仍待确认：G3 空 `file_urls` 诊断请求无 task ID（BSS 无额外可识别计费）；生产 Web 库迁移差异 `029_asr_provider.sql` 与一次性门禁 `available` 的处置；**本次新的真实付费执行仍需所有者按 §5.6 单独书面批准**，本报告不因对账完成自动放行。
