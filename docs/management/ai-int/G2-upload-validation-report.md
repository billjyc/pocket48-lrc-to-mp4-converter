# AI-INT G2 OSS 上传链路验证报告（2026-12-19 收尾）

关联 Issue：#46、#50、#51、#52。

结论：**BLOCKED（安全门禁 #50 未满足）**；上传链路流程本身为 **PASS WITH NOTES**（基于已完成并归档的真实 OSS 验证证据 + 当前代码隔离测试；本轮未新增真实 OSS 写入）。

## 1. 前置条件核对

| 前置条件 | 状态 | 说明 |
|---|---|---|
| 已确认 OSS 测试环境 | **NOT SATISFIED** | 仍为共享 Bucket `pocket48-billjyc`（同时含 Web `pocket48-summarizer/`、`pocket48-clips/` 前缀），非独立测试 Bucket |
| 已确认私有 Bucket | PASS（历史只读探测） | Bucket ACL private，匿名 GET 403（见 G2-report） |
| 已确认地域 | PASS（历史只读探测） | `oss-cn-beijing`，与 endpoint/`MOBILE_OSS_REGION` 一致 |
| 已确认权限最小化 | **FAIL / NOT VERIFIED** | 凭据为阿里云**主账号 AccessKey**（STS `IdentityType=Account`，非 RAM 用户），可访问其他前缀、桶根、ListObjects、GetBucketAcl/Info；见 #50 评论、`G4-report.md`、`G4-B-final-paid-gate-report.md` 与 `evidence/G4/oss-scope-probe-current-key.json` |
| 隔离测试账号 / 不开启模型分析 | PASS（历史 G2） | 隔离库、upload-only 模式，`MOBILE_ANALYSIS_ENABLED=false`，DashScope/LLM 密钥为空 |

因此本轮**没有执行新的真实 OSS Put/Delete**，避免继续使用超范围主账号凭据写入共享 Bucket；也没有修改 Bucket、RAM/ACL 或生产凭据。

## 2. 验证证据分层

### 2.1 真实 OSS 上传验证（历史证据，真实云服务）

来源：`G2-report.md` 与 `evidence/G2/`（2026-12-18，Backend `chore/ai-int-g0-prep` @ `9e9f594`；Android harness `tools/ai-int/g2_upload_harness.py`）。矩阵 18 项全部 PASS：

- 60 秒自制 AAC/M4A 样本，44.1/48 kHz × 单/双声道 4 种格式：declare 200 → 直传 OSS PUT 200（约 0.73 MB）→ complete 200（`checksum_scope=oss_content_md5`，大小一致，complete 重放一致）。
- 重复声明（同 Idempotency-Key 同请求体）返回同一 upload_id；同 key 不同请求体 409 `idempotency_conflict`。
- 不支持采样率 22050 → 422 `unsupported_audio`，未访问 OSS。
- 上传中途断网（发送部分字节后断开）→ complete 409 `upload_missing`（可重试）；同一授权重传后 complete 200。
- MD5 不匹配 / 大小不匹配 / 声明 MD5 对应其他内容 → OSS 400 `InvalidDigest`，对象未生成，complete 409。
- 签名过期后 PUT 403 `AccessDenied`；同 key 重新声明得到同一 upload_id 的新 URL，重传与 complete 成功。
- 其他账号 complete/cancel 均返回 404。
- 创建分析任务返回 503 `worker_unavailable`，数据库 job 数为 0（无 ASR/LLM 调用）。
- 取消（PUT 前 / PUT 后 complete 前 / 已核验后）DELETE 204，之后 complete 410。
- 自动清理：worker 清理循环删除已丢弃对象，OSS 前缀下对象数 0、与 DB 无关对象 0；只操作数据库登记且属于 `mobile/v1/audio/` 的测试对象。
- 音频流量：仅客户端直传 OSS，后端只处理 JSON，未中转音频；日志无凭据/签名命中。

补充证据：2026-12-19 G4-B-R3 真实联调（Backend `ff078ac`、Android `cd909e1`）同样通过真实 OSS 完成一次授权对象的上传、complete 核验与 Worker 自动清理（`mobile_uploads.bound → deleted`，最终前缀下对象 0）。该次运行包含后续分析任务，不计入本轮 G2 费用；仅用于佐证当前代码基线附近的上传/清理链路未回归。

### 2.2 当前代码隔离测试（Mock/Fake，非真实 OSS）

- 本轮在 Backend `089bc06`（基于 main `237a3d0`）执行 `tests/test_mobile.py ... test_oss_store.py`：**137 passed**；全量 **750 passed, 4 skipped, 0 failed**。
- 覆盖上传声明/核验/取消、幂等、账号隔离、OSS 故障映射、upload-only 能力与清理逻辑；使用 Fake store / Mock HTTP，**不能替代真实 OSS 验证**。
- 代码差异核对：`ff078ac..237a3d0` 仅含总结输出上限/诊断与日志安全/测试；`089bc06` 仅收敛人工 ASR 核销白名单，上传路径未改。本轮真实 OSS 重跑状态：**NOT TESTED**。

## 3. 必须确认项对照

| 要求 | 结论 |
|---|---|
| 上传过程中不经过 API/Worker 中转音频 | PASS（历史真实 OSS 证据：后端只处理 JSON，客户端直传 OSS） |
| 不创建 ASR 任务 / 真实分析 Job / 模型调用 | PASS（历史 G2：job=0，ASR/LLM 调用 0） |
| 只允许访问授权测试对象前缀 | 代码强制 `mobile/v1/audio/` 前缀（sign/head/delete/read 校验）；实际凭据权限超出该前缀（#50 FAIL） |
| 删除仅针对本次测试创建且已登记对象 | PASS（历史 G2：最终前缀对象 0；未运行全表删除工具；G3-fix 已将审计脚本改为默认只读、单对象确认删除） |

## 4. #50 整改方案（需要所有者执行，本阶段未擅自变更）

1. 优先创建**独立私有测试 Bucket**（例如 `pocket48-mobile-test`），与 Web 业务数据完全隔离；或至少创建专用 RAM 用户。
2. RAM 最小权限策略（示例，仅作用于测试前缀）：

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

   - 不授予 `oss:ListObjects`、`GetBucketAcl`、`GetBucketInfo` 等桶级权限；HEAD 使用 `oss:GetObject`。
   - `scripts/mobile_oss_audit.py` 只做只读审计或显式单对象删除，不在共享库运行全表删除。
3. 启用新凭据后只读复测 STS 身份（应为 RAM 用户）与非授权前缀 HEAD/List 拒绝；不打印任何密钥或签名。
4. 正式部署前轮换本次历史使用过的主账号 AccessKey，或启用新的受限凭据；旧凭据不要继续用于联调。
5. 所有者若再次接受风险例外，必须在报告中保留为 **FAIL / 所有者接受风险**，不得改写成最小权限 PASS。

## 5. 费用与风险

- 本轮真实 OSS 调用 0 次，新增费用 **CNY 0.00**；历史 G2 OSS 保持约 9.5 MB 不到 30 分钟，实际账单未从阿里云控制台核对（pending）。
- 风险：当前测试凭据为主账号 AccessKey，权限覆盖整个 Bucket 与账号其他资源；仅限所有者本机隔离实例使用，不进入仓库/日志/报告。
- 结论：流程证据充分但安全前置未通过，**G2 安全门禁保持 BLOCKED**，不得标记 PASS。
