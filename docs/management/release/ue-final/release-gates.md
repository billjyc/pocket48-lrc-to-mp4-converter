# 统一发布门禁（Release Gate）

- 评估日期：2026-12-22（Asia/Shanghai）
- 评估基线：Android `main` @ `4b43a863b6de6403b632e083d8b341cc6fb6ece5`；Backend `main` @ `c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6`。
- 判定规则：下表任一必要门禁未通过即不得发布；NOT TESTED 不得以 PASS 记录，不隐藏未验证项。最终发布结论只能是 **READY** / **READY WITH NOTES** / **BLOCKED**。
- **2026-12-22 RELEASE-03-REVIEW-FIX-01 更新**：Backend PR #8 / Android PR #162 已实现 #159/#160 并适配当前腾讯云 Mobile API + Nginx 架构、恢复安全门禁与 P2 监控，隔离测试/演练 PASS；生产只读预检、真实通知渠道/负责人/送达、生产恢复/回滚/外部账单与 OSS 对账仍未执行，以下安全/回滚/生产门禁结论仍为 **BLOCKED/NOT TESTED**；详见 [REVIEW-FIX-01.md](../../release-03/REVIEW-FIX-01.md)。
- **2026-12-22 RELEASE-03-REVIEW-FIX-02 定向修复更新**：外部状态未核实时生产恢复保留持久安全门禁、`/proc` 扫描无法确认错误 fail-closed、生产虚拟环境统一为 `/opt/pocket48-mobile/.venv`；Backend 全量 **851 passed / 3 skipped / 0 failed**，隔离演练 PASS；生产验证仍未执行，门禁/发布结论保持 **BLOCKED**；详见 [REVIEW-FIX-02.md](../../release-03/REVIEW-FIX-02.md)。

## 1. 门禁结果

| 门禁 | 要求 | 结果 | 证据与说明 |
| --- | --- | --- | --- |
| Git 基线 | main 与目标发布提交一致 | **PASS** | 本地 `main` == `origin/main` == `4b43a863b6de6403b632e083d8b341cc6fb6ece5`；PR #158 已合并；工作区干净；无 OPEN PR；无 Tag/Release（见 [release-baseline.md](release-baseline.md)） |
| Android CI | 全部必要任务成功 | **PASS** | Android CI run **#233**（`head_sha=4b43a86`）**success**，job `Unit tests, Lint and Debug APK` 完成 2026-12-22T08:21:03Z |
| Backend CI | 全部必要任务成功 | **PASS** | Backend CI run **#20**（`head_sha=c3fc00c`）**success**，2026-12-20T13:25:13Z；生产 `/healthz` release 与 main 一致 |
| JVM 测试 | 0 failures | **PASS** | 本地 `./gradlew :app:testDebugUnitTest`：**147 类 / 1139 tests / 0 failures / 0 errors / 0 skipped**；CI #233 同结果通过 |
| AndroidTest | 必要测试通过 | **PASS（证据复用）** | D3-04 主回归 128 项 + 恢复/证据 7 + 补充 12 + 导出/日志/验证器/门禁 41 = 187 项；Review Fix 01 新增 21 项；既有回归 63 项（其中 10 项因同进程前台门禁分离复跑）；均在 PR #158 同源码的 HUAWEI NOH-AN00 执行；本轮未重复跑相同设备测试；设备覆盖完整性另见“设备验收”门禁 |
| Lint | 0 errors | **PASS** | Lint Debug **0 errors / 152 warnings / 1 hint**；Lint Release **0 errors / 153 warnings / 1 hint**；`:app:lintRelease` `BUILD SUCCESSFUL`；`:app:assembleDebug` 成功；警告为既有依赖/配置/代码风格提示，非阻塞错误 |
| 设备验收 | 核心设备矩阵通过 | **FAIL（不完整）** | 仅 HUAWEI NOH-AN00（Android 12/API31）当前 main 有完整真机证据；OPPO PGFM10 / iQOO Neo 10 当前 release 未测；Pixel API 36 模拟器不可用（仅 API31 AVD，无 API36 镜像）；API28、真实 TalkBack 人工听审、系统权限弹窗未测；详见 [device-compatibility.md](device-compatibility.md)。设备矩阵要求未满足 |
| 媒体验收 | 最终 MP4 完整性通过 | **PASS WITH NOTES** | D3-04 19 个真实导出 MP4 + Review Fix 01 14 个真实 HLS MP4 全部 ffprobe/ffmpeg 全量解码/时长/PTS/黑段/音画同步通过；相册播放/剪映导入为历史人工证据（当前 main 未重复）；60/120/180 分钟长视频未在当前 main 重测；H09 契约边界；详见 [media-acceptance.md](media-acceptance.md) |
| AI 回归 | 幂等、隔离及费用门禁通过 | **PASS WITH NOTES** | Android D01–D25、账号隔离 D5、手动素材保护 EXTRA-01 通过；隔离后端 pytest 775 passed/3 skipped/0 failed、AI01–AI20 矩阵 21 行 PASS；真实付费 0 元；但真实云端多高光正例 NOT VERIFIED、真实供应商计费流水 BLOCKED、生产实时开关/账本本轮未独立读取；详见 [ai-acceptance.md](ai-acceptance.md) |
| 数据兼容 | 旧项目迁移通过 | **PASS WITH NOTES** | `ProjectDraftStoreCompatTest`、`ProjectDraftStoreRecoveryTest` 6/6、`ProjectDraftStoreTest` 2/2；edit-list 展示时长兼容 C19（JVM+真机）；旧项目/AI 任务恢复与项目绑定测试；真实旧 APK 覆盖安装探针沿用 UE100-D 历史证据，当前 main 未重新构建旧 APK 复跑 |
| 签名 | Release 签名有效 | **FAIL / BLOCKED（#116）** | 无 `keystore.properties`/`*.jks`/`*.keystore`/`MUKE_RELEASE_*`；`:app:assembleRelease` 配置阶段被签名门禁拒绝（`BUILD FAILED`）；无法生成正式签名 APK/AAB、证书指纹、无法做正式 RC 安装/升级验证；不得以 Debug/临时签名替代 |
| 安全 | 无未处理的高危问题 | **FAIL（生产阻塞仍在；RELEASE-03-REVIEW-FIX-01 实现/隔离已验证）** | P0 #116 签名未解决；#160 监控/告警与 #159 域名统一已在 Backend PR #8 实现并隔离验证，但真实告警负责人/接收渠道/生产送达、生产只读审计（服务器/env/OSS RAM/日志/备份）、生产 `OPS_METRICS_ENABLED`/ops-monitor 配置仍 **BLOCKED/NOT TESTED**；P2 无根 LICENSE/无 SCA 证据（note）。Android 侧无真实密钥泄露、#117 已修复；详见 [REVIEW-FIX-01.md](../../release-03/REVIEW-FIX-01.md) |
| 回滚 | 回滚方案经过验证 | **FAIL（生产未验证；隔离演练 PASS）** | 已实现当前 Mobile 架构应用 Release 回滚与数据库灾难恢复分离、恢复目标保护/差异审计/持久安全门禁/失败阶段语义、独立 deadman 与 WAL/SHM/权限故障注入（见 [REVIEW-FIX-01.md](../../release-03/REVIEW-FIX-01.md) 与 `evidence/release-03-drill.json`）；隔离测试/演练 PASS；但**生产真实绿蓝/应用回滚、真实备份恢复、OSS/账单对账、root 下 pocket48 权限实测、回滚决策人/通知渠道仍未执行/未指定**；Android 正式发布尚未发生、降级兼容 NOT TESTED |
| 文档 | 发布说明及验收报告完整 | **PASS** | 本目录 `README.md`、`FINAL-RELEASE-READINESS.md` 与 `ue-final/` 全部文档已生成；`release-notes.md`（未发布草稿）、`rollback-plan.md`、`remaining-issues.md` 齐全；历史 D3/AI-CLOSEOUT/10.5/UE 文档以引用方式关联，不复制；Issue #159/#160 已登记 |

## 2. 判定结论

**整体：BLOCKED**

阻塞原因（任一即阻止发布）：

1. **签名 FAIL/BLOCKED**：#116 正式 Release 签名缺失，无法生成与验证正式签名 APK/AAB、证书指纹、安装升级（P0）。
2. **设备验收 FAIL**：目标设备矩阵不完整（OPPO/iQOO 当前 release 未测、Pixel API 36 不可用、API28/TalkBack 等未测）。
3. **安全 FAIL**：生产监控/告警缺失（#160）、生产 OSS/服务器/备份/日志无法独立核验、部署文档域名漂移（#159）；存在未处理高危/阻塞项。
4. **回滚 FAIL**：缺少生产/预发回滚演练、决策人/通知渠道未指定、生产真实备份恢复未核验。

**不能判定为 READY 或 READY WITH NOTES**：上述为必要门禁失败/阻塞，且明确存在 NOT TESTED 项；按任务要求不得为达成 READY 隐藏 NOT TESTED。

## 3. 解除阻塞所需的最小动作

1. 所有者提供正式 keystore/alias/口令与版本号，触发受保护 `android-release.yml`，完成签名 APK/AAB 校验、证书指纹与 SHA-256 归档、真机安装/升级/核心导出/Release 冒烟（关闭 #116）。
2. 在目标设备（OPPO PGFM10、iQOO Neo 10 或等价可用真机 + Pixel API 36 模拟器）用当前 release 构建执行核心设备矩阵；明确所有者是否书面接受剩余 NOT TESTED（如 API28、人工 TalkBack）并记录。
3. 指定生产运维/告警负责人，落地最小监控告警（关闭 #160）；提供生产只读审计或授权操作人核验 Worker/DB/OSS RAM/备份/日志；修正部署文档/工作流域名（关闭 #159）；在预发或维护窗口演练回滚与备份恢复。
4. 以上通过后需重新生成本文件与 [FINAL-RELEASE-READINESS.md](../FINAL-RELEASE-READINESS.md)，方可讨论 READY / READY WITH NOTES。
