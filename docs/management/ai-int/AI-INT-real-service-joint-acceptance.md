# 幕刻 AI-INT：AI-01 / AI-02 真实服务联合验收报告

日期：2026-12-20（CST）

> **2026-12-20 更新：** 历史费用已完成 BSS 只读对账，所有者已批准 §5.6 执行计划（含共用 Bucket `pocket48-billjyc` 与 `mobile/v1/audio/` 前缀风险）。第二阶段真实联合验收已执行完成，最终结果与证据见 **§9–§16**；§0–§8 保留为 Phase 1 零费用准备与历史对账记录。最终结论：**PASS WITH NOTES**（详见 §9 与 §16）。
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

## 9. 第二阶段真实执行结果（2026-12-20）

### 9.1 审批与基线

- **所有者批准记录（Issue #46，2026-12-20）**：
  - 确认历史费用已完成 BSS 对账；
  - 确认生产 Web 库历史差异仅只读审计、本次使用全新隔离库，不修改生产库；
  - 确认现有供应商密钥有效且授权用于本次真实调用；
  - 确认继续接受共用 Bucket `pocket48-billjyc` 与固定前缀 `mobile/v1/audio/` 风险；
  - 明确批准本次最小执行计划（全新隔离环境/账号/预算账本、样本 `12min.mp4`、单任务、≤7 次付费调用、预算上限 CNY 5.00、一次性门禁与执行后自动清理策略）。
- **代码基线**：
  - Android：`main` @ `5edc674`（含正式签名配置支持 `506007e`、历史 BSS 对账文档；工作区干净，临时测试证书构建后已逐字节还原）。
  - Backend：`main` @ `384239586d8d16b1a26d5c1121b85fb704fdb715`（本地 checkout `3d2666b` 与 `origin/main` 树一致，工作区干净）。
  - 未修改 Backend/Android 生产业务源码；未修改生产数据库、生产 `.env`、生产 OSS 配置或历史隔离库。
- **设备**：HUAWEI NOH-AN00 / Android 12 / API 31 / 构建 `NOH-AN00 4.2.0.196(C00E182R6P6)`（见 [device-baseline.txt](evidence/ai-int-real-20261220/phaseA/device-baseline.txt)）。
- **构建与证书**：
  - 构建命令：`./gradlew :app:assembleAiInt -PaiIntProductionEnabled=true -PaiIntServerHost=127.0.0.1`。
  - APK SHA-256：`50029e14ccd297a3e9847dee9fe8c2f6b7aeebaca89dd3554eb5d056f9ae6e2b`。
  - APK 内嵌证书 SHA-256 `8833b67d...` 与本次隔离 TLS 证书一致；构建后仓库 `app/src/aiInt/res/raw/ai_int_local_cert.pem` 已还原为原 SHA-256 `0a34c8217ce4e5a3e85cd215d78d4d193ade3b46451737cf87e2a8b3b396c03e`，工作区干净。
  - 该 APK 仅用于本次隔离联调，非发布包。

### 9.2 隔离环境与安全边界

| 项 | 值 |
|---|---|
| 隔离目录 | `/tmp/p48-ai-int-20261220-1345`（0700）；独立 `data/`、`logs/`、`run/`、`tls/`、`evidence/` |
| 环境文件 | `.env`（0600）；密钥仅从所有者受保护 `.env` 复制入内存/文件，未打印；报告/证据无密钥 |
| 数据库 | `mobile-aiint.sqlite3`，从当前 Backend main 正式迁移初始化，共 44 个迁移；执行前 `mobile_jobs=0`、`mobile_uploads=0` |
| 服务入口 | API `127.0.0.1:18801`（`ENABLE_WORKER=false`、`WORKER_MODE=mobile`）；本地 TLS 终止代理 `127.0.0.1:18800`；`adb reverse tcp:18800 tcp:18800` |
| 账号 | 专用新隔离账号 `aiint01`（密码仅存隔离目录 0600 文件，未写入证据）；另建 `aiint02` 仅用于跨账号隔离 API 验证 |
| 关键配置 | `MOBILE_API_ENABLED=true`、`MOBILE_SINGLE_JOB_GATE_ENABLED=true`、`MOBILE_ANALYSIS_ENABLED=true`、`MOBILE_HIGHLIGHTS_ENABLED=true`、`MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false`、`MOBILE_BUDGET_CNY=5`、`DASHSCOPE_ASR_MODEL=paraformer-v2`、`LLM_MODEL=qwen3.7-plus`、`MOBILE_BUDGET_PRICING_VERSION=cn-2026-12` |
| 生产 Web DB | 执行前后 SHA-256 均为 `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d`（见 [prod-db-before-run.txt](evidence/ai-int-real-20261220/phaseA/prod-db-before-run.txt) / [prod-db-after-run.txt](evidence/ai-int-real-20261220/phaseA/prod-db-after-run.txt)） |
| 执行前预检 | `preflight-before-run.txt` → exit 0（六项未完成计数全 0）；预算账本 `CNY / 5,000,000 / 0 / 0 / 0 / ok / cn-2026-12`；ONEJOB `available` |
| 执行后预检 | `preflight-after-run.txt` → exit 0（六项全 0）；账本 `spent=173,119 / reserved=0 / unknown=0 / guard=ok` |

### 9.3 AI-01 上传链路结果（PASS）

- 样本：设备 `/sdcard/DCIM/Camera/12min.mp4`，`261,476,002` bytes，`12:12 · 540×960`，AAC；仅本地提取音频并上传，不上传视频原片。
- 音频声明：`m4a / audio/mp4 / aac / 44100 Hz / 2 ch / duration_ms=732,334 / size_bytes=5,256,348 / audio_sha256=3898cef1e69a1ccf9ab67e35b6579b31623166d74365594e65b00f53e929ac5c`。
- 真实链路：
  1. 登录 `POST /api/mobile/v1/auth/login` → 200；`GET capabilities` → 200。
  2. 本地提取/校验音频 → 申请上传授权 `POST /uploads/audio` → 200（`grant_count=1`）。
  3. 客户端经预签名 URL 单次 PUT 直传私有 OSS → `POST /uploads/audio/up_56840873081a8370c83a1ec5c0284528/complete` → 200，服务端核验 `actual_bytes=size_bytes=5,256,348`。
  4. `POST /analysis-jobs` → 202；唯一任务 `job_416ff062034556ead35d44821133f887` 创建成功；ONEJOB `available → consumed` 并绑定同一 `job_id`。
- 对象：`mobile/v1/audio/20261220/63a3f593c1a2ac5969a0015f2cdb4789`；上传授权/完成各 1 次，无重复上传、无重复创建；无“上传成功但任务未创建”。
- 应用流程截图：`09-ai-source.png`、`10-upload-auth.png`、`11-after-start.png`（见 [screenshots](evidence/ai-int-real-20261220/screenshots/)）。

### 9.4 AI-02 分析链路结果（PASS）

- **任务终态与耗时**：`job_416ff062034556ead35d44821133f887` 由 13:53:45 CST 创建至 13:55:55 CST 完成，总耗时 130.359 s；`state=completed`、`failed_stage=NULL`、`modules={"transcript":"completed","summary":"completed","highlights":"completed"}`、`result_version=2`、`error=null`。
- **ASR**：`paraformer-v2`，`transcribing` 阶段 `attempt=1`、`submit_state=completed`（1 次提交，仅轮询同一远端任务），实际结算 `58,593 micros`；`normalizing` 完成；共 **80 个转写片段**，时间范围 `7,280–729,080 ms`（原片 `732,405 ms` 内），告警 `["asr_may_be_inaccurate","channel_0_only"]`。证据不保存转写原文。
- **总结**：4 个节点全部 `done`、`calls=1`、无 `summary_invalid`/截断：

| 节点 | prompt | completion | 账本 micros |
|---|---:|---:|---:|
| L0 n0 | 2,190 | 2,344 | 23,132 |
| L0 n1 | 1,846 | 2,566 | 24,220 |
| L0 n2 | 168 | 470 | 4,096 |
| L1 n0 | 339 | 1,290 | 10,998 |
| **合计** | **4,543** | **6,670** | **62,446** |

- 结果版本 1 于 13:55:00.514 发布（含 2 章总结）。章节时间边界合法：`7,280–359,000 ms`（个人状态与北京行程计划）、`361,960–729,080 ms`（趣事分享与互动道别），均 ≤ `732,405 ms`。
- **高光**：2 个分块各 `attempt=1`，均 `done`，无自动重试、无第二次调用：

| 块 | prompt | completion | 账本 micros | 结束时间 |
|---:|---:|---:|---:|---|
| 0 | 1,709 | 2,364 | 22,330 | 13:55:39.682 |
| 1 | 1,471 | 3,351 | 29,750 | 13:55:55.331 |
| **合计** | **3,180** | **5,715** | **52,080** | — |

- 结果版本 2 于 13:55:55.408 发布；`mobile_highlight_blocks` 两块 payload 均已写入；返回 Android 的 2 条合法高光：
  1. `emotion`，标题「抱怨头发断裂害怕秃头」，推荐分 85，`7,280–119,513 ms`（1 分 52 秒），证据片段 13 个（`s0, s2, s5–s11, s14–s17`），`needs_review=true`；
  2. `opinion`，标题「吐槽天气寒冷及剧场冷气」，推荐分 71，`407,890–434,852 ms`（26.96 秒），证据片段 4 个（`s48–s51`），`needs_review=true`。
- 合法性与一致性校验：高光与章节均满足 `0 ≤ start_ms < end_ms ≤ duration_ms(732,405)`，证据片段 ID 全部存在于 `mobile_segments`；`errors=[]`（见 [result-validation.txt](evidence/ai-int-real-20261220/run/result-validation.txt)）。
- **Android 展示**：结果页高光标签显示「已完成 / 2 个候选」及证据摘录、推荐分、时间区间（`16-task-detail.png`）；总结标签显示内容概览与 2 个章节（`17-result-summary.png`）；结果版本 2 与章节/高光一致。

### 9.5 单样本定性评价（非独立标注基准）

**仅做单样本事后人工定性，不计算、不宣称 Precision/Recall/F1。**

- 总结概览覆盖健康近况、头发/容貌焦虑、次日四人北京行程与御寒、演出趣事、节日问候与道别；2 章时间边界与转写片段一致、无重叠；第 2 章涵盖多个互动话题，主题略杂但整体可用。
- 高光 1（情绪，85）对应头发断裂与容貌焦虑片段，情绪明确、证据摘录与转写一致；高光 2（观点，71）对应寒冷天气/剧场冷气吐槽，事件性偏弱、推荐分较低，可作备选；未发现时间越界、虚构片段或缺失证据片段。
- 结论：单样本定性为**可用**；不外推准确率。

### 9.6 联合恢复验证（PASS WITH NOTES）

| 场景 | 操作 | 结果 | 证据 |
|---|---|---|---|
| 分析中后台切回前台 | 总结阶段按 Home 8s 后回 App | 进度页恢复并继续（转写完成/总结处理中）；无重复 upload/create | `12-after-background.png` |
| 分析中强杀冷启动 | 高光阶段 `am force-stop` 10s 后冷启动 | Worker 继续完成；重启后任务列表/详情恢复；无重复任务 | `13-cold-start-during.png`、`force-stop-note.txt` |
| 完成后冷启动 | `am force-stop` 后重新启动 | 首页显示 `12min.mp4 / 分析已完成`；查看详情恢复结果版本 2；无新 POST/付费调用 | `18-cold-home.png`、`19-cold-detail.png` |
| 断网冷启动 + 离线缓存 | 移除 `adb reverse` 后冷启动并打开详情 | 首页显示「离线缓存」；详情可用缓存展示并提示「网络请求失败 / 重新同步」 | `20-offline-home.png`、`21-offline-detail.png` |
| 恢复网络重新同步 | 恢复 `adb reverse`，点击「重新同步」 | 状态恢复「已完成」，结果版本 2 展示正常；仅新增 GET 请求，无新 POST/计费 | `22-online-resynced.png` |
| 跨账号隔离 | 创建隔离账号 `aiint02`，登录并访问 `aiint01` 任务 | 登录 200；跨账号任务状态/结果均 404；无 token 401；owner 访问 200 | `account-isolation.txt` |
| Worker 重启与清理 | 清理窗口到期后重启隔离 Worker | 见 §9.8；重启后 Worker ready，无新付费调用、账本不变 | 见 §9.8 |

- **未在本轮真实链路中主动注入**：创建分析任务的响应丢失/UNKNOWN、远端供应商请求中未知状态。原因：真实执行受单任务与 ≤7 次付费调用硬限制，主动注入可能产生第二次付费或任务不确定；该分支由既有 Backend 自动化测试（`tests/test_mobile.py` 的未知冻结、一次性门禁、幂等创建、重启恢复等）覆盖，并在报告中保留为 NOT TESTED（live）。不宣称已在本轮真实付费链路中验证 UNKNOWN 注入。
- 请求统计（App 业务请求，排除健康检查与人工隔离测试）：登录 1、capabilities 6、上传授权 1、complete 1、创建任务 1、状态查询 28、结果查询 2；**无重复创建、无重复上传、无重试 POST**；总任务数始终为 1。代理总请求 49 = App 42（含 healthz 2）+ 人工跨账号隔离验证 7（登录 2、capabilities 1、owner status 1、404 2、401 1）；无额外付费请求（见 `request-stats.txt` / `db-evidence.json`）。

### 9.7 费用账本与 BSS 账单状态

- 预算账本：`limit_micros=5,000,000`（CNY 5.00）；`spent_micros=173,119`（**CNY 0.173119**）；`reserved_micros=0`；`unknown_micros=0`；`guard_state=ok`；`pricing_version=cn-2026-12`。
- 7 笔调用全部 `settled`：ASR 1 笔 58,593 micros；总结 4 笔合计 62,446 micros；高光 2 笔合计 52,080 micros；核对 `58,593 + 62,446 + 52,080 = 173,119`，与 `spent_micros` 一致；无超预留、无 `fail_closed`、无 unknown。
- 调用上限：7 笔真实付费调用（1 ASR + 4 总结 + 2 高光）严格等于批准上限 **≤7**；预算 CNY 0.173119 ≤ 5.00；单次预留峰值合计远低于 5.00。
- ONEJOB：`policy=g4b-one-job-v1`、`state=consumed`、绑定唯一 `job_id`；无第二行/无重置。
- **阿里云 BSS 账单**：2026-12-20 14:15 CST 只读查询当日 BSS，`sfm` 明细仍为 0 条（计费管线尚未出账/更新；**不写作 0 元**），OSS 当日 `0.0000523655` 元；本轮账本按 usage 与已批准单价计算为 **CNY 0.173119**，待 BSS 出账后复核（见 [bss-after-run.txt](evidence/ai-int-real-20261220/run/bss-after-run.txt)）。

### 9.8 OSS 对象清理与最终预检

- 上传授权窗口：`grant_until=2026-12-20 14:08:43.655 CST`；保护期 +300s，最早可清理时间 `14:13:43.655 CST`。
- **清理前只读审计**（[oss-audit-before-cleanup.txt](evidence/ai-int-real-20261220/run/oss-audit-before-cleanup.txt)）：`db_uploads=1 states=['bound']`；对象存在 `oss_bytes=5,256,348`；`objects_present_for_db_rows=1`；`listed_under_prefix=1`；`unknown_to_db=0`。
- **Worker 重启与自动清理**（[oss-cleanup.txt](evidence/ai-int-real-20261220/run/oss-cleanup.txt)）：2026-12-20 14:14:04 CST 重启隔离 Worker（旧 pid 6034 终止，新 pid 8441 ready），启动即执行 `due()/store.delete()`；`mobile_uploads.state` `bound → deleted`，`delete_attempts=1`；`cleanup_after_ms` 更新为 24 小时复查 `2026-12-21 14:14:03.936 CST`。未执行手工对象删除、桶范围外列举/批量删除或 Bucket ACL/配置操作。
- **清理后只读审计**（[oss-audit-after-cleanup.txt](evidence/ai-int-real-20261220/run/oss-audit-after-cleanup.txt)）：`db_uploads=1 states=['deleted']`；`declared=5,256,348`、`oss=absent`；`objects_present_for_db_rows=0`；`listed_under_prefix=0`；`unknown_to_db=0`。
- **清理后预检与状态复核**：`preflight-after-cleanup.txt` → exit 0（六项全 0）；账本 `spent=173,119 / reserved=0 / unknown=0 / guard=ok` 未变；唯一任务仍 `completed / result_version=2`；Worker 重启后无新付费调用、无新任务。
- **结束清理**：隔离 API/代理/Worker 已停止（api 6032、proxy 6033、worker 8441），`adb reverse tcp:18800` 已移除，设备 aiInt 已 `force-stop`；隔离目录 `/tmp/p48-ai-int-20261220-1345`、DB、日志与证据保留供复核；生产 Web DB SHA-256 仍为 `6c612aec...` 未变；仓库证书资源保持原 SHA-256 `0a34c821...`；Android 工作区干净。

### 9.9 证据与安全审计

- 脱敏证据目录：[evidence/ai-int-real-20261220/](evidence/ai-int-real-20261220/)（DB 证据、结果版本、时间线、校验、请求统计、审计输出、截图、UI 树、脱敏日志）。
- 证据中不包含密码、Bearer token、AccessKey、API Key、预签名 URL；不保存转写原文全文。
- 安全扫描（[security-scan.txt](evidence/ai-int-real-20261220/run/security-scan.txt)）：归档日志与证据文本 27 个文件，敏感模式 0 命中。
- 隔离环境结束时已停止 API/Worker/本地代理、移除 `adb reverse`、force-stop 设备 App；临时构建证书资源已还原；未部署、未合并 PR、未修改生产库/生产环境；隔离目录保留供复核。

## 10. 最终结论分项（第二阶段）

| 测试维度 | 结论 | 说明 |
|---|---|---|
| 历史费用与数据库核对 | PASS | BSS 2026-12-18～20 对账闭合；生产库只读未改；本次使用全新隔离库/账号/账本/ONEJOB |
| 所有者批准 | PASS | §5.6 各项与共用 OSS 风险均已确认 |
| AI-01 上传链路 | PASS | 真实登录、提取、单次上传授权、直传 OSS、complete 核验、创建唯一任务 |
| AI-02 分析链路 | PASS | 真实 ASR（80 段）、总结（4 节点）、高光（2 块）；结果版本 1/2 持久化并返回 Android |
| 结果合法性与 Android 展示 | PASS | 章节/高光时间边界与证据片段均合法；高光与总结页面展示正常 |
| 联合恢复 | PASS WITH NOTES | 后台/强杀/冷启动/断网离线缓存/重新同步/跨账号隔离/Worker 重启均通过；创建响应丢失与 UNKNOWN 注入未在实时付费链路执行，由 Backend 自动化测试覆盖 |
| 预算与 ONEJOB | PASS | 7 笔调用、spent CNY 0.173119、reserved/unknown=0、guard ok；ONEJOB 唯一消费 |
| OSS 清理与审计 | PASS | Worker 自动删除唯一对象；清理前后只读审计 `objects_present_for_db_rows=0 / listed_under_prefix=0 / unknown_to_db=0` |
| 安全与证据脱敏 | PASS | 归档文本扫描 27 文件 0 命中；无密钥/签名 URL/密码/token 入库；生产库/环境/历史隔离库未修改 |
| 总体验收 | **PASS WITH NOTES** | 核心真实链路全部通过；非阻断说明项：创建响应丢失/UNKNOWN 未在实时付费链路主动注入（由 Backend 自动化测试覆盖）、BSS 当日账单单据尚未出账（账本 CNY 0.173119 待复核）、共用 Bucket/前缀风险已由所有者书面接受 |
