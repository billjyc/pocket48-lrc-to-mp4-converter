# RELEASE-04 历史 Issue #5 全量复核

- 复核日期：2026-12-22
- 来源：GitHub Issue #5 `[QA] 历史回归与发布证据缺口`（open），及其引用的历史报告。
- 原则：历史报告不作为发布认证；逐项记录当前实现位置、历史证据、本轮实际执行结果和剩余缺口；不删除历史失败记录。

## 1. 子项复核

| 子项 | 原始问题 | 历史版本/证据 | 当前实现位置 | 本轮实际执行 | 剩余缺口 | 关闭建议 |
| --- | --- | --- | --- | --- | --- | --- |
| UX-03-02.1 历史 instrumentation 失败分类 | 183 项仪器化中 27 项失败 | `docs/optimization/ux-03-02.1/results/04-final-acceptance.md` §4 已逐条分类为既有环境/素材/禁用实验类，无产品失败 | 相关入口已迁移到统一工作台/任务中心；旧实验类测试仍在 `experiment/`、诊断类在 `diagnostics/` | 未重复执行 `connectedDebugAndroidTest` 全量（本轮用 `am instrument` 按类分批执行）；历史分类保留，未删记录 | 27 项未在 OPPO/当前构建上全量逐个复验 | 保留 OPEN，需后续全量 connected 以确认 |
| 历史失败用例同基线复验 | 同基线复跑 | 历史 27 项失败为环境/素材/实验类 | 当前有效替代入口为统一工作台与五面板 | 本轮 OPPO 以当前主线构建实跑 21 类主回归 + 导出/UI/持久化/回放批次（见 `test-results.md`），全部通过；未包含 experiment 类 | 未逐条映射 27 个历史失败名 | 大部分可视为被当前回归覆盖；逐条映射待补 |
| 旧用户默认迁移 V02.1 | 老用户默认值优先级 | `ux-03-02.1/results/04-final-acceptance.md` §2.4 V02.1 **DEFERRED**；`AppPreferencesStore` 无法区分旧版自动写入与用户主动保存 | `data/settings/ProjectDraftStore` + `VideoStyle` 默认值与 `AppPreferencesStore`；旧项目保留自身 style | 本轮设备端 36 项持久化/兼容测试通过（含旧格式、缺失字段、帧率字段迁移、恢复），未改默认值优先级 | V02.1 需求本身仍 DEFERRED（无改变用户默认优先级） | 保持 DEFERRED，需产品所有者确认 |
| 完整直播回放下载 | 整段回放下载稳定性 | D3-04 Review Fix 01 真实 HLS 13+1 项；RELEASE-02 断点/恢复 | `data/replay/ReplayDownloadCoordinator`、`ReplaySegmentDownloader`、`FfmpegRemuxer`、`ReplayDownloadService` | OPPO 真机 `RealHlsMediaDeviceTest` 13/13、H10 两阶段强杀恢复 1/1、回放网络矩阵 11 项全部通过；真实外部供应商回放 **BLOCKED**（无授权源） | 外部真实供应商链路；100MB+ 单文件下载压力 | 本地真实 HLS 路径可关闭；外部供应商保留 BLOCKED |
| 30 分钟合成 | 30m 合成长视频 | RELEASE-02 Huawei 30m 前台 PASS | `data/export/*`（Media3/FFmpeg 引擎）、`ExportService` | 本轮 OPPO：30m 720p30 前台导出见 `long-video-export.md`（本轮实测）；3m/10m 1080p 与 30s 均通过 | 30m 1080p、60m/120m/180m 未在 OPPO 真机完整编码 | 30m 路径可验证；更长时长保留 NOT TESTED |
| 多轮连续导出性能 | 连续导出内存/FD 趋势 | RELEASE-01 D05（3 轮 FD/线程/PSS 有界）、RELEASE-02 长视频 | 生产导出服务与进度/诊断 | 本轮 OPPO 以 30s/3m/10m/30m 及导出批 41 项多次导出实测（采样见 `performance-stability.md`） | 同一进程连续 10 次/5 次批跑未单独编排 | 部分覆盖，连续多轮待专项脚本 |
| 超长回放 | 长回放/超长时长 | 历史 20m31s 真机导出、4 小时任务启动/取消 | `VideoStyle` 240 分钟上限、ExportPlan 时间计算 | 本轮 JVM 1139 项含 20/60/240 分钟帧数/PTS/尾段用例；OPPO 真机 30m 前台导出（见长视频报告） | 60/120/180 分钟完整真机编码未执行 | 保留 NOT TESTED（超上限输入由 JVM 边界覆盖） |
| 横屏与宽屏适配 | 横屏/宽屏 | UX-03-02.1 T07 `PASS_WITH_LIMITATION`；D3-04 844×390 夹具 | Compose 自适应布局 `WorkspaceNavigation` 等 | OPPO：`D3LandscapeFixturesReviewTest`、`D3OrientationDeviceTest`、390dp 矩阵 11 项通过（21 项 UI 批）；主回归中含 360dp 用例 | 平板/宽屏真机未测；分屏人工未测 | 自动化可关闭子项；真机平板保留 |
| 多设备覆盖 | 多品牌/多系统 | HUAWEI 历史充分；OPPO 旧构建；iQOO 更早 | — | 本轮 OPPO PGFM10 Android 16 当前主线构建完成 246 项设备用例（见 `test-results.md`）；HUAWEI/iQOO/API 28/API 36 模拟器未连接 | 多品牌矩阵不完整 | 设备门禁仍部分未完成，不关闭 |
| Android org.json 持久化 | 真机 org.json 行为 | JVM 仅覆盖部分差异 | `ProjectDraftStore`、`FrameRateJson` 等 | OPPO 真机 36 项持久化/JSON 用例全部通过（`android-json-persistence.md`） | 其他 Android 版本 org.json 未复跑 | 可关闭该子项（标注 API 36 实测） |
| README 与实际 UX 一致性 | README 过期表述 | README 曾描述“切桌面仍完成导出”“后台进度”等过期/错误承诺 | `README.md` | 本轮已重写手机操作/限制/恢复/验证记录（`readme-consistency.md`）；清除后台持续导出、锁屏持续生成、未授权 AI、任务永久保留等错误表述 | 未做逐字用户手册评审 | 可关闭（本轮已修正） |
| Phase 1–11 历史验收缺口 | 全量历史审计 | 各阶段报告分散于 `docs/management/`、`docs/archive/` | — | 本轮未逐份重审全部 Phase 报告；按关键子项对上表复验并汇总到 `acceptance-matrix.md` / `remaining-issues.md` | 全量 Phase 报告审计未完成 | 保留 OPEN |

## 2. 结论

- Issue #5 中的“Android org.json 持久化”“README 一致性”“本地真实回放链路”“长视频代表场景”已在本轮获得当前主线构建的 OPPO 真机或自动化证据。
- 仍阻塞关闭的事项：外部真实回放供应商、多品牌设备矩阵（HUAWEI/iQOO/API 28/API 36 模拟器）、60/120/180 分钟完整真机编码、单进程连续多轮导出专项、V02.1 默认值优先级（DEFERRED）、Phase 1–11 全量历史报告审计、正式签名升级（#116）。
- 不建议本轮直接关闭 #5。
