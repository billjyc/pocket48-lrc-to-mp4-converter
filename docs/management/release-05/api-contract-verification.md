# RELEASE-05 API 契约与真实跨进程联调验证

- 日期：2026-12-22
- 参与版本：Android Debug（`629c843` + 本轮测试）、后端 API/Worker（`c3fc00c` + 本轮测试工具）、SQLite 迁移 001–045、Fake 供应商（MockTransport）。

## 1. 真实跨进程链路验证的接口

| 方法与路径（前缀 `/api/mobile/v1`） | 调用方 | 真实验证结果 |
| --- | --- | --- |
| `POST /auth/login` | CP-E2E host、Android 设备 E2E | 200 Token（Bearer，过期时间）；错误凭据 401（后端口径与 Android 映射由既有 JVM/后端测试覆盖） |
| `POST /auth/logout` | CP-E2E、设备 E2E | 204；旧 token 后续访问 401 |
| `GET /capabilities` | CP-E2E、设备 E2E | 200：`upload_enabled/analysis_enabled/highlights_enabled=true`、profiles=1、features 含 `inline_danmaku`/`highlights`/`highlight_reanalysis`/`highlight_review_budget` |
| `POST /uploads/audio` | CP-E2E、设备 E2E | 200 Grant（`upload_id/object_key/method=PUT/url/headers/size_bytes/expires_at_ms`）；同 key 且已核验再次声明返回 409 `already_verified` 且不新增上传 |
| `PUT <grant.url>`（假 OSS） | CP-E2E、设备 E2E | 200（HTTPS 经 TLS 代理至假 OSS 路由）；`Content-MD5`/`x-oss-meta-*` 原样；重复对象 + `x-oss-forbid-overwrite=true` → 409 |
| `POST /uploads/audio/{id}/complete` | CP-E2E、设备 E2E | 200 Verified（`status=verified`，size 与声明一致）；对象缺失/不一致由后端测试（G2 系列）覆盖 |
| `POST /analysis-jobs` | CP-E2E、设备 E2E | 202 Status；幂等键复用返回同一 jobId；同键不同参数 409 `idempotency_conflict`；门禁消费后 409 `one_job_limit_reached` |
| `GET /analysis-jobs/{id}` | CP-E2E、设备 E2E | 200 Status（modules 进度/终态）；账号 B 404；注销 token 401 |
| `GET /analysis-jobs/{id}/result` | CP-E2E、设备 E2E | 完成后 200 不可变 Result（summary/chapters/highlights/provenance）；未完成/失败 409 `result_not_ready`；账号 B 404 |
| `POST /analysis-jobs/{id}/cancel` | CP-E2E ops | 202 → cancelled；完成后 result 409；不产生供应商调用 |
| `/healthz`（Web 路由） | 宿主脚本就绪检查 | 200 |

## 2. 契约与安全约束核对

| 项 | 结果 | 说明 |
| --- | --- | --- |
| HTTPS 强制 | PASS | API 仅接受 `X-Forwarded-Proto: https`（来自受信 127.0.0.1 TLS 代理）；Android `AiServiceAddress` 仅接受 https；`HttpAiOssClient` 要求 grant URL 为 https。 |
| TLS 校验 | PASS | Android 测试使用测试证书精确 pinning（自签 127.0.0.1 证书放入专用 KeyStore 信任锚，校验 host=127.0.0.1/localhost），未全局关闭 TLS 校验；未修改正式网络安全策略/清单。 |
| 请求/响应模型 | PASS | 使用与 OpenAPI 一致的 JSON 字段；Android `HttpAiMobileApi`/`AiJsonCodec` 严格解析；后端 FastAPI 模型校验；本机 `test_actual_openapi_matches_client_contract` 等后端测试通过。 |
| 幂等键 | PASS | 写接口必需 `Idempotency-Key`；同 (owner, operation, key) 同参数重放、不同参数 409；Android Repository 持久化操作键（JVM 测试覆盖未知结果/进程重启）。 |
| 上传与业务认证隔离 | PASS | OSS 直传客户端不携带业务 Bearer、不跟随重定向；证书 pinning 客户端仅测试使用。 |
| 日志脱敏 | PASS | 假签名 URL 仅记录路径（不记录 query 签名）；证据中无 token/密钥/完整签名 URL；登录密码仅作为测试脚本参数、使用专用测试口令，未写入仓库密钥配置。 |
| 账号隔离 | PASS | 账号 B 读取 A 的 job/result 均 404；本地快照按 `AiAccountScope(server, account)` 隔离。 |

## 3. 跨进程环境版本关联

- 设备端：Android Debug `versionName=1.0`（基线 629c843+本轮），OPPO PGFM10 / API 36。
- 后端：`c3fc00c`，迁移 45 条；API 端口 18781（uvicorn 单进程）、TLS 代理 18780、Worker 独立进程。
- 测试请求关联：`evidence/device-e2e/host-summary.json` 记录宿主视角 `jobs=[{"id":..., "state":"completed", "result_version":2}]`、`uploads=1`、`actions create=1/grant=1`、`gate consumed`；与设备端 `device-evidence.json` 的 `jobId` 一致。
- 真实供应商/真实 OSS：未连接（Fake/Mock），**不声称**已与生产 DashScope/OSS 联调。
