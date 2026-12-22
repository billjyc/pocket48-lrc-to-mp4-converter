# UE 最终验收与正式发布 · Git 与版本基线

- 采集日期：2026-12-22（Asia/Shanghai）
- 采集方式：本地 `git fetch origin --prune`、GitHub REST API、`adb devices`、本地构建与健康端点只读请求。
- 本文只记录本次实际采集结果；旧报告中的状态不直接沿用。

## 1. 仓库基线

| 项 | 值 | 结论 |
| --- | --- | --- |
| Android 仓库 | `billjyc/pocket48-lrc-to-mp4-converter` | — |
| 本地 `main` / `origin/main` | `4b43a863b6de6403b632e083d8b341cc6fb6ece5`（一致） | PASS |
| PR #158 | 已合并且已关闭；merge commit `4b43a863b6de6403b632e083d8b341cc6fb6ece5`（2026-12-22T08:15:28Z） | PASS |
| 工作区 | 干净，无未提交修改（验收开始时 `git status --short --branch` 仅显示 `## main...origin/main`） | PASS |
| 本地分支 | `main`、`feature/d3-03-cross-page-integration`、`fix/d3-02-export-stability-closeout`、`fix/d3-04-final-acceptance`（均已合入或保留，无待合并新分支） | PASS |
| OPEN PR | 0 个（验收采集时）；本次文档交付创建 PR #161（`docs/ue-final-release-readiness`，仅文档，未合并） | PASS（代码基线）/ 待审核 |
| Tags / Releases | 0 个 Tag、0 个 Release | 未正式发布 |
| 既有未合并重要分支 | 无 | PASS |

> 说明：PR #158 已包含 D3-04 最终验收与 Review Fix 01 整改；D3 第三批研发不再重复实施。本文档及本次发布准备只新增文档与验收证据，不改动生产代码。

### Android 最近 CI

| 项 | 值 |
| --- | --- |
| 最新 main CI | Android CI run **#233**（run id `51008524624`），`head_sha=4b43a863b6de6403b632e083d8b341cc6fb6ece5` |
| 状态 | **success**（job：`Unit tests, Lint and Debug APK`，完成于 2026-12-22T08:21:03Z） |
| 前序关键运行 | #232（PR #158 分支，success）、#229（main `0d66ab7`，success） |
| 说明 | 该工作流包含 `testDebugUnitTest`、`assembleDebug`、`assembleDebugAndroidTest`、`lintDebug`；不包含真机 AndroidTest，也不包含正式签名 Release 构建 |

### 本次在 main 基线实际执行的本地门禁

命令：`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --console=plain`

| 项 | 结果 |
| --- | --- |
| JVM 单元测试 | **147 个测试类 / 1139 tests / 0 failures / 0 errors / 0 skipped** |
| Debug APK | `BUILD SUCCESSFUL`（`app/build/outputs/apk/debug/app-debug.apk` 已产出） |
| Lint Debug | **0 errors / 152 warnings / 1 hint** |
| 正式 Release 打包门禁 | `:app:assembleRelease` 在配置阶段被签名门禁拒绝（预期；详见 [release-gates.md](release-gates.md)） |
| Release Lint | `:app:lintRelease` → `BUILD SUCCESSFUL in 3m 35s`，**0 errors / 153 warnings / 1 hint** |

## 2. Backend 仓库基线

| 项 | 值 | 结论 |
| --- | --- | --- |
| 仓库 | `billjyc/pocket48-summarizer`（本地 `/Users/xli62/PycharmProjects/pocket48-summarizer`） | — |
| 本地 `main` / `origin/main` | `c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6`（一致） | PASS |
| 工作区 | 干净 | PASS |
| 最新 CI | CI run **#20**，`head_sha=c3fc00c`，**success**（完成于 2026-12-20T13:25:13Z） | PASS |
| OPEN PR | 0 个 | PASS |
| 数据库迁移 | 001–045（含 043 预算账本、044 一次性门禁、045 上传清理复查） | 代码基线通过 |
| 生产 API 健康 | `GET https://api.snh48stats.top/healthz` → HTTP 200，`status=ok`，`release=c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6`，`missing_configuration=[]`，`worker_enabled=false`（API 进程） | API 可达且版本与 main 一致 |
| 生产域名旧值 | `p48.ruokezhang.com` 仍出现在 Backend 部署文档/工作流/Caddy 模板；本机访问 8s 超时（DNS 仍为 `47.76.255.186`） | 已登记 Issue #159 |

## 3. 设备与工具环境

| 项 | 实际状态 |
| --- | --- |
| 真机 | HUAWEI `NOH-AN00` / Android 12 / API 31（HarmonyOS `4.2.0.196(C00E182R6P6)`），本次 `adb devices` 可见 |
| OPPO PGFM10 / Android 16 / API 36 | 未连接；仅有历史阶段（UE-05/UE-06/UE100-B 等）真机证据，不代表当前 main 重测 |
| iQOO Neo 10 | 未连接；当前发布矩阵 NOT TESTED |
| Pixel API 36 模拟器 | 未执行；本机 `~/.android/avd/ue04.avd` 为 **API 31** `google_apis/arm64-v8a`，`$ANDROID_HOME/system-images` 仅 `android-28`、`android-31`，无 API 36 系统镜像；历史 API 36 模拟器曾因 HVF 失败（见 Phase 10.5 报告） |
| 宿主机媒体工具 | `/opt/homebrew/bin/ffmpeg`、`/opt/homebrew/bin/ffprobe` 可用 |
| 证书/签名资料 | 仓库无 `keystore.properties`、无 `*.jks`/`*.keystore`；环境无 `MUKE_RELEASE_*` 变量；`keystore.properties.example` 仅在库 |

## 4. 已完成功能阶段（摘要与索引）

以下阶段已完成并已有可追溯验收证据；本阶段不重复研发，只做最终验收引用与发布门禁核对：

| 阶段 | 状态 | 主要证据入口 |
| --- | --- | --- |
| Phase 9 / 10 / 11（Media3、下载/预览/合成导出、AI 协议与高光导出） | 已完成，发布验收见 Phase 10.5 / RELEASE-01 / RELEASE-02 | [RELEASE-ACCEPTANCE-REPORT](../RELEASE-ACCEPTANCE-REPORT.md)、[PHASE10-5-MEDIA-RELEASE-ACCEPTANCE](../PHASE10-5-MEDIA-RELEASE-ACCEPTANCE.md)、[release-02/release-readiness](../../release-02/release-readiness.md) |
| UX-06 / UE-01–UE-10 统一工作台 | 已完成（UE-06/UE-05/UE-04/UE-03、UE100-B/C/D/E 证据） | [ue-06/ACCEPTANCE-REPORT](../../ue-06/ACCEPTANCE-REPORT.md)、[ue100-e/acceptance-report](../../ue100-e/acceptance-report.md) |
| AI-01 / AI-02 / AI-03 / AI-CLOSEOUT / AI-INT | 已完成（非付费闭环；真实付费默认关闭） | [AI-CLOSEOUT-acceptance-report](../../ai-int/AI-CLOSEOUT-acceptance-report.md)、[ai-03 验收报告](../../ai-03/AI-03-batch-export-acceptance-report.md) |
| RELEASE-01 / RELEASE-02 | 已完成（结论均为 NO-GO/带条件，正式签名仍缺失） | [release-01/acceptance-matrix](../../release-01/acceptance-matrix.md)、[release-02/release-readiness](../../release-02/release-readiness.md) |
| D3 第一批/第二批/第三批（#145–#152） | 已完成并合入 main（PR #157、#158） | [d3-03/README](../../d3-03/README.md)、[d3-04/README](../../d3-04/README.md) |
| Epic #37 收尾与可选 #153 | 前四批完成；#153 为可选、未启动 | [epic-37-closeout](../../d3-04/epic-37-closeout.md) |

## 5. GitHub Issue 基线（采集时实际状态）

见 [remaining-issues.md](remaining-issues.md) 的完整整理。采集时 OPEN：

- #37 [AI][P2] D3 统一任务中心与任务历史规划
- #100 [Epic] 统一弹幕与 AI 创作工作台
- #108 [UE-10][P1] 统一工作台真机回归与旧编辑入口清理
- #116 [RELEASE][P0] 正式 Release 签名资料缺失
- #5 [QA][P2] 历史回归与发布证据缺口
- #150 [D3-06] 回放下载与导出异常处理
- #152 [D3-08] 跨页回归、前台真机与防重复计费验收
- #153 [D3-09] 完整历史保留与清理策略评审（可选）

本次审计另创建 2 个发布审计 Issue（详见 [remaining-issues.md](remaining-issues.md)）：

- **#159**（P2）Backend 部署文档/工作流仍指向旧域名 `p48.ruokezhang.com`，与实际生产 API `api.snh48stats.top` 不一致。
- **#160**（P1）生产监控与告警未实现且未指定负责人/通知渠道。

> 未自动关闭任何 Issue，未自动合并任何 PR。

## 6. 当前尚未解决的发布阻塞项（摘要）

1. **正式 Release 签名缺失（#116，P0/BLOCKED）**：无签名配置，`:app:assembleRelease` 被门禁拒绝，无法生成可安装/升级的正式签名 APK/AAB、无法验证签名证书指纹与正式 RC 安装升级。
2. **目标设备矩阵未完成（#5 / 本报告设备门禁）**：当前仅 HUAWEI NOH-AN00 可测；OPPO PGFM10、iQOO Neo 10 当前 main 未复测、Pixel API 36 模拟器不可用；真实 TalkBack 人工听审、系统级权限弹窗等 NOT TESTED。
3. **生产运维与安全可核验性（BLOCKED / FAIL）**：无生产 SSH/只读凭据，生产 Worker、数据库、OSS 最小权限、备份存在性、日志脱敏、防火墙无法独立核验；监控告警缺失（#160）；部署文档域名漂移（#159）；回滚脚本未在生产演练。
4. **真实付费 AI 范围限制（非付费发布范围下为 NOTES）**：正式环境付费能力保持关闭，真实云端高光正例闭环未验证、真实供应商计费流水 BLOCKED；不能将 Mock/隔离验证表述为真实供应商付费验收。
