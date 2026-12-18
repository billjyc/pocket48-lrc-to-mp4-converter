# AI-INT G4 联合验收报告

关联 #46 #50 #51 #52 #53 #54。

| 范围 | 结论 |
|---|---|
| G4-A 无付费准备 | 完成，有阻塞项（见门禁表） |
| G4-B 真实执行 | **BLOCKED**（#50 未满足、人工标注未完成、费用证据缺口、未获最终放行） |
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

**结论**：#50 不满足，而且比原先记录的更严重：G2、G3 实际使用主账号 AccessKey。建议把 #50 提升为 P1。[事实] 该密钥未出现在两个仓库的文件和完整 git 历史中，也未出现在本地日志和证据中（`evidence/G4/credential-scan.txt`）。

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
| G3 任务 1 的 ASR | [事实] 403 `AllocationQuota.FreeTierOnly`，无 task id；[推断] 未受理，不计费 |
| G3 任务 2 的 ASR | [事实] 用免费的任务状态查询确认：SUCCEEDED，供应商记录计费时长 **84 s** |
| G3 手动诊断请求 | [事实] 3 次空 `file_urls` 提交：403、400、200。最后一次 200 很可能创建了远端任务，但当时没有记录 task id，**状态与是否计费无法核实**。[推断] ASR 按音频时长计费，没有音频应为 0，但不能当作已证实 |
| LLM 总结 | [事实] 1 次调用；**usage 未记录**（当时的构建还没有 042 迁移）；预留上限 6531 tokens。不能视为 0 |
| LLM 高光 | [事实] 1 次调用：prompt 702 + completion 2732 = 3434 tokens |
| 未处理的未知远端调用 | [事实] 0；`mobile-preflight.sh` 返回 0 |
| 人工改库 | [声明] G3 中任务 1 的转写阶段被手工从 unknown 改为 failed（当时没有审计工具），备份保留 |
| 实际账单 | **缺口**：Agent 无法访问账单 |
| 估算 | [推断] ASR 84 s 按 0.00008 元/秒约 0.007 元；LLM 合计约 1 万 token 以内，预计不足 0.1 元。单价未核实 |

需要所有者核对：DashScope 与 OSS 账单中 2026-12-18 14:20–15:05（CST）的明细，确认 paraformer-v2 的计费秒数、是否有一个无音频的任务产生费用，以及 qwen3.7-plus 的实际 token 与金额。

## 4. 样本准备

[事实] `12min.mp4` 在手机上，sha256 `e4d8939f…6381812`，261,476,002 字节，732.405 s，540×960，无旋转，H.264 约 20 fps，AAC 44.1 kHz 双声道，音视频起点都是 0。完整元数据：`evidence/G4/sample-12min-metadata.json`。原视频未提交。

## 5. 人工质量基准

[事实] `G4-sample-annotation.md` 已补全样本信息、规则、空白标注表与判定口径。**人工标注未开始**。本机准备了不含模型输出的辅助材料（有声片段时间表、每 15 秒缩略图），在 `/tmp/g4-sample/review/`，不提交。质量评估状态：待验证。

## 6. 一次完整任务的费用预估

### 6.1 当前配置

[事实] ASR `paraformer-v2`（录音文件识别，按音频时长计费）；总结与高光 `qwen3.7-plus`，经 `llm-…cn-beijing.maas.aliyuncs.com/compatible-mode/v1` 调用；G3 高光调用的 completion 2732 tokens 超过代码设置的 1536 输出上限，[推断] 返回的 completion 计入了思考 token，应按思考模式输出价估算。

[未验证] 单价。Agent 无法查询价目表，以下用保守假设：ASR 0.00008 元/秒；LLM 输入 0.0024 元/千 token、输出 0.0096 元/千 token（取较高档位）。**另外，该 MaaS 专属地址若是按时长计费的独占部署，而不是按 token 计费，下面的估算不适用，请所有者确认。**

### 6.2 调用次数与用量

[推断] 依据代码的分块规则（每块 ≤ 6400 字节且 ≤ 360 s）和 G3 的实测比例（90 s 样本：总结 1 次，高光 prompt 702 tokens）：

| 步骤 | 预计 | 保守上限 |
|---|---|---|
| ASR | 1 次提交，约 732 s | 1 次（不重投） |
| 总结 | 3 个叶节点 + 1 次合并 = 4 次 | 每个节点最多 3 次 → 约 12 次 |
| 高光 | 3 个块各 1 次 | 每块最多 2 次 → 6 次 |
| LLM 输入 | 约 2 万 token | 约 5 万 |
| LLM 输出（含思考） | 约 3 万 token | 约 8 万 |
| OSS | 1 次 PUT（约 5 MB 音频）、少量 HEAD/GET、1 次删除，存储不超过 1 天 | 不足 0.01 元 |

### 6.3 金额

| 情形 | ASR | LLM | 合计 |
|---|---|---|---|
| 预计 | 0.06 元 | 0.34 元 | **约 0.4 元** |
| 保守上限（重试全部用满） | 0.06 元 | 0.89 元 | **约 1.0 元** |
| 代码硬上限 | 0.06 元 | 总结与高光各 60 万预留 token，按输出价约 11.5 元 | **超过 5 元** |

[推断] 正常路径远低于 5 元，但代码的硬上限本身**不能**保证不超过 5 元。G4-B 时需要外部守护：沿用 G3 的数据库监控脚本，把阈值设为「总结与高光合计调用 > 20 次，或预留 token 合计 > 20 万」时立即停止 worker（20 万 token 按输出价约 1.9 元）。停止后在途调用会变成 unknown，按现有规则冻结、不重投。

## 7. 真实付费门禁

| 条件 | 状态 |
|---|---|
| OSS 专用 RAM 最小权限已验证 | ❌ 当前是主账号 AccessKey；等待所有者创建 RAM 用户（§2.3） |
| 测试与生产隔离 | ✅ 独立库、端口、维护目录；旧服务开关关闭（OSS 凭据待替换后才完全满足） |
| G3 历史费用与未知远端任务已核查 | ⚠️ 未知调用 0；ASR 84 s 已核实；总结 usage 缺失、1 次诊断任务无法核实、账单未看 |
| 12min.mp4 样本已准备 | ✅ |
| 独立人工质量基准已准备 | ❌ 待所有者标注 |
| 单次完整分析保守预估 ≤ 5 元 | ✅ 约 1.0 元（单价待确认；MaaS 计费方式待确认；需外部守护） |
| 无自动重复提交或诊断性付费请求 | ✅ 代码路径：未知结果不重投（G3-fix 测试）；本轮不发诊断请求；G4-B 只提交一次 |
| 所有者最终放行 | ❌ |

**G4-B：BLOCKED。**

## 8. 需要所有者完成

1. 按 §2.3 创建 RAM 用户与前缀策略，把新密钥文件路径告诉我。
2. 核对 G3 时段账单（§3），特别是总结调用费用和那次空文件 ASR 任务。
3. 确认 qwen3.7-plus（经该 MaaS 地址）与 paraformer-v2 的实际单价，以及 MaaS 地址是按 token 还是按时长计费。
4. 完成 `G4-sample-annotation.md` 的人工标注（至少 5 条应推荐、3 条不应推荐、话题、事实与人名）。如有本场字幕或弹幕文件，请提供。
5. 确认判定口径（§4 of annotation 文件）。
6. 以上完成后给出 G4-B 最终放行。

## 9. 本轮新增与更新

- 新增只读探测脚本 `tools/ai-int/g4_oss_scope_probe.py`。
- 新增证据：`evidence/G4/` 下 4 个文件（无密钥、无媒体）。
- 更新 #50（主账号 AccessKey 证据）、#53（G3-fix 离线证据更正）。
- 未修改生产代码；未发起任何模型调用；对 DashScope 只做了 1 次免费的任务状态查询；对 OSS 只做了只读探测。
