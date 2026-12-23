# 历史 QA Issue #5 证据对账（任务 H）

- 对账日期：2026-12-23
- 对账原则：先定位仓库内已有真实证据，避免重复执行耗时测试；已覆盖项不重复跑，未覆盖项如实标注；历史报告不等于当前构建认证。

| # | 原始问题 | 已有证据路径 | 对应 commit / 日期 | 当前实现状态 | 是否仍需测试 | 是否阻塞首次发布 | 推荐后续处理 |
| ---: | --- | --- | --- | --- | --- | --- | --- |
| 1 | UX-03-02.1 instrumentation 历史失败用例分类与同基线复验 | `docs/optimization/ux-03-03-b-02-a/02-test-and-acceptance-report.md`；`docs/management/ue10-fix-171/`、`docs/management/ue10-ime-fix/`；本轮 `evidence/` | 历史 `d83f805`/`2417695`；本轮 `f3ab729`+清理提交 | 失败已分类为测试夹具（#171 已修）、环境编解码（API28）、产品 IME（#177 已修） | 否（本轮已复验目标类） | 否 | 保留本轮与历史证据；不再重复全量仪器化 |
| 2 | 旧用户默认迁移 V02.1 / 历史项目迁移 | `docs/management/ue100-c/`、`docs/management/ue10/evidence/legacy-data-compat.txt`；本轮 `ProjectDraftStoreRecoveryTest` | `2417695`；本轮 `f3ab729`（API36/API31） | 已实现 v1→v2 迁移、同名不同源绑定、墓碑、损坏隔离 | 否 | 否（真机同签名升级受 #116） | 正式签名 RC 就绪后补一次真机同签名覆盖升级 |
| 3 | 完整回放下载（真实 HLS 全链路） | `docs/management/ue10/UE10-REAL-MEDIA-EVIDENCE.md` §3/§4；`docs/management/release-04/replay-large-file.md` | `2417695`（2026-12-23）；`d83f805`（2026-12-22） | 已实现 HLS 下载/断点续传/取消/强杀恢复；本地可控 HLS 13/13 + 强杀 H10 | 否（本轮以复用/恢复组件测试覆盖） | 否；外部真实回放供应商 **BLOCKED**（无授权素材/外网） | 如需要外网真实场次，需所有者提供授权回放链接；现有证据足够产品能力验收 |
| 4 | 30 分钟视频合成 | `docs/management/release-04/long-video-export.md`、`evidence/performance/30m720p30_foreground.txt`、`docs/management/release/evidence/07-long-video-matrix.txt`（NOH-AN00 30m 720p 544.29s，54000 帧，Thermal 0） | `d83f805`/历史 `dabe262`（2026-12-19/22） | 已支持；长时前台导出受前台门禁约束 | 否（耗时项，历史证据充分） | 否（若要求当前构建复测可列后续专项） | 首次发布前如对性能有硬指标，可单列一次当前构建 30m 复测 |
| 5 | 多轮导出性能 | `docs/management/release/evidence/07-long-video-matrix.csv`、`performance-matrix.csv`；`docs/management/release-04/performance-stability.md` | `dabe262`/`d83f805`（2026-12-19/22） | 实时倍率 3.10–3.31×，PSS/温度采样无 OOM/ANR | 否 | 否 | 建立版本发布时抽测一档 3m/10m 作为回归基线 |
| 6 | 长回放稳定性（60/120 分钟、433s/423s remux、进程中断） | `docs/optimization/phase-10.2/`（FFmpeg stream copy 423s 长回放稳定）；`docs/management/release/remaining-issues` 等记录 60/120 分钟部分历史矩阵 | `ADR-0010` 时期 + `d83f805` | 下载 remux 已切换 FFmpeg stream copy；导出 60/120/180 分钟真机未复测 | 是（60/120/180 分钟当前构建真机编码） | 否（列为发布后/专项风险，需所有者确认） | 单列性能专项任务；不冒充已验收 |
| 7 | Android org.json 持久化 | `docs/management/release-04/android-json-persistence.md`、`evidence/test-logs/oppo-persistence-device.log`；`docs/management/release-04/README.md`（OPPO 36 项持久化通过） | `d83f805`（2026-12-22） | 已实现并真机验证 | 否（本轮设备 `ProjectDraftStore*` 23 项类再次通过） | 否 | 保持现有持久化契约，不做字段重命名 |
| 8 | 横屏、宽屏及多设备覆盖 | 本轮 API28/API36/API31 共 397 次执行（各设备内去重后合计 344 项；含 `D3LandscapeFixturesReviewTest`、`D3OrientationDeviceTest`、`UnifiedWorkspaceTest` 横屏/宽屏入口）；历史 OPPO/iQOO/API35 证据；`docs/management/release-04/device-compatibility.md` | 本轮 `f3ab729`；`d83f805`；`2417695` | 多设备已验证；OPPO 当前构建未重跑；API 35 本轮未执行（沿用 `2417695` 证据） | 是（OPPO/iQOO 当前构建、大屏真机） | OPPO/iQOO 缺口属 #5 历史证据缺口，需所有者确认是否阻塞首版 | 连接 OPPO/iQOO 后复跑核心 UI + 导出矩阵；本轮 API28/36 与华为真机已 GREEN |
| 9 | 存储空间不足 | 历史 `docs/management/release/ue-final/device-compatibility.md`、`docs/management/final-release/feature-acceptance.md` 记录受控异常注入/单元测试；`AiAudioTrackCore` 有存储余量检查 | 历史 `4b43a86`/`3247cb4` | 代码有明确失败与清理路径；当前构建真实 ENOSPC 注入未复测 | 是（真实 ENOSPC/低存储真机注入） | 否（建议首发前抽测） | 独立异常注入任务；避免在生产 emulator 写满 |
| 10 | 权限撤销 | 历史 D3-04 `D3PermissionAccessReviewTest` 3/3（本轮 API31 真机通过）；`docs/management/d3-04/`；历史系统权限弹窗人工缺口 | 本轮 `f3ab729`；历史 `4b43a86` | 受控 Provider 异常与权限拒绝已测；系统设置撤销权限真机人工未复跑 | 是（真机系统设置撤销相册/存储权限人工步骤） | 否 | 人工步骤纳入发布前手工清单 |
| 11 | 剪映大文件兼容性 | 历史 `docs/management/release-04/third-party-compatibility.md`、`docs/management/ai-int/AI-CLOSEOUT-acceptance-report.md` §15（4s 成片分享进剪映）；本轮未复跑 | 历史 `1a4c505` / `d83f805` | 导出 MP4 H.264+AAC 标准格式；本次 17 个产物主机解码正常 | 是（大文件 + 剪映内二次导出人工） | 否（人工，不阻断代码合并） | 人工验收任务：30m 成片分享至剪映并确认时间线/再导出 |
| 12 | README 与实际产品能力一致性 | 本轮核对 `README.md` 与当前实现；`docs/management/release-04/readme-consistency.md` | `d83f805` 修订；当前 `f3ab729` | **基本一致**；发现 1 处状态陈述过时：README §验证记录称“正式 Release 签名资料仍缺失（#116）… BLOCKED”，而 `docs/management/release-116/README.md` 记录 2026-12-23 本地正式签名构建与验证已完成（仅未上传/未发布） | 否（文档修订） | 否 | 由所有者确认 #116 最新状态后更新 README 该行与“最近一次发布前专项验收”链接；本轮因不扩大文档改动范围未直接修改 |

## 汇总

- #5 中与统一工作台直接相关的项（#1、#2、#3、#7、#8）已有当前构建或同源证据覆盖；本轮已补 API28/36/31 397 次执行（各设备内去重后合计 344 项）、17 个媒体产物探测。
- 明确本轮未执行：长视频性能（30m/60m/120m，沿用历史 `dabe262`/`d83f805` 证据）、剪映人工导入/再导出（沿用历史 `1a4c505` 人工证据；本轮未人工复跑）、相册人工播放、60/120/180 分钟当前构建编码、真实 ENOSPC/权限撤销人工步骤、OPPO/iQOO 当前构建复测、外部真实回放供应商、真实 TalkBack。
- README 仅有 1 处 #116 状态过时，建议所有者确认后修正（属于文档，不影响代码）。
- 结论：**#5 暂不建议关闭**；建议将上述未覆盖项转为独立后续任务（见 [remaining-tasks.md](remaining-tasks.md)），不阻塞本次清理 PR 合并。
