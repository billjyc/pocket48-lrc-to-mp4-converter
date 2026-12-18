# G4-A OSS 权限核验与脱敏策略证据

核查日期：2026-12-18（本轮未发起任何 OSS 网络请求；以下为仓库内已归档探测结果与本轮文档核对）。
状态：**未完成专用 RAM 最小权限核验 / 未验证**（#50 保持 OPEN；所有者决定在 G4 沿用当前凭据并接受风险，不视为门禁通过）。

## 1. 当前凭据范围（脱敏）

证据文件：`docs/management/ai-int/evidence/G4/oss-scope-probe-current-key.json`；探测脚本：`tools/ai-int/g4_oss_scope_probe.py`。

| 检查 | 结果 |
|---|---|
| STS GetCallerIdentity | `identity_type=Account`、`is_root_account=true`、`is_ram_user=false`（阿里云**主账号 AccessKey**，不是 RAM 用户） |
| HEAD 不存在的对象：`mobile/v1/audio/` | `allowed(404-no-such-key)` |
| HEAD 不存在的对象：`pocket48-summarizer/` | `allowed(404-no-such-key)` |
| HEAD 不存在的对象：`pocket48-clips/` | `allowed(404-no-such-key)` |
| HEAD 不存在的对象：桶根 | `allowed(404-no-such-key)` |
| ListObjects（仅 `mobile/v1/audio/` 前缀，max 1） | `allowed(200)` |
| GetBucketAcl / GetBucketInfo | `allowed(200)` |

- 探测只读：对象操作均为对随机不存在 key 的 HEAD，没有写入、读取或删除；未输出密钥、签名、账号 ID 或对象名。
- 凭据扫描：`docs/management/ai-int/evidence/G4/credential-scan.txt` 记录两个仓库跟踪文件与完整 git 历史、本地日志与证据中密钥命中为 0。
- 限制：PutObject / DeleteObject 的实际范围无法在不写入、不删除的前提下探测，需要按生效的 RAM 策略文档核对；但当前凭据为主账号 AccessKey，没有 RAM 策略文档可核对。

## 2. 无法提供实际 RAM 策略文档的原因

当前访问密钥是主账号 AccessKey，权限来自账号身份而非绑定到 RAM 用户的策略文档，因此没有可附加的生效策略截图或 JSON。专用 RAM 用户与自定义策略尚未创建，无法产出“已核验”的策略证据。

## 3. 代码实际需要的最小权限

按 `mobile/store.py` 与 `mobile/analysis.py` 的 SDK 调用：

| 代码操作 | OSS API | RAM Action |
|---|---|---|
| 签发客户端直传 URL（带 `x-oss-forbid-overwrite`、`x-oss-meta-*`） | PutObject | `oss:PutObject` |
| `complete` 核验对象 | HeadObject | `oss:GetObject` |
| 签发给 DashScope 的读取 URL | GetObject | `oss:GetObject` |
| 清理任务删除对象 | DeleteObject | `oss:DeleteObject` |

不需要：任何 Bucket 级管理权限、ACL、生命周期、整桶列举。

## 4. 期望的专用 RAM 策略（建议，未生效）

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

- 若 Bucket 开启 KMS 服务端加密，还需要对应 KMS 密钥的 `kms:GenerateDataKey`、`kms:Decrypt`；是否开启未核实，未验证。
- 脱敏说明：本文件不含 AccessKey、密钥、签名或账号 ID；Bucket 名与前缀已在既有 G2/G3/G4 报告中出现。

## 5. 创建专用 RAM 用户后的复核方式与期望结果

用同一只读脚本复核：

```sh
python tools/ai-int/g4_oss_scope_probe.py <env-file>
```

期望结果：

| 检查 | 期望 |
|---|---|
| STS GetCallerIdentity | `identity_type=RAMUser`、`is_ram_user=true`、`is_root_account=false` |
| HEAD `mobile/v1/audio/` 下随机 key | `allowed(404-no-such-key)` |
| HEAD `pocket48-summarizer/`、`pocket48-clips/`、桶根 | `denied(403 ...)` |
| ListObjects（mobile 前缀）、GetBucketAcl、GetBucketInfo | `denied(403 ...)` |

PutObject / DeleteObject 的范围需结合控制台绑定到该 RAM 用户的实际策略文本人工核对。

## 6. 所有者决定（记录，不构成门禁通过）

2026-12-18 所有者决定：G4 不创建专用 RAM 用户，继续使用当前主账号 AccessKey，接受风险；G4 报告中该门禁记为「未验证，所有者接受风险」，不记为通过。凭据仅在本机隔离实例使用，不进入仓库、日志与报告；正式部署前仍建议改用限定 `mobile/v1/audio/*` 前缀的 RAM 用户。详见 Issue #50 评论与 `docs/management/ai-int/G4-report.md` §2。
