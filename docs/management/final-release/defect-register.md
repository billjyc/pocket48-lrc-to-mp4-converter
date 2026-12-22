# FINAL 缺陷与审计问题登记

- 日期：2026-12-22；基线：Android `3247cb4` / Backend `f6ba90f`（生产 `c3fc00c`）
- 统计：**P0 = 1、P1 = 5、P2 = 6、NOTE = 4**
- 本轮未发现可通过独立代码修复 PR 解决的新增生产代码缺陷；除 P2 依赖升级/LICENSE/CI 建议外，阻塞项均为所有者授权、正式签名数据、生产运维与设备环境事项。未擅自执行签名创建、生产变更、付费调用或不可逆操作。

## P0

### FINAL-P0-001：正式 Release 签名资料缺失，无法生成正式签名 RC（#116）

- 影响范围：Android 正式发布全链路（APK/AAB、安装/升级、正式签名 R8/媒体/设备验收、应用商店发布）
- 代码位置：`app/build.gradle.kts` 第 10–67 行签名读取与门禁；`.github/workflows/android-release.yml`；证据 [evidence/tests/release-signing-gate.log](evidence/tests/release-signing-gate.log)
- 复现步骤：在 `origin/main` `3247cb4` 工作区执行 `./gradlew :app:assembleRelease :app:bundleRelease`
- 实际结果：`BUILD FAILED in 1s`，`正式 Release 签名资料缺失，已阻止打包：请提供未入库的 keystore.properties…或完整设置 MUKE_RELEASE_* 环境变量`；`keystore.properties`/`*.jks`/`*.keystore`/`MUKE_RELEASE_*`/GitHub Environments/Secrets 均为空
- 预期行为：所有者提供正式签名资料并冻结版本号后，成功构建并校验正式签名 APK/AAB
- 风险等级：P0（阻塞）
- 最小整改：所有者授权首次发布并提供受保护 keystore（本地 `keystore.properties` 或 GitHub `release-signing` Environment 4 个 Secrets）；冻结 `versionCode/versionName`；在确定发布提交执行受保护工作流并归档证书指纹/APK/AAB 哈希/mapping；完成正式签名安装、覆盖升级（含旧测试包策略）、核心冒烟、媒体矩阵、16KB/AAB 验证
- 回归测试：`apksigner verify`、`zipalign -c -P 16 -v 4`、`jarsigner -verify`、`bundletool validate`、真机安装/升级/导出；证据脱敏
- 建议负责人：项目所有者/发布负责人 + Android 发布工程师

## P1

### FINAL-P1-001：生产监控与告警未落地（#160）

- 影响范围：正式发布可观测性（API 5xx/延迟、Worker/队列、DB/WAL/磁盘、备份失败、预算/UNKNOWN/费用、监控自中断）
- 代码位置：Backend main `routes.py`/`app.py` 无 `/metrics` 与 `ops_monitor.py`；`deploy/systemd/` 无 `pocket48-ops-monitor.*`；`MONITORING-AND-ALERTING.md` §1/§4 现状 FAIL；实现仅在未合并 PR #8/#162
- 复现：`grep -rn "metrics" src/pocket48_summarizer/routes.py src/pocket48_summarizer/app.py`（无匹配）；`ls src/pocket48_summarizer/ops*`（无）；GitHub Environments/Secrets 为空
- 实际：main 无指标/告警/通知渠道/负责人；无告警送达证据
- 预期：告警负责人/渠道/去重恢复/演练/生产送达具备
- 风险：P1（阻塞生产就绪）
- 最小整改：合并 PR #8（及 #162 文档）；所有者指定负责人、渠道、值班升级与阈值；配置生产 `OPS_METRICS_ENABLED`/Token、`ops-monitor.env`（需授权）；完成一次真实/预发告警送达与恢复演练
- 回归测试：PR #8 隔离故障注入 + 生产/预发送达记录（脱敏）
- 负责人：Backend 负责人 + 项目所有者/运维负责人

### FINAL-P1-002：后端生产就绪无法独立核验，RELEASE-03 未合并且域名漂移（#159 / PR #162 / #8）

- 影响范围：生产部署一致性、域名/HTTPS/Host 校验、OSS RAM 最小权限、生产 env/日志/Worker/DB/备份状态、回滚健康检查地址
- 代码位置：`deploy/README.md:139,146,241`；`deploy/Caddyfile:1`；`deploy/app.env.example:4`；`scripts/deploy-common.sh:355,371-372`；`scripts/github-actions-deploy-command.sh:8`；`.github/workflows/deploy-production.yml:75,129`；修复仅在 PR #8（`deploy/domain.env` 等）
- 复现：grep `p48.ruokezhang.com`（见上）；`curl https://api.snh48stats.top/healthz`（release `c3fc00c`）；`curl https://p48.ruokezhang.com/healthz`（release `77c3e01…`，不在仓库历史）
- 实际：主分支/config 与生产实际移动 API 域名不一致；旧域名仍在服务未知 release；生产服务器/env/OSS/Worker/DB/日志无法读取核验
- 预期：单一生产域名配置/工作流/回滚检查一致；生产关键状态可核验
- 风险：P1（阻塞生产就绪；PR #8 合并+部署前不解决）
- 最小整改：所有者确认 `api.snh48stats.top` 与 `p48.ruokezhang.com` 的部署关系；合并 PR #8 并同步生产配置（需授权）；提供只读审计或授权操作人核验 `TRUSTED_HOSTS`/Caddy/OSS RAM Redis/备份/Worker/日志
- 回归测试：`scripts/check_deployment_config.py`、部署/健康检查/回滚脚本测试、只读生产核验记录
- 负责人：项目所有者 + Backend 运维负责人

### FINAL-P1-003：设备矩阵与正式签名 RC 设备/媒体验收缺失（#5/#108/#152）

- 影响范围：正式签名 Release 安装/升级/导出体验、iQOO/vivo/HarmonyOS/API 28/API 36 模拟器、16KB 页面设备、剪映/TalkBack/输入法人工验收
- 代码位置：无代码缺陷指向；证据见 [android-compatibility.md](android-compatibility.md)、[media-quality.md](media-quality.md)；生产源码自 `4b43a86` 起未变
- 复现：正式签名包不存在；`adb devices` 当前仅 OPPO PGFM10 等，无 iQOO/API28/16KB 设备；Release 媒体矩阵仅临时签名 6s 样本
- 实际：仅 NOH-AN00/OPPO PGFM10（Debug/临时签名）+ API31 AVD 证据；正式签名 RC 设备与完整 Release 媒体矩阵 NOT TESTED
- 预期：正式签名 RC 在核心真机矩阵完成安装/升级/前台导出/恢复/媒体/无障碍验证
- 风险：P1（阻塞发布门禁）
- 最小整改：正式签名 RC 产出后在至少 NOH+OPPO 及 iQOO/vivo（或等价设备）完成核心矩阵；补 API 28/API 36/16KB 环境；对剪映/TalkBack/人工组合提供人工记录或所有者书面风险接受
- 回归测试：设备矩阵脚本/人工清单 + 媒体 ffprobe/ffmpeg 全量解码
- 负责人：Android QA/发布负责人 + 项目所有者（设备/风险接受）

### FINAL-P1-004：生产备份恢复与蓝绿回滚未演练，回滚决策人/渠道未指定

- 影响范围：生产故障/数据损坏/错误发布时的恢复能力与 RPO/RTO
- 代码位置：Backend `scripts/backup-sqlite.sh`（main 缺 integrity/last-success 标记）；`scripts/rollback-release.sh`；`deploy/systemd/pocket48-summarizer-backup.{service,timer}`；增强与演练在 PR #8（未合并）
- 复现：无生产 SSH/只读权限；`rollback-release.sh` 仅 CI `bash -n`；隔离演练不等于生产演练
- 实际：生产备份文件/恢复/回滚未核验；告警与回滚决策人未指定
- 预期：生产备份可恢复、蓝绿回滚在预发/维护窗口演练通过、决策人/升级流程明确
- 风险：P1（阻塞生产就绪）
- 最小整改：合并 PR #8 备份/恢复安全增强；指定回滚决策人/实施人/通知渠道；在所有者授权下完成生产备份只读核验与预发/维护窗口回滚/恢复演练并记录耗时/RPO/RTO
- 回归测试：隔离 drill + 预发/生产维护窗口演练记录（脱敏）
- 负责人：项目所有者 + Backend 运维负责人

### FINAL-P1-005：真实付费 AI 计费/正例未验证，首版停用决策待所有者书面确认

- 影响范围：若首版开启真实 AI：真实 ASR/LLM 正例质量、真实 OSS 上传/生命周期、真实供应商账单与预算对账、真实账号生产隔离
- 代码位置：`app/build.gradle.kts` Release `AI_PRODUCTION_ENABLED` 默认 false；Backend `src/pocket48_summarizer/mobile/` 预算/门禁/Worker；`requirements.lock`
- 复现：`REAL_PAID_TEST_AUTHORIZED=false`；无真实付费 Job/账单；`aiInt` 历史仅 1 个真实任务且高光 0 条（负责人归档）
- 实际：零费用 Phase A PASS WITH NOTES；Phase B BLOCKED；生产付费关闭的归档存在，但缺少所有者独立书面决策记录
- 预期：首版若停用付费 AI，需所有者书面确认并在 Release 验证入口停用；若启用，需完成 Phase B 真实正例与账单对账
- 风险：P1（启用即阻塞；停用范围下为所有者确认项）
- 最小整改：所有者在 [owner-decisions.md](owner-decisions.md) 确认首版停用；未来启用前按 RELEASE-05 `billing-verification.md` 授权真实付费验收（预算≤5 CNY、单任务门禁、真实 OSS 隔离）
- 回归测试：真实 Job/账单/OSS/账本一致性证据（脱敏）；当前零付费矩阵回归
- 负责人：项目所有者 + AI 负责人/Backend 负责人

## P2

### FINAL-P2-001：Backend 依赖安全公告（Pillow / urllib3 / certifi）

- 位置：`requirements.lock`（Pillow 12.3.0、urllib3 2.7.0、certifi 2026.7.22）；使用点 `src/pocket48_summarizer/annual_report.py:537`、`routes.py:2599`、`src/pocket48_summarizer/media/`
- 复现：OSV API 查询结果见 [dependency-review.md](dependency-review.md) 与 [evidence/deps/osv-summary.txt](evidence/deps/osv-summary.txt)
- 实际：Pillow 44 GHSA（修复 13.0.0）、urllib3 3 GHSA（修复 2.8.0）、certifi 1 GHSA（修复 2026.10.18）
- 预期：使用无已知高危公告的锁定版本
- 风险：P2（非当前首要阻塞；发布前应升级）
- 最小整改：更新 `requirements.lock` 并重建生产 venv；补图像/年报/媒体/网络回归；CI 增加 OSV/pip-audit
- 回归测试：全量 pytest + 图像处理/年报/下载/OSS 相关用例
- 负责人：Backend 负责人

### FINAL-P2-002：Android 传递依赖 Guava 安全公告

- 位置：`app/build.gradle.kts` 依赖树 media3-common 1.11.1 → `com.google.guava:guava:33.3.1-android`
- 复现：`./gradlew :app:dependencies --configuration releaseRuntimeClasspath` + OSV 查询；[evidence/deps/osv-maven.json](evidence/deps/osv-maven.json)
- 实际：GHSA-xxph-c9ww-hj94 / CVE-2026-102554（Java 原生反序列化内存放大 DoS），修复 33.7.2-android；应用未使用不可信 Java 反序列化
- 预期：升级/约束 Guava 或等待 Media3 升级
- 风险：P2（实际可利用性低）
- 最小整改：评估 Gradle 约束 `33.7.2-android` 或升级 Media3 后回归
- 回归测试：JVM 1139 + Release 临时签名冒烟/媒体导出
- 负责人：Android 工程负责人

### FINAL-P2-003：Android 无根 LICENSE、缺少 SCA/许可证自动门禁

- 位置：仓库根目录（无 `LICENSE`）；`.github/workflows/android.yml`、Backend `.github/workflows/ci.yml` 无漏洞/许可证扫描
- 复现：`ls LICENSE*` 无文件；工作流无 SCA 步骤
- 实际：依赖许可证文档已梳理（FFmpegKit LGPL-3.0 min、其他 Apache/MIT 等），但无自动化门禁
- 预期：根 LICENSE/第三方 notices 与 CI SCA/依赖锁定校验
- 风险：P2（合规/供应链风险）
- 最小整改：添加 LICENSE 与第三方 notices；接入依赖漏洞/许可证检查
- 回归测试：CI 门禁运行成功
- 负责人：项目所有者 + 工程负责人

### FINAL-P2-004：正式 RC 媒体矩阵与长视频/1080p60 覆盖不足

- 位置：无代码缺陷；证据缺口见 [media-quality.md](media-quality.md)、[performance-review.md](performance-review.md)
- 复现：正式签名 RC 不存在；Release 临时签名仅 6s 1080p30；60/120/180 分钟、30m 1080p 合成、1080p60 当前生产代码未测
- 预期：正式签名 RC 上完成要求媒体矩阵与长视频验证
- 风险：P2（正式 RC 媒体/性能验收依赖 P0 解除）
- 最小整改：正式签名 RC 产出后执行完整媒体矩阵与长视频/60fps/多片段/AI 片段/纯弹幕/原声合成；保留产物或完整 verify 摘要
- 回归测试：ffprobe/ffmpeg 全量解码/PTS/黑帧/相册/任务核验
- 负责人：Android QA/媒体工程负责人

### FINAL-P2-005：AAB 校验/设备安装与 16KB 设备运行未验证

- 位置：构建/验证环境；证据 [release-artifacts.md](release-artifacts.md)、[release-06/native-16kb-compatibility.md](../release-06/native-16kb-compatibility.md)
- 复现：离线无 standalone bundletool；本地 SDK 无 apkanalyzer；无 16KB 页设备/模拟器
- 实际：APK/AAB 22 个 `.so`、75 个 PT_LOAD 均 16KB 对齐通过；AAB 仅 `jarsigner -verify`；16KB 运行/AAB 设备安装 NOT TESTED
- 预期：`bundletool validate`/generated APK 安装、16KB 页设备/模拟器运行通过
- 风险：P2（商店/新设备兼容门禁）
- 最小整改：准备 bundletool-all、apkanalyzer 与 16KB 模拟器/设备；正式签名 RC 上复验
- 回归测试：安装启动、导入、导出短/长视频、媒体校验
- 负责人：Android 发布/QA 负责人

### FINAL-P2-006：#153 历史保留与清理策略未评审/未实施（可选）

- 位置：D3 任务历史存储；Issue #153（可选）
- 复现：无长期历史保留/分区/清理/回填设计评审结论
- 实际：首版仅保留现有来源覆盖范围，不删除作品/未决凭据；按原约定不阻塞首版
- 预期：所有者决定是否进入后续版本
- 风险：P2（可选，不影响首版）
- 最小整改：若立项，先做设计评审再拆实现
- 回归测试：评审通过后另行补充
- 负责人：项目所有者 + Android 架构负责人

## NOTE

### FINAL-NOTE-001：本机 JDK 21 Lint JVM C1 编译器崩溃（环境/工具链）

- 复现：JDK 21.0.2 运行 `:app:lintDebug :app:lintRelease` 时 Gradle daemon 在 C1 线程崩溃（`Internal Error (assembler_aarch64.hpp:264) ... Field too big for insn`）；工作树生成 `hs_err_pid*.log`（已清理）
- 实际：改用 CI 一致的 Temurin 25.0.3 后 `BUILD SUCCESSFUL in 4m 53s`，Lint 0 errors
- 结论：非应用代码缺陷；README 要求 JDK 25，本机默认 JAVA_HOME 为 21.0.2。建议团队统一使用 JDK 25 并清理崩溃残留文件
- 负责人：Android 工程环境维护

### FINAL-NOTE-002：本地主工作区分支未同步 origin/main

- 复现：Android 主工作区处于已合并分支 `docs/ue-final-release-readiness`（`c82fbfa`）、本地 `main` `dc5b881` 落后 `origin/main` 3；Backend 主工作区本地 `main` `c3fc00c` 落后 `origin/main` 2
- 实际：本审计在独立 `origin/main` 工作树完成，未修改用户工作区；不影响审计基线
- 结论：非产品缺陷；建议所有者自行同步本地工作区（审计未代执行 `pull`/分支切换）
- 负责人：项目所有者/开发者

### FINAL-NOTE-003：OSV 依赖扫描覆盖边界

- 复现：OSV API 仅覆盖生态公开漏洞；`ffmpeg-kit-lts-min-16kb` 社区 fork 不在 OSV Maven 注册表；未安装 pip-audit/Gradle SCA 插件
- 结论：已对解析树/锁定包全量查询并发现 4 项 P2 风险；仍建议接入正式 SCA 工具与供应链校验（见 FINAL-P2-003）
- 负责人：安全/工程负责人

### FINAL-NOTE-004：历史证据含公开域名/非密钥测试账号标识

- 复现：仓库历史 `docs/management/ai-int/` 等含生产域名 `api.snh48stats.top`、测试账号 `muke` 等非密钥标识；模式扫描未发现真实密钥/私钥/Token
- 结论：非阻塞 NOTES；所有者可决定是否后续脱敏历史归档；本次交付文档与证据已脱敏
- 负责人：项目所有者
