# 当前状态补充（2026-12-19，精简研发模式 V2）

本节为当前有效交接摘要；下方历史报告与门禁表保留当时证据，不覆盖本节。

- **Issue #56 已核验收尾并关闭**：付费单次化整改（PR #1）、G4-C-R 运行安全整改（PR #2）、ONEJOB 硬门禁（PR #3）均已合并；整改项 1–8 与执行提示词/G4 门禁文档已完成。
- **G4-B 2026-12-19 真实联调已执行，结论 FAIL**：唯一 1 个 job 终态 `partial_failed` / `summary_invalid` / `result_version=0`，高光未启动；无自动重试、无 unknown；实际记账 CNY 0.104301。详见 `G4-B-execution-report.md` 与 `evidence/G4B-real-run-20261219/`。
- **失败根因已修复**：`669dbb2` 将总结单次输出上限 2048→8192 并同步预算预留/测试；`d118d70` 补充 `mobile_summary_nodes.error_code` 安全诊断码与 worker 阶段失败日志。
- Backend 完整 pytest **744 passed / 0 failed / 0 skipped**；CI：`669dbb2` run `50442860047` success，`d118d70` run `50443866770` success；生产 Web DB 指纹未变。
- 原 ONEJOB 授权已消费、账本保留；新的真实联调需所有者另行授权（全新隔离库/授权记录，不得重置旧账本）。
- OSS 主账号凭据按所有者既有决定作为风险例外披露，不标记为技术最小权限 PASS。
- AI-03、字幕与媒体导出架构不在本轮范围；Android 工作区误生成 `data/` 已清理。

研发规则：[精简研发模式 V2](../LEAN-DELIVERY-MODE-V2.md)。
---

# AI-INT G4 联合验收报告

关联 #46 #50 #51 #52 #53 #54。

| 范围 | 结论 |
|---|---|
| G4-A 无付费准备 | **PASS WITH NOTES**（费用账本/API入口/隔离环境修复已完成；保留主账号凭据安全例外与历史状态不可恢复说明） |
| G4-B 自动付费重试缺陷整改与复验 | **PASS**（PR #1 合入 Backend main `6321e42`；G4-C-R 独立复验 33 passed） |
| G4-B 供应商计费上界 | **PASS（官方原文已核验）**（输入 2/输出 8 元/百万 token、reasoning 按输出计费、最大输出 131072、`max_completion_tokens` 含思维链+回答；官方原文明确最多 10 token 容差 → 硬上界=请求值+10） |
| G4-B 真实执行 | **FAIL（2026-12-19 已执行唯一 1 个 job；根因已修复，待新授权复验）**（`partial_failed` / `summary_invalid` / `result_version=0`；无自动重试、无 unknown；记账 CNY 0.104301；详见 `G4-B-execution-report.md`） |
| G4-B 失败修复与 Issue #56 收尾 | **完成**（`669dbb2` 8192 上限与预算预留/测试；`d118d70` 安全诊断码与阶段失败日志；全量 pytest 744 passed；Issue #56 关闭） |
| G4-C 联合联调（零付费） | **PASS WITH NOTES**（已合入 main；3 个后端 Note 已在 G4-C-R 整改） |
| G4-C-R 后端运行安全整改 | **PASS（已合并）**（PR #2 合入 main `48a7264`；CI success） |
| G4-C-R 合并后零付费复验 | **PASS WITH NOTES**（27/27 运行时检查、完整 722 passed、main CI success；VERIFY-F01 非阻塞日志问题；G4-B 仍 BLOCKED） |
| G4-B 最终付费前置门禁（FINAL GATE） | **FAIL / NOT READY（历史快照；一次性任务保护已由 PR #3 修复）**（A/B/C/D PASS；E OSS 为主账号风险例外；一次性任务保护当时 NOT VERIFIED，其后 Migration 044 ONEJOB 硬门禁落地；新增费用 ¥0） |
| G4-C 真实缓存重排/真实业务验收 | **NOT STARTED / BLOCKED**（未授权，未启动） |

标记说明：**[事实]** 本次实际执行得到；**[声明]** 来自实施报告或前序文档；**[推断]** 基于事实的推理；**[未验证]**。

## 1. 环境与版本（G4-A）

| 项 | 结果 |
|---|---|
| Android | [事实] `feature/ai-int-g0-prep` @ `0f5e3506a1753fad3f0239da4d54f9412b36d5dd`，与远端一致，无后续提交；工作区只有未跟踪的 `.kiro/` |
| 后端 | [事实] `chore/ai-int-g0-prep` @ `d22c89baad23c003390438f3d979191edcc0a1dd`，与远端一致；只有未跟踪的 `uv.lock` |
| 测试实例 | [事实] 复用 G3 隔离实例 `/tmp/p48-g3`：库 `mobile-g3.sqlite3`、维护目录 `/tmp/p48-g3/run`、端口 18765、本机 HTTPS。迁移 038–042 均已应用 |
| 配置 | [事实] `.env` 权限 600；分析、高光、重排、上传开关全部 false；`ENABLE_WORKER`、clipper、AI 封面、年报、翻牌、热词全部关闭；ASR `paraformer-v2`、LLM `qwen3.7-plus`；四项密钥为空 |
| 队列 | [事实] `mobile-preflight.sh` 返回 0：无活动任务、无租约、无在途或未知调用 |
| 可复用缓存 | [事实] G3 任务 2（90 s 样本）结果版本 2 在服务端库与手机缓存中可用；G4 样本没有任何已有缓存 |
| 日志脱敏 | [声明] G3-fix 的 `logsafe` 已在 API/worker 入口生效（后端测试覆盖）；[未验证] 尚无真实 G4 运行日志 |
| aiInt | [事实] 手机上的 aiInt 是 G3-fix 构建（允许主机 127.0.0.1）；默认构建真实服务关闭 |

**更正 G3-fix 报告**：[事实] 检查时发现 G3-fix 启动的本地 API（进程启动于 15:48）一直在运行，停止命令的匹配条件没有命中它。G3-fix 中「后端停止后打开结果」那一步，服务端日志里没有对应请求，说明手机确实连不上后端（推断为 `adb reverse` 在重装 App 后失效），但当时后端并未停止。所以「离线可只读查看」的结论仍成立，「后端停止」的描述不准确。进程已于本次停止。已在 #53 补充说明。

## 2. OSS 最小权限（#50）

### 2.1 当前凭据的实际范围

[事实] 用只读探测脚本 `tools/ai-int/g4_oss_scope_probe.py` 检查 G2/G3 使用的凭据（证据：`evidence/G4/oss-scope-probe-current-key.json`）：

| 检查 | 结果 |
|---|---|
| STS GetCallerIdentity | **IdentityType = Account：这是阿里云主账号 AccessKey，不是 RAM 用户** |
| HEAD 不存在的对象：`mobile/v1/audio/`、`pocket48-summarizer/`、`pocket48-clips/`、桶根 | 全部 404（允许访问），没有前缀限制 |
| ListObjects（仅 mobile 前缀，max 1） | 允许 |
| GetBucketAcl / GetBucketInfo | 允许 |

探测只读：所有对象操作都是对随机不存在 key 的 HEAD，没有写入、读取或删除。Put/Delete 的范围无法在不写不删的前提下探测，需要按策略文档核对。

**结论**：#50 的最小权限要求不满足：G2、G3 实际使用主账号 AccessKey。

**所有者决定（2026-12-18）**：G4 不创建专用 RAM 用户，继续使用当前凭据。该门禁按所有者接受风险处理，不视为已验证。残余风险：该密钥可访问整个 Bucket（含 Web 数据）以及账号下其他云资源；仅在本机隔离实例中使用，不写入仓库、日志与报告。正式部署前仍建议改用前缀限定的 RAM 用户。[事实] 该密钥未出现在两个仓库的文件和完整 git 历史中，也未出现在本地日志和证据中（`evidence/G4/credential-scan.txt`）。

### 2.2 代码实际需要的权限

[事实] 按 `mobile/store.py` 与 `mobile/analysis.py` 的实际 SDK 调用：

| 代码操作 | OSS API | RAM Action |
|---|---|---|
| 签发客户端直传 URL（带 `x-oss-forbid-overwrite`、`x-oss-meta-*`） | PutObject | `oss:PutObject` |
| `complete` 核验对象 | HeadObject | `oss:GetObject` |
| 签发给 DashScope 的读取 URL | GetObject | `oss:GetObject` |
| 清理任务删除对象 | DeleteObject | `oss:DeleteObject` |
| 审计脚本列举 | ListObjects | 不需要（脚本在无权限时会降级提示） |

不需要：任何 Bucket 级管理权限、ACL、生命周期、列举整个 Bucket。

### 2.3 所有者操作清单

1. 在 RAM 控制台创建 RAM 用户（例如 `muke-mobile-oss-test`），只开启 OpenAPI 访问，生成 AccessKey。
2. 创建自定义策略并只授予该用户：

```json
{
  "Version": "1",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": ["oss:PutObject", "oss:GetObject", "oss:DeleteObject"],
      "Resource": ["acs:oss:*:*:pocket48-billjyc/mobile/v1/audio/*"]
    }
  ]
}
```

3. 若 Bucket 开启了 KMS 服务端加密，还需要对应 KMS 密钥的 `kms:GenerateDataKey`、`kms:Decrypt`；未开启则不需要。
4. 把新 AccessKey 写入本机文件（例如 `~/.p48-ai-int/oss.local.env`，权限 600），只告诉我路径。不要放进仓库或聊天。
5. 我用同一探测脚本复核，期望结果：mobile 前缀 HEAD 为 404，其他三个位置 403，列举与 ACL 为 403，身份类型为 RAMUser。
6. 建议：主账号 AccessKey 不再用于应用；考虑在控制台禁用或轮换。此项属于账号安全，由所有者决定。

## 3. G3 历史费用核查

证据：`evidence/G4/g3-cost-evidence.json`。

| 项目 | 结果 |
|---|---|
| 未处理的未知远端调用 | [事实] 0；`mobile-preflight.sh` 返回 0 |
| G3 任务 1 的 ASR | [事实] 403，无 task id，未受理 |
| G3 任务 2 的 ASR | [事实] 供应商任务查询：SUCCEEDED，计费时长 84 s |
| 空文件诊断 ASR | [事实] 账单显示 paraformer-v2 计费 2 次、合计 84 s，与任务 2 一致；[推断] 空文件任务已创建但计费 0 s |
| LLM | [事实] 账单 qwen3.7-plus 2 次、5,873 tokens；高光已记录 3,434，[推断] 总结为 2,439 tokens |
| 账单金额 | [事实，所有者提供] ASR 0.01 元，LLM 0.03 元，合计 **0.04 元**；OSS 未单列（预计 < 0.01 元） |
| 人工改库 | [声明] G3 中任务 1 的转写阶段被手工改为 failed（当时没有审计工具），备份保留 |

结论：G3 没有遗留的计费风险。

## 4. 样本准备

[事实] `12min.mp4` 在手机上，sha256 `e4d8939f…6381812`，261,476,002 字节，732.405 s，540×960，无旋转，H.264 约 20 fps，AAC 44.1 kHz 双声道，音视频起点都是 0。完整元数据：`evidence/G4/sample-12min-metadata.json`。原视频未提交。

## 5. 人工质量基准

[事实] `G4-sample-annotation.md` 已补全样本信息、规则、空白标注表与判定口径。**人工标注未开始**。本机准备了不含模型输出的辅助材料（有声片段时间表、每 15 秒缩略图），在 `/tmp/g4-sample/review/`，不提交。质量评估状态：待验证。

## 6. 一次完整任务的费用预估

### 6.1 当前配置与单价

[事实] ASR `paraformer-v2`，0.00008 元/秒（所有者提供）。LLM `qwen3.7-plus`，原价输入 2 元/百万 token、输出 8 元/百万 token，目前限时 8 折（所有者提供）。G3 账单按 token 计费（5,873 tokens 计 0.03 元），[推断] 该 MaaS 地址按 token 计费，不是按时长。估算一律用**原价**，不计折扣和缓存命中。

[推断] G3 高光调用的 completion 2732 tokens 超过代码设置的 1536 输出上限，返回的 completion 应计入了思考 token，按输出价计算。

### 6.2 调用次数与用量

[推断] 依据代码分块规则（每块 ≤ 6400 字节且 ≤ 360 s）和 G3 的实测比例：

| 步骤 | 预计 | 保守上限 |
|---|---|---|
| ASR | 1 次提交，约 732 s | 1 次（不重投） |
| 总结 | 3 个叶节点 + 1 次合并 = 4 次 | 每节点最多 3 次 → 约 12 次 |
| 高光 | 3 个块各 1 次 | 每块最多 2 次 → 6 次 |
| LLM 输入 | 约 2 万 token | 约 5 万 |
| LLM 输出（含思考） | 约 3 万 token | 约 8 万 |
| OSS | 1 次 PUT（约 5 MB）、少量 HEAD/GET、1 次删除，存储不超过 1 天 | 不足 0.01 元 |

### 6.3 金额（原价）

| 情形 | ASR | LLM | 合计 |
|---|---|---|---|
| 预计 | 0.06 元 | 0.04 + 0.24 = 0.28 元 | **约 0.34 元** |
| 保守上限（重试全部用满） | 0.06 元 | 0.10 + 0.64 = 0.74 元 | **约 0.80 元** |
| 代码硬上限 | 0.06 元 | 总结与高光各 60 万预留 token，全按输出价约 9.6 元 | **超过 5 元** |

参照：G3 的 90 s 样本实际为 0.04 元，按时长线性放大到 732 s 约 0.33 元，与预计值一致。

[推断] 正常路径远低于 5 元，但代码硬上限本身不能保证。G4-B 时沿用 G3 的数据库监控脚本，阈值设为「总结与高光合计调用 > 20 次，或预留 token 合计 > 20 万」时立即停止 worker（20 万 token 按原价输出约 1.6 元，加 ASR 后约 1.7 元）。停止后在途调用会变成 unknown，按现有规则冻结、不重投。

## 7. 真实付费门禁

| 条件 | 状态 |
|---|---|
| OSS 专用 RAM 最小权限已验证 | ⚠️ 未验证；**所有者决定沿用当前凭据并接受风险**（§2） |
| 测试与生产隔离 | ✅ 独立库、端口、维护目录；旧服务开关关闭（OSS 凭据与 Web 共用，见上） |
| G3 历史费用与未知远端任务已核查 | ✅ 未知调用 0；账单合计 0.04 元，与记录一致 |
| 12min.mp4 样本已准备 | ✅ |
| 独立人工质量基准已准备 | ⚠️ **所有者豁免**（2026-12-18）；高光与总结质量改为结果出来后的人工审核，报告标注「非独立基准」，不计算独立 Precision/Recall |
| 单次完整分析保守预估 ≤ 5 元 | ✅ 约 0.80 元（原价）；外部守护上限约 1.7 元 |
| 无自动重复提交或诊断性付费请求 | ✅ |
| 所有者最终放行 | ❌ |

**历史快照：G4-B 当时 BLOCKED。状态已由 2026-12-18 所有者明确授权更新；当前为 AUTHORIZED / NOT STARTED。**

## 8. 需要所有者完成

1. **已完成：** 所有者已明确批准 G4-B；当前不再等待放行。

## 9. 本轮新增与更新

- 新增只读探测脚本 `tools/ai-int/g4_oss_scope_probe.py`。
- 新增证据：`evidence/G4/` 下 4 个文件（无密钥、无媒体）。
- 更新 #50（主账号 AccessKey 证据与所有者决定）、#53（G3-fix 离线证据更正）。
- 未修改生产代码；未发起任何模型调用；对 DashScope 只做了 1 次免费的任务状态查询；对 OSS 只做了只读探测。


## 10. G4-A 收口与 G4-B 授权状态更新（2026-12-18）

本节为当前有效状态，优先于本文较早时间点的历史快照。

### 10.1 G4-A 最终审核

**结论：PASS WITH NOTES。** ChatGPT 已审阅 Backend 费用账本修复提交与 G4-A 证据，认可 G4-A 进入收口状态。依据：

- Backend 修复提交：`c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0`（分支 `chore/ai-int-g0-prep`；未合并 main）。
- 新增统一 ASR+LLM CNY 预算账本，默认/最大限额 5.00 元，调用前原子预留、unknown 冻结、重启恢复、账本异常 fail-closed。
- 修复标准 API CLI 缺失导入。
- 隔离环境重建、migration 043、权限收紧；后端全量测试报告为 647 passed / 4 skipped / 0 failed。
- 2026-12-18 BSS 当日账单已对账；旧 G4 归属 qwen 费用约 0.089864 元。旧任务最终状态与调用次数仍不可恢复。
- 主账号 AccessKey 是所有者接受的安全例外，不得误标为 OSS 最小权限通过；事前人工标注按所有者决定豁免。

上述测试数字来自已归档实施证据；本次审核未独立重跑全量测试，也未执行任何真实模型调用。

### 10.2 所有者授权（当前有效）

所有者已于 2026-12-18 明确批准启动 AI-INT G4-B：

- 输入样本：`12min.mp4`，SHA-256 `e4d8939f402772275cdc7adfd0d12e2e15a8486ae919ac30797d06c1e6381812`。
- ASR：`paraformer-v2`；LLM：`qwen3.7-plus`。
- 最多创建 1 个新 job，最多执行 1 次端到端真实分析。
- 新增累计费用授权上限：CNY 5.00（ASR、总结、高光共享同一账本，不按阶段分别计算）。
- 任何付费调用结果未知、超时、断连、usage 缺失或 Worker 中断：冻结预算并停止；禁止自动重试、换幂等键、创建第二个 job、人工核销或释放 unknown。
- D1 主账号 AccessKey 例外和 D2 事前人工标注豁免继续有效。
- 不授权生产部署、main 合并、正式发布、生产数据库操作、Bucket/IAM/ACL 变更或超出本次单任务的工作。

### 10.3 当前状态与下一门禁

| 门禁 | 当前状态 | 通过条件 |
|---|---|---|
| G4-A | **PASS WITH NOTES** | 以 G4-A 修复证据与本节记录为准 |
| G4-B 授权 | **PASS** | 所有者明确授权已取得 |
| G4-B 环境/预算前置检查 | **部分 PASS** | 现场核验 Backend commit、API/Worker 同版本、隔离环境、migration 043、账本为零、preflight、样本 hash、设备及模型配置 |
| G4-B 真实任务 | **NOT TESTED / BLOCKED** | 前置门禁全部通过后，最多一个 job |
| G4-B 结果/费用/真机证据 | **NOT TESTED** | 真实任务后按执行提示词完整归档；账单未出账标记 pending |
| G4-C | **NOT STARTED** | G4-B 完成并经审核后另行安排，不包含在本次授权内 |

2026-12-18 TRAE CN 实际执行在付费前置门禁停止：发现高光 429 与格式失败的自动付费重试路径；供应商单次计费硬上界亦未证明。ChatGPT 已只读复核 Backend `c72c00f` 相关源码，确认高光重试缺陷。真实调用 0、job 0、上传/OSS 0、新增费用 ¥0。详见 `G4-B-preflight-blocker-report.md` 与 Issue #56。原授权继续有效，但在独立修复和重新门禁通过前不得执行。

## 11. G4-C / G4-C-R 当前状态更新（2026-12-18）

本节为当前最新状态，优先于 §10.3 的历史快照。

### 11.1 G4-C 联合联调（零付费）

- 结论：**PASS WITH NOTES**，证据已合入 Android main（PR #57，`G4-C-*.md` 与 `evidence/G4C/`）。
- 固定 Backend Commit `19ff52bfffc104b8e8a3bc44d6944570a0937c2d`；设备 HUAWEI NOH-AN00 / Android 12 / API 31；APK SHA-256 `51fa9df7...6922`。
- 实测通过：隔离 API/Health/Migration 043、HTTPS 终止代理与证书校验、明文 403/代理覆盖 XFP、Host 白名单、Token 鉴权/过期/重登、不存在任务的安全 404/503、独立 Worker 启动/重启/资源释放、Android 登录/错误 Host 拒绝/断网恢复、Provider 0 调用、预算账本不变、生产 DB SHA-256 不变。
- 登记的 3 个后端问题（标准 Worker 入口、loopback 代理头信任、Preflight WAL 只读边界）已由 G4-C-R 整改。

### 11.2 G4-C-R 后端整改（历史快照：提交时 PR #2 尚未合并；当前合并与合并后复验见 §12）

- Backend 分支 `fix/ai-int-g4c-r-runtime-safety` @ `8617532b8455889609b6fd82e45a5e3c172bfa4f`（提交 `965af67` 整改、`3be0a1e` CI、`8617532` G4-C-R-BUGFIX-01）；PR #2：<https://github.com/billjyc/pocket48-summarizer/pull/2>（OPEN，未合并）。
- G4CR-01 正式 MobileWorker 入口：**PASS**（`WORKER_MODE=all|web|mobile`、`pocket48-mobile-worker`、API 不启动 MobileWorker、单实例锁、ready/信号/意外退出/重启冻结）。
- G4CR-02 HTTPS 反向代理信任边界：**PASS**（`TRUSTED_PROXY_IPS` 白名单、uvicorn `proxy_headers=False`、重复/多值头 fail closed、Host 禁止 `*`、Cookie Secure 测试、部署文档 §9）。
- G4CR-03 SQLite WAL Preflight：**PASS**（`mode=ro` 单只读快照读取 WAL、不删 WAL/不 checkpoint、预算账本一致性/guard/calling-unknown、实例 schema 检查、锁定/损坏 fail closed；旧 G4-C 隔离库复验 exit 0 且主库哈希不变；部署文档 §10）。**G4-C-R-BUGFIX-01**：强制 `schema_migrations` 存在 043，仅 042/缺 043 数据库一律 exit 3 fail closed，不再通过缺少预算表放行；新增 7 个临时 SQLite 用例。
- 付费安全复验：**PASS**（33 passed；新增语义失败与手动 retry/重启原 call key 用例；429/JSON/schema/语义/截断/timeout/5xx/usage 缺失/restart/lease/App 恢复均最多一次供应商请求；Web 原重试回归通过）。
- 供应商计费核验：官方文档确认 `qwen3.7-plus` 最大输出 131072（思考/非思考）、最大思维链 262144；`max_completion_tokens` 限制思维链+回答且超限停止；思考 Token 按输出 Token 计费；北京输入≤256k 输出 8 元/百万 token；`65536` 是应用 ceiling 而非供应商硬上限。未检索到“+10 token 容差”官方原文，保留防御性预留并标 NOT VERIFIED。证据：`evidence/G4CR/vendor-billing-evidence.md`。
- 测试与 CI：BUGFIX-01 后全量 **722 passed / 0 failed / 0 skipped / 2 warnings**（本地 86.50s）；此前基线 715 passed；GitHub Actions CI run `50328737085` **success**（715 passed）；BUGFIX-01 提交 `8617532` CI run `50330939619` **success**（2m25s，722 passed）；变更文件 Ruff 通过；compileall/node/bash/部署文件检查通过。
- 零付费与安全：真实 ASR/LLM 0 次、新增费用 ¥0、无上传/OSS、生产 DB/配置未修改、未部署、未合并 main、G4-C 真实重排未启动。
- 完整报告：`G4-C-R-implementation-report.md`；证据目录：`evidence/G4CR/`；进度：`G4-progress.md`。

### 11.3 阻断状态判断

- **G4-B 仍为 BLOCKED / NOT VERIFIED**：合并后零付费复验已完成（见 §12，PASS WITH NOTES），但仍未执行真实分析、未获所有者最终放行；不得宣称已解锁。
- **G4-C 真实缓存重排/真实业务验收仍未开始、未获准启动**：等待 G4-B 真实结果缓存、文档 PR #60 审核确认与所有者单独授权。
- 生产迁移前置：部署新版本前需在 `/etc/pocket48-summarizer/app.env` 显式配置 `TRUSTED_PROXY_IPS=127.0.0.1` 与 `WORKER_MODE=all`（或显式 `web`）；本阶段未修改生产配置。

## 12. G4-C-R 合并后零付费复验（2026-12-19，PASS WITH NOTES）

- 基线：Backend main `48a7264bfd7cdd5d396eafb8ddec5c043ff4840b`（PR #2 合并，树与审核头 `8617532` 一致）；Android main `b445c4007af0aca940c8b26f26cd63e2d8f2b82e`（PR #59 已合并）；Backend 工作区干净，Android tracked 干净（既存未跟踪 `data/` 未触碰）。
- 合并后 main CI：run `50331703392` success（722 passed in 93.85s）。
- 独立运行时复验（临时 SQLite/目录/端口，Mock OSS/DashScope，无真实凭据）：**27/27 PASS**；G4CR-V01 数据库/Migration 043（042/缺 043/缺表/账本不一致/锁定/损坏/不可读 fail closed，043 正常、WAL 读取且不修改、不自动迁移）；G4CR-V02 Worker（专用入口、单实例、ready、SIGTERM/SIGINT、启动失败、重启 calling→unknown、API 不启动 Worker、同配置同库）；G4CR-V03 HTTPS（可信代理通过、直接 HTTP 阻断、重复头忽略、非法 Host 400、Cookie Secure、非可信伪造无效、默认不信任、uvicorn 隐式信任关闭）。
- 门禁测试：Preflight 相关 45 passed、Worker 生命周期 14 passed、HTTPS 15 passed、付费安全 65 passed；完整 pytest **722 passed / 0 failed / 0 skipped / 2 warnings**（87.28s）；变更范围 Ruff 通过、compileall/bash/node 通过；全仓 Ruff 仍有 70 条历史基线告警（非本次引入）。
- 新发现：VERIFY-F01（非阻塞：Worker 启动失败日志显示 `ConfigurationError: configuration_error` 隐藏具体原因；exit1/无 ready 正确）；V-Note-1（建议 043 精确匹配 `043_mobile_budget.sql`，当前无实际误放行路径）；供应商 10-token 容差仍 NOT VERIFIED。
- 实际费用：真实 ASR/LLM/OSS 0 次、上传 0、真实任务 0、新增费用 **¥0**；生产 DB 前后 SHA-256 `240e43d9...9e2c` 且 mtime 不变。
- 结论：**PASS WITH NOTES**；**G4-B 仍 BLOCKED / NOT VERIFIED**；**G4-C 真实缓存重排未启动**；未宣称真机/生产 VERIFIED；不自动合并/部署/发布。完整报告：`G4-C-R-merge-verification-report.md`；证据：`evidence/G4CR/verify/`。

## 13. G4-B FINAL GATE 最终付费前置门禁复核（2026-12-19，FAIL / NOT READY）

- 基线：Backend main `48a7264bfd7cdd5d396eafb8ddec5c043ff4840b`（CI 50331703392 success）；Android main `a90db260cc77446deb82336db4221d4c7d447f83`（PR #60 已合并）。
- 结论：**FAIL / NOT READY；不建议现在进入真实分析**；严格零付费，新增费用 **CNY 0.00**，真实 ASR/LLM 0 次、任务 0、上传 0、OSS 写入/删除 0。
- A 供应商计费依据 **PASS**：官方文档（2026-12-19 获取，qwen3.7-plus）：输入 2 元/输出 8 元每百万 token（北京≤256k）；reasoning tokens 按输出计费且计入 `completion_tokens`；最大输出 131072、最大思维链 262144；`max_completion_tokens` 含思维链+回答，支持 Qwen3.5-Plus 及之后；**官方原文确认最多 10 token 误差** → 单次可计费输出硬上界 = 请求值+10；`65536` 仅应用 ceiling；summary 2048→2058、highlight 1536→1546。
- B Backend 安全基线 **PASS**：main 合并、migration 043、Preflight、Worker 单实例、HTTPS 可信代理、付费单次执行、无重投、账本超预算阻断；完整 pytest 722 passed / 0 failed / 0 skipped；main CI success。
- C 隔离环境 **PASS**：全新临时目录 0700/env 0600/密钥为空/新 DB migration 43/账本 5 CNY 全零/Preflight 0；API/Worker 同配置同 DB；生产 DB SHA-256 前后一致、mtime 未变。
- D Android/样本 **PASS**：NOH-AN00 Android 12；aiInt `1.0-aiint`；APK 本地=设备 SHA `51fa9df7...6922`；证书一致；`AI_ALLOWED_HOST=127.0.0.1` 精确门禁、仅 HTTPS；`12min.mp4` 261,476,002 / `e4d8939f...6381812` 匹配。
- E OSS 权限 **FAIL / NOT VERIFIED**：只读探测身份为主账号 Account（非 RAM）；mobile 前缀 HEAD/List allowed，但 Web 相关前缀与桶根 HEAD、ACL/Info 均 allowed；Put/Delete 无法无破坏验证；最小权限不满足（历史所有者风险例外不构成技术 PASS）。
- 一次性任务保护 **NOT VERIFIED**：同幂等键并发/重放与同上传二次绑定有效；但无全局单 job 硬限制（`check_queue` own active<2），换幂等键+新上传仍可创建第二任务；依赖流程控制与前后计数核对。→ 列为主要阻塞项，需整改或所有者明确接受。
- 完整报告：`G4-B-final-paid-gate-report.md`；证据：`evidence/G4B-final-gate/`。等待 ChatGPT 审核与所有者确认；不自动启动 G4-B/G4-C 真实流程。

## 14. G4-B 20261219 真实联调与 Issue #56 收尾（2026-12-19）

- 执行依据：所有者确认「确认执行本次 G4-B 真实联调」（最多 1 个真实任务、CNY 5.00、unknown 不重试）；`G4-B-execution-prompt.md` 已按无重试不变量补充修订说明。
- 基线：Backend `e04fbcb`（PR #1/#2/#3 已合并）→ `669dbb2` → `d118d70`；Android 文档证据 `1d16c18`。
- 真实执行结果 **FAIL**：唯一 job `job_f427485c...` 到达 `partial_failed` / `summary_invalid` / `result_version=0`；ASR 1 次成功、总结 LLM 3 次（n0 completion 2046、n1 completion 2048，均 `summary_invalid`）、高光 0 次未启动；4 笔调用全部 `settled`，无 unknown、无自动重试、无第二任务；记账 CNY 0.104301。
- 根因与修复：G4B-RUN-I01 输出 2048 上限截断 → `669dbb2` 提升至 8192 并同步预算预留/测试；G4B-RUN-I04 诊断缺口 → `d118d70` 记录 `mobile_summary_nodes.error_code` 安全诊断码与 worker 阶段失败日志。
- 验证：`test_paid_call_safety.py` 33 passed；Backend 完整 pytest **744 passed / 0 failed / 0 skipped**；生产 Web DB SHA-256 未变；CI `669dbb2` run `50442860047` success，`d118d70` run `50443866770` success。
- Issue #56：8 项整改范围全部完成并核验；执行提示词、G4 门禁与状态文档已更新；已发布核验评论并关闭 issue。原 ONEJOB 授权已消费、账本保留，后续真实联调需所有者另行授权。
- 详细报告：`G4-B-execution-report.md`；证据：`evidence/G4B-real-run-20261219/`。
