# 幕刻 · 发布管理总索引

本目录统一管理 UE 最终验收与正式发布准备。**最终发布结论：BLOCKED（存在发布阻塞项，不允许正式发布）**。正式结论与证据摘要见 [FINAL-RELEASE-READINESS.md](FINAL-RELEASE-READINESS.md)。

## 1. 当前状态速览（2026-12-22）

| 项 | 状态 |
| --- | --- |
| Android 基线 | `main` @ `4b43a863b6de6403b632e083d8b341cc6fb6ece5`（PR #158 合并提交；与 `origin/main` 一致） |
| Backend 基线 | `main` @ `c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6`（与 `origin/main` 及生产 `/healthz` 一致）；CI #20 success |
| Android CI | #233（main @ `4b43a86`）success |
| JVM / 构建 / Lint | 1139 tests / 0 failures；assembleDebug 成功；Lint Debug 0 errors / 152 warnings / 1 hint |
| 正式 Release 签名 | **BLOCKED**（#116，无 keystore/签名配置，`:app:assembleRelease` 被门禁拒绝） |
| 目标设备矩阵 | **FAIL / 未通过**（仅 HUAWEI NOH-AN00 当前 main 覆盖；OPPO/iQOO 当前 release 未测；Pixel API 36 模拟器不可用） |
| 媒体完整性 | 当前代码对应 19 + 14 个真实 MP4 全量校验 PASS（notes：相册/剪映为历史人工证据，长视频未在当前 main 重跑） |
| AI 回归 | 客户端/隔离后端 PASS WITH NOTES；真实云端正例与真实付费流水未验证（正式付费关闭） |
| 安全 / 生产运维 | 安全门禁 FAIL（#116 P0、#160 监控缺失、生产环境/OSS/备份无法独立核验、#159 部署域名漂移） |
| 回滚 | 方案已准备；隔离恢复演练历史 PASS；生产蓝绿回滚未演练、决策人未指定 → 门禁未通过 |
| Release 产物 / Tag | **未生成**（门禁未通过，不自动创建 Tag、不自动发布/部署） |

本次本地执行证据摘要：[ue-final/evidence/2026-12-22-gate-summary.txt](ue-final/evidence/2026-12-22-gate-summary.txt)。

本次文档交付：[PR #161](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/161)（分支 `docs/ue-final-release-readiness`，仅文档/证据；未自动合并）。

## 2. UE 最终验收文档（`ue-final/`）

> 目录说明：`docs/management/release/` 已存在 Phase 10.5 历史大写文档（如 `SECURITY-REVIEW.md`、`ROLLBACK-PLAN.md`）。当前 macOS 文件系统大小写不敏感，为避免覆盖历史文档，本次 UE 最终验收文档统一放在 `ue-final/` 子目录；根目录保留本 README 与最终报告 `FINAL-RELEASE-READINESS.md`。

| 文档 | 内容 |
| --- | --- |
| [FINAL-RELEASE-READINESS.md](FINAL-RELEASE-READINESS.md) | **最终交付报告**：基线、CI、功能/设备/恢复/AI/媒体/安全/构建/回滚/Issue/未验证项/最终建议 |
| [ue-final/release-baseline.md](ue-final/release-baseline.md) | Git 基线、CI、设备与工具环境、已完成阶段、Issue 基线、阻塞摘要 |
| [ue-final/feature-acceptance.md](ue-final/feature-acceptance.md) | 首页/作品库/项目管理、回放下载与导出、任务中心与跨页联动验收 |
| [ue-final/device-compatibility.md](ue-final/device-compatibility.md) | 设备范围、兼容性矩阵、异常恢复矩阵（PASS/FAIL/NOT TESTED/BLOCKED） |
| [ue-final/media-acceptance.md](ue-final/media-acceptance.md) | 最终 MP4 完整性：ffprobe/ffmpeg/时长/PTS/黑帧/音画同步/相册/剪映 |
| [ue-final/ai-acceptance.md](ue-final/ai-acceptance.md) | AI 功能验收（Mock/隔离/真实三层区分、幂等、隔离、计费门禁、手动素材保护） |
| [ue-final/backend-readiness.md](ue-final/backend-readiness.md) | 后端生产准备审计：CI、健康、Worker、OSS/RAM、迁移、预算门禁、备份、日志/监控、兼容性 |
| [ue-final/security-review.md](ue-final/security-review.md) | 安全审计：Release 配置、签名、权限、明文/备份、密钥扫描、依赖许可证、生产安全边界 |
| [ue-final/release-gates.md](ue-final/release-gates.md) | 统一发布门禁表与结论判定 |
| [ue-final/rollback-plan.md](ue-final/rollback-plan.md) | 当前基线的回滚方案与验证状态（引用 Phase 10.5 详细方案） |
| [ue-final/release-notes.md](ue-final/release-notes.md) | 1.0 版本说明草稿、已知限制、安装与升级说明（未发布） |
| [ue-final/remaining-issues.md](ue-final/remaining-issues.md) | GitHub Issue 整理、发布阻塞项负责人/优先级/处理方案、NOT TESTED/BLOCKED |

## 3. 引用的历史验收文档（不复制内容）

| 文档 | 用途 |
| --- | --- |
| [../d3-04/README.md](../d3-04/README.md) | D3 第四批最终验收、Review Fix 01、真实 HLS、隔离后端、390dp/权限/无障碍证据 |
| [../d3-03/README.md](../d3-03/README.md) | D3 第三批跨页面业务联动（#149/#150/#151） |
| [../d3-closeout/README.md](../d3-closeout/README.md) | D3 前两批收尾（#147/#148/#129） |
| [../ai-int/AI-CLOSEOUT-acceptance-report.md](../ai-int/AI-CLOSEOUT-acceptance-report.md) | AI-CLOSEOUT 非付费闭环与生产归档（§12） |
| [../ai-03/AI-03-batch-export-acceptance-report.md](../ai-03/AI-03-batch-export-acceptance-report.md) | AI-03 高光批量导出验收 |
| [../release-01/acceptance-matrix.md](../release-01/acceptance-matrix.md) | RELEASE-01 统一发布质量验收矩阵（UX06/Phase10.5/AI/异常恢复） |
| [../release-02/release-readiness.md](../release-02/release-readiness.md) | RELEASE-02 正式发布准备（NO-GO：签名缺失、稳定性收敛） |
| [../ue-06/ACCEPTANCE-REPORT.md](../ue-06/ACCEPTANCE-REPORT.md)、[../ue100-e/acceptance-report.md](../ue100-e/acceptance-report.md) | UE-06 / UE100 最终验收（OPPO Android 16 / HUAWEI 真机证据） |
| [PHASE10-5-MEDIA-RELEASE-ACCEPTANCE.md](PHASE10-5-MEDIA-RELEASE-ACCEPTANCE.md) | Phase 10.5 媒体性能、设备兼容与异常恢复验收（历史） |
| [PRODUCTION-READINESS-REPORT.md](PRODUCTION-READINESS-REPORT.md)、[SECURITY-REVIEW.md](SECURITY-REVIEW.md)、[ROLLBACK-PLAN.md](ROLLBACK-PLAN.md)、[BACKUP-RESTORE-REPORT.md](BACKUP-RESTORE-REPORT.md)、[MONITORING-AND-ALERTING.md](MONITORING-AND-ALERTING.md)、[PRODUCTION-DEPLOYMENT-PLAN.md](PRODUCTION-DEPLOYMENT-PLAN.md) | Phase 10.5 生产就绪/安全/回滚/备份/监控/部署方案（历史审计基线） |
| [RELEASE-ACCEPTANCE-REPORT.md](RELEASE-ACCEPTANCE-REPORT.md) | Phase 10.5 发布验收报告（NO-GO） |

## 4. 本次执行与未执行边界

**已执行（只读/本地/文档）**：

- `git fetch origin --prune`、本地 `main` 快进至 `4b43a86`、GitHub API 查询 PR/Issue/CI/Tag/Release。
- 本地 `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`（147 类/1139 tests/0 failures、构建成功、Lint 0 errors）；`:app:lintRelease`；`:app:assembleRelease`（预期被签名门禁拒绝）。
- 生产公开端点只读健康检查（`https://api.snh48stats.top/healthz`）。
- 创建 2 个发布审计 Issue（#159、#160）；整理本目录文档。

**未执行（需独立授权）**：

- 未生成正式 Release Tag、未生成/发布签名 APK/AAB、未自动发布应用商店、未自动部署/修改生产后端或服务器。
- 未修改生产配置/数据库/OSS/密钥，未执行不可逆迁移，未调用真实付费 ASR/LLM。
- 未自动合并任何 PR、未自动关闭任何 GitHub Issue。
- 未修改生产代码；本轮为纯文档/验收/发布准备交付。
