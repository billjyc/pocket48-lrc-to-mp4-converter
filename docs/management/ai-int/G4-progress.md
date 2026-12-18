# G4 执行进度（当前状态）

更新时间：2026-12-19（CST）。本文件为当前交接入口；历史执行快照不得当作当前运行状态。

## 1. 当前阶段状态

| 阶段 | 状态 | 说明 |
|---|---|---|
| G4-A | **PASS WITH NOTES** | Backend 费用账本与隔离准备已完成；保留主账号凭据安全例外、事前人工标注豁免 |
| G4-B 所有者授权 | **PASS** | 最多一个新 job/一次完整分析；新增累计预算 CNY 5.00 |
| G4-B 自动付费重试门禁 | **PASS（已修复并复验）** | PR #1 已合入 Backend main `6321e42`；G4-C-R 独立复核全部移动付费路径并新增语义失败/手动恢复调用键用例（33 passed） |
| G4-B 供应商计费上界 | **VERIFIED WITH NOTES** | 官方文档核定 `qwen3.7-plus` 最大输出 131072、`max_completion_tokens` 含思维链+回答且超限停止、思考 Token 按输出计费、北京输出 8 元/百万 token；`65536` 仅为应用 ceiling；“+10 token 容差”原文未检索到，保留防御性预留并标 NOT VERIFIED |
| G4-B 真实分析 | **NOT TESTED / BLOCKED** | 真实 ASR/LLM 0 次；新 job 0；新增费用 ¥0；未解锁，等待审核与所有者放行 |
| G4-C 联合联调（零付费） | **PASS WITH NOTES** | 已完成并合入 Android main（PR #57）；登记 3 个后端问题已在 G4-C-R 整改 |
| G4-C-R 后端运行安全整改 | **PASS（已合并）** | G4CR-01/02/03 + 付费安全复验全部 PASS；Backend PR #2 已合并 main `48a7264`；CI success |
| G4-C-R 合并后零付费复验（G4-C-R-VERIFY） | **PASS WITH NOTES** | 基于 Backend main `48a7264` 独立复验：27/27 运行时检查、Preflight 45、Worker 14、HTTPS 15、付费安全 65、完整 722 passed、CI 50331703392 success；非阻塞 VERIFY-F01 日志可观测性问题；G4-B 仍 BLOCKED |
| G4-C 真实缓存重排 / 真实业务验收 | **NOT STARTED / BLOCKED** | 依赖 G4-B 真实结果缓存、G4-C-R/VERIFY 文档审核与所有者单独授权；本阶段未获准启动 |
| G4-D | **NOT STARTED** | 未启动 |

## 2. 历史执行事实（G4-C-R 阶段快照，2026-12-18；已被 PR #2 合并与 §2A 合并后复验取代，仅作历史记录）

- Android（历史快照）：当时 main `509c1eca9bc4d604ba01fe97f7b2101ee2c4a640`；文档分支 `docs/ai-int-g4c-r-remediation`；未修改 Android 生产代码。**当前基线见 §2A。**
- Backend（历史快照）：当时基线 main `6321e42844afde631bab2b0d712d01a305aa8fd3`；整改分支 `fix/ai-int-g4c-r-runtime-safety` @ `8617532b8455889609b6fd82e45a5e3c172bfa4f`（含 `965af67` 整改、`3be0a1e` CI、`8617532` BUGFIX-01）；PR <https://github.com/billjyc/pocket48-summarizer/pull/2> 当时状态 OPEN/未合并——**后续已合并 Backend main `48a7264bfd7cdd5d396eafb8ddec5c043ff4840b`，当前状态见 §2A。**
- G4CR-01：新增 `WORKER_MODE=all|web|mobile` 与 `pocket48-mobile-worker`；API 进程永不启动 `MobileWorker`；独立移动 Worker 使用同一配置/数据库/预算账本；维护目录单实例 `flock`；ready 仅真实启动后写入并清理；SIGINT/SIGTERM 优雅退出 0，启动失败/意外退出非零；重启冻结遗留 calling 调用。
- G4CR-02：`TRUSTED_PROXY_IPS` 显式 IP/CIDR 白名单（默认空）；uvicorn `proxy_headers=False`；`TrustedProxyMiddleware` 仅信任白名单来源的单个转发头，重复/多值 fail closed；`TRUSTED_HOSTS` 禁止 `*`；Cookie Secure 行为有测试覆盖；示例配置与部署文档已更新。
- G4CR-03：`mobile-preflight.sh` 委托 `mobile_preflight.py` 使用 `mode=ro` + `query_only` + 单一只读快照读取 WAL（不删 WAL、不强制 checkpoint）；新增预算账本一致性/guard/calling-unknown 与实例 schema 检查；`Database.initialize()` 显式关闭迁移连接、`busy_timeout` 前置；旧 G4-C 隔离库复验 exit 0 且主库哈希不变。
- **G4-C-R-BUGFIX-01（commit `8617532`）**：Preflight 从 `schema_migrations` 强制校验 043 已应用；仅 042 旧库/缺 043 一律 exit 3 fail closed，禁止用缺少预算表推断预算为零；043 后账本表和一致性检查保留；无自动迁移。新增 7 个临时 SQLite 用例（042 阻断、缺 043 表缺失/存在阻断、043 标记但表缺失阻断、043 账本不一致阻断、043 正常通过、043 原有活动检查）。
- 测试（BUGFIX-01 后）：`722 passed, 0 failed, 0 skipped, 2 warnings`（86.50s，exit 0）；`test_mobile_preflight_wal.py` 16 passed、`test_mobile_integration_profile.py` 29 passed；此前全套：`715 passed`。新增/受影响：`test_proxy_https.py` 15、`test_mobile_worker_cli.py` 6、`test_paid_call_safety.py` 33。
- 质量：变更文件 `ruff check` All checks passed；新增/修改预检文件 `ruff format` 已执行；`compileall`/`node --check`/`bash -n`/部署文件检查通过。
- CI：GitHub Actions run `50330939619` 对应 BUGFIX-01 提交 `8617532` **success**（2m25s，722 passed）；历史 run `50328737085` success（715 passed）。证据：`evidence/G4CR/G4-C-R-BUGFIX-01-ci.txt`。
- 零付费与生产保护：真实 ASR/LLM 0 次、新增费用 ¥0、无上传/OSS 操作、生产 Web 数据库未连接/修改、未合并 main、未部署、未发布。
- 完整报告：`docs/management/ai-int/G4-C-R-implementation-report.md`；证据：`docs/management/ai-int/evidence/G4CR/`。

## 2A. 最新执行事实（G4-C-R-VERIFY，2026-12-19 CST）

- Backend 已合并 main：`48a7264bfd7cdd5d396eafb8ddec5c043ff4840b`（PR #2，合并树与审核头 `8617532` 完全一致）；Android main：`b445c4007af0aca940c8b26f26cd63e2d8f2b82e`（PR #59 已合并）；Backend 工作区干净，Android tracked 干净，既存未跟踪 `data/` 未触碰。
- 合并后 main CI：run `50331703392` **success**（722 passed in 93.85s，Python 3.12.16）。
- 门禁测试：Preflight 相关 45 passed（`test_mobile_preflight_wal.py` 16 + `test_mobile_integration_profile.py` 29）；Worker 生命周期 14 passed；HTTPS 15 passed；付费安全 65 passed（`test_paid_call_safety.py` 33 + budget/recovery）；完整 pytest **722 passed, 0 failed, 0 skipped, 2 warnings**（87.28s）；变更范围 Ruff All checks passed、compileall/bash/node 通过。
- 独立运行时复验（临时 SQLite/目录/端口 18775–18777，Mock/Fake，无真实凭据）：**27/27 PASS** —— 042/缺 043/缺表/账本不一致/锁定/损坏/不可读 fail closed，043 正常、WAL 读取且不修改、不自动迁移；Worker 专用入口/单实例/ready/SIGTERM/SIGINT/启动失败/重启 calling→unknown、API 不启动 Worker、同配置同库；可信代理 HTTPS、直接 HTTP 阻断、重复头忽略、非法 Host 400、Cookie Secure、非可信伪造无效、默认不信任任何代理、uvicorn 隐式信任关闭。
- 生产 DB 未连接/未修改：SHA-256 前后均为 `240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c`，mtime 不变；新增费用 **¥0**。
- 新发现：VERIFY-F01（非阻塞：Worker 启动失败日志显示 `ConfigurationError: configuration_error` 隐藏具体原因，exit1/无 ready 行为正确）；V-Note-1（043 前缀识别建议收紧精确匹配，无实际误放行路径）；供应商 10-token 容差仍 NOT VERIFIED。
- 报告：`docs/management/ai-int/G4-C-R-merge-verification-report.md`；证据：`docs/management/ai-int/evidence/G4CR/verify/`。**结论 PASS WITH NOTES；G4-B 仍 BLOCKED / NOT VERIFIED；G4-C 真实重排未启动；不代表真机/生产 VERIFIED。**

## 3. ChatGPT 源码复核（历史快照）

ChatGPT 曾通过 GitHub 只读获取 Backend `c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0`，确认高光 429 `safe_to_repeat`、worker requeue、scan 多轮 cycle 等 P1 缺陷。上述问题已由 PR #1（`19ff52b`/`6321e42`）修复，并由 G4-C-R 独立复验（Mock 测试与源码复核）；历史记录保留于 `G4-B-preflight-blocker-report.md` 与 Issue #56。

## 4. 下一步（等待审核，不自行推进）

GitHub Issue：<https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/56>。

1. 历史已完成：Backend PR #2（已合并 main `48a7264`）与 Android 文档 PR #59（已合并 main `b445c40`）；合并后零付费复验已完成并提交文档 PR #60（`docs/ai-int-g4c-r-verify`，OPEN，未合并）。
2. ChatGPT 独立审核 `G4-C-R-merge-verification-report.md`、`evidence/G4CR/verify/`、合并后 main CI run `50331703392` 与文档 PR #60；所有者确认后可合并文档 PR。
3. 禁止部署生产、修改生产 `app.env`、合并代码或启动真实付费任务；任何后续真实流程需按 §5 前置条件与所有者/ChatGPT 明确放行。
4. 生产部署前必须在 `/etc/pocket48-summarizer/app.env` 显式加入 `TRUSTED_PROXY_IPS=127.0.0.1` 与 `WORKER_MODE=all`（或显式 `web`）；本项目阶段均未修改生产配置。
5. G4-B 真实分析、G4-C 真实缓存重排仍为 BLOCKED / NOT VERIFIED；本轮零付费复验不代表真机或生产 VERIFIED，不得自动启动 G4-B 或 G4-C 真实重排。

## 5. 重新进入 G4-B / G4-C 真实流程的条件

G4-B 真实分析必须全部满足：

1. P1 自动付费重试缺陷修复并通过源码审查 —— ✅ 已修复、合并 Backend main `48a7264`，并完成合并后零付费复验（G4-C-R-VERIFY PASS WITH NOTES，待 ChatGPT 文档审核确认）。
2. Mock 测试证明 429/schema/语义/truncation/unknown/restart/recovery/手动恢复均不会产生第二次付费请求 —— ✅ 33 passed（连同 budget/recovery 共 65 passed）。
3. 供应商计费上界得到权威证据或可验证供应商侧硬限制 —— ⚠️ VERIFIED WITH NOTES：官方文档确认上限/语义/计费；10-token 容差原文未获，保留 +10 保守预留（待 ChatGPT 确认）。
4. API/Worker 版本、隔离 HTTPS 入口和单 Worker 运行方式验证 —— ✅ 已在合并后 main `48a7264` 完成零付费运行时复验（27/27）；G4-B 放行前仍需以新隔离环境再次核验。
5. 新隔离库账本初始状态正确、Preflight 通过 —— ✅ 已用全新临时 SQLite 复验（含 043 强制/失败关闭/WAL/账本一致性）；G4-B 放行前需为新隔离库再次执行 Preflight。
6. 设备、APK 构建属性和样本 hash 再次核验 —— ⚠️ 本阶段未触碰设备，需放行前重新核验。
7. 原有所有者授权仍适用：最多一个新 job、一次完整分析、累计新增 CNY 5.00；未知不重试 —— ✅ 授权仍在，仍需最终确认。

G4-C 真实缓存重排/业务验收额外条件：G4-B 真实分析完成并产生真实结果缓存；G4-C-R 合并与合并后零付费复验已 PASS WITH NOTES（待 ChatGPT 审核文档 PR #60 与所有者确认）；所有者单独授权；不得在未获准前启动。

任何条件未满足，继续 BLOCKED，不得付费调用。

## 6. 历史与安全说明

- 不复用旧 `/tmp/p48-g3`、旧数据库、旧进程、旧端口或旧 guard。
- 不清空账本、不释放 unknown、不手工核销、不扩大 ¥5 上限、不创建第二个 job。
- 不修改生产 Web 数据库，不部署、不合并 main、不发布（除所有者明确授权外）。
- G4-B 真实执行与 G4-C 真实重排仍为 NOT TESTED / BLOCKED；不得标记 VERIFIED。
