# AI-INT G2 OSS 上传链路验证报告（2026-12-19 最终同步）

关联 Issue：#46、#50、#51、#52。

结论：
- **上传链路流程：PASS WITH NOTES**（基于已完成并归档的真实 OSS 历史验证证据 + 最终隔离 Mock 测试；本阶段未新增真实 OSS 写入）。
- **安全门禁：OSS 最小权限 FAIL / NOT VERIFIED（所有者风险接受，Issue #50 已关闭）**。风险接受不等于 OSS 已满足最小权限，不得改写为最小权限 PASS。

## 1. 前置条件核对

| 前置条件 | 状态 | 说明 |
|---|---|---|
| 已确认 OSS 测试环境 | **NOT SATISFIED** | 仍为共享 Bucket `pocket48-billjyc`（含 Web `pocket48-summarizer/`、`pocket48-clips/` 前缀），非独立测试 Bucket |
| 已确认私有 Bucket | PASS（历史只读探测） | Bucket ACL private，匿名 GET 403（见 G2-report） |
| 已确认地域 | PASS（历史只读探测） | `oss-cn-beijing`，与 endpoint/`MOBILE_OSS_REGION` 一致 |
| 已确认权限最小化 | **FAIL / NOT VERIFIED** | 历史证据确认凭据为主账号 AccessKey（STS `IdentityType=Account`，非 RAM 用户），可访问其他前缀、桶根、ListObjects、GetBucketAcl/Info；见 `G4-report.md`、`G4-B-final-paid-gate-report.md`、`evidence/G4/oss-scope-probe-current-key.json` |
| #50 处理状态 | **CLOSED（所有者风险接受）** | 所有者已决定沿用现有主账号 AccessKey 进行隔离测试，不创建专用 RAM 用户；按风险例外记录，不重新要求更换 Access Key；生产环境仍建议最小权限 |
| 隔离测试账号 / 不开启模型分析 | PASS（历史 G2） | 隔离库、upload-only 模式，`MOBILE_ANALYSIS_ENABLED=false`，DashScope/LLM 密钥为空 |

本阶段**没有执行新的真实 OSS Put/Delete**，也没有修改 Bucket、RAM/ACL、生产凭据或生产配置；未重新开启 #50。

## 2. 验证证据分层

### 2.1 真实 OSS 上传验证（历史证据，真实云服务）

来源：`G2-report.md` 与 `evidence/G2/`（2026-12-18，Backend `chore/ai-int-g0-prep` @ `9e9f594`；Android harness `tools/ai-int/g2_upload_harness.py`）。矩阵 18 项全部 PASS：

- 60 秒自制 AAC/M4A 样本，44.1/48 kHz × 单/双声道 4 种格式：declare 200 → 直传 OSS PUT 200 → complete 200（`checksum_scope=oss_content_md5`，complete 重放一致）。
- 同 Idempotency-Key 重复声明返回同一 upload_id；同 key 不同请求体 409 `idempotency_conflict`。
- 不支持采样率 22050 → 422 `unsupported_audio`，未访问 OSS。
- 上传中途断网 → complete 409 `upload_missing`（可重试）；同一授权重传后 complete 200。
- MD5/大小/声明不一致 → OSS 400 `InvalidDigest`，对象未生成，complete 409。
- 签名过期后 PUT 403；同 key 重新声明得到同一 upload_id 新 URL，重传与 complete 成功。
- 其他账号 complete/cancel 返回 404。
- 创建分析任务返回 503 `worker_unavailable`，job=0（无 ASR/LLM 调用）。
- 取消（PUT 前/后/核验后）DELETE 204，之后 complete 410。
- 自动清理与审计只针对数据库登记且属于 `mobile/v1/audio/` 的测试对象；最终前缀下对象数 0。
- 音频仅客户端直传 OSS，后端只处理 JSON；日志无凭据/签名命中。

补充证据：2026-12-19 G4-B-R3 真实联调（Backend `ff078ac`、Android `cd909e1`）也通过真实 OSS 完成一次授权对象上传、complete 核验与 Worker 自动清理（`bound → deleted`，最终前缀对象 0）；该次包含后续分析任务，不计入本轮 G2 费用。

### 2.2 最终代码隔离测试（Mock/Fake，非真实 OSS）

- 最终 main `3842395` 上执行 Backend 全量：**765 passed, 4 skipped, 0 failed**；P1 定向 **98 passed**；ASR/分类/核销/联合子集 **21 passed**。
- 覆盖上传声明/核验/取消、幂等、账号隔离、OSS 故障映射、upload-only 能力与清理逻辑；使用 Fake store / Mock HTTP，**不能替代真实 OSS 验证**。
- 代码差异核对：G2 历史基线后，上传路径未发生破坏性修改；PR #5 仅收紧人工核销白名单，PR #6 仅调整 ASR pre-send 错误分类与测试。本阶段真实 OSS 重跑状态：**NOT TESTED**。

## 3. 必须确认项对照

| 要求 | 结论 |
|---|---|
| 上传过程中不经过 API/Worker 中转音频 | PASS（历史真实 OSS 证据：后端只处理 JSON，客户端直传 OSS） |
| 不创建 ASR 任务 / 真实分析 Job / 模型调用 | PASS（历史 G2：job=0，ASR/LLM 调用 0） |
| 只允许访问授权测试对象前缀 | 代码强制 `mobile/v1/audio/` 前缀（sign/head/delete/read 校验）；实际凭据权限超出该前缀（#50 风险已接受，非技术 PASS） |
| 删除仅针对本次测试创建且已登记对象 | PASS（历史 G2：最终前缀对象 0；未运行全表删除工具；G3-fix 后审计脚本默认只读、单对象确认删除） |

## 4. 历史整改建议（仅记录，不重新开启 #50）

> 所有者已明确当前隔离测试沿用现有 AccessKey 并接受风险，不要求本轮更换。以下为生产启用前仍应评估的最小权限方案，不在本阶段执行。

1. 生产前优先创建独立私有测试 Bucket 或专用 RAM 用户，仅授予 `acs:oss:*:*:pocket48-billjyc/mobile/v1/audio/*` 的 `oss:PutObject`、`oss:GetObject`、`oss:DeleteObject`，不授予 ListObjects/GetBucketAcl/GetBucketInfo。
2. `scripts/mobile_oss_audit.py` 只做只读审计或显式单对象删除，不在共享库运行全表删除。
3. 正式部署前轮换历史主账号 AccessKey 或启用受限凭据；不在报告/日志/仓库输出密钥或签名。
4. 若继续沿用风险例外，必须保持 **FAIL / 所有者接受风险** 的结论，不得改写成最小权限 PASS。

## 5. 费用与风险

- 本阶段真实 OSS 调用 0 次，新增费用 **CNY 0.00**；历史 G2 OSS 保持约 9.5 MB 不到 30 分钟，实际账单未从阿里云控制台核对（pending）。
- 风险：测试凭据为主账号 AccessKey，权限覆盖整个 Bucket 与账号其他资源；仅限所有者本机隔离实例使用，不进入仓库/日志/报告；#50 按所有者风险接受关闭，但技术最小权限仍为 FAIL/NOT VERIFIED。
- 最终结论：G2 流程 **PASS WITH NOTES**（历史真实 OSS 证据 + 最终 Mock 测试）；真实云重跑 **NOT TESTED**；OSS 最小权限技术门禁未通过（风险已接受）。G3/G4 真实付费仍需原有授权与费用门禁，不因本轮测试或风险接受自动放行。
