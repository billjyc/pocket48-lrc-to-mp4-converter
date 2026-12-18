# AI-INT G4-C 网络与 HTTPS 报告

日期：2026-12-18（CST）
关联：`G4-C-implementation-report.md`、`G4-C-test-matrix.md`；Backend 固定 Commit `19ff52bfffc104b8e8a3bc44d6944570a0937c2d`

## 1. 网络拓扑

```text
Android App (com.pockt48.lrc_to_cc_video.aiint)
  │  HTTPS https://127.0.0.1:18770（仅 HTTPS，GatedAiMobileApi 精确允许主机 127.0.0.1）
  │  adb reverse tcp:18770 tcp:18770
  ▼
本地 TLS 终止代理 127.0.0.1:18770（/tmp/p48-g4c/tls_proxy.py）
  │  HTTP 127.0.0.1:18771
  │  剥离客户端 Host/X-Forwarded-Proto/X-Forwarded-For/Forwarded
  │  强制写入 X-Forwarded-Proto: https、X-Forwarded-For: 127.0.0.1
  ▼
Backend API 127.0.0.1:18771（python -m pocket48_summarizer.cli，进程 28335，ENABLE_WORKER=false）
```

- 服务地址已脱敏为本地回环地址；未使用公网域名或生产地址。
- 代理与 API 均只绑定 `127.0.0.1`。

## 2. TLS 证书与握手

| 项 | 值 |
|---|---|
| 证书文件 | `/tmp/p48-g4/tls/cert.pem`（私钥 `/tmp/p48-g4/tls/key.pem`，权限 600） |
| 文件 SHA-256 | `8191b4b719a484893b3f7b96dc42c68aeab5b710baa8ada33ec162c317d36e39` |
| X.509 SHA-256 指纹 | `A9:37:BC:31:F1:59:46:47:9A:02:4D:AE:9F:37:76:56:10:84:9D:DF:A8:2E:B3:B1:84:42:56:71:9D:9A:08:43` |
| Subject / Issuer | `CN=127.0.0.1`（本地自签测试证书，非生产 CA） |
| SAN | `IP Address:127.0.0.1`、`DNS:localhost` |
| 有效期 | 2026-12-18 12:32:26 GMT 至 2027-01-17 12:32:26 GMT |
| 校验结果 | `openssl verify -CAfile cert.pem cert.pem` → OK；`-checkip 127.0.0.1` 匹配；`-checkhost localhost` 匹配 |
| 在线握手 | `openssl s_client -connect 127.0.0.1:18770 -CAfile cert.pem -verify_return_error` → `Verify return code: 0 (ok)` |
| Android 信任 | APK 内置 `res/raw/ai_int_local_cert.pem` 与本证书文件 SHA-256 一致；`network_security_config` 未放开明文，仅额外信任该测试证书；未关闭证书/主机名校验 |
| 脚本校验 | `api_probe.py` 使用 `httpx.Client(verify="/tmp/p48-g4/tls/cert.pem")`，启用完整证书链与主机名校验 |

证书离线核验记录见 `evidence/G4C/tls-cert-verification.txt`。代理设置 `TLSv1_2` 为最低版本。

## 3. HTTPS 终止代理行为

`evidence/G4C/scripts/tls_proxy.py`：

- 仅记录 JSON 行 `ts/method/path/status` 到 `logs/https-proxy.log`；`path` 去除 query；不记录请求头、请求体、响应体、Token 或密码。
- 转发前移除客户端可控的 `host/connection/content-length/transfer-encoding/x-forwarded-proto/x-forwarded-host/x-forwarded-for/forwarded`，再写入 `Host`（保留客户端 Host 供后端 Host 白名单校验）、`X-Forwarded-Proto: https`、`X-Forwarded-For: 127.0.0.1`。
- 后端不可达时记录 502 并返回 JSON `{"error":{"code":"proxy_unavailable","message":"backend unavailable"}}`。

代理日志观察：联调期间 22:56:03 曾出现 3 条 502（API 重启窗口），代理按预期返回 502 且无崩溃；API 恢复后恢复 200/401/200 等正常代理。`proxy.err` 为空。

## 4. 协议与安全边界验证结果

| 场景 | 路径与条件 | 实际结果 | 判定 |
|---|---|---|---|
| HTTPS 健康检查 | `GET https://127.0.0.1:18770/healthz` | 200（代理日志 22:55:44，`api_probe.out` 200） | PASS |
| 明文直连无转发头 | `GET http://127.0.0.1:18771/api/mobile/v1/capabilities` | **403**，`error.code=https_required` | PASS |
| 明文直连登录（畸形 JSON） | `POST http://127.0.0.1:18771/api/mobile/v1/auth/login` body `{` | 403 `https_required`（在进入 BodyGuard 前被 HTTPS 校验拒绝） | PASS |
| 经 HTTPS 代理提交畸形 JSON | `POST https://127.0.0.1:18770/api/mobile/v1/auth/login` body `{` | **422 `invalid_request`**（`https-proxy.log`/`api.log` 22:56:27、22:56:31） | PASS |
| 客户端伪造 `X-Forwarded-Proto: http` | 经代理请求 capabilities 携带 `X-Forwarded-Proto: http` | 代理覆盖为 https；无 Token → **401 `authentication_required`** | PASS |
| 客户端伪造 `X-Forwarded-Proto: https` 明文直连 | `GET http://127.0.0.1:18771/api/mobile/v1/capabilities` + `X-Forwarded-Proto: https` | **401 `authentication_required`**（被 uvicorn 视为 HTTPS；见 Note-2） | PASS WITH NOTE |
| Host 白名单 | 明文直连 `GET /healthz` + `Host: evil.example` | **400 Bad Request** | PASS |
| 无 Token | HTTPS `GET /capabilities` | 401 `authentication_required` | PASS |
| 错误 Token | HTTPS `Authorization: Bearer invalid-token` | 401 `authentication_required` | PASS |
| 正确 Token | 登录后 `Authorization: Bearer <token>` 请求 capabilities | 200（`upload_enabled=false, analysis_enabled=false, highlights_enabled=false, profiles=[], features=[]`） | PASS |
| Token 过期 | 隔离库 `expires_ms=created_ms+1` 后旧 Token 请求 | 401；重新登录 200；新 Token capabilities 200 | PASS |
| 错误方法/不存在任务 | `GET /analysis-jobs/job_does_not_exist`、`/result`、`POST /cancel`（同幂等键两次） | 404 `not_found`；重复 cancel 一致 404 | PASS |
| 不存在任务 retry | `POST /analysis-jobs/job_does_not_exist/retry` | 503 `worker_unavailable` | PASS |

以上结果记录于 `evidence/G4C/logs/api_probe.out`、`evidence/G4C/logs/api.log`、`evidence/G4C/logs/https-proxy.log`。

## 5. 关键发现与风险

1. **loopback 代理头信任（Note-2）**：固定版本 Backend 的 uvicorn 实例默认信任来自 127.0.0.1 的代理头。仅当本机有其他进程/客户端能直连明文端口 `127.0.0.1:18771` 并伪造 `X-Forwarded-Proto: https` 时，`check_body` 会把请求视为 HTTPS（但鉴权仍要求有效 Token，不会绕过登录）。本轮未修改固定版本代码；建议生产部署仅让可信反向代理访问 API 端口、收窄 `forwarded_allow_ips` 或改用本地 Unix Socket，并在 Backend 后续分支补测试。
2. **Host 白名单已在 API 与 Android 双侧生效**：API 对非白名单 Host 返回 400；Android 对 `localhost` 在 HTTP 层前本地拒绝且无网络请求。
3. **证书校验未被规避**：Android 与探测客户端均校验证书链与主机名；测试证书为本地自签且仅信任该附加证书，不适用于生产。
4. **日志脱敏**：代理与 API 日志仅保留 method/path/status；未记录 Authorization、密码、Token、请求体；敏感模式扫描命中 0。
5. **明文 403 与 HTTPS 422 的差异**：明文请求在 HTTPS 强制校验处即被 403 拒绝，只有经 HTTPS 才会进入 JSON BodyGuard 并返回 422，符合设计。

## 6. 未验证事项

- 真实生产反向代理（如 Nginx/Caddy）配置、TLS 1.3/证书链续期与 HSTS 等生产特性未验证。
- 未以公网域名/真实 CA 证书验证 Android 信任链（APK 仅信任测试证书）。
- 未验证限流、超大 Body 拒绝等其他 API 边界（不在本轮 C01–C18 范围）。
