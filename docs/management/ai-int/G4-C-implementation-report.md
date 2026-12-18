# AI-INT G4-C 实施报告（前后端服务启动与真机联合联调）

日期：2026-12-18（CST）
关联：`billjyc/pocket48-lrc-to-mp4-converter#56`、`billjyc/pocket48-summarizer`（固定 Commit）

## 0. 结论

**总体结论：PASS WITH NOTES（带说明通过）**

- 在完全隔离环境中完成了 Android App → HTTPS 终止代理 → Backend API → 隔离 SQLite → 独立 MobileWorker 的联调；API、HTTPS、Host 白名单、Token 鉴权、未授权/过期、任务安全接口、Worker 启动/重启/资源释放、Provider 0 调用、预算账本不变、生产 DB 未修改均获得实际执行证据。
- **真实供应商调用 0 次、实际新增费用 0 元、未上传样本、未创建真实 G4-B Job/Upload、未操作 OSS、未触碰生产配置/数据库。**
- 存在 4 项需在后续阶段处理的 Note（详见第 7 节）：标准 `worker_cli` 无法只启动移动 Worker；直连 loopback 明文端口伪造 `X-Forwarded-Proto: https` 会被信任；无任务列表接口且零费用约束下未创建真实任务，任务全链路仅做安全边界验证；Preflight 在已关闭 WAL 库上的只读打开边界行为。

## 1. 固定基线与时间

| 项 | 值 |
|---|---|
| Android 仓库 | `billjyc/pocket48-lrc-to-mp4-converter` |
| Android 基线 Commit | `e702fc5b176c718f60b8b6fb8d0047a4eb8c9dfd`（`feature/ai-int-g0-prep`） |
| 本任务证据分支 | `docs/ai-int-g4c-joint-test`（基于 `docs/ai-int-g4b-final-zero-cost-gate @ 4365eb2d0cd839e6c98c642e91cb1e0658424f55`） |
| Backend 仓库 / 分支 / Commit | `billjyc/pocket48-summarizer` / `fix/ai-int-g4b-paid-call-safety` / **`19ff52bfffc104b8e8a3bc44d6944570a0937c2d`**（本地与远端一致，工作区干净，G4-C 未修改） |
| API 运行 Commit | `19ff52bfffc104b8e8a3bc44d6944570a0937c2d`（从该工作树加载，全程 HEAD 未变） |
| Worker 运行 Commit | `19ff52bfffc104b8e8a3bc44d6944570a0937c2d`（Worker 启动日志内记录） |
| 设备 | HUAWEI NOH-AN00，Android 12 / API 31，构建 `NOH-AN00 4.2.0.196(C00E182R6P6)` |
| 安装包 | `com.pockt48.lrc_to_cc_video.aiint`（幕刻 AI联调），versionName `1.0-aiint`，versionCode 1，安装/更新 2026-12-18 20:34:41 |
| APK SHA-256 | `51fa9df75e9a5178c7e018ed012ed19accd33c3332b8ae9fa6f92be66e986922`（设备已安装与本地 `app/build/outputs/apk/aiInt/app-aiInt.apk` 一致） |
| 脱敏服务地址 | Android 访问 `https://127.0.0.1:18770`（adb reverse `tcp:18770 tcp:18770`）→ 主机 TLS 代理 `127.0.0.1:18770` → API `http://127.0.0.1:18771` |
| 联调起止时间 | 约 2026-12-18 22:55:41 - 23:00:30 CST（全部服务停止）；23:00-23:03 完成收口复核 |

## 2. 隔离拓扑与运行组件

```text
Android App (aiint, AI_ALLOWED_HOST=127.0.0.1)
   │ HTTPS (设备 https://127.0.0.1:18770, adb reverse tcp:18770)
   ▼
TLS 终止代理 /tmp/p48-g4c/tls_proxy.py  → 127.0.0.1:18770
   │ HTTP 127.0.0.1:18771，剥离客户端转发头并强制 X-Forwarded-Proto: https
   ▼
Standard API: python -m pocket48_summarizer.cli（进程 28335，uvicorn 127.0.0.1:18771，ENABLE_WORKER=false）
   │ 读取 /tmp/p48-g4b-final-gate/.env（隔离配置，密钥字段为空）
   ▼
隔离 SQLite /tmp/p48-g4b-final-gate/data/mobile-g4b-final-gate.sqlite3（migration 43，含 043_mobile_budget.sql）
   ▲
独立 MobileWorker 进程（临时 launcher，仅 MobileWorker，Mock/Disabled Provider，LocalOnlyStore）
```

- 未启动任何旧 Web `DurableWorker`；未启动第二个 Worker；未连接或修改生产 Web 数据库。
- 隔离配置文件权限 0600、目录 0700，由 `deploy/mobile-integration.env.example` 生成，未复制所有者 `.env`；`MOBILE_OSS_VERIFIED=false`、`MOBILE_ANALYSIS_ENABLED=false`、`MOBILE_HIGHLIGHTS_ENABLED=false`、`MOBILE_UPLOAD_ONLY_ENABLED=false`、`AUTH_REQUIRED=true`、`ENABLE_WORKER=false`。

## 3. 实施摘要

1. **启动前核验**：核对两端固定 Commit、工作区干净；确认端口 18770/18771 无监听、无旧进程；阅读 Mobile API 路由、Mobile Auth/Job API、Worker 入口、HTTPS 校验、Android `GatedAiMobileApi`/Host 白名单、Migration 043 与 G4-B 隔离配置。
2. **隔离 API 启动**：以固定 Backend 源码、隔离 cwd 与隔离 `.env` 启动标准 API 入口，监听 `127.0.0.1:18771`，`ENABLE_WORKER=false`，健康检查与数据库连接正常。
3. **HTTPS 终止代理**：使用既有专用测试证书（CN/SAN=127.0.0.1，APK 内置同一测试证书）启动本地 TLS 代理，仅记录 method/path/status，不记录 header/body；强制覆盖 `X-Forwarded-Proto: https` 并剥离客户端转发头。
4. **独立 Worker**：由于标准 `worker_cli` 在该隔离配置下会启动旧 Web `DurableWorker` 且 `MobileService.worker=None`（见第 7 节 Note-1），本轮使用**临时 launcher** 在相同 Backend Commit、相同隔离 DB 下仅实例化并运行 `MobileWorker`；Provider 适配器为 Disabled（任何 execute 调用计数并断言失败），存储为 LocalOnlyStore（禁止 OSS 签名）。Worker 启动/停止两次，验证单实例、重启零付费、SIGTERM 资源释放。
5. **真机联调**：APK 通过 adb reverse 访问 `https://127.0.0.1:18770`，完成登录、能力查询、Host 白名单拒绝（`localhost`）、能力禁用页面提示、网络中断/恢复、退出与重新登录；全程未创建上传或任务。
6. **安全探测**：通过 HTTPS 代理和直连分别验证 healthz、无 Token/错误 Token 401、代理覆盖 X-Forwarded-Proto、明文直连 403 `https_required`、Host 白名单 400、畸形 JSON（HTTPS 422）、不存在任务 ID 的 status/result/cancel 404、重复 cancel 同幂等键 404、retry 503、Token 过期 401 后重新登录。
7. **零付费收口**：停止全部服务与临时进程，确认端口/进程释放；复核隔离库预算与业务表全 0、Provider 0 调用、生产库 SHA-256 不变；归档脱敏日志、截图与快照。

## 4. 修改文件清单

**代码**：无。本轮未修改 Android 生产代码、未修改 Backend 固定 Commit 代码、未重新构建 APK。

**前端文档分支 `docs/ai-int-g4c-joint-test` 新增（`docs/management/ai-int/`）**：

- `G4-C-implementation-report.md`（本文件）
- `G4-C-test-matrix.md`
- `G4-C-device-verification.md`
- `G4-C-network-and-https-report.md`
- `G4-C-budget-and-isolation-report.md`
- `evidence/G4C/logs/api.log`、`https-proxy.log`、`worker.log`、`worker.stdout.log`、`api_probe.out`
- `evidence/G4C/scripts/tls_proxy.py`、`mobile_worker_only.py`、`api_probe.py`
- `evidence/G4C/screenshots/*.png`（9 张设备截图，密码均为系统掩码）
- `evidence/G4C/device-info.txt`、`device-ui-texts.txt`、`logcat-aiapp-filtered.log`、`logcat-aiapp-pid.log`
- `evidence/G4C/db-snapshot-final.txt`、`db-hashes.txt`、`preflight-final.txt`、`tls-cert-verification.txt`

## 5. 关键技术决策

1. **HTTPS 在本地终止而非让 uvicorn 直接监听 TLS**：固定 Backend API 入口无内置 SSL，且 Mobile API `check_body` 要求 `request.scope["scheme"]=="https"`；使用本地 TLS 终止代理模拟反向代理并强制注入 `X-Forwarded-Proto: https`，不修改 Backend 代码。
2. **沿用隔离目录 `/tmp/p48-g4b-final-gate`**：避免新建/覆盖既有 DB；沿用既有测试证书 `/tmp/p48-g4/tls/cert.pem`（APK 已内置信任）避免重建 APK。
3. **用临时 Mobile-only launcher 做 Worker 联调**：在“固定 Backend Commit 不改代码”和“禁止旧 Web DurableWorker 启动/禁止真实付费”双重约束下，最小化风险地验证 `MobileWorker`；并在报告中将标准 `worker_cli` 行为差异作为缺陷/Note 记录，未修改固定版本。
4. **零费用下的任务接口验证策略**：不创建真实 job/upload（避免触碰 `mobile_jobs/mobile_uploads` 与 Provider），以不存在 ID 的安全只读/幂等 action 请求验证 API 的 404/503 边界与幂等行为；Android 侧验证“暂无分析任务”及能力禁用门控，不伪造任务。
5. **Token 过期在隔离测试账号上验证**：仅在隔离 DB 中更新测试账号 `g4cuser` 的 token 行 `expires_ms`，验证 401 与重新登录；不触碰其他账号或生产库。

## 6. 构建与测试结果

- 本轮无代码改动，未运行 Gradle / Backend pytest 新构建；引用的固定版本基线证据：
  - Backend `19ff52b...` 完整 Mock/Fake 测试 `678 passed, 0 failed, 4 skipped`（既有规范日志 `evidence/G4/G4-B-backend-pytest-19ff52b.log`）。
  - APK 仍为既有构建 `51fa9df7...6922`，与设备已安装包逐字节一致（见 `evidence/G4C/device-info.txt`）。
- 本轮实际执行的联调验证：
  - API/HTTPS/鉴权/任务边界/Worker/Android 真机：见 `G4-C-test-matrix.md`（C01-C18）。
  - 隔离库最终快照：`quick_check=ok`、`migrations_total=43`、业务与预算表均 0（`evidence/G4C/db-snapshot-final.txt`）。
  - Preflight：运行时 exit 0；服务停止后首次直接执行 exit 3（WAL `-shm` 只读边界，非损坏），补齐 `-shm` 后最终 exit 0（`evidence/G4C/preflight-final.txt`）。
  - 生产 Web DB SHA-256 前后一致：`240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c`。

## 7. 已知问题与风险

- **Note-1（Backend 标准 Worker 入口缺陷，未修改固定版本）**：`scripts`/`worker_cli` 对应入口在 `build_services` 中无条件创建旧 Web `DurableWorker` 并由 `await services.worker.start()` 启动；隔离 profile（`MOBILE_OSS_VERIFIED=false`）下 `MobileService.worker=None`。因此标准入口无法在“不启动旧 Web DurableWorker”的前提下单独启动移动 Worker。G4-C 以临时 `mobile_worker_only.py` 完成联调；建议 Backend 后续增加显式的 mobile-only worker 运行模式并补测试。
- **Note-2（loopback 代理头信任）**：uvicorn 默认信任来自 127.0.0.1 的 `X-Forwarded-Proto`；直连明文 `http://127.0.0.1:18771` 并伪造 `X-Forwarded-Proto: https` 时，Mobile API 将其视为 HTTPS（返回 401 而非 403 `https_required`）。无伪造头时明文直连被 403 拒绝；公网入口应仅由可信反代访问，建议生产环境限制 loopback 端口暴露或以 `forwarded_allow_ips` 收窄信任来源。
- **Note-3（任务全链路缺口）**：Mobile API 无任务列表接口；在零费用约束下未创建真实 job/upload，因此“任务列表/详情/状态同步/取消/恢复/幂等创建”的真实数据闭环未执行，仅验证不存在 ID 的 404/503、重复 cancel 同幂等键一致 404，以及 Android 首页“暂无分析任务”和能力禁用门控。
- **Note-4（Preflight 只读 WAL 边界）**：隔离库为 WAL 模式；全部连接关闭后 `-wal/-shm` 被移除，此时 `sqlite3 -readonly`（`mobile-preflight.sh`）无法创建 `-shm` 会 fail-closed 返回 exit 3 并提示“database unreadable or corrupt”，但 `PRAGMA quick_check=ok`。在隔离副本复现；先用一次普通 sqlite3 打开生成 `-shm/-wal` 后 preflight exit 0。建议后续改进 preflight 或运维流程。
- **Note-5（隔离库认证测试数据）**：为登录/过期测试在隔离 DB 新增本地测试账号 `g4cuser`（非管理员）与 2 条 `mobile_tokens` 行（`users=2`、`mobile_tokens=2`）；其他业务/预算表保持 0。密码仅存 `/tmp/p48-g4c/pw`（0600），Token 仅存 `/tmp/p48-g4c/token`（0600），未入仓库与日志。
- **Note-6（前端工作区未跟踪 `data/`）**：首次启动 API 时因未设置隔离 cwd，后端默认配置在前端仓库根生成了未跟踪的 `data/pocket48.sqlite3`（约 746 KB）及空子目录，创建时间 22:55。该库未用于联调、未提交、未修改任何已有文件；建议所有者确认后清理。
- **Note-7（测试证书）**：使用自签测试证书（仅 CN/SAN=127.0.0.1/localhost，APK `res/raw/ai_int_local_cert.pem` 内置同一证书），未关闭证书校验；仅适用于本地联调，不适用于生产。

## 8. 未验证事项

1. 真实 G4-B 分析链路（ASR/LLM/OSS/高光/总结）——按零费用门禁禁止执行。
2. 真实 job 创建→Worker 处理→状态轮询→结果拉取→取消→恢复的完整闭环（未创建任何 job）。
3. 标准 `worker_cli` 移动专用模式（缺陷未在固定版本修复）。
4. 多 Worker 并发/租约竞争与进程被杀（Kill -9）恢复——本轮仅验证单 Worker、SIGTERM 优雅停止与重启。
5. 生产反向代理（Nginx/Caddy 等）与真实生产域名/公网证书链——本轮为本地 TLS 终止代理与测试证书。

## 9. 验收清单

| 验收项 | 结果 | 证据 |
|---|---|---|
| 固定版本未变（Android `e702fc5...`、Backend `19ff52b...`） | ✅ | 本轮核对；Backend 工作区干净 |
| API 在隔离环境启动、旧 Web 禁用、健康检查正常 | ✅ | `evidence/G4C/logs/api.log` |
| 独立 DB、Migration 043、业务/预算表全 0 | ✅ | `evidence/G4C/db-snapshot-final.txt` |
| HTTPS 终止代理、TLS 握手、证书主机名校验、不关闭校验 | ✅ | `evidence/G4C/tls-cert-verification.txt`、`G4-C-network-and-https-report.md` |
| X-Forwarded-Proto / 明文不误作 HTTPS | ✅（含 Note-2） | `api.log`、`https-proxy.log` |
| Host 白名单（API 400 + Android 精确主机拒绝 localhost） | ✅ | `api_probe.out`、`device-ui-texts.txt`、截图 |
| Android 真机登录/能力查询/断网恢复/重新登录 | ✅ | `G4-C-device-verification.md`、截图 |
| Token 鉴权 200 / 未授权 401 / 错误 Token 401 / 过期 401 | ✅ | `api.log`、`https-proxy.log` |
| 任务安全接口边界（不存在 ID 404/503、重复 cancel 幂等） | ✅（含 Note-3） | `api_probe.out`、`https-proxy.log` |
| Worker 同 Commit/同隔离 DB/单实例/无旧 DurableWorker | ✅（含 Note-1） | `evidence/G4C/logs/worker.log` |
| Worker 重启零付费、资源释放、无残留进程/端口 | ✅ | `worker.log`、收口检查 |
| Provider 调用计数 = 0 | ✅ | `worker.log` 两次 start/stop 均 `provider_requests=0` |
| 预算账本无变化（spent/reserved/unknown=0，calls=[]） | ✅ | `db-snapshot-final.txt` |
| `mobile_jobs/mobile_uploads` 未增加（仍为 0） | ✅ | `db-snapshot-final.txt` |
| 生产 Web DB 未修改 | ✅ | `db-hashes.txt`（前后 SHA-256 一致） |
| 未上传 12min.mp4、未操作 OSS、未改 ACL/¥5 上限/历史 unknown | ✅ | 本轮无相关操作；日志与快照 |
| 敏感信息不入日志/仓库 | ✅ | 证据扫描命中 0；密码/Token 仅 0600 临时文件 |

## 10. 下一阶段依赖建议

- 建议 Backend 增加显式 mobile-only worker 入口/模式，并补“不加载/不启动旧 Web DurableWorker”的自动化断言。
- 建议收敛 loopback 代理头信任（限制明文端口暴露或配置可信代理来源）。
- 若后续 G4-D/真实放行需要任务闭环，需在明确授权与充足预算下创建受控任务并验证列表/详情/取消/恢复；本轮零费用门禁下不执行。
- 建议修复/优化 `mobile-preflight.sh` 对已关闭 WAL 数据库的只读打开行为（或明确运维前置步骤）。

## 11. 停止声明

- 已完成 G4-C 隔离服务启动、HTTPS 代理、独立 Worker 与 Android 真机联合联调，并归档全部证据。
- 未调用真实 ASR/LLM、未创建真实 G4-B Job、未上传样本、未操作 OSS、未修改生产 DB/配置、未修改 ¥5 授权、未合并 main、未部署、未正式发布。
- **立即停止，不自行启动 G4-D 或任何真实分析**；等待 ChatGPT 审核源码/Diff/日志/真机证据以及项目所有者确认。
