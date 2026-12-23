# 最终验收矩阵

- 日期：2026-12-23
- 基线：`f3ab729` + `ec35868` + `ddd3033`

| 编号 | 验收项 | 预期结果 | 实际结果 | 设备 | 证据 | 状态 |
| --- | --- | --- | --- | --- | --- | --- |
| AC-01 | #171 API28 嵌套滚动/时间同步 | 原失败用例通过 | `UnifiedWorkspaceTest`(7) 通过；原方法 ×5 PASS | API28 模拟器 | `evidence/api28-a.txt`、`stability-api28-unified.txt` | PASS |
| AC-02 | #171 API36 作品库/时间设置 | 原失败用例通过 | `D3ReviewFix390DpUiTest`(11)+`EditorImeLayoutTest`(13)+`UnifiedWorkspaceTest`(7) `OK (31)`；两个关键方法各 ×5 PASS | API36 模拟器 | `evidence/api36-b.txt`、`stability-api36.txt` | PASS |
| AC-03 | #171 脚本严格判定 | 零测试/异常退出判失败 | 脚本自测 24/24 PASS | 主机（无设备） | `evidence/compose-script-selftest.txt` | PASS |
| AC-04 | #171 证据脱敏 | 无真实序列号 | 新增日志仅匿名标识 | — | `grep` 校验 + README §5 | PASS |
| AC-05 | #177 IME 布局 | 键盘弹出面板可用/收起恢复 | `EditorImeLayoutTest` 13/13（API28/36/31）；API36 需 `hw.keyboard=no` | 三环境 | `api28-a.txt`、`api36-b.txt`、`api31-a.txt` | PASS |
| AC-06 | 普通路线：未登录纯弹幕导出 | 文件生成、无音轨、可访问 | `Ue07#04`、`Ue100dR1` 纯弹幕；主机探测 60 帧/2.000s/无音轨（自动化/生产管线，非人工 UI 走查） | API36 模拟器 + API31 真机 | `media-probe-report.md` §1–§3 | PASS |
| AC-07 | 普通路线：带原声完整合成 | 音画同步/弹幕显示 | `CompositionMediaRegressionTest` 2/2 + `Ue100dR1` 1080p30 原声；主机解码 exit=0（自动化/生产管线） | API36 + API31 | `api36-media.txt`、`api31-media2.txt`、`api36-d1.txt` | PASS |
| AC-08 | 普通路线：原视频剪辑/多片段 | 单/多片段、合并顺序、非法校验 | `Ue07` 7/7（合并/独立/非帧对齐/中尾段/取消/重试）；`ClipsPanelWorkflowTest` 18 项（自动化/生产管线） | API36 + API31 | `media-probe-report.md`、`api28-b.txt` 等 | PASS |
| AC-09 | AI 模拟链路 | 授权、创建、轮询、继续编辑、失败重试、审核、微调、手动片段、导出 | 42 项 ×2 设备全部通过 | API36 模拟器 + API31 真机 | `api36-ai.txt`、`api31-ai.txt` | PASS |
| AC-10 | AI 真实服务 | 获授权真实账号完成登录与分析 | **BLOCKED**：无账号/费用授权，历史服务端 401 | — | `ai-workflow.md` §2 | BLOCKED |
| AC-11 | 跨路线素材复用 | 同场只下载一次、删除可重取 | `ReplayAssetReuseTest`、`SharedReplayDownloadDeviceTest` 通过；真实 HLS 13/13 复用既有证据 | API36 + API31 | `cross-route-recovery.md` | PASS |
| AC-12 | 项目恢复/进程恢复 | 重启/重建/旧项目/损坏隔离 | `ProjectDraftStoreRecoveryTest` 6/6、`ProjectDraftStoreTest` 2/2、`D3RecoveryUiTest`、`D3OrientationDeviceTest` | API36 + API31 | `api36-recovery.txt`、`api31-recovery.txt`、`api31-b.txt` | PASS |
| AC-13 | UI：390dp/小屏/大字体/深浅色 | 无截断、可达可点 | `D3ReviewFix390DpUiTest` 11/11（6 组配置）三设备；`D3AccessibilityReviewTest` 5/5 | API28/36/31 | `api28-b.txt`、`api36-b.txt`、`api31-a.txt`、`api31-recovery.txt` | PASS |
| AC-14 | 导出设置/进度/取消/重试/清理 | 状态正确、无半成品 | `Ue07` 取消/重试/失败清理通过；`07-concat-cancel-cleanup.txt` | API36 + API31 | `media-probe-report.md` | PASS |
| AC-15 | 相册发布/作品库/任务中心 | 可见可管理、失效分组 | `Ue07`/`Ue100dR1` 发布读取；`ExportHistoryScreenTest` 7/7；`TaskCenterScreenTest` 9/9 | API28/36/31 | `api28-a.txt`、`api31-b.txt` 等 | PASS |
| AC-16 | 旧编辑入口与废弃代码 | 无重复入口/无调用页面 | 静态审计确认；本轮删除 9 处无引用辅助 + 1 测试变量 | 主机 + 设备回归 | `legacy-code-audit.md` | PASS |
| AC-17 | 构建/单测/Lint | 成功、1139 单测、0 lint error | `assembleDebug`/`assembleDebugAndroidTest`/`testDebugUnitTest`(1139)/`lintDebug`(0 error) 全部成功 | 主机 | `regression-report.md`、`evidence/` | PASS |
| AC-18 | 文件探测 | 17 产物规格/帧率/解码正确 | 全部 `ffprobe` 一致、`ffmpeg -xerror` exit=0 | 主机 | `media-probe-report.md` | PASS |
| AC-19 | OPPO/iQOO/外部真实回放 | 当前构建设备矩阵 | NOT RUN（未连接；历史证据注明 commit） | — | `device-matrix.md` §6 | NOT VERIFIED |
| AC-20 | #5 历史缺口对账 | 逐项结论 | 12 项逐项记录；README 状态过时 1 处 | 主机 | `qa-gap-reconciliation.md` | PASS |
| AC-21 | 人工 UI 端到端走查 / 相册人工播放 | 当前构建人工逐步执行 | 本轮未执行；复用既有 `2417695` 真机证据（2026-12-23） | — | `ordinary-workflow.md` §0、`ui-regression.md` §5 | PARTIAL |
| AC-22 | 剪映人工导入/再导出 | 当前构建人工执行 | 本轮未执行；复用既有 `1a4c505`（2026-12-20）人工证据 | — | `qa-gap-reconciliation.md` #11 | PARTIAL |
| AC-23 | 长视频性能（30m/60m/120m） | 当前构建复测 | 本轮未执行；历史证据 `dabe262`/`d83f805` | — | `qa-gap-reconciliation.md` #4/#5/#6 | NOT VERIFIED |
| AC-24 | 第二轮证据脱敏 | 无本机路径/敏感信息残留 | 97 处路径 + 2 处环境路径已替换；剩余匹配 0 | 主机（只读扫描） | `README.md` §5.1 | PASS |

> 统计口径：设备侧 397 为执行次数（含 53 次重复执行），各设备内去重后合计 344 项；单元测试 1139 为独立用例；脚本自测 24 项；媒体产物 17 个。同一用例在不同设备上分别计数。

## 端到端场景汇总（自动化/管线 vs 人工）

| 场景 | 自动化/生产管线（本轮） | 人工端到端 | 证据 |
| --- | --- | --- | --- |
| 未登录纯弹幕导出 | PASS（API36/API31 真实导出 + 主机探测） | 复用既有 `2417695`（本轮未执行） | `ordinary-workflow.md` D-01 |
| 带原声视频合成 | PASS | 复用既有 `2417695`（本轮未执行） | `ordinary-workflow.md` D-02 |
| AI 模拟服务 | PASS（Fake + 真实导出，42 项 ×2 设备） | 既有 `2417695` 真机夹具闭环（本轮未执行） | `ai-workflow.md` E-01 |
| AI 真实服务 | BLOCKED（历史服务端 401，无账号/费用授权） | BLOCKED | `ai-workflow.md` E-02 |
| 多片段独立输出 | PASS | 复用既有（本轮未执行） | `ordinary-workflow.md` D-03 |
| 多片段合并导出 | PASS | 复用既有（本轮未执行） | `ordinary-workflow.md` D-03 |
| 跨路线素材复用 | PASS（可控 HLS 并发/复用/恢复） | 复用既有真实 HLS 13/13（`2417695`） | `cross-route-recovery.md` F-01 |
| 进程重启恢复 | PASS（自动化 + 既有两阶段强杀） | 复用既有（本轮未执行） | `cross-route-recovery.md` F-02 |
| 历史项目恢复 | PASS | 复用既有（`2417695` 旧数据回放，本轮未执行） | `cross-route-recovery.md` F-02 |
