# RELEASE-05 基线、环境与授权状态

- 日期：2026-12-22（Asia/Shanghai）
- 真实付费授权：`REAL_PAID_TEST_AUTHORIZED=false`；`AUTHORIZED_JOB_COUNT=0`；`AUTHORIZED_BUDGET_CNY=0`（本项目所有者提示词不构成授权）

## 1. 仓库基线

| 项 | Android | Python 后端 |
| --- | --- | --- |
| 仓库 | `billjyc/pocket48-lrc-to-mp4-converter` | `billjyc/pocket48-summarizer` |
| 基线 `origin/main` | `629c843`（Merge PR #163 / RELEASE-04） | `c3fc00c`（Merge PR #7 / AI closeout audio lifecycle） |
| 开发分支 | `fix/release-05-ai-e2e` | `fix/release-05-ai-integration` |
| 工作树 | `/Users/xli62/AndroidStudioProjects/Lrctoccvideo-release-05` | `/Users/xli62/PycharmProjects/pocket48-summarizer-release-05` |
| 执行前主工作区 | 干净（原工作树在 `docs/ue-final-release-readiness` 分支） | 干净（主工作区在 `main`） |
| 本轮修改 | 新增 1 个 androidTest + release-05 文档/脚本（不改生产代码） | 新增 `scripts/mobile_e2e_fake/`（测试工具，不改生产代码） |

- 其他 worktree（`Lrctoccvideo-release-04`、`release03`、`d3-*`、`pocket48-summarizer-release03`）未修改。
- 禁止直接修改 main：本轮所有改动在独立分支；不自动合并。

## 2. 工具链与设备

| 项 | 值 |
| --- | --- |
| JDK | OpenJDK 21.0.2（Gradle Wrapper 9.6.0） |
| Android SDK | `/Users/xli62/Library/Android/sdk`；compileSdk/targetSdk 37、minSdk 28 |
| 后端 Python | 隔离 venv `/tmp/pocket48-release-05-python`，Python 3.12.12（uv 创建，`requirements.lock` + `pip install -e . --no-deps`） |
| 后端测试隔离 | pytest `conftest.py` 强制临时 `DATA_DIR/MAINTENANCE_DIR`、`POCKET48_TEST_ISOLATION=1`，并校验仓库生产 DB/数据目录零副作用 |
| 宿主机媒体/网络工具 | ffmpeg/ffprobe、openssl、curl |
| 设备 | OPPO PGFM10 / Android 16 / API 36 / ColorOS V16.0.0；`c2.mtk.avc.encoder`；约 140GiB 可用 |
| 安装方式 | `tools/oppo-install-bypass.sh install`（临时禁用 `com.oplus.appdetail` 并关闭安装预扫描，安装后恢复） |

## 3. 隔离测试链路（阶段 A）

```text
Android 真机（Debug 包 + 生产 AI 客户端/Repository/音频提取）
  └─ adb reverse tcp:18780 → 宿主机本地 TLS 终止代理（自签 127.0.0.1 证书，测试证书 pinning）
       ├─ /api/mobile/v1/* → 真实 FastAPI API 进程（uvicorn，独立端口 18781）
       │     └─ 真实 AuthService / MobileService / MobileRepository → 独立 SQLite
       ├─ /mock-oss/* → 同一 API 进程上的测试假 OSS 磁盘路由（仅 mobile/v1/audio/ 前缀）
       └─ 独立 Worker 进程（worker_cli._run_mobile_worker + 真实 MobileWorker）
             └─ 真实 MobileAnalysis（ASR/LLM 协议、预算账本、校验）
                   └─ httpx.MockTransport 模拟 ASR/LLM 供应商（零外部网络、零费用、可故障注入）
```

- 不读取仓库 `.env`；`Settings(_env_file=None, ...)` 显式构造；`MOBILE_OSS_VERIFIED=false` 且不构造 `MobileOSS`；仅使用测试占位密钥（`e2e-dummy-*`）。
- 与正式 API 一致的请求/响应契约（OpenAPI `mobile/v1`）、相同的幂等/安全/预算判定代码；仅传输层供应商与 OSS 为测试替身。
- 版本关联：Android Debug 构建（基线 `629c843` + 本轮测试文件）、后端 `c3fc00c` + `scripts/mobile_e2e_fake`、SQLite 迁移 001–045（`schema_migrations=45`）、Fake 供应商（MockTransport）。
- 未连接生产数据库、未访问外部供应商/OSS 网络、未上传任何用户素材。

## 4. 历史资料阅读

已阅读并复用：Android `docs/management/ai-int/`（aiInt 构建门禁、G4-C 真实链路记录）、`d3-04/ai-idempotency-and-billing.md`、`d3-04/backend-isolated-verification.md`、`release/ue-final/ai-acceptance.md`、`security-review.md`、`remaining-issues.md`；后端 `README.md`、`ARCHITECTURE.md`、`pyproject.toml`、`requirements.lock`、`deploy/mobile-integration.env.example`、`docs/phase-11.1/11.2/11.3/11.4`、移动 API/Worker/Repository/预算账本源码与迁移 038–045。历史结论不作为本轮结果，均重新实测或显式标注历史证据。
