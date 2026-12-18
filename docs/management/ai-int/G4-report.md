# AI-INT G4 联合验收报告

关联 #46 #50 #51 #52 #53 #54。

| 范围 | 结论 |
|---|---|
| G4-A 无付费准备 | **PASS WITH NOTES**（费用账本/API入口/隔离环境修复已完成；保留主账号凭据安全例外与历史状态不可恢复说明） |
| G4-B 真实执行 | **FAIL（付费前置门禁阻断） / NOT TESTED**（真实调用 0；新增费用 ¥0；详见 `G4-B-preflight-blocker-report.md`） |
| G4-C 缓存与安全复验 | 未开始（依赖 G4-B） |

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
