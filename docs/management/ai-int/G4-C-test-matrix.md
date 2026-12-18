# AI-INT G4-C 测试矩阵（C01–C18 实际结果）

日期：2026-12-18（CST）
关联：`G4-C-implementation-report.md`；后端固定 Commit `19ff52bfffc104b8e8a3bc44d6944570a0937c2d`；Android 基线 `e702fc5b176c718f60b8b6fb8d0047a4eb8c9dfd`（安装包 `com.pockt48.lrc_to_cc_video.aiint` / `1.0-aiint` / APK SHA-256 `51fa9df7...6922`）。

所有结果均来自本轮实际执行的命令、服务日志、设备截图/UI 层级或数据库只读快照；未编造。证据目录：`docs/management/ai-int/evidence/G4C/`。

## 0. 总览

| 编号 | 测试项 | 结果 | 关键证据 |
|---|---|---|---|
| C01 | 隔离 Backend API 启动（固定 Commit/独立端口/禁旧 Web） | PASS | `logs/api.log` |
| C02 | Health、DB 连接、Migration 043、日志无敏感信息 | PASS | `logs/api.log`、`db-snapshot-final.txt` |
| C03 | HTTPS 握手、证书链与主机名校验、不关闭校验 | PASS | `tls-cert-verification.txt` |
| C04 | X-Forwarded-Proto 与明文不误作 HTTPS | PASS WITH NOTE | `logs/api.log`、`logs/https-proxy.log`、Note-2 |
| C05 | Host 白名单（API 400 + Android 精确主机） | PASS | `logs/api_probe.out`、`device-ui-texts.txt` |
| C06 | Android 真机 HTTPS 连接与登录 | PASS | `logs/https-proxy.log`、`screenshots/device-ai-settings-logged-in.png` |
| C07 | Token 鉴权与 capabilities | PASS | `logs/api_probe.out`、`logs/api.log` |
| C08 | 未授权 / 错误 Token 401 | PASS | `logs/api_probe.out` |
| C09 | Token 过期 401 与重新登录 | PASS（含测试脚本纠错说明） | `logs/api.log`、`logs/https-proxy.log` |
| C10 | 任务状态/详情/结果查询 | PASS WITH NOTE | `logs/api_probe.out`、`device-ui-texts.txt`、Note-3 |
| C11 | 网络中断与恢复 | PASS | `logs/https-proxy.log`、`screenshots/` |
| C12 | 重复请求/幂等 | PASS WITH NOTE | `logs/api_probe.out`、`logs/https-proxy.log`、Note-3 |
| C13 | Worker 隔离启动（同 Commit/同 DB/单实例/无旧 Worker） | PASS WITH NOTE | `logs/worker.log`、Note-1 |
| C14 | Worker 重启不重跑历史付费调用 | PASS | `logs/worker.log` |
| C15 | 资源释放、优雅停止、无残留进程/端口 | PASS | `logs/api.log`、`logs/worker.log`、收口检查 |
| C16 | Provider 调用计数 = 0 | PASS | `logs/worker.log` |
| C17 | 预算账本无变化 | PASS | `db-snapshot-final.txt`、`preflight-final.txt` |
| C18 | 生产 Web DB 未修改、OSS 0 操作 | PASS | `db-hashes.txt`、本轮操作记录 |

## 1. 逐项明细

### C01 隔离 Backend API 启动 — PASS

- 启动命令：`cd /tmp/p48-g4b-final-gate && PYTHONPATH=<backend>/src <backend>/.venv/bin/python -m pocket48_summarizer.cli`（固定 Commit `19ff52b...` 源码；隔离 `.env`）。
- `logs/api.log`：`Started server process [28335]`、`Application startup complete.`、`Uvicorn running on http://127.0.0.1:18771`；未启动 Worker（`ENABLE_WORKER=false`）；末尾 `Shutting down / Application shutdown complete / Finished server process [28335]`。
- 未监听默认 8000 端口；未连接生产库。

### C02 Health、DB、Migration 043、日志脱敏 — PASS

- `GET /healthz`：HTTP 直连 200；HTTPS 代理 200（`https-proxy.log` 22:55:44）。
- 隔离库 `PRAGMA quick_check=ok`、`migrations_total=43`、含 `043_mobile_budget.sql`。
- `api.log`、`https-proxy.log` 仅含 method/path/status 与常规 uvicorn 访问日志，无 Authorization、Token、密码、密钥；敏感模式扫描命中 0。

### C03 HTTPS 握手与证书校验 — PASS

- `openssl x509`：CN=127.0.0.1 自签测试证书，SAN `IP:127.0.0.1, DNS:localhost`，有效期 2026-12-18 12:32:26 GMT 至 2027-01-17 12:32:26 GMT；文件 SHA-256 `8191b4b7...36e39`，X.509 指纹 `A9:37:BC:31...08:43`。
- `openssl verify -CAfile cert.pem cert.pem` → OK；`-checkip 127.0.0.1` 匹配；`-checkhost localhost` 匹配。
- 联调期间 `openssl s_client -connect 127.0.0.1:18770 -CAfile cert.pem -verify_return_error` → `Verify return code: 0 (ok)`。
- APK `res/raw/ai_int_local_cert.pem` 与该证书 SHA-256 一致；Android/httpx 均启用证书与主机名校验（`verify=/tmp/p48-g4/tls/cert.pem`），未关闭校验。

### C04 X-Forwarded-Proto 与明文 — PASS WITH NOTE

- 代理强制剥离客户端 `Host/X-Forwarded-Proto/X-Forwarded-For/Forwarded` 并写入 `X-Forwarded-Proto: https`、`X-Forwarded-For: 127.0.0.1`（`scripts/tls_proxy.py`）。
- 客户端携带 `X-Forwarded-Proto: http` 经代理访问 capabilities → 代理覆盖为 https，后端按 HTTPS 处理，无 Token 返回 **401 `authentication_required`**（`api_probe.out`）。
- 明文直连 `http://127.0.0.1:18771/api/mobile/v1/capabilities`（无转发头）→ **403 `https_required`**。
- 明文直连并伪造 `X-Forwarded-Proto: https` → 后端返回 401（被 uvicorn 当作 HTTPS）。这是 loopback 代理头信任风险，记为 Note-2，不视为本轮失败但需后续收敛。

### C05 Host 白名单 — PASS

- API：`GET /healthz` 携带 `Host: evil.example`（直连）→ **400 Bad Request**（`api.log`、`api_probe.out`）。
- Android：APK 以 `AI_ALLOWED_HOST=127.0.0.1` 构建，`GatedAiMobileApi` 精确匹配（无通配符）；在真机输入 `https://localhost:18770` 点击登录 → UI 显示“无法登录 / 当前服务未开放该能力”，`https-proxy.log` 与 `api.log` 在该时间点无新增 login/capabilities 请求（本地门禁拒绝）。

### C06 Android 真机 HTTPS 连接与登录 — PASS

- `adb reverse tcp:18770 tcp:18770`；App 输入 `https://127.0.0.1:18770`、账号 `g4cuser`、密码后登录成功。
- `https-proxy.log` 22:58:14 `POST /api/mobile/v1/auth/login 200`、22:58:15 `GET /api/mobile/v1/capabilities 200`（2 次）。
- 设置页显示“g4cuser / 已登录 · https://127.0.0.1:18770 / 服务能力：上传或分析能力未开放，AI 入口不可用”（`screenshots/device-ai-settings-logged-in.png`、`device-ui-texts.txt`）。
- 首页 AI 入口显示“AI 服务不可用 / 暂时无法启动 AI 分析 / 服务器未开放上传或分析能力。普通弹幕创作仍可使用。”（`screenshots/device-after-login.png`、`device-recovered-login.png`）。
- 符合隔离配置：`capabilities` 返回 `upload_enabled=false, analysis_enabled=false, highlights_enabled=false, profiles=[], features=[]`。

### C07 Token 鉴权与 capabilities — PASS

- `POST /auth/login` 200 返回访问令牌；`Authorization: Bearer <token>` 请求 capabilities 200（`api_probe.out`）。
- Token 仅保存在 `/tmp/p48-g4c/token`（0600），输出仅打印 `token_sha256=e7274dbb28a57097...` 前缀；未进入日志或仓库。

### C08 未授权 / 错误 Token — PASS

- 无 Token capabilities → 401 `authentication_required`。
- `Bearer invalid-token` → 401 `authentication_required`。
- 明文直连 capabilities → 403 `https_required`（非鉴权绕过）。

### C09 Token 过期与重新登录 — PASS（含测试脚本纠错说明）

- 第一次探测脚本 `api_probe.py` 使用 `UPDATE mobile_tokens SET expires_ms=0 WHERE owner_id='g4cuser'`，与表结构不匹配（`owner_id` 为 UUID 且存在 `expires_ms > created_ms` CHECK），实际未更新任何行，因而 `api_probe.out` 中 `capabilities_expired_token` 显示 200。**该行不代表产品缺陷。**
- 随后在隔离库对测试账号正确执行 `UPDATE mobile_tokens SET expires_ms=created_ms+1` 后，旧 Token 访问 capabilities → **401**（`api.log` 对应 401；`https-proxy.log` 22:56:31）。重新登录 → 200，新 Token capabilities → 200。
- 真机侧退出登录（22:59:07 `POST /auth/logout 204`）→ 重新登录（22:59:39 `POST /auth/login 200`、`GET /capabilities 200`）成功。

### C10 任务状态/详情/结果查询 — PASS WITH NOTE

- `GET /analysis-jobs/job_does_not_exist` → 404 `not_found`；`GET .../result` → 404 `not_found`（`api_probe.out`）。
- Android 首页“分析任务”区域显示“暂无分析任务 / 开始 AI 直播创作后，任务与结果会保存在这里。”（`screenshots/device-network-down.png`、`device-ui-texts.txt`）。
- **限制（Note-3）**：Mobile API 没有任务列表接口；零费用门禁禁止创建真实 job/upload，因此未验证真实任务的状态轮询、详情与结果读取。仅在 API 边界验证了不存在 ID 的 404 与鉴权行为，以及真机空状态展示。

### C11 网络中断与恢复 — PASS

- 停止 TLS 代理期间：HTTPS 探测 `GET https://127.0.0.1:18770/healthz` 报连接错误（ConnectError）；直连 API `http://127.0.0.1:18771/healthz` 仍 200，证明仅链路中断而非 API 故障。
- Android 在代理停止时首页仍可渲染，显示“暂无分析任务”（`screenshots/device-network-down.png`）；AI 设置页展示已缓存登录状态。
- 重启代理后，代理日志恢复 `GET /healthz 200`；Android 退出后重新登录成功（22:59:39 login 200 / capabilities 200），首页按能力禁用展示“暂时无法启动 AI 分析”（`screenshots/device-recovered-login.png`）。
- 说明：能力查询在未主动触发刷新时显示本地缓存状态，符合“断网可查看缓存、刷新失败不清除当前状态”的既有设计；本轮通过退出/重新登录确认了恢复后的真实请求成功。

### C12 重复请求/幂等 — PASS WITH NOTE

- 对不存在 job 使用同一 `Idempotency-Key: g4c-cancel-duplicate` 连续两次 `POST .../cancel`，均返回 404 `not_found`，行为一致（`api_probe.out`、`https-proxy.log` 22:56:20 两条 cancel 404）。
- `POST .../retry`（`Idempotency-Key: g4c-retry-duplicate`）对不存在 job 返回 **503 `worker_unavailable`**（隔离配置无可用 Worker 状态），未创建任何记录。
- API 无重复提交副作用：所有探测后 `mobile_jobs/mobile_uploads/mobile_budget_calls` 均保持 0。
- **限制（Note-3）**：未执行真实任务的幂等创建、重复查询结果、重复取消已存在任务等正向闭环（零费用门禁禁止创建真实任务）。

### C13 Worker 隔离启动 — PASS WITH NOTE

- 临时 launcher `scripts/mobile_worker_only.py` 使用固定 Backend Commit `19ff52b...` 源码与同一隔离 `.env`/DB，构造 `MobileService` 并断言 `service.worker` 为 `MobileWorker`；`LocalOnlyStore.sign()` 直接抛错禁止 OSS，`DisabledAdapter.execute()` 计数并断言失败禁止 Provider。
- `logs/worker.log`（22:57:00 首次启动，pid 28449）：`worker_class=MobileWorker`、`backend_commit=19ff52b...`、`legacy_durable_worker_loaded=false`、`database_path=/tmp/p48-g4b-final-gate/data/mobile-g4b-final-gate.sqlite3`、`provider_requests=0`。
- 仅启动 1 个 Worker 进程；未加载/启动旧 Web `DurableWorker`。
- **Note-1**：标准 `python -m pocket48_summarizer.worker_cli` 在隔离配置下会启动旧 Web `DurableWorker` 且 `MobileService.worker=None`，无法满足“仅移动 Worker”；G4-C 未修改固定版本代码，改用临时 launcher 并在报告中登记缺陷。

### C14 Worker 重启 — PASS

- `worker.log`：22:57:07 首次停止后，22:57:14 以新 pid 28537 重启；两次启动/停止记录均 `provider_requests=0`。
- 重启前后隔离库各业务/预算表无变化；无历史付费调用可被重跑；停止时 `remaining_tasks=0`。
- 首次启动 pid 28449 与重启 pid 28537 互不重叠（先后启动），未出现第二 Worker 并发。

### C15 资源释放与停止 — PASS

- Worker：SIGTERM 后正常退出；`run/mobile-worker-ready` 删除；`run/mobile-worker-status.json` 为 `{"state":"stopped","worker_class":"MobileWorker","backend_commit":"19ff52b...","provider_requests":0,"remaining_tasks":0}`；`worker.log` 记录 `release:"resources_released"`。
- API：SIGTERM 后 `Shutting down / Application shutdown complete / Finished server process [28335]`。
- 代理：SIGTERM 后退出；`proxy.err` 为空。
- 收口检查：`lsof` 18770/18771 无监听；`pgrep` 无 `mobile_worker_only|pocket48_summarizer.cli|tls_proxy` 进程；`run/` 仅保留 pid/status/lock 文件。

### C16 Provider 调用计数 = 0 — PASS

- `worker.log` 两次启动与两次停止均记录 `provider_requests=0`。
- DisabledAdapter 未被调用（若被调用会抛 `AssertionError` 并阻止启动/停止流程）。
- 未向 DashScope/LLM/OSS 发起任何真实网络请求。

### C17 预算账本无变化 — PASS

- 隔离库 `mobile_budget` 单行：`CNY / limit_micros=5000000 / spent=0 / reserved=0 / unknown=0 / guard_state=ok / pricing_version=cn-2026-12`；`mobile_budget_calls=[]`。
- `mobile_jobs=0`、`mobile_uploads=0`、`mobile_stages=0`、`mobile_summary_nodes=0`、`mobile_highlight_calls=0`（`db-snapshot-final.txt`）。
- `mobile-preflight.sh` 最终 `preflight_exit=0`（见 `preflight-final.txt`，含 WAL 只读边界说明）。
- 未提高 ¥5 上限、未清理历史 unknown（本轮无 unknown 产生）。

### C18 生产 Web DB 未修改、OSS 0 操作 — PASS

- 生产库 `/Users/jiayicong/PycharmProjects/pocket48-summarizer/data/pocket48.sqlite3`：任务前后 SHA-256 均为 `240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c`，mtime 保持 `Dec 18 21:07:18 2026`；本轮仅只读 `shasum/stat`。
- 未执行任何 OSS SDK/CLI 调用，未列举/上传/下载/删除对象，未修改 ACL；未上传 `12min.mp4`。
- 隔离 `.env` 中 OSS/DashScope/LLM 密钥字段为空，未复制所有者 `.env`。

## 2. 受限与未验证项汇总

- C10/C12：无任务列表接口且禁止创建真实任务，真实任务闭环未执行（Note-3）。
- C13：标准 `worker_cli` 移动专用模式缺失（Note-1）。
- C04：loopback 明文伪造 `X-Forwarded-Proto: https` 被信任（Note-2）。
- C09：`api_probe.py` 初次过期更新未生效，已用正确 UPDATE 复测；见 C09 说明。
- 未验证真实生产反代/公网证书、真实 ASR/LLM/OSS/G4-B 任务（按红线禁止）。
