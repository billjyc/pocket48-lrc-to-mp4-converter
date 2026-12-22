# 剩余问题与 GitHub Issue 整理

- 采集日期：2026-12-22（Asia/Shanghai）
- 基线：Android `main` @ `4b43a86`；Backend `main` @ `c3fc00c`。
- 原则：已完成议题必须有代码/测试/证据；未完成不强行关闭；不重复创建已有 Issue；**本轮未自动关闭任何 Issue、未自动合并 PR**。
- 本次文档交付：[PR #161](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/161)（仅文档/证据，等待审核；未自动合并）。

## 1. OPEN Issue 清单（采集时实际状态）

| Issue | 标题 | 优先级/标签 | 负责人 | 当前实际状态 | 发布影响 | 处理方案 |
| --- | --- | --- | --- | --- | --- | --- |
| [#116](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/116) | [RELEASE][P0] 正式 Release 签名资料缺失，无法生成可安装/升级的签名 RC | P0 / bug | 项目所有者（待指定签名负责人） | **OPEN，阻塞**。无 keystore/口令/环境变量；`:app:assembleRelease` 被配置门禁拒绝；无法生成签名 RC、证书指纹与安装/升级验证 | **是（阻塞）** | 由所有者通过受保护渠道提供正式 keystore、alias、口令与目标版本号（本地 `keystore.properties` 或 GitHub `release-signing` Environment Secrets）；人工触发 `.github/workflows/android-release.yml`；归档 APK/AAB SHA-256、证书指纹、mapping 与验证记录；在真机完成安装/升级/核心导出/Release 冒烟；不得用临时密钥冒充正式签名 |
| [#160](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/160) | [RELEASE][P1] 生产监控与告警未实现且未指定负责人/通知渠道 | P1（本次登记，暂无标签） | 项目所有者 / 待指定运维负责人 | **OPEN，本轮新建**。仓库无 `/metrics`、告警规则、通知渠道、告警负责人；仅有 `/healthz`、journald、备份 timer | **是（生产就绪阻塞）** | 指定告警负责人、通知渠道、值班升级；落地 P0/P1 指标告警（健康、5xx、Worker/队列/UNKNOWN、磁盘/内存、备份、预算/费用、证书）；在获批后生产验证并演练，不输出密钥/签名 URL |
| [#159](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/159) | [RELEASE][P2] 后端部署文档与生产工作流仍指向旧域名 p48.ruokezhang.com，与实际生产 API api.snh48stats.top 不一致 | P2（本次登记，暂无标签） | 项目所有者 / Backend 维护者 | **OPEN，本轮新建**。Backend `deploy/README.md`、`deploy/Caddyfile`、`deploy/app.env.example`、`.github/workflows/deploy-production.yml` 仍用旧域名；本机访问旧域 8s 超时；生产移动 API health 200 且 release=`c3fc00c` | 否（运维配置缺陷，影响核对/部署/监控） | 确认正式生产域名与部署关系；同步更新部署文档/Caddy/`TRUSTED_HOSTS`/工作流 environment URL/监控方案，或改为可配置变量；发布检查清单使用实际生产地址 |
| [#5](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/5) | [QA] 历史回归与发布证据缺口 | P2 / qa | billjyc | **OPEN**。D3-04 补齐真实 HTTP/真实 HLS/隔离后端/390dp 等；仍缺：当前 release 的 OPPO/iQOO/Pixel API36 设备矩阵、API28、真实 TalkBack 人工听审、真实回放供应商外网、当前 main 长视频复测、剪映大文件再导出、真实旧 APK 探针复跑 | **是（设备矩阵/证据阻塞的一部分）** | 按本目录 [device-compatibility.md](device-compatibility.md) 与 [release-gates.md](release-gates.md) 补齐；每项附构建 SHA/设备/命令/产物/断言；不把历史证据当当前 release 重测 |
| [#37](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/37) | [AI][P2] D3 统一任务中心与任务历史规划 | P2 / task | billjyc | **OPEN（子项实际完成，checkbox 未更新）**。D3 第一至四批（#145–#152）已完成并合并（PR #157/#158）；#149/#151/#147/#148/#129 已关闭；#150/#152 状态见下；可选 #153 未启动 | 否（首版不阻塞；#153 可选） | 请所有者审核 [epic-37-closeout.md](../../d3-04/epic-37-closeout.md) 后决定关闭 #37 或继续保留跟踪可选 #153；**不得把可选 #153 伪装为已完成** |
| [#150](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/150) | [D3-06] 回放下载与导出异常处理 | D3 第 3 批（无标签） | 项目所有者 | **OPEN（证据完成，建议审核后关闭）**。D3-04 [issue-150-final-acceptance.md](../../d3-04/issue-150-final-acceptance.md)：A01–A28 PASS；P1/P2 缺陷（D01–D05）修复；Review Fix 01 真实 HLS H01–H14、190+ 真机回归；遗留真实供应商外网 BLOCKED、连接超时黑洞 NOT TESTED | 否（不影响发布门禁；真实供应商外网另列 BLOCKED） | 审核 D3-04 证据与 Review Fix 01 后由所有者关闭；未完成事项保留在 #5 |
| [#152](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/152) | [D3-08] 跨页回归、前台真机与防重复计费验收 | D3 第 4 批（无标签） | 项目所有者 | **OPEN（证据完成，建议审核后关闭）**。D3-04 [issue-152-final-acceptance.md](../../d3-04/issue-152-final-acceptance.md)：X1–X8 PASS；四类导出/前台生命周期/发布临界点；AI 幂等 D01–D25、隔离后端 AI01–AI20；账号隔离；真实付费 BLOCKED、真实 TalkBack NOT TESTED | 否（付费真实计费按范围 BLOCKED；设备矩阵见 #5） | 审核 D3-04 证据后由所有者关闭；真实付费/多设备缺口转 #5 或后续授权 |
| [#100](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/100) | [Epic] 统一弹幕与 AI 创作工作台，共用素材、时间轴和导出流程 | Epic（无标签） | 项目所有者 | **OPEN**。子项 #83、#97、#107、#101–#107 等已关闭；#108 仍 OPEN；Epic checkbox 未更新 | 视 #108 而定 | 先审核 #108；所有子项满足后由所有者关闭 Epic；保持历史导航兼容与旧数据恢复 |
| [#108](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/108) | [UE-10][P1] 统一工作台真机回归与旧编辑入口清理 | P1（无标签） | 项目所有者 | **OPEN**。UE100-B/D/E、UE-06、RELEASE-01/02、D3-04 已覆盖普通路线、AI 夹具路线、跨路线素材复用、旧项目恢复、小屏/大字/深浅截图、批量导出；旧编辑入口清理已在 UE100-E 完成；**未闭环：真实云端高光正例（付费关闭）、当前 release 的 OPPO/iQOO/Pixel 设备矩阵、真实旧 APK 再跑** | **部分阻塞发布收尾（设备矩阵/真机证据）** | 审核现有证据并更新 checkbox；补齐当前 release 设备矩阵与真实服务授权范围（若开放付费）；不把真实云端高光正例表述为已通过；由所有者决定关闭或保留 |
| [#153](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/153) | [D3-09] 完整历史保留与清理策略评审（可选） | 可选（无标签） | 项目所有者 | **OPEN（可选，未启动）**。D3-04 明确保留为首版之外，任务 journal 目前只跟踪最近一场任务，旧记录可被覆盖；不阻塞首版 | **否（可选，非阻塞）** | 保持独立可选评审；如启动需评估保留天数、清理、分区、回填、损坏重建与回滚，不直接建库、不删除作品或未决凭据 |

## 2. 已关闭/已完成 Issue 核对（证据索引）

| Issue | 状态/关闭时间 | 证据 |
| --- | --- | --- |
| #149 [D3-05] 创作首页、作品库与成片页适配 | closed 2026-12-22T05:23:31Z | PR #157；[d3-03/issue-149-implementation.md](../../d3-03/issue-149-implementation.md)；D3CrossPageUiTest/ExportHistoryScreenTest |
| #151 [D3-07] AI 面板、上传核验与分析结果联动 | closed 2026-12-22T05:23:33Z | PR #157；[d3-03/issue-151-implementation.md](../../d3-03/issue-151-implementation.md)；D3AiRecoveryUiTest/AiWorkspace 测试 |
| #147 [D3-03] 前台导出进度页和取消交互 | closed 2026-12-22T02:45:08Z | PR #156/RELEASE-02；RenderTaskScreen/ProjectExportUiTest/ExportForegroundSession |
| #148 [D3-04] 任务中心列表、详情与返回导航 | closed 2026-12-22T02:45:10Z | PR #156；TaskCenter* 全套 |
| #129 HarmonyOS 熄屏/后台冻结导出 | closed 2026-12-22T02:45:12Z | [d3-closeout/issue-129-acceptance.md](../../d3-closeout/issue-129-acceptance.md)；D3-04 200s 冻结恢复 |
| #117 Release 明文/备份配置 | closed 2026-12-20T03:35:04Z | 当前 Manifest/XML 复核；RELEASE-01 G03；本轮安全审计确认 |
| #120 AI 能力摘要 | closed 2026-12-20T13:11:03Z | AI-CLOSEOUT 工作包 A；AiServiceSettingsScreenTest 2/2 |
| #121 / #122 Backend 清理缺陷 | closed 2026-12-20T15:26:48Z / :53Z | Backend PR #7；隔离 pytest 775 passed；[AI-CLOSEOUT](../../ai-int/AI-CLOSEOUT-acceptance-report.md) §5/§12 |
| #111 / #95 / #107 / #105 | closed（2026-12-20 ~ 12-22） | AI-03/AI-CLOSEOUT/UE100-D/E；见各验收报告 |
| #124 / #125 / #126 / #123 | closed | PR #127/RELEASE-01；[release-01/known-issues](../../release-01/known-issues.md) |

> 说明：#150/#152/#37/#100/#108 的 checkbox 未勾选不代表无证据；本表记录实际代码测试证据，关闭动作留给所有者审核。

## 3. 发布阻塞项（必须有负责人/优先级/处理方案）

| 阻塞项 | 优先级 | 负责人 | 处理方案 | 解除条件 |
| --- | --- | --- | --- | --- |
| 正式 Release 签名缺失（#116） | P0 | 项目所有者（签名负责人待指定） | 提供 keystore/alias/口令（不入库）、确认 versionCode/versionName；人工执行受保护 `android-release.yml`；验证签名/安装/升级/Release 冒烟 | 签名 APK/AAB 生成；`apksigner verify` 通过；证书指纹与 SHA-256 归档；真机升级与核心回归通过 |
| 目标设备矩阵未完成（#5 / 设备门禁） | P1 | 项目所有者（测试负责人待指定） | 在 OPPO PGFM10、iQOO Neo 10 或可用等价设备执行当前 release 关键矩阵；准备 Pixel API 36 模拟器或等价环境；补 API28/TalkBack/系统权限等必要人工项 | 设备矩阵每项有当前 release 构建 SHA/命令/截图/日志；NOT TESTED 项经所有者书面接受或关闭 |
| 生产监控/告警缺失（#160） | P1 | 项目所有者/待指定运维负责人 | 落地最小指标与告警、通知渠道、值班与演练；不输出密钥/签名 URL | 可从监控发现健康/5xx/Worker/磁盘/备份/预算异常；告警负责人明确 |
| 生产服务器/OSS/DB/备份/日志不可独立核验（SEC-UE-03） | P1 | 项目所有者/运维负责人 | 提供只读访问或授权操作人，按 Phase 10.5 方案执行只读审计并留存脱敏证据 | Worker/DB/OSS 最小权限/备份存在/日志脱敏/防火墙均核验通过，或书面接受风险 |
| 回滚未生产演练/决策人未指定（SEC-UE-06） | P1 | 项目所有者/运维负责人 | 指定决策人/值班/通知；在预发或维护窗口演练蓝绿回滚与备份恢复并记录 | 生产/预发演练 PASS；数据丢失 RPO/RTO 由所有者确认 |
| 部署文档/工作流域名漂移（#159） | P2 | 项目所有者/Backend 维护者 | 确认生产域名并同步部署文档/模板/工作流/监控健康地址 | 文档与生产实际一致，发布检查清单更新 |

> 说明：以上"负责人"为项目所有者/待指定角色；本执行者不擅自分配人员或修改生产配置。

## 4. NOT TESTED 项（发布前必须知悉）

- OPPO PGFM10、iQOO Neo 10 当前 release 构建的设备兼容/后台策略/导出回归。
- Pixel API 36 模拟器逻辑回归（本机无 API 36 镜像；仅 API 31 AVD）。
- Android API 28 最低版本真机兼容/存储权限。
- 真实 TalkBack 人工语音听审、人工语音听审、键盘遮挡逐页注入。
- 真实系统权限弹窗点击/回调、系统相册权限撤销（受控 Provider 异常已测）。
- 低内存/LMK 压力、导出真实 ENOSPC、真实系统 FGS 限制注入、连接超时黑洞单独注入。
- 当前 main 的 60/120/180 分钟长视频性能/产物（历史有 1/5/12/30/60/120 分钟部分矩阵与 30 分钟产物验证，但不等于当前 main 重测）；当前 main 人工相册播放/剪映导入（历史 AI-CLOSEOUT/RELEASE-01 PASS）；剪映内二次导出。
- 当前 main 真实旧 APK 覆盖安装探针复跑（历史 UE100-D 证据）。
- 物理 Android ↔ 本地隔离后端跨进程联合执行（adb reverse）；真实登录态/生产账号数据隔离。
- 生产 Worker/DB/OSS/备份/日志/防火墙/环境变量独立核验（无 SSH/只读凭据）；新版本→旧版本 Android 降级数据兼容。

## 5. BLOCKED 项（外部/授权/环境限制）

- 正式 Release 签名与签名 RC 安装/升级/证书指纹（#116，缺 keystore/口令）。
- 生产服务器/OSS/数据库独立只读审计（无 SSH/只读凭据，用户要求不擅自修改生产服务器）。
- 真实付费 ASR/LLM 多高光正例与真实供应商计费流水（付费能力关闭/单任务授权 consumed；未经授权不得发起付费调用）。
- 真实回放供应商外网下载/播放列表切换（无授权真实回放素材/外网）。
- Pixel API 36 模拟器（本机无 API 36 系统镜像；历史 HVF 拒绝）。

## 6. 非阻塞优化 / 可选 / 后续版本

- #153 完整历史保留与清理策略评审（可选，未启动）。
- H09 同 URL 远端内容替换检测需服务端 ETag/版本/签名清单。
- 删除 / 历史证据脱敏：历史报告中的生产域名 `api.snh48stats.top`、测试账号 `muke` 等非密钥标识由所有者决定是否脱敏重写历史。
- 依赖许可证清单与 SCA 漏洞扫描、根 LICENSE 文件补齐。
- 连接超时黑洞单独注入、导出阶段真实 ENOSPC/MediaStore 异常注入、剪映再导出与大文件人工走查。
- Android 降级兼容策略与商店下架/回退流程在签名发布后定义。
