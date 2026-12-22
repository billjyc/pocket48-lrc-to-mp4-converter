# 幕刻（Pocket48）UE 最终验收与正式发布就绪报告

- 报告日期：2026-12-22（Asia/Shanghai）
- 报告范围：基于 `main` 真实代码与可追溯证据的 UE 最终验收、设备兼容性、异常恢复、媒体完整性、AI 回归、安全审计、发布门禁与正式发布准备。
- 索引：[发布管理总索引](README.md)；详细分册位于 [ue-final/](ue-final/)。

# 最终结论：**BLOCKED**

存在发布阻塞项，**不允许正式发布**。详见 §15 与 [ue-final/release-gates.md](ue-final/release-gates.md)。

---

## 1. 发布基线

| 项 | 值 |
| --- | --- |
| Android 仓库 / 基线 | `billjyc/pocket48-lrc-to-mp4-converter`；`main` = `origin/main` = `4b43a863b6de6403b632e083d8b341cc6fb6ece5`（PR #158 merge commit） |
| Android 工作区 | 干净；无未提交修改；`git fetch origin --prune` 后快进至 `4b43a86` |
| 本地/远端分支 | 代码基线无待合并重要分支；OPEN PR：采集时 0，本次文档交付创建 PR #161（`docs/ue-final-release-readiness`，仅文档，未合并） |
| Tags / Releases | **0 个 Tag、0 个 Release** |
| Android CI | **#233**（run `51008524624`，`head_sha=4b43a86`）**success**；job：Unit tests, Lint and Debug APK（2026-12-22T08:21:03Z） |
| Backend 仓库 / 基线 | `billjyc/pocket48-summarizer`；`main` = `origin/main` = `c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6`；工作区干净；OPEN PR：0 |
| Backend CI | **#20**（`head_sha=c3fc00c`）**success**（2026-12-20T13:25:13Z） |
| 生产 API（只读） | `GET https://api.snh48stats.top/healthz` → **200**，`status=ok`，`release=c3fc00c`，`missing_configuration=[]`，`worker_enabled=false`（API 进程） |
| 设备/工具 | HUAWEI NOH-AN00 / Android 12 / API 31 已连接；OPPO PGFM10、iQOO Neo 10 未连接；Pixel API 36 模拟器不可用（仅 API31 AVD `ue04`，无 API36 镜像）；宿主机 ffmpeg/ffprobe 可用 |
| 签名资料 | 无 `keystore.properties` / `*.jks` / `*.keystore` / `MUKE_RELEASE_*` 环境变量 |
| 已完成阶段 | Phase 9–11、UX-06、UE-01–UE-10、AI-01/02/03/AI-CLOSEOUT、RELEASE-01/02、D3 第一至第四批（#145–#152、#37 收尾）；**不重复研发** |

详细基线：[ue-final/release-baseline.md](ue-final/release-baseline.md)。

## 2. Android CI 状态

- **Android CI #233：success**（`4b43a86`，main）；运行 `testDebugUnitTest`、`assembleDebug`、`assembleDebugAndroidTest`、`lintDebug`，上传 Debug/AndroidTest APK 与报告。
- 本次在本地 main 基线实际复核：
  - `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --console=plain` → `BUILD SUCCESSFUL in 4m 33s`；
  - JVM：**147 个测试类 / 1139 tests / 0 failures / 0 errors / 0 skipped**；
  - Debug APK：`app/build/outputs/apk/debug/app-debug.apk` 产出；
  - Lint Debug：**0 errors / 152 warnings / 1 hint**；
  - `./gradlew :app:lintRelease --console=plain` → `BUILD SUCCESSFUL in 3m 35s`，**0 errors / 153 warnings / 1 hint**；
  - `./gradlew :app:assembleRelease --console=plain` → **构建失败（预期签名门禁）**：`正式 Release 签名资料缺失，已阻止打包`。
- 结论：**通过（Debug/CI 门禁）**；正式 Release 构建被签名门禁阻止，见 §10。

## 3. Backend CI 状态

- **Backend CI #20：success**（`c3fc00c`），执行 emoji 字体校验、`pytest -q`、`compileall`、JS 语法检查、部署脚本 `bash -n`、systemd/配置文件存在性检查。
- 生产公开健康端点：`https://api.snh48stats.top/healthz` → HTTP 200，`release=c3fc00c` 与 Backend main 一致，`missing_configuration=[]`（本次只读实测）。
- 历史隔离验证（D3-04 Review Fix 01）：后端完整 pytest **775 passed / 3 skipped / 0 failed**；AI 防重复计费矩阵 **21 行 PASS**；真实供应商调用 0、真实付费 0 元。
- 生产 Worker/DB/OSS/备份/日志/环境变量无 SSH/只读凭据，**未能独立核验**；监控/告警缺失（#160）；部署文档/工作流域名仍含旧 `p48.ruokezhang.com`（#159）。详见 [ue-final/backend-readiness.md](ue-final/backend-readiness.md)。

## 4. 功能验收结果

| 模块 | 主要验收项 | 状态 |
| --- | --- | --- |
| 首页、作品库、项目管理 | 首页入口/导航；作品库创建/编辑/删除；项目与素材绑定；旧项目兼容；历史项目重开；搜索/筛选/状态恢复；多项目切换隔离 | **PASS WITH NOTES**（旧 APK 覆盖探针未在当前 main 复跑；外部深链 NOT TESTED） |
| 回放下载与视频导出 | 下载状态恢复；HLS 分片来源身份；断点续传；显式重新下载；失败/取消分片保留；前台服务启动失败恢复；合并导出时间映射；ExportJournal；发布对账/未知状态；MP4 完整性 | **PASS WITH NOTES**（H09 同 URL 内容替换为契约边界；真实回放供应商外网 BLOCKED；真实 FGS 限制注入 NOT TESTED；长视频当前 main NOT TESTED） |
| AI 工作台 | 上传/状态核验；ASR 状态；LLM 摘要/高光；时间戳；与剪辑工作台联动；幂等；未知恢复；账号隔离；防重复计费；手动素材保护；素材对应 | **PASS WITH NOTES**（客户端/隔离后端 PASS；真实云端正例与真实计费流水未验证/BLOCKED；详见 §7） |
| 跨页面/任务中心（D3） | X1–X8、A01–A28、C/D/E/F 专项 | 复用 D3-04 证据，A/X 项全部 PASS（记录未验证子项）；见 [d3-04/acceptance-matrix.md](../d3-04/acceptance-matrix.md) |

本轮未修改生产代码、未发现需修复的新功能缺陷。详情：[ue-final/feature-acceptance.md](ue-final/feature-acceptance.md)。

## 5. 设备兼容性结果

| 设备 | 结果 |
| --- | --- |
| HUAWEI NOH-AN00 / Android 12 / API 31 | 当前 main 真机证据充分（D3-04 187 项 + Review Fix 01 21 项 + 既有回归 63 项；JVM 1139）；**PASS** |
| OPPO PGFM10 / Android 16 / API 36 | 仅历史 UE 阶段旧构建证据；**当前 release NOT TESTED** |
| iQOO Neo 10 | 仅更早阶段历史证据；**当前 release NOT TESTED** |
| Pixel API 36 模拟器 | **BLOCKED / NOT TESTED**（本机无 API36 镜像，仅 API31 AVD；历史 HVF 失败） |
| Android API 28 | **NOT TESTED** |

兼容性/恢复要点：竖屏/横屏/旋转 PASS（真机 + 844×390 夹具）；390dp/360dp + 1.5/2.0 字体 + 浅/深色 PASS（Compose 夹具）；相册权限撤销/恢复 PASS（受控 Provider 真实 `SecurityException`）；系统权限弹窗、真实 TalkBack 人工听审 NOT TESTED；后台/熄屏长导出受 HarmonyOS 冻结限制（#129 已收敛为超时安全停止+重试，BLOCKED 系统限制）；前台服务启动失败回滚 PASS（JVM 15 项，真实系统注入 NOT TESTED）。

**设备门禁：FAIL（矩阵不完整）**。详见 [ue-final/device-compatibility.md](ue-final/device-compatibility.md)。

## 6. 异常恢复结果

| 场景 | 结果 |
| --- | --- |
| 网络中断 | PASS（30%/70% 真实 HTTP 断流；真实 HLS H02/H03；读超时真实注入；连接超时黑洞单独注入 NOT TESTED） |
| 下载取消 | PASS（去重、完成竞争、H11 保留分片重提） |
| 进程被杀 | PASS（H10 真实 `am force-stop` 两阶段下载恢复；导出/AI 强杀历史设备证据） |
| 前台服务启动失败 | PASS（JVM T01–T15 启动异常回滚/attempt 隔离；设备级注入 NOT TESTED） |
| 低内存 | NOT TESTED（仅连续导出 3 轮资源有界回归） |
| 存储不足 | 下载 PASS（A27 空间 0 注入）；导出真实 ENOSPC NOT TESTED（JVM 等价分类） |
| 权限撤销 | PASS（受控真实 `SecurityException`/MediaStore 删除 + 恢复复核）；系统权限弹窗 NOT TESTED |
| 重复提交 / 重复导出 | PASS（D15/D16、T15、ExportJournal/Gate、AI Scene B 部分重试） |
| 导出过程中退出页面 | PASS（C2 生命周期、取消确认、旋转/重建、冻结恢复 200s） |
| 项目切换 / 账号切换 | PASS（A28/X6/EXTRA-01；D5/D08/D09/D21 账号隔离） |
| 任务状态未知 | PASS（D11–D14/AI05–07/AI19；未知冻结、不自动重放） |
| 服务重启 | PASS（隔离后端 AI11/AI12；Android 进程恢复）；生产真实服务重启 NOT TESTED |
| 失败重试 | PASS（H04/H05/H06/H11；Scene B 重试；协调器/journal 重试对账） |

**异常恢复：PASS WITH NOTES**；低内存/真实 ENOSPC/系统 FGS 注入/生产服务重启未验证。详见 [ue-final/device-compatibility.md](ue-final/device-compatibility.md)。

## 7. AI 功能回归结果

| 层级 | 结果 |
| --- | --- |
| Android 客户端 Fake/Mock + 真机夹具 | **PASS**：D01–D25 幂等矩阵、账号隔离、未知恢复、手动素材保护 EXTRA-01、AI-03 夹具全闭环/批量导出/强杀恢复（历史强杀）；**不得表述为真实供应商验收** |
| 隔离后端（真实 FastAPI/Repository/Worker/SQLite 迁移 + Fake ASR/LLM/Mock OSS） | **PASS**：pytest **775 passed / 3 skipped / 0 failed**；AI01–AI20 矩阵 **21 行 PASS**；真实供应商 0 次、0 元 |
| 真实生产链路 | **PASS WITH NOTES / 正例未验证**：唯一真实任务完成（上传/ASR/摘要 4 章节/结果版本 2），高光 0 候选；正式付费能力保持关闭、单任务授权 consumed、预算 5 CNY/已结算 0.069455 CNY（负责人归档）；真实多高光正例 NOT VERIFIED、真实计费流水 BLOCKED、生产实时配置未独立读取 |

未发现重复创建任务、跨账号泄露或绕过未知核验的路径；**明确区分 Mock、隔离环境与真实供应商**。详见 [ue-final/ai-acceptance.md](ue-final/ai-acceptance.md)。

## 8. 视频媒体完整性结果

| 检查项 | 结果 |
| --- | --- |
| 样本与校验 | D3-04 本轮 **19 个**真实导出 MP4 + Review Fix 01 **14 个**真实 FFmpeg HLS 端到端 MP4 |
| ffprobe 流信息 / 容器 / 编码 | PASS（MP4、H.264、AAC 规格正确；纯弹幕无音轨符合预期） |
| ffmpeg 全量解码 | PASS（19/19 + 14/14 `ffmpeg -xerror -f null -` 无错误） |
| 音视频时长 / 帧数 | PASS（帧数/时长符合区间/累计帧/规格；尾轨差 ≤18.6ms，历史长视频 ≤4ms） |
| PTS 单调性 | PASS（视频/音频回退 0；视频重复时间戳 0；真实 HLS DTS 单调） |
| 黑帧/异常空段 | PASS（19 个产物黑段 ≥0.1s 为 0；无 >0.5s 帧间隔空洞） |
| 音画同步 | PASS（本轮 ≤18.6ms；AI-CLOSEOUT 6–22ms；RELEASE-01 30 分钟压力夹具最大偏差 0.078ms） |
| 相册播放 / 剪映导入 | **PASS（历史人工证据）**：AI-CLOSEOUT（2026-12-20 HUAWEI）相册播放/剪映导入；RELEASE-01 F01–F03；**当前 main 未重复人工走查**；剪映再导出 NOT TESTED |
| 长视频当前 main | NOT TESTED（Phase 10.5 更早 main 有 1/5/30 分钟与 1080p 1 分钟；60/120/180 分钟未在当前 main 复测；RELEASE-02 有历史 30m/10m 1080p60 等） |
| 已知边界 | H09 同 URL 远端内容替换无可信版本头时不可检测（契约边界，已披露） |

**媒体验收：PASS WITH NOTES**。详见 [ue-final/media-acceptance.md](ue-final/media-acceptance.md)。

## 9. 安全审计结果

**FAIL（安全门禁未通过）**：

- **P0 #116**：正式 Release 签名缺失；无法生成签名 RC/证书指纹、无法验证正式安装升级。
- **P1 #160**：生产监控/告警与负责人/通知渠道缺失（无 `/metrics`、告警规则、通知实现）。
- **P1 BLOCKED**：生产服务器/环境变量/OSS RAM 最小权限/生产日志/防火墙/OS 无 SSH/只读凭据，无法独立核验；#50 的主账号风险接受仅限隔离测试，不自动扩展到生产。
- **P2 #159**：Backend 部署文档/Caddy/`TRUSTED_HOSTS` 示例/`deploy-production.yml` 仍指向旧域名 `p48.ruokezhang.com`，与实际生产 API `api.snh48stats.top` 不一致。
- **已关闭/通过**：#117（Release 明文流量/备份规则）已修复；Release `usesCleartextTraffic=false`、`allowBackup=false`、备份/迁移排除全部本机数据；Manifest 权限最小化、服务 exported=false；Debug 调试入口/Provider 仅存在 debug 源集；Release AI 默认关闭；仓库模式扫描无真实密钥/私钥泄露（仅公钥证书与示例），无 `.env`/`.jks`/`.keystore` 入库；依赖许可证已梳理（FFmpegKit LGPL-3.0 min 无 GPL，其余 Apache-2.0），但无根 LICENSE 与 SCA 扫描证据（note）；历史证据含生产域名/非密钥账号标识（已披露）。

详见 [ue-final/security-review.md](ue-final/security-review.md)。本轮未修改生产配置/密钥/服务器。

## 10. Release 构建及签名结果

| 项 | 结果 |
| --- | --- |
| applicationId | `com.pockt48.lrc_to_cc_video`（未修改） |
| versionCode / versionName | 默认 `1` / `1.0`（支持 `-PmukeVersionCode/-PmukeVersionName`；最终版本待所有者确认） |
| minSdk / targetSdk / compileSdk | 28 / 37 / 37 |
| ABI | `arm64-v8a` + `armeabi-v7a` |
| R8 | `optimization.enable=true`、`packageScope=androidx.**`；Release-02 历史临时签名构建有 mapping/启动证据，但**当前 main 未生成正式 Release 包** |
| Release 签名 | **未配置 / BLOCKED（#116）**：`:app:assembleRelease` 在配置阶段失败：`正式 Release 签名资料缺失，已阻止打包` |
| 正式签名 APK/AAB | **未生成**（无 SHA-256） |
| 签名证书指纹 | **不可用**（无 keystore；不以临时密钥替代） |
| APK/AAB 安装与升级 | **BLOCKED / NOT TESTED**（无正式签名 RC；历史临时签名 v1→v2 升级仅验证流程，非正式发布） |
| Release Lint | PASS：`lintRelease` BUILD SUCCESSFUL，0 errors / 153 warnings / 1 hint |
| AI 默认配置 | Release `AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED=false`（默认关闭真实 AI 网络） |

因门禁未通过，按任务要求**未生成正式 Release Tag、未保存正式产物 SHA-256/签名指纹、未发布应用商店、未自动部署后端**。安装升级说明与版本说明草稿见 [ue-final/release-notes.md](ue-final/release-notes.md)。

## 11. 回滚方案

- 已更新当前基线的 [ue-final/rollback-plan.md](ue-final/rollback-plan.md)，详细步骤引用 Phase 10.5 [ROLLBACK-PLAN.md](ROLLBACK-PLAN.md) 与 Backend `scripts/rollback-release.sh`；覆盖 Backend 蓝绿代码回滚、数据库恢复、Android 正式发布后的渠道回滚与密钥泄露处理框架。
- 当前生产 API 已是 Backend main `c3fc00c`，本次无后端增量部署需求；迁移 045 为加列改动，静态评估对上一 release 向后兼容（发布前需复核）。
- 验证状态：隔离 SQLite 备份→恢复→全表校验→初始化→`/healthz` 为 Phase 10.5 历史 PASS；Backend 回滚脚本仅静态审计/CI `bash -n`；**生产/预发蓝绿回滚未演练、生产真实备份恢复未核验、回滚决策人/通知渠道未指定、Android 回滚对象尚未产生** → **回滚门禁 FAIL**。

## 12. OPEN PR / Issue

- **OPEN PR（代码基线采集时）：0**；本次文档交付创建 [PR #161](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/161)（分支 `docs/ue-final-release-readiness`，仅文档/证据，不自动合并）
- **OPEN Issue：10**（采集时实际状态 + 本次新建 2 个）：

| Issue | 标题 | 优先级/状态 | 发布影响 |
| --- | --- | --- | --- |
| #116 | 正式 Release 签名资料缺失 | P0 / OPEN | **阻塞** |
| #160 | 生产监控与告警未实现且未指定负责人/通知渠道 | P1 / OPEN（本次新建） | **阻塞（生产就绪）** |
| #5 | 历史回归与发布证据缺口（设备矩阵等） | P2 / OPEN | **阻塞（设备验收）** |
| #159 | 后端部署文档/生产工作流仍指向旧域名 p48.ruokezhang.com | P2 / OPEN（本次新建） | 非阻塞功能（运维配置缺陷） |
| #150 | [D3-06] 回放下载与导出异常处理 | OPEN；D3-04 证据完成，建议所有者审核后关闭 | 否（真实供应商外网另列 BLOCKED） |
| #152 | [D3-08] 跨页回归、前台真机与防重复计费验收 | OPEN；D3-04 证据完成，建议审核后关闭 | 否（真实付费 BLOCKED） |
| #37 | D3 统一任务中心与任务历史规划 | OPEN；D3 四批完成，#153 可选未启动 | 否（首版不阻塞） |
| #100 | Epic 统一弹幕与 AI 创作工作台 | OPEN；子项基本完成，#108 仍 OPEN | 视 #108 |
| #108 | [UE-10][P1] 统一工作台真机回归与旧编辑入口清理 | P1 / OPEN；证据大部分完成，真实云端正例/当前设备矩阵/旧 APK 复跑未闭环 | 部分影响收尾 |
| #153 | [D3-09] 完整历史保留与清理策略评审 | 可选 / OPEN，未启动 | 否（可选，不伪造完成） |

- 已关闭 Issue（证据已核对）：#149/#151（D3-03）、#147/#148/#129（D3 前两批）、#117/#120/#121/#122/#111/#95/#107/#105/#124/#125/#126 等；详见 [ue-final/remaining-issues.md](ue-final/remaining-issues.md)。
- **本轮未自动关闭任何 Issue、未自动合并任何 PR**；#116、#150、#152、#37 等实际状态已按 GitHub API 核实，不依据旧报告推断。

## 13. NOT TESTED 项

1. OPPO PGFM10、iQOO Neo 10 当前 release 构建的设备兼容/后台策略/导出回归。
2. Pixel API 36 模拟器逻辑回归（本机无 API36 系统镜像，仅 API31 AVD，不冒充 API36）。
3. Android API 28 真机兼容与存储权限。
4. 真实 TalkBack 人工听审/人工语音听审/键盘遮挡逐页注入。
5. 系统级权限弹窗点击/回调、系统相册权限撤销（受控 Provider 异常已测）。
6. 低内存/LMK、导出真实 ENOSPC、真实系统 FGS 限制注入、连接超时黑洞单独注入。
7. 当前 main 的 60/120/180 分钟长视频性能/产物；当前 main 人工相册播放/剪映导入（历史有 PASS）；剪映内二次导出。
8. 当前 main 真实旧 APK 覆盖安装探针复跑；新版本→旧版本 Android 降级数据兼容。
9. 物理 Android ↔ 本地隔离 API 跨进程联调（adb reverse）；真实登录态/生产账号数据隔离。
10. 生产 Worker/DB/OSS/备份/日志/防火墙/环境变量独立核验；生产蓝绿回滚与真实备份恢复演练。

## 14. BLOCKED 项

1. **正式 Release 签名与签名 RC 验证（#116）**：缺 keystore/口令/环境变量；无法生成签名 APK/AAB、证书指纹、安装升级验证。
2. **生产服务器/OSS/DB 只读独立审计**：无 SSH/只读凭据；用户要求不擅自修改生产服务器。
3. **真实付费 ASR/LLM 多高光正例与真实供应商计费流水**：正式付费关闭、单任务授权 consumed；未授权不得发起付费调用；本轮 0 真实付费。
4. **真实回放供应商外网下载/播放列表切换**：无授权真实回放素材/外网；以真实 FFmpeg 本地媒体 + 真实 HTTP 替代验证。
5. **Pixel API 36 模拟器**：本机无对应系统镜像；历史 API36 启动 HVF 失败。

## 15. 最终发布建议

### 结论：**BLOCKED（不允许正式发布）**

理由（均为必要门禁失败/阻塞）：

1. **签名门禁 FAIL/BLOCKED**：P0 #116 缺失正式签名，无法提供可安装/升级的正式 Release APK/AAB、证书指纹与 SHA-256；`:app:assembleRelease` 被配置门禁拒绝。
2. **设备验收门禁 FAIL**：仅 HUAWEI NOH-AN00 当前 main 有完整真机证据；OPPO/iQOO 当前 release、Pixel API 36、API28、人工 TalkBack 等未验证。
3. **安全/生产就绪门禁 FAIL**：监控告警缺失（#160）、生产环境/OSS RAM/备份/日志不可独立核验、部署文档域名漂移（#159）；存在未处理高危/阻塞项。
4. **回滚门禁 FAIL**：生产蓝绿回滚未演练、生产真实备份恢复未核验、决策人/通知渠道未指定。

### 本轮已完成 / 未完成

- **已完成**：准确基线采集（真实 GitHub PR/Issue/CI/Tag 状态）；功能/设备/异常恢复/AI/媒体/安全/后端/回滚统一验收；本地 JVM 1139/0/0/0、Debug 构建、Debug/Release Lint 0 errors；发布门禁表与最终报告；发布说明草稿/回滚方案/剩余问题/安装升级说明；登记 2 个新审计 Issue（#159/#160）。
- **未完成（受门禁/授权限制）**：正式签名 APK/AAB 与证书指纹、Release Tag、正式产物 SHA-256、正式 RC 安装/升级、目标设备矩阵补测、生产只读审计与监控落地、生产回滚演练、真实付费 AI 正例与计费对账。
- **本轮未修改生产代码、未自动发布/部署、未合并 PR、未关闭 Issue、未调用真实付费服务、未修改生产服务器**。

### 解除阻塞建议顺序

1. 所有者提供正式 keystore/alias/口令与确认的 versionCode/versionName，人工触发受保护 `android-release.yml`，归档签名产物/证书指纹/SHA-256，并在真机完成 Release 安装/升级/核心导出/启动冒烟（关闭 #116）。
2. 用当前 release 签名构建在 OPPO PGFM10、iQOO Neo 10（或等价可用真机）与 Pixel API 36 模拟器完成核心设备矩阵；由所有者决定剩余 NOT TESTED（API28、人工 TalkBack 等）是否书面接受并记录。
3. 指定运维/告警负责人，落地最小可用监控告警（关闭 #160）；提供生产只读审计或授权操作人核验 Worker/DB/OSS RAM/备份/日志；修正部署文档/工作流/模板域名（关闭 #159）；在预发/维护窗口演练蓝绿回滚与备份恢复并指定回滚决策人。
4. 全部通过后重新生成 [ue-final/release-gates.md](ue-final/release-gates.md) 与本报告，方可将结论更新为 READY / READY WITH NOTES；在此之前保持 **BLOCKED**。
