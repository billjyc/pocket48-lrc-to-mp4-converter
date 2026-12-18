# AI-INT G2 验收报告：真实 OSS 音频上传与核验

关联 #42 #44 #46。结论：**PASS WITH NOTES**。本阶段只验证后端到真实 OSS 的上传契约，没有创建分析任务。

## 基线与范围

| 项 | 值 |
|---|---|
| Android | `feature/ai-int-g0-prep`，基线 `26550bb`；harness 提交 `f8f2f37` 与本报告提交 |
| 后端 | `chore/ai-int-g0-prep` @ `9e9f5947bced21612f24152369fba9bc80243a52`（只新增 OSS 审计脚本与配置说明，服务代码未改） |
| 环境 | G1 的本地隔离后端（`/tmp/p48-g1i`，端口 18765，自签名 HTTPS），upload-only 模式（`MOBILE_UPLOAD_ONLY_ENABLED`、`MOBILE_OSS_VERIFIED`）；分析、高光、重排关闭 |
| OSS | 私有 Bucket，地域 cn-beijing，公网 endpoint。配置来自所有者本机 `.env` 中的 OSS 条目，只复制 OSS 项到隔离实例，未复制 DashScope 密钥 |
| 客户端 | 没有真机。Android App 没有 upload-only 入口，按任务允许使用 harness（`tools/ai-int/g2_upload_harness.py`）按 OpenAPI 契约发起请求。App 侧协调器的 OSS 故障注入由 JVM 测试覆盖，真机上传未验证 |
| 样本 | 自制 60 秒 AAC/M4A（正弦波加粉红噪声）：44.1 kHz / 48 kHz × 单声道 / 双声道，各约 0.73 MB，sha256 见 `evidence/G2/samples.sha256` |

## 前置核对（只读）

| 项 | 结果 |
|---|---|
| Bucket ACL | private；匿名 GET 已上传对象返回 403 |
| 地域 | `get_bucket_info` 为 oss-cn-beijing，与 endpoint、`MOBILE_OSS_REGION` 一致 |
| 前缀 | 固定 `mobile/v1/audio/`（代码强制）；测试前该前缀下对象数为 0 |
| `/capabilities` | `upload_enabled=true`，`analysis_enabled=false`，`highlights_enabled=false`，profile 为 m4a/aac，采样率 44100、48000，声道 1、2 |

## 测试矩阵（18 项，全部 PASS，见 `evidence/G2/matrix-results.json`）

| 场景 | 结果 |
|---|---|
| 4 种格式正常上传 | declare 200 → 直传 OSS 200（0.34–0.50 s，约 0.73 MB）→ complete 200，`size_bytes` 与声明一致，`checksum_scope=oss_content_md5`，重放 complete 响应相同 |
| 重复声明（同 Idempotency-Key 同请求体） | 返回同一 upload_id |
| 同 key 不同请求体 | 409 `idempotency_conflict` |
| 不支持的采样率 22050 | 422 `unsupported_audio`，未访问 OSS |
| 上传中途断网（发送约 293 KB 后断开） | complete 返回 409 `upload_missing`（可重试）；用同一授权重传后 complete 200 |
| MD5 不匹配（篡改内容） | OSS 返回 400 `InvalidDigest`，对象未生成，complete 409 |
| 大小不匹配（半截内容） | 同上，400 `InvalidDigest` |
| 声明的 MD5 对应其他内容 | 同上 |
| 签名过期（15 分钟授权） | 过期后 PUT 返回 403 `AccessDenied`；complete 409；同 key 重新声明得到同一 upload_id 的新 URL，重传和 complete 均 200 |
| 其他账号 complete / 取消 | 都返回 404 |
| 创建分析任务 | 503 `worker_unavailable`，数据库中 job 数为 0 |
| 取消：PUT 前 / PUT 后 complete 前 / 已核验 | DELETE 均 204，之后 complete 返回 410 |

## 安全与清理

| 项 | 结果 |
|---|---|
| 分析任务 | `mobile_jobs`、`mobile_stages`、`mobile_summary_nodes`、`mobile_highlight_calls` 均为 0 |
| ASR / LLM | 隔离实例的 DashScope 与 LLM 密钥为空，没有 adapter，调用次数 0 |
| 音频是否经过后端 | 没有。后端只处理 JSON，音频由客户端直传 OSS |
| 日志与报告中的凭据 | 服务端日志、worker 日志、harness 输出中访问密钥、签名、`Bearer` 命中均为 0；harness 只输出 URL 的 8 位哈希标记 |
| 自动清理 | worker 清理循环在授权过期加 5 分钟后删除了 11 个已丢弃对象，OSS 上确认不存在 |
| 手动清理 | 其余 2 个已核验未绑定对象（24 小时保留期内）用审计脚本只删除数据库登记的对象；最终前缀下对象数为 0，与数据库无关的对象为 0 |
| 对其他数据的影响 | 只操作 `mobile/v1/audio/` 前缀下由数据库登记的对象，未列出、读取或删除其他前缀 |
| 抽样 | 本次共 13 条上传记录，声明大小合计 9.54 MB；峰值同时存在的测试对象约 13 个、约 9.5 MB |

## 费用

OSS 存储与请求量很小：约 9.5 MB 保留不到 30 分钟，几十次请求，外网上行流量约 9 MB。**实际账单未记录**，需所有者从阿里云控制台核对 2026-12-18 的费用。模型调用费用为 0。

## 发现与已登记 Issue

1. #49 [P2]：`pocket48-worker` 在没有模型凭据时无法启动，而对象清理只在该 worker 中运行，upload-only 部署没有清理进程。本次用只运行 `MobileWorker.cleanup` 的临时脚本替代。
2. #50 [P2]：G3 前要确认 OSS 测试 Bucket 的独立性与最小权限。本次使用 `pocket48-billjyc`，同时存放 Web 的其他前缀，且访问密钥可读取 ACL 和列出对象，权限大于最小需要。
3. 注意：每个账号同时最多 2 个未清理上传，每小时最多 6 次授权，登录有频率限制。harness 因此要分账号并在每个场景结束时取消上传。
4. 注意：取消后签名 URL 在 15 分钟内仍可 PUT 成功（本次 late PUT 返回 200），complete 返回 410，不会被核验；对象靠清理任务删除，清理后再到达的对象有 24 小时复查。

## 未验证项

- 真机 / App 内的上传流程（没有 upload-only 入口，按任务不新增生产 UI）。
- 阿里云实际账单。
- RAM 最小权限策略。
- 大文件、弱网下的长耗时上传，以及内网 endpoint。

## 证据

`docs/management/ai-int/evidence/G2/`：`matrix-results.json`、`oss-audit-final.txt`、`db-upload-states.txt`、`samples.sha256`、脱敏的 API 日志和清理 worker 日志。

## 状态

本地服务已停止，隔离实例 `.env` 中的 OSS 访问密钥已清空，临时 OSS 本地文件已删除。G3 需要所有者另行批准模型费用和授权音频。
