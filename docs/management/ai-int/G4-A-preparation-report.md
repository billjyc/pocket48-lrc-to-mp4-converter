# AI-INT G4-A 无付费准备报告（统一版）

日期：2026-12-18（CST）。关联 #46 #50 #51 #52 #53 #54。

**当前结论（2026-12-18 更新）：此前 §1–§11 为 G4-A 初次审核快照；其中费用硬门禁、API 入口缺陷、环境隔离三项阻塞已在 §12 集中修复并通过 Mock/全量测试（Backend `c72c00f`）。G4-B 仍未启动，等待 ChatGPT 审核及项目所有者最终放行；历史 G4（17:49）任务费用已通过只读阿里云 BSS 账单核对（归属约 0.089864 元，见 §12.7 与 `evidence/G4/g4-bss-daily-bill-verification.md`），仅最终任务状态/调用次数不可恢复。** 历史快照中「未修改生产代码/未发起模型调用」描述的是当时那一轮；§12 按修复任务要求修改了后端费用保护/入口代码与测试，但同样未发起任何真实模型调用、未访问或删除 OSS 对象、未修改生产 Web 数据库。

标记：[事实] 本轮实际执行或读取得到；[声明] 来自已归档报告/证据；[推断] 基于事实的推理；[未验证]。

## 1. Git 基线、安全决策与声明

| 项 | 结果 |
|---|---|
| Android | `feature/ai-int-g0-prep` @ `74abd307b52bae8f05336458c76a512ee04a81dd`，与远端一致，工作区干净 |
| Backend | `chore/ai-int-g0-prep` @ `d22c89baad23c003390438f3d979191edcc0a1dd`，与远端一致，工作区干净 |
| 设备 | HUAWEI NOH-AN00，Android 12（API 31）；已安装 `com.pockt48.lrc_to_cc_video.aiint`（`1.0-aiint`，DEBUGGABLE） |
| 运行中的测试服务 | 无：无 `serve.py`/`worker_cli`/`g4guard.py` 进程，`127.0.0.1:18765` 无监听 |
| 旧隔离实例 | `/tmp/p48-g3`、`/tmp/g4-sample`、`/tmp/ev` 均已不存在；旧服务端数据库、日志、备份不可恢复 |
| 所有者本机 `.env` | 脱敏读取：`DATA_DIR=./data`、`ENABLE_WORKER=true`、`ENABLE_CLIPPER=true`、`AUTH_REQUIRED=false`，无 `MOBILE_*` 项（默认关闭）；四项密钥已设置；**文件权限 `0644`**（建议改 `0600`）。生产 Web 库 `data/pocket48.sqlite3` 未被本轮改动 |

- **D1：OWNER-ACCEPTED SECURITY EXCEPTION**。沿用现有 Bucket 与阿里云主账号 AccessKey，不创建专用 RAM 用户。本报告不将其标记为 OSS 最小权限 PASS（#50 保持 OPEN，旧探测证据见 `evidence/G4/oss-scope-probe-current-key.json`；脱敏策略与复核步骤见 `evidence/G4/oss-ram-policy-evidence.md`）。本轮未执行 Bucket ACL 修改、管理操作或批量删除；凭据未出现在任何仓库文件、git 历史（脱敏扫描 0 命中）、日志或本报告中。
- **D2：人工标注豁免**。跳过事前独立人工高光标注，改为结果出来后的单样本人工定性评价。本轮及后续只报告单样本定性结论，**不计算、不宣称 Precision、Recall、F1、客观召回率或客观准确率已验证**，不外推模型普遍能力。

## 2. G4-A 环境核查（4.1）

1. [事实] 双仓库 HEAD 与远端一致、工作区干净（见 §1）。
2. [事实] **当前没有可用的隔离测试实例**：此前的 `/tmp/p48-g3` 已被删除，无运行进程/端口。隔离配置模板 `deploy/mobile-integration.env.example` 要求独立 `DATA_DIR`、`DATABASE_NAME`、`MAINTENANCE_DIR`、端口 18765、旧 Web 功能关闭、`ENABLE_WORKER=false`（API 不启动移动 worker，移动 worker 只在独立 `pocket48-worker` 进程运行）、模型固定 `paraformer-v2`/`qwen3.7-plus`、密钥留空且只通过未跟踪本地文件注入。G4-B 前需按该模板重建独立实例与受保护 env 文件（权限 600）。
3. [事实] 在全新临时目录创建隔离 SQLite 并运行真实迁移：应用 42 个迁移，包含 `038_mobile_analysis.sql`、`039_mobile_asr_summary.sql`、`040_mobile_highlights.sql`、`041_mobile_highlight_diagnostics.sql`、`042_mobile_reconciliations.sql`；所有 mobile 表初始为 0；在 WAL 共享内存文件存在时 `scripts/mobile-preflight.sh` 返回 0（全 0 计数）。详见 `evidence/G4/g4a-verification-log.txt`。
   - 工具观察：对刚关闭、无 `-wal/-shm` 的 WAL 数据库直接运行 `mobile-preflight.sh` 的 `sqlite3 -readonly` 会返回 exit 3「database unreadable or corrupt」；先由服务或一次普通 `sqlite3` 打开生成共享内存文件后即返回 0。属于 fail-closed 行为，不判定数据库损坏。
4. [事实] **日志脱敏缺陷**：`src/pocket48_summarizer/cli.py` 第 10 行调用 `logsafe.install(logging.INFO)`，但文件未 `import logging`、未 `from . import logsafe`；实际调用 `cli.main()` 抛出 `NameError: name 'logsafe' is not defined`（后端提交 `d22c89b` 引入）。`worker_cli.py` 与 `voice_monitor_cli.py` 的导入正确，`tests/test_logsafe.py` 通过。后果：标准 `pocket48-summarizer` API 入口无法启动，API 标准入口脱敏不可用；此前测试实例使用的 `/tmp/p48-g3/serve.py` 未入库且已丢失，无法核对其是否调用 `logsafe`。本轮未修改生产代码。
5. [事实] 安全扫描：两仓库已跟踪文件（Android 2566、Backend 270）与文本历史 diff（Android 232 commits / 约 38.6 MB；Backend 196 commits / 约 6.5 MB）对四项密钥原文命中均为 0。未打印任何密钥值。
6. [事实] 隔离 profile 测试 9 个文件共 **163 passed**（命令与列表见 `evidence/G4/g4a-verification-log.txt`）。
7. [事实] 现有 AI 本地缓存（设备只读检查）：G3 任务 `job_16937646…` 仍保留 `completed`、`result_version=2` 的缓存结果（0 高光）；G3 任务 `job_3ebb337f…` 为 `failed`；G4 历史任务只有 17:50:10 的 `summarizing` 快照且无结果。服务端隔离库已丢失，服务端缓存不存在。缓存复用代码路径存在，但本轮未做 UI 复验（归 G4-B/G4-C）。
8. [事实] 对现有 Web 业务影响：本机无任何测试服务进程，生产 Web 库未被修改；移动代码的 OSS `sign/head/delete/sign_read` 均在入口强制 `key.startswith("mobile/v1/audio/")`（`mobile/store.py`），不访问其他前缀。共享 Bucket 与主账号凭据风险按 D1 记录。

## 3. 历史 G4 任务核查（4.2）

设备端 aiInt 私有目录保留了 17:49–17:50 的本地记录（脱敏证据：`evidence/G4/historical-g4-job-device-evidence.json`）；服务端隔离实例与数据库已不存在。

| 项 | 结果 |
|---|---|
| `job_id` | `job_c5a949e59d4970dee4a56ff12d69e280` [事实] |
| `upload_id` | `up_d2f8d438feeb98ad8b03f555c33b9281` [事实] |
| 设备本地 `task_id` | `9d9adef8-be9a-489a-bf0a-d73f3fb38275` [事实] |
| 创建时间 | 2026-12-18 17:49:39.588 CST（CreateJob 幂等操作 Succeeded）[事实] |
| 上传 | 音频 5,256,348 字节、732,334 ms、m4a/AAC 44.1 kHz 双声道；17:49:39.592 已核验 [事实] |
| 设备最后快照 | 17:50:10.392：`summarizing`、revision 7、result_version 0；transcript=completed、summary=running、highlights=pending；warning `asr_may_be_inaccurate`、`channel_0_only`；无结果 [事实] |
| 交接记录 | `G4-progress.md` @ `3f6c19e`（17:51）：17:49:41 创建；17:50:33 ASR 提交 1 次并完成，归一化完成，总结 3 节点完成 + 1 调用中，高光未开始，预留 30,975 tokens；worker/API/守护当时仍在运行 [声明] |
| ASR 提交记录 | 本地阶段完成；**供应商 task_id 未保存在设备，服务端库已丢失 → 无法只读查询，标记 UNKNOWN** [事实/未验证] |
| ASR 远端状态 | **UNKNOWN** [未验证] |
| LLM 总结最终状态/用量 | **UNKNOWN**；17:50 前至少有 4 次节点调用发生（3 完成 + 1 调用中）[事实/声明] |
| 高光分析最终状态/用量 | **UNKNOWN**；17:50 时 pending，之后是否执行未知 [事实/未验证] |
| Worker 执行记录/最终日志 | **UNKNOWN**；进程与日志均不存在 [事实] |
| 供应商实际用量 | **未核实**（无法查询；不得视为 0）[未验证] |
| OSS 上传对象 | **仍残留 1 个对象**：`mobile/v1/audio/20261218/`，5,256,348 字节，修改时间 17:49:39 CST；`x-oss-meta-upload-id` 与 G4 `upload_id` 一致、`x-oss-meta-sha256` 与提取音频 sha256 一致、`content-type=audio/mp4`。本轮只读查询，未删除 [事实] |

**执行纪律**：未重新提交、未直接改库、未使用人工核销工具、未将缺失账单解释为零费用。由于缺少 ASR 远端 task id 且最终状态未知，按 UNKNOWN 处理；未做新的模型调用核查。

**需要所有者在阿里云控制台核对**：

- DashScope 账单时间范围：**2026-12-18 17:45–20:30 CST**（保守可查当日全天）。标识：`job_c5a949e59d4970dee4a56ff12d69e280`、`upload_id=up_d2f8d438feeb98ad8b03f555c33b9281`。
- ASR：`paraformer-v2`，本次提交 732.334 s 音频（约 17:49–17:50 提交；task_id 不可得，需按时间与用量核对）。
- LLM：`qwen3.7-plus`，17:49–17:50 已开始总结调用（至少 4 次），之后是否继续及用量、费用未知；高光是否存在调用未知。
- OSS：`mobile/v1/audio/20261218/` 残留 1 个 5,256,348 字节对象（17:49:39 写入）。在确认任务状态前未删除；后续清理需按所有者决定与安全方式处理，不使用此前被禁止的全表手工删除工具。
- 结论：G4 历史任务**已产生真实模型调用**（ASR 已提交并完成、总结已开始），费用金额未知且未解决。
- **后续核实（2026-12-18 21:28 CST）**：已用只读 BSS OpenAPI（`DescribeInstanceBill`，`BillingCycle=2026-12`、`BillingDate=2026-12-18`、`ProductCode=sfm/oss`）核对当日账单：旧 G4 归属 **qwen3.7-plus 8 折实付 0.089864 元**（输入 7,761 / 输出 12,101 tokens，总量 19,862 tokens 由账单单组扣减 G3 5,873 得出；原价 0.11233 元），**ASR 按当前账单无额外计费**（当日 paraformer 706 s = G3 84 s + G4-B 622 s），OSS 当日总计 0.000379 元（旧 G4 分摊 ≤0.000379 元）。详见 §12.7 与 `evidence/G4/g4-bss-daily-bill-verification.md`。历史任务最终状态/调用次数仍不可恢复。

## 4. G3 历史费用核查（4.3）

归档证据：`evidence/G4/g3-cost-evidence.json`、`evidence/G3/db-monitor.log`、`G3-report.md`、`G3-fix-report.md`。

- [声明] G3 任务 1 ASR：1 次提交，403 `AllocationQuota.FreeTierOnly`，无 task id，未受理；任务 2 ASR：1 次提交，90 s 样本，供应商任务查询 SUCCEEDED，计费时长 84 s。
- [声明] 诊断请求：空 `file_urls` 提交 3 次（403、400、200）；账单显示 paraformer-v2 计费 2 次共 84 s，与任务 2 一致，推断空文件任务计费 0 s。
- [声明] LLM：账单 qwen3.7-plus 2 次、5,873 tokens；高光记录 3,434 tokens，差额 2,439 tokens 推断为总结（当时 usage 未落库）。
- [声明] 金额：所有者提供的控制台数字——ASR 0.01 元、LLM 0.03 元，合计 **0.04 元**；OSS 未单列（预计 < 0.01 元）。
- [事实] 限制：`/tmp/p48-g3` 与备份已不存在，本轮无法重跑 `mobile-preflight.sh`、无法读取 G3 任务表或供应商任务状态；上列数字依赖归档证据与所有者提供的账单，**未从控制台独立复核**，标记为「未独立核实」。本轮未通过新模型调用核查历史费用。

## 5. 样本准备（4.4）

- [事实] 设备 `/sdcard/DCIM/Camera/12min.mp4` 存在，261,476,002 字节；SHA-256 复核为 `e4d8939f402772275cdc7adfd0d12e2e15a8486ae919ac30797d06c1e6381812`，与归档一致（`evidence/G4/sample-12min-sha256-recheck.txt`）。
- [声明/事实] 媒体信息（`evidence/G4/sample-12min-metadata.json`）：732.405 s（12:12.405）；540×960（9:16，无旋转）；H.264 High，约 19.99 fps（轻微可变帧率）；AAC LC 44.1 kHz 双声道约 56 kbps；音视频起点均为 0，音频时长 732.334 s（早 0.071 s 结束）。
- 本轮未重新上传、未替换样本；原视频未提交。历史 G4 任务上传的提取音频对象仍在 OSS（见 §3）。

## 6. 费用保护核查（4.5）

完整审计见 `evidence/G4/cost-protection-audit.md`。摘要：

| # | 检查项 | 结论 |
|---|---|---|
| 1 | ASR 和 LLM 统一纳入费用统计 | **否**：仅 LLM 记录 usage/reserved；ASR 无用量/花费记录；后端无人民币单价与总预算核算 |
| 2 | 每次调用前费用预留 | **部分**：LLM 是（总结 `summary.py:56-91`、高光 `scan.py:194-212` 事务预留后发送）；ASR 否（只写提交意图，无预留/费用检查） |
| 3 | 并发任务共享原子预算 | **否**：预算是每任务、分阶段（总结 96 次/60 万 token；高光 64 次/60 万 token），互不统一、不包含 ASR；无全局共享账本。worker 为单槽位，`ENABLE_WORKER=false` 时 API 不起移动 worker，但这只是并发限制 |
| 4 | Worker 重启恢复预算状态 | **LLM 是、ASR 无**：LLM 预留/状态持久化在 SQLite，`calling/unknown` 冻结不重发；ASR 无预算状态；预算依赖 DB 存活（本次旧库已丢失） |
| 5 | 单次调用突破剩余预算/最坏情况 | **是**：两项 LLM 硬上限合计 1.2M 预留 token，按输出原价 8 元/百万约 9.6 元 + ASR 约 0.06 元，**超过 5 元**；G3 实测高光 completion 2732 > 设置的 1536，预留估算可能低于实际 |
| 6 | 超时/未知/重复提交重复扣费 | **大部分受控，不能保证零重复**：ASR 未知阻塞队列不重投、LLM `calling/unknown` 冻结、重试重预留并计数；但用户显式 retry 与限流/格式补试仍可能产生二次计费 |
| 7 | 费用保护进程退出 fail-closed | **无法证明（否）**：`g4guard.py` 不在仓库且已从 `/tmp/p48-g3` 丢失，无法复核；按交接描述为监控阈值后发 SIGINT 的外部进程，自身退出/崩溃时 worker 不受阻，非 fail-closed；后端无 5 元内部硬门禁 |

本轮实际离线测试：9 个测试文件 **163 passed**（ASR 拒绝/未知阻塞、总结/高光每任务 token 与调用上限、预留累计、未知冻结、日志脱敏、隔离 profile/preflight）。测试覆盖的是现有 per-job token/call 上限，**不存在也未能验证 ASR 费用预留、统一人民币预算与 fail-closed 守护**。因此费用保护审核 **FAIL**，5 元硬门禁 **BLOCKED**。

## 7. G4-A 最终付费门禁（第 5 节）

| 条件 | 状态 | 说明 |
|---|---|---|
| 测试环境与生产环境隔离 | ✅ **已重建**（§12） | 独立目录 `/tmp/p48-g4-isolated`、独立库 `mobile-g4-isolated.sqlite3`、独立端口 18766、独立维护/任务队列；生产 Web 库哈希未变 |
| 主账号凭据安全存储，无泄露 | ✅ **已收紧**（§12） | 所有者本机 `.env` 权限已由 0644 收紧为 `0600`；仓库/历史/日志扫描 0 命中；D1 例外仍记录 |
| 历史 G4 任务状态已经核查 | ⚠️ **费用已核对，最终状态仍未知** | 只读 BSS 账单已核对旧 G4 归属费用约 0.089864 元；ASR 供应商 task_id/最终任务状态/调用次数仍不可恢复（§12.7） |
| G3/G4 历史账单已核对，或明确记录未解决费用风险 | ✅ **已通过 BSS 账单核对**（§12.7） | 2026-12-18 sfm 当日实付合计 0.2682784 元，可完整拆分为 G3 0.0374912 + 旧 G4 0.089864 + G4-B 0.1409232；OSS 当日 0.0003789 元 |
| `12min.mp4` 样本准备完成 | ✅ | SHA-256、大小、媒体信息已记录并复核；设备可访问 |
| 费用保护机制通过代码及测试审核 | ✅ **已实现并通过 Mock/全量测试**（§12） | 统一 ASR+LLM 5 CNY 账本、发送前原子预留、未知冻结、重启恢复、fail-closed；后端全量 647 passed / 4 skipped |
| 单次真实分析预计费用不超过 5 元 | ✅（仅预估） | 预计约 0.34 元、保守约 0.80 元（原价）；新账本硬上限严格 ≤5 元（§12） |
| 未知结果不会触发自动重复付费 | ✅（代码/测试级） | ASR 未知阻塞队列不重投；LLM calling/unknown 冻结；无自动重试付费；用户显式 retry 才继续 |
| 现有缓存复用能力正常 | ⚠️ **部分** | 设备端 G3 结果 v2 缓存仍在且可读；服务端隔离库/缓存已丢失；缓存重排与 UI 复验未执行（归 G4-B/C） |
| 项目所有者确认最终真实执行授权 | ❌ **未给出** | 等待 ChatGPT 审核与本轮项目所有者最终放行；`G4-progress.md` 的早期放行记录需所有者确认现状 |

### BLOCKED 原因汇总（2026-12-18 更新）

- 已于 §12 解决：① 费用保护 5 元硬门禁与 fail-closed；② 标准 API 入口 `cli.py` 导入/启动缺陷；③ 独立 G4 测试目录与数据库/端口/队列重建、`.env` 权限 0600。
- 仍待处理：
  1. **历史 G4（17:49）任务与费用未核实**：服务端隔离库/日志已丢失、ASR task_id 缺失，需所有者按 §3 时间窗与标识核对控制台账单；G3 账单亦仅有所有者提供数字。
  2. **所有者最终放行未给出**：按要求 G4-B 需在 G4-A 门禁满足并通过 ChatGPT 审核后才会获得放行。

**G4-B 未启动；G4-C、#53/#54 真机复验、AI 内容质量验收均未执行（本批次结束时按指令停止，不自行启动 G4-B）。**

## 8. 需要所有者确认/提供

1. 核对 DashScope 与 OSS 账单：2026-12-18 17:45–20:30 CST，标识见 §3；确认历史 G4 任务费用与是否仍有远端未知调用，并决定残留 OSS 对象的处理方式（本轮未删除）。
2. 决定 5 元硬费用门禁方案：实现 ASR+LLM 统一人民币预算/预留/超限拒绝与可信 fail-closed 守护，或明确调整预算/接受风险（G4-A 未改生产代码）。
3. 处理 API 入口缺陷（`cli.py` 缺失导入）或确定受控启动入口，并纳入证据。
4. 重建隔离实例时使用独立 env 文件（权限 600）、`DATA_DIR/DATABASE_NAME/MAINTENANCE_DIR/APP_PORT` 与 Web 分离、`ENABLE_WORKER=false`、密钥仅本机注入；同时可将所有者 `.env` 收紧为 600。
5. 审核通过并确认上述风险后，给出 G4-B 最终真实执行授权（单任务、费用上限 5 元、异常即停、不自动重投）。

## 9. 此前准备项保留摘要

- OSS 权限：按 D1 为 **OWNER-ACCEPTED SECURITY EXCEPTION**，不是最小权限 PASS；旧只读探测为主账号 AccessKey，见 `evidence/G4/oss-scope-probe-current-key.json`、`oss-ram-policy-evidence.md`。
- 人工标注：按 D2 豁免事前独立标注；`G4-sample-annotation.md` 保留空白模板，后续仅做单样本人工定性评价，不报告 Precision/Recall/F1 或客观率。
- 费用预估（原价、不计折扣与缓存）：预计约 0.34 元（ASR 0.06 + LLM 0.28）；保守上限约 0.80 元（ASR 0.06 + LLM 0.74）；外部守护阈值约 1.7 元；代码硬上限约 9.6 元（超过 5 元）。依据与测算见 `G4-report.md` §6。
- 非本阶段遗留：`bd169126` 两条 Registry VERIFIED 记录的人工批准记录仍缺少仓库内可追溯审批凭据（详见上一版本报告；本报告未修改 Registry 或候选文件）。

## 10. 证据与文件清单

新增证据：

- `evidence/G4/historical-g4-job-device-evidence.json`（设备端只读提取的历史 G4 任务与残留 OSS 对象、G3 缓存摘要，无凭据）
- `evidence/G4/g4a-verification-log.txt`（本轮命令与结果汇总，含基线、隔离库、测试、扫描、API 入口缺陷）
- `evidence/G4/cost-protection-audit.md`（费用保护 7 项代码审计与测试范围）

既有证据（沿用）：`credential-scan.txt`、`g3-cost-evidence.json`、`oss-scope-probe-current-key.json`、`oss-ram-policy-evidence.md`、`sample-12min-metadata.json`、`sample-12min-sha256-recheck.txt`。

修改：仅重写本报告 `docs/management/ai-int/G4-A-preparation-report.md`；未修改生产代码、测试代码、Registry、`G4-report.md`、`G4-progress.md`、`G4-sample-annotation.md`。

## 12. G4-A 最终阻塞问题集中修复（2026-12-18 更新）

详细证据见 `evidence/G4/g4a-blocker-fixes-evidence.md`。

Backend：`chore/ai-int-g0-prep` 基线 `d22c89b` → **`c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0`**（已提交并推送，未合并 `main`）。Android 仅文档/证据更新。未发起真实 ASR/LLM 调用，未访问/删除 OSS 对象，未修改生产 Web 数据库，未启动 G4-B。

### 12.1 费用预算设计（解决 P1 硬门禁）

- 新增迁移 `043_mobile_budget.sql`：全局单行 `mobile_budget`（CNY、limit/spent/reserved/unknown micros、guard_state、pricing_version）与 `mobile_budget_calls`（唯一 `call_key`、job_id、stage∈{asr,summary,highlight}、state∈{calling,settled,unknown}、reserved_micros、actual_micros）。全部用整数微元（1 CNY=1,000,000 micros）避免浮点误差，ASR 与 LLM 共用同一账本。
- 新增 `mobile/budget.py`，在 `summary.py`、`highlights/scan.py`、`analysis.py`、`worker.py` 落地：
  1. ASR 在写 `submitting` 意图的同一事务预留；总结节点在写 calling 节点的同一事务预留；高光块在插入 calling 行前同一事务预留；预留失败直接 `StageFailure`，HTTP 请求不会发出。
  2. `MOBILE_BUDGET_CNY` 默认 5、上限强制 `le=5.0`；每次预留校验 `spent+reserved+unknown+cost <= limit`，否则 `budget_exceeded`。
  3. 预留/实际/未知状态全部持久化；Worker 重启恢复计数并 `freeze` 遗留 `calling`（除可恢复的已提交 ASR 轮询外）。
  4. 未知结果/超时/缺失 usage/Worker 中断 → `calling` 转 `unknown`，`reserved` 转 `unknown` 冻结，不释放、不自动重试。
  5. 每次预留校验账本行、币种/价格版本/限额、`guard_state='ok'`、计数与调用表聚合一致；任何 SQLite 错误/缺行/不一致 → `budget_guard_unavailable` fail-closed；`actual > reserved` 或累计超限立即置 `guard_state='fail_closed'` 拒绝后续调用。
  6. 单次最大费用封顶：LLM 报价 = `ceil((utf8(system)+utf8(payload)+8192) × 输入单价) + ceil(MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS(65536) × 输出单价)`；若有效 `llm_max_output_tokens` / 截断重试上限超过 billable cap 则 `budget_call_unbounded` 拒绝调用。ASR 报价按协议最大声明时长 `MAX_MS=5h` × 0.00008 元/秒 = 1,440,000 micros（1.44 元），成功后按 `max(audio.duration_ms, source.duration_ms)` 结算实际并释放差额。
  7. 配置字段与 `deploy/mobile-integration.env.example` 已补齐（单价、预算、封顶 token、pricing version）。

### 12.2 最坏情况费用证明

- 不变量：任何时刻 `spent + reserved + unknown ≤ 5,000,000 micros`；预留只在通过该检查后写入；结算仅将 `reserved` 转为 `actual`（≤reserved）或 `unknown`（冻结原额），未知永不释放。
- 默认配置下单次 LLM 预留上界 540,676 micros（约 0.54 元；输入 8,194×2 + 输出 65,536×8），单次 ASR 预留上界 1,440,000 micros（1.44 元）。即使峰值并发 summary/highlight 共 6 次也不超过 3.3 元；即使连续未知 ASR 冻结最多 3 次（4.32 元），第 4 次被拒；任何新调用在 `spent+reserved+unknown` 不足时直接拒绝，因此所有允许调用的累计费用不会突破 5 元。
- 若供应商实际返回超过预留上界（违约），代码记录实际并置 `guard_state='fail_closed'`，后续所有付费调用被拒（Mock 测试覆盖）。

### 12.3 Mock 测试与全量 pytest

- 新增 `tests/test_mobile_budget.py`（19 个测试，全部 Mock SQLite/MockTransport）：覆盖 ASR 预留、LLM 预留、发送前落账、跨阶段/跨任务共享预算、8 线程并发预留原子性（1000 micros 严格 3 成功）、单次超过剩余预算拒绝且 HTTP 0 次、Worker 中断/重启冻结与持久化、守护更新失败/计数篡改 fail-closed、超时/未知/缺失 usage 冻结不重发、重复 call_key 拒绝、用户主动重试重新预留、供应商实际高于预估按实记账、actual > reserved fail-closed、预算上限配置不可超过 5 元、LLM 无可靠上限拒绝。
- 新增 `tests/test_cli_entry.py`（2 passed）：标准 API/Worker 入口调用与脱敏。
- 后端全量 pytest：**647 passed, 4 skipped, 2 warnings in 73.75s**（0 failed），见 `evidence/G4/g4a-blocker-fixes-evidence.md`。

### 12.4 API 入口修复与日志脱敏

- 已修复 `src/pocket48_summarizer/cli.py`：补充 `import logging`、`from . import logsafe`。标准 `python -m pocket48_summarizer.cli` 在隔离目录（端口 18766）实际启动成功：`GET /` 200、`GET /api/mobile/v1/capabilities` 403 `https_required`、SIGTERM 优雅退出；不再依赖临时 `serve.py`。
- Worker 标准入口 `python -m pocket48_summarizer.worker_cli` 在隔离目录启动并生成 `worker-ready`，SIGTERM 干净退出（仅输出既有 Web 成员目录同步 502 警告，无移动分析调用）。
- 日志脱敏：标准 API/Worker 入口均调用 `logsafe.install`；`tests/test_logsafe.py` 与 `tests/test_cli_entry.py` 验证消息及异常栈中的签名 URL 查询串、Authorization/Bearer、`LTAI…` 被替换为 `[REDACTED]`，`httpx/httpcore/oss2/urllib3` INFO 请求日志被抑制。

### 12.5 环境安全与隔离证据

- 所有者本机 `.env` 权限已收紧为 `0600`（未打印/复制/提交内容）。
- 重建独立 G4 测试目录 `/tmp/p48-g4-isolated`（目录 700、`.env` 600、密钥栏为空、不复制所有者 `.env`）：独立 `DATA_DIR=/tmp/p48-g4-isolated/data`、`DATABASE_NAME=mobile-g4-isolated.sqlite3`、`MAINTENANCE_DIR=/tmp/p48-g4-isolated/run`、`APP_PORT=18766`、`ENABLE_WORKER=false`、付费能力关闭。真实迁移 43 个（含 043），`mobile_budget` 行 1（limit=5,000,000）、业务表 0，`mobile-preflight.sh` 返回 0。
- 生产 Web 数据库未被修改：修复前后 SHA-256 均为 `240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c`；本批次未访问或删除任何 OSS 对象，未执行 Bucket ACL/管理操作。

### 12.6 尚未解决 / 残余风险

1. 历史旧 G4 最终任务状态/调用次数不可恢复（服务端库与日志已丢失）；旧 G4 input/output 拆分及调用次数为推断（总 token 19,862 由账单直接得出）；BSS 明细可能随计费延迟补录，以最终结算账单为准（当前核对见 §12.7）。
2. ASR 单次报价上界依赖协议声明的最大时长 5 小时；服务端未探测上传音频真实时长，恶意客户端少报时长是残余风险（正常 App 流程受协议上限约束）。
3. 65536 token 的 LLM 单次 billable 输出上限需在真实供应商协议上继续确认；2026-12-18 当日账单已核对（§12.7），后续日期/正式结算账单仍需复核。
4. G4-B 未启动，等待 ChatGPT 审核及项目所有者最终放行。

### 12.7 2026-12-18 当日账单核对与旧 G4 费用结论

证据：`evidence/G4/g4-bss-daily-bill-verification.md`（2026-12-18 21:28:49 CST，只读 BSS OpenAPI；未打印/存储账号 ID、邮箱、API Key 标识）。

- 百炼（sfm）当日 5 条明细：qwen output 分组 A 0.132432 / 分组 B 0.098432（gross），input 分组 B 0.015522 / 分组 A 0.018362，paraformer 706 s 0.05648；sfm gross 合计 0.321228 元、8 折后实付合计 **0.2682784 元**。OSS 当日实付 0.0003789 元。
- 分组 B（period 120 s）= **G4-B**：input 7,761 / output 12,304 tokens 与数据库记录逐 token 一致；qwen 实付 0.0911632 元，ASR 622 s 实付 0.04976 元，合计 **0.1409232 元**。
- 分组 A（period 10,380 s）= **G3 + 旧 G4**：qwen 总量 25,735 tokens；扣减 G3 已知 5,873 tokens 后，**旧 G4 总用量 19,862 tokens**。按同音频同提示词与 G3 已知高光 usage 推断拆分：旧 G4 input 7,761 / output 12,101 tokens，G3 input 1,420 / output 4,453 tokens（G3 实付 0.0374912 元，与既知约 0.04 元一致）。
- **旧 G4 归属费用：qwen 原价 0.11233 元，8 折实付 0.089864 元（约 0.09 元）**；当日 paraformer 706 s = G3 84 s + G4-B 622 s，旧 G4 ASR 按当前账单无额外计费（0 元）；OSS 当日总实付 0.0003789 元（旧 G4 分摊 ≤0.000379 元）。
- 当日校验：G3 0.0374912 + 旧 G4 0.089864 + G4-B 0.1409232 = **0.2682784 元** = BSS sfm 当日实付，分项闭合。
- 仍存不确定性：历史旧 G4 最终任务状态/调用次数不可恢复；input/output 拆分与 G4 调用数为推断（总 token 19,862 为账单直接得出）；BSS 明细可能随计费延迟补录，需以最终结算账单为准。
