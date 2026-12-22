# D3 第二批收尾与 RELEASE-02 导出稳定性联合验收

## 第二轮审核修复

在 `09453ec` 基础上修复准入等待计时、详情恢复及文件可用性检查。全量 JVM 1066 项、华为 NOH-AN00 定向回归 41 项通过。下方原批次统计保留用于对照，新增结果见 [第二轮验证](test-results.md#第二轮验证)。


- 仓库：`billjyc/pocket48-lrc-to-mp4-converter`
- 基线：`origin/main` `71b782b`（已包含 PR #144、#154、#155 / `204b812`）
- 开发分支：`fix/d3-02-export-stability-closeout`
- 真机：HUAWEI NOH-AN00 / Android 12 / API 31 / HarmonyOS 4.2.0.196（`NOH-AN00 4.2.0.196(C00E182R6P6)`，EmotionUI_14.2.0）
- 关联 Issue：#147 [D3-03] 前台导出进度页和取消交互、#148 [D3-04] 任务中心列表/详情/返回导航、#129 [RELEASE-01][P2] HarmonyOS 熄屏/后台冻结导出进程
- 交付结论：三个 Issue 均具备关闭条件；#129 的后台/熄屏连续导出按产品前台导出策略收敛为“安全中断 + 可手动重试”（PASS WITH NOTES / 限制）。

## 交付物索引

| 文档 | 内容 |
| --- | --- |
| [issue-147-acceptance.md](issue-147-acceptance.md) | #147 原始验收条件、四种导出路径、A1/A2 生命周期与竞态逐项结果 |
| [issue-148-acceptance.md](issue-148-acceptance.md) | #148 列表/详情/筛选/排序/空态异常态及 B2 导航/账号隔离逐项结果 |
| [issue-129-acceptance.md](issue-129-acceptance.md) | #129 原始验收口径、C1 代码审查、C2 真机矩阵、C3 媒体产物检查、与旧设备测试的语义冲突核查 |
| [integration-review.md](integration-review.md) | PR #154/#155 合并后的兼容性审查、发现的 P1/P2 缺陷与修复、C1 逐项核对 |
| [test-results.md](test-results.md) | JVM、Lint、构建、设备仪器化、媒体 ffprobe/ffmpeg 结果汇总 |
| [remaining-issues.md](remaining-issues.md) | 残余已知问题、NOT TESTED 项、产品策略限制 |
| [evidence/](evidence/) | 脱敏证据：设备报告、媒体验证文本、测试日志摘要、真机截图 |

## 本轮核心改动摘要

- 修复合并回归 **R-01**：FGS `onTimeout` 终态归类为可重试 `Failed(Timeout)`（经 `resolveExportServiceTerminal`）。
- 修复合并缺陷 **R-02**：临时失焦（取消确认框/权限弹窗/分屏/旋转）等待准入期间刷新卡死检测活跃时间，避免 180s 误杀；真正冻结仍正确判定超时。
- 修复可用性缺陷 **R-04**：权限回调瞬间窗口焦点未恢复时不再误拒绝导出；编码仍等待焦点恢复后才开始。
- 修复导航状态缺陷 **R-05**：任务中心快速返回/切底栏清理 `pendingTaskDetail` 与选择，避免残留抢占页面。
- 适配 RELEASE-02 设备测试与 D3 前台契约（**R-03**），新增真实进程冻结超时设备验证脚本 `run_stop_freeze_recovery.sh`，未删除/弱化断言。
- 新增 JVM 回归 9 项（总计 1064 项 0 失败）与 Compose/设备回归（最终 UI/导出批次 89 项全通过；含任务中心导航/账号隔离 5 项、2.0 字体等）。

## 快速验证摘要

| 门禁 | 结果 |
| --- | --- |
| `./gradlew :app:testDebugUnitTest --rerun-tasks` | 140 类 / **1064 用例** / 0 失败（基线 1055 全通过） |
| `./gradlew :app:assembleDebug` / `:app:assembleDebugAndroidTest` | 通过 |
| `./gradlew :app:lintDebug` / `:app:lintRelease` | 0 errors（157 / 155 warnings，1 hint）；变更文件无新增告警 |
| `git diff --check origin/main...HEAD` | 通过 |
| 设备 Compose/导出/任务中心/前台会话/WakeLock 批次 | 89 项通过 |
| 设备导出引擎/长视频/恢复/媒体校验 | 全部通过（详见 `test-results.md`、`issue-129-acceptance.md`） |

## 范围与安全声明

- 未修改 Python 后端；未开发 #149～#153；未调用真实付费 ASR/LLM；未修改 applicationId/签名/发布配置；未清空用户数据或删除已有作品；测试后恢复设备原设置（`stay_on_while_plugged_in=7`、`screen_off_timeout=2147483647` 与测试前一致）。
- 未自动合并 main、未关闭 GitHub Issue、未发布正式版本。
