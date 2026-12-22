# RELEASE-05：真实 AI 全链路联调、计费安全与业务闭环验收

- 仓库：Android `billjyc/pocket48-lrc-to-mp4-converter`；后端 `billjyc/pocket48-summarizer`
- Android 基线：`origin/main` `629c843`；分支 `fix/release-05-ai-e2e`（工作树 `/Users/xli62/AndroidStudioProjects/Lrctoccvideo-release-05`）
- 后端基线：`origin/main` `c3fc00c`；分支 `fix/release-05-ai-integration`（工作树 `/Users/xli62/PycharmProjects/pocket48-summarizer-release-05`）
- 日期：2026-12-22（Asia/Shanghai）
- 测试设备：OPPO PGFM10 / Android 16 / API 36 / ColorOS V16.0.0（`c2.mtk.avc.encoder`）
- 真实付费授权状态：**`REAL_PAID_TEST_AUTHORIZED=false`，`AUTHORIZED_JOB_COUNT=0`，`AUTHORIZED_BUDGET_CNY=0`**
  → 阶段 B 真实付费验收 **BLOCKED**：真实供应商调用 0 次、真实费用 0 元；本轮全部为阶段 A 零费用验证。

## 结论摘要

| 项 | 结果 |
| --- | --- |
| Android JVM | **147 测试类 / 1139 tests / 0 failures / 0 errors / 0 skipped**（`testDebugUnitTest --rerun-tasks`） |
| Android Debug / AndroidTest 构建 | 成功（112,035,804 / 11,978,662 bytes） |
| Android Lint Debug/Release | Debug **0 errors / 156 warnings / 1 hint**；Release **0 errors / 154 warnings / 1 hint** |
| 后端隔离 pytest | **775 passed / 3 skipped / 0 failed** |
| 隔离 AI 幂等/预算矩阵（AI01–AI20） | **21/21 PASS**（RELEASE-05 后端 `c3fc00c`） |
| 真实跨进程后端 E2E（API/Worker/TLS 独立进程 + Fake 供应商 + 磁盘假 OSS） | **5 组场景全部 PASS**（主链路/超时重试/运行中重启与取消/8 项供应商故障/预算不足） |
| Android 真机 ↔ 真实本地后端 | **PASS**（`Release05BackendE2eDeviceTest`：真实 HTTPS + 登录 + 能力 + 音频提取 + OSS 上传 + 创建 + Worker 分析 + 结果 + 重开恢复 + 账号隔离） |
| Android 真机既有 AI 回归 | **71 项通过**（70 项 AI 批 + `Ai03CloseoutDeviceTest` 独立复跑 1 项） |
| 30 项异常/幂等矩阵 D01–D30 | 见 [idempotency-matrix.md](idempotency-matrix.md)：跨进程 E2E + 隔离矩阵 + Android JVM/真机综合覆盖；无重复计费风险 |
| 新增真实付费 Job / 真实供应商调用 / 真实费用 | **0 / 0 / 0 元**（全部为 Fake/Mock 供应商） |
| 产品缺陷 | **未发现需修复的客户端/后端生产缺陷**；2 项测试/环境观测记录于 [defect-register.md](defect-register.md) |
| 正式发布 AI 门禁 | **有条件：零费用链路与计费安全通过；真实供应商正例与真实计费流水 BLOCKED（待授权 RELEASE-05 Phase B）** |

## 关键实现（本轮新增，均为测试/联调工具，不改生产逻辑）

- 后端 `scripts/mobile_e2e_fake/`：零付费隔离 E2E 运行时（真实 API/Worker 进程 + 真实 `MobileAnalysis` + `httpx.MockTransport` 模拟 ASR/LLM 供应商 + 磁盘假 OSS + 本地 TLS 终止代理 + 故障注入 + 计数控制；`MOBILE_E2E_FAKE=1` 门禁、沙箱必须在临时目录、拒绝真实密钥、拒绝加载仓库 `.env`）。
- 后端 `scripts/mobile_e2e_fake/run_e2e.py`：主链路/超时重试/运行中重启与取消/故障矩阵/预算不足 5 组跨进程场景编排。
- Android `app/src/androidTest/.../Release05BackendE2eDeviceTest.kt`：真机经 `adb reverse` + TLS 代理连接真实本地后端，使用生产 `HttpAiMobileApi`/`HttpAiOssClient`/`OkHttpAiHttpTransport`/`DefaultAiRepository`/`MediaExtractorAudioExtractor`/`MessageDigestAiAudioDigester`，精确信任测试证书（证书 pinning，不关闭 TLS 校验）。
- Android `docs/management/release-05/scripts/run_device_e2e.sh`：一键启动隔离后端、推送证书与受控素材、OPPO 绕过安装、执行真机联调、宿主核对 SQLite/账本/供应商计数。

## 文档索引

| 文档 | 内容 |
| --- | --- |
| [baseline.md](baseline.md) | 双仓库基线、工具链、隔离环境与版本记录 |
| [ai-e2e-acceptance.md](ai-e2e-acceptance.md) | 30 步 AI 用户路径逐项验收（真实后端/真机/自动化/未测分列） |
| [api-contract-verification.md](api-contract-verification.md) | 移动 API 契约、真实 HTTP/TLS 调用与安全边界 |
| [audio-upload-verification.md](audio-upload-verification.md) | 音频提取、摘要、上传授权/OSS/complete、生命周期与异常 |
| [idempotency-matrix.md](idempotency-matrix.md) | D01–D30 异常/幂等/防重复计费矩阵 |
| [account-isolation.md](account-isolation.md) | 账号/会话/服务地址/项目隔离验证 |
| [billing-verification.md](billing-verification.md) | 预算账本、预留/结算/unknown 冻结、一次性授权、真实付费 BLOCKED 与申请模板 |
| [worker-recovery.md](worker-recovery.md) | API/Worker 重启、强杀、租约回收、取消与队列阻断 |
| [ai-result-quality.md](ai-result-quality.md) | 摘要/高光结果解析、证据校验、弹幕映射与质量边界 |
| [clip-export-verification.md](clip-export-verification.md) | 高光审核/调整/导出/批量重试不重复付费 |
| [defect-register.md](defect-register.md) | 缺陷与观测登记 |
| [test-results.md](test-results.md) | 本轮全部命令、统计与证据索引 |
| [remaining-issues.md](remaining-issues.md) | 未验证/阻塞/后续事项 |
| [release-readiness.md](release-readiness.md) | AI 门禁评估与 Issue 关闭建议 |
| `evidence/` | 脱敏证据（JSON 摘要、日志摘要、UI 截图） |
| `scripts/run_device_e2e.sh` | 真机 ↔ 本地隔离后端零付费联调脚本 |
