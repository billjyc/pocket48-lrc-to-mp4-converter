# 发布基线（Gate 01：Git 与发布基线）

- 审计时间：2026-12-22 20:59 CST（UTC 12:59）
- 证据：[evidence/git/repo-state.txt](evidence/git/repo-state.txt)、[evidence/ci/ci-status.txt](evidence/ci/ci-status.txt)、[evidence/prod/health-endpoints.txt](evidence/prod/health-endpoints.txt)

## 1. 仓库与提交

| 项 | Android | Backend |
| --- | --- | --- |
| 仓库 | `billjyc/pocket48-lrc-to-mp4-converter` | `billjyc/pocket48-summarizer` |
| `origin/main` | `3247cb4c0c11484d4a34b6b514c4d95d85ca2aa1`（Merge PR #165） | `f6ba90f4c3ecaf67701f3d20675b0b7f644b7304`（Merge PR #9） |
| 审计分支/工作树 | `docs/final-release-audit` / `/Users/xli62/AndroidStudioProjects/Lrctoccvideo-final-audit` | detached `/tmp/final-audit/backend-main`（仅测试，不改主工作区） |
| 主工作区状态 | 主工作区当前在已合并分支 `docs/ue-final-release-readiness`（`c82fbfa`，为 `origin/main` 祖先）；本地 `main` 分支指向 `dc5b881`（落后 3 个提交）；无未提交改动 | 主工作区 `main` 指向 `c3fc00c`（落后 `origin/main` 2 个提交）；无未提交改动 |
| 开放 PR | #162 RELEASE-03（head `4a81d9e`，CI success，mergeable clean，未合并） | #8 RELEASE-03（head `fa1afbb`，CI success，mergeable clean，未合并） |
| 开放 Issue | 9 项：#5、#37、#100、#108、#116、#152、#153、#159、#160 | 0 项（#8 为 PR） |
| Tags / Releases | 0 / 0 | 0 / 0 |
| main CI | Android CI run `51055525813`，`3247cb4`，**success**（2026-12-22T12:18:30Z） | CI run `51046134234`，`f6ba90f`，**success**（2026-12-22T11:29:40Z） |
| PR CI | #162 head CI success（run `51060709306`） | #8 head CI success（run `51060684322`） |
| Release 工作流 | 无运行记录；`environments=[]`、`secrets=[]`、`variables=[]` | 无运行记录；`environments=[]`、`secrets=[]`、`variables=[]` |

说明：本轮审计基线使用 `origin/main` 独立工作树，不依赖主工作区当前分支；主工作区本地 `main`/后端本地 `main` 落后属于本地未同步状态（审计未替用户执行 `pull`/切换）。审计工作树仅新增 `docs/management/final-release/`，无代码改动。

## 2. 目标发布提交关系

- **Android 目标发布代码**：`3247cb4`。自 D3-04 合并 `4b43a86` 至 `3247cb4`，`app/src/main`、`app/build.gradle.kts`、`gradle/` **无源码差异**；仅新增 `androidTest` 测试文件（RELEASE-05 设备 E2E）、README、工作流清理步骤、文档。因此 OPPO PGFM10 Debug 246 项（RELEASE-04，基线 `d83f805`）与 HUAWEI NOH-AN00 当前 main 设备证据对当前生产代码有效，但仍是 **Debug 构建**，不等同正式签名 Release 验收。
- **Backend 目标发布代码**：`f6ba90f`。生产 `/healthz` 返回 `c3fc00c`，与 `f6ba90f` 的差异仅为 `scripts/mobile_e2e_fake/`（RELEASE-05 隔离测试工具，不进入运行时），**运行时源码一致**。
- **正式 Release 制品**：**不存在**。`assembleRelease`/`bundleRelease` 被签名门禁拒绝（见 [release-artifacts.md](release-artifacts.md)），无法建立正式 APK/AAB → 提交的追溯关系。临时测试签名 APK/AAB 的 app 源码与 `3247cb4` 一致，但密钥为已删除的临时测试密钥，不可作为发布制品。
- **版本号/发布日期/更新说明**：默认 `versionCode=1`、`versionName=1.0`，所有者尚未冻结；`release-notes.md` 仍为 DRAFT / NOT RELEASED（本轮更新为 FINAL 审核版）。

## 3. 生产版本（只读证据）

| 端点 | 结果（2026-12-22 20:59 CST） | 说明 |
| --- | --- | --- |
| `GET https://api.snh48stats.top/healthz` | HTTP 200 `{"status":"ok","release":"c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6","worker_enabled":false,"missing_configuration":[],"emoji_font":"Noto Color Emoji"}` | 与 Backend main 运行时一致；`worker_enabled=false` 为 API 进程设计，不代表独立 Worker 存活 |
| `GET https://p48.ruokezhang.com/healthz` | HTTP 200（Caddy）`{"status":"ok","release":"77c3e013d3861ae4c7b7b7fbc0e0d6c63e4d7c56",...}` | 该提交不在审计的 Backend 仓库历史中；与 `api.snh48stats.top` 是不同 release/部署，拓扑需所有者确认（#159） |

## 4. 工具链与构建环境

- Android：Kotlin 2.3.20、AGP 9.4.0、Gradle 9.6.0、compileSdk/targetSdk 37、minSdk 28、JDK（CI 配置 25；本机使用 `~/.gradle/jdks` 下的 Temurin 25.0.3 完成最终 Lint，JDK 21.0.2 在 Lint 阶段触发 JVM C1 编译器崩溃，记录于 defect-register FINAL-NOTE-001）。
- Backend：Python 3.12.12 隔离 venv、`requirements.lock`、pytest 9.1.1。

## 5. Gate 01 判定：FAIL

满足项：双仓 main SHA 明确、CI success、无未解决合并冲突（PR #162/#8 mergeable clean）、生产 API 健康且运行时与 main 一致。

未满足项：
1. 无正式签名 APK/AAB，无法建立正式制品到发布提交的追溯（第 2 节）。
2. RELEASE-03 必要运维交付仍在未合并 PR #162/#8；版本号/发布日期未由所有者冻结。
3. 生产旧域名指向未知 release，生产拓扑与基线关系不明确。
