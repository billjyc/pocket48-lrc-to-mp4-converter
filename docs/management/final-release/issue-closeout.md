# Gate 13：GitHub Issue 全量整理与关闭建议

- 采集时间：2026-12-22（GitHub API 实际状态）
- Android 开放 Issue：9 项；Backend 开放 Issue：0 项（Backend 唯一开放项为 PR #8）。本次**不自动关闭**任何 Issue；以下仅为关闭建议。
- 证据：[evidence/issues/android-issues.json](evidence/issues/android-issues.json)、[evidence/issues/issue-states.json](evidence/issues/issue-states.json)

## 1. 开放 Issue 统一矩阵

| Issue | 原始要求 | 代码状态 | 验收证据 | 剩余风险 | 关闭建议 |
| --- | --- | --- | --- | --- | --- |
| **#116**（P0，bug） | 提供正式签名资料，生成可安装/升级的正式签名 RC，完成正式 RC 安装/升级/启动/导出/AI 入口验收 | 签名门禁与受保护工作流已在 main（`app/build.gradle.kts`、`.github/workflows/android-release.yml`）；**正式签名资料缺失**，本审计 `assembleRelease` 仍失败 | 无正式 APK/AAB；RELEASE-06 仅临时测试签名机制验证 | **阻塞正式发布**：无正式证书/RC/正式升级/16KB 设备运行 | **D 需要所有者授权**：保留 OPEN；所有者提供正式 keystore/Secret 与版本号后，执行受保护工作流并完成正式 RC 验收 |
| **#160**（P1） | 落地生产监控告警、指定负责人/通知渠道、完成演练 | **main 无 `/metrics`/ops monitor**；实现位于未合并 PR #8（Backend）与 #162（Android 文档）；隔离演练在分支完成 | main 仅 `/healthz`、journald、备份 timer；`MONITORING-AND-ALERTING.md` 现状 FAIL | **阻塞生产就绪**：无真实告警渠道/负责人/送达/生产监控 | **C 必须整改**：合并 PR #8/#162（或等价实现），所有者指定负责人/渠道/阈值并完成生产送达验证后关闭 |
| **#159**（P2） | 统一部署文档/工作流/Caddy/`TRUSTED_HOSTS` 为实际生产域名，明确与旧域名关系 | main 仍指向 `p48.ruokezhang.com`（`deploy/README.md:139/146/241`、`deploy/Caddyfile:1`、`deploy/app.env.example:4`、`scripts/deploy-common.sh:355/371`、`.github/workflows/deploy-production.yml:75/129`）；修复在 PR #8 未合并 | 本审计只读探测：`api.snh48stats.top` 200（release `c3fc00c`）；`p48.ruokezhang.com` 200（release `77c3e01…`，不在仓库历史） | 部署/回滚/监控健康检查可能指向错误部署；生产拓扑不明 | **D 需要所有者确认+合并**：所有者确认域名/部署关系并合并 PR #8，验证部署/rollback/监控使用正确域名后关闭 |
| **#5**（P2，QA） | 历史回归与发布证据缺口（多设备、长视频、历史迁移、README 等） | 多项已补齐（D3-04/RELEASE-01/02/04/05/06）；仍缺口：正式签名 RC、iQOO/vivo/多品牌、API 28、16KB 设备、剪映/TalkBack 人工、外部真实回放源、Phase 1–11 全量报告审计 | 本审计 [android-compatibility.md](android-compatibility.md)、[media-quality.md](media-quality.md) | 不阻塞代码交付，**阻塞设备/正式发布门禁** | **B 功能完成仍缺验证**：保留 OPEN；待正式 RC + 设备补齐/所有者书面接受剩余项后关闭 |
| **#108**（P1，UE-10） | 统一工作台真机回归与旧编辑入口清理（普通/AI/跨路线/小屏大字/合并导出） | 统一工作台、五面板、旧入口清理已合入；#92/#94–#99 已关闭；RELEASE-04/05 补充 OPPO 自动化与隔离后端证据 | RELEASE-04 OPPO 246 项、RELEASE-05 OPPO E2E 71+1、D3-04；[ue100-e/acceptance-report.md](../ue100-e/acceptance-report.md) | 人工 30 步 UI、真实云端正例、多品牌、正式签名 RC 未完成；真实付费关闭 | **B 保留开启**：待正式 RC 设备回归 + 人工逐项/所有者确认后关闭 |
| **#100**（Epic） | 统一弹幕与 AI 创作工作台（子项 #83–#107、#108） | 子项 #83/#97/#107/#101/#102/#103/#104/#105/#106 已关闭并入 main；**#108 仍 OPEN** | 同上 + [d3-04/epic-37-closeout.md](../d3-04/epic-37-closeout.md)（D3 非本 Epic） | 依赖 #108、#5 与正式 RC；真实付费未验 | **B 保留开启**：与 #108 一并在正式 RC/人工验证后关闭 |
| **#152**（D3-08） | 跨页回归、前台真机与防重复计费验收（JVM/Lint/设备/360-390dp/大字/深色/读屏；四类导出前后台/锁屏/旋转/重启；跨账号与请求/任务/扣费证据） | 功能与回归证据已交付：X1–X8、A01–A28、四类导出、跨页/前台/冻结 200s、账号隔离、零付费跨进程 E2E（1 Job/1 次供应商调用/账本核对）；OPPO/NOH 设备证据 | [d3-04/issue-152-final-acceptance.md](../d3-04/issue-152-final-acceptance.md)、[release-05/test-results.md](../release-05/test-results.md)、[release-05/idempotency-matrix.md](../release-05/idempotency-matrix.md) | 真实付费账单/真实服务端扣费证据未验（付费关闭）；正式签名 RC 设备回归未做；人工读屏未做 | **A 建议所有者审核后关闭**（PASS WITH NOTES；若要求把正式 RC/真实付费账单纳入 #152，则保留至正式 RC 后） |
| **#37**（P2，Epic） | D3 统一任务中心与任务历史（第 1–4 批 #145–#152；#153 可选） | #145–#151 已关闭；#150 已关闭；#152 见上；#153 可选未启动；[d3-04/epic-37-closeout.md](../d3-04/epic-37-closeout.md) 建议收尾 | D3-04 报告/设备 147+41+1、媒体 19 MP4、隔离后端 775；RELEASE-05 补充 | 真实付费账单未验；#153 保留策略未评审；正式 RC 设备回归未做 | **A 建议关闭 Epic（PASS WITH NOTES）**，#153 独立保留跟踪；若所有者要求正式 RC 复验则暂留 |
| **#153**（D3-09，可选） | 完整历史保留与清理策略评审（保留天数/上限/分区/清理/回填/重建/回滚） | **未实施/未评审**（可选，不阻塞首版） | 无；现有 journal 仅跟踪最近一场/当前任务，历史终态覆盖范围有限 | 不删除作品/未决凭据；不缺首版核心能力；数据保留策略未定 | **E 可选/后续版本**：保留 OPEN 或移入后续里程碑，不阻塞本次发布 |

## 2. Euler/Epic 子任务实际状态核对

- **#100 Epic 子项**：#83、#97、#107、#101、#102、#103、#104、#105、#106 均 **CLOSED**（2026-12-20~22）；#108 **OPEN**；#100 保持 OPEN。
- **#37 Epic 子项**：#145、#146 CLOSED（2026-12-22）；#147、#148、#149、#151、#150 CLOSED；#152 OPEN；#153 OPEN（可选）；#37 保持 OPEN。
- 已核验关闭的关联 Issue：#25/#26/#27（AI-01/02/03，2026-12-20 关闭）、#46（AI-INT，2026-12-20 关闭）、#129（HarmonyOS 冻结，2026-12-22 关闭）、#117（Release 明文/备份，2026-12-20 关闭）、#150（D3-06，2026-12-22 关闭）。关闭依据与对应报告/PR 一致，未发现“仅凭 PR 合并即误关”的情况；本轮复核不重开。

## 3. Backend Issue

- 开放 Issue：**0**；开放 PR #8（RELEASE-03，未合并，CI success）。PR #8 关联 #159/#160 的 Backend 实现部分；合并前不得视为已交付。

## 4. 分类统计与建议

| 分类 | Issue | 数量 |
| --- | --- | ---: |
| A 已满足条件，建议关闭 | #152、#37 | 2 |
| B 功能完成，仍缺验证 | #5、#100、#108 | 3 |
| C 存在实际缺陷，必须整改 | #160 | 1 |
| D 需要所有者授权或外部资源 | #116、#159 | 2 |
| E 可选功能，可推迟 | #153 | 1 |
| F 需求已由其他实现覆盖，需所有者确认 | 无 | 0 |

本次不关闭任何 Issue；关闭操作由项目所有者审核后执行。
