# 最终验收矩阵（UE-FINAL-02）

- 日期：2026-12-23（Asia/Shanghai）
- Android 基线：`origin/main` @ `79c9475`，分支 `test/ue-final-02-real-ai-acceptance`
- 后端生产 release：`bb274f4d6ee98e23d73c2fbbcf7ba4fbbf90bae2`
- 构建：Debug（单元/设备测试）与 aiInt（真实服务联调）
- 设备：`DEVICE-API31-01`（HUAWEI NOH-AN00，Android API 31）

## 1. 任务 A–I 验收结果

| 编号 | 验收项（任务） | 实际结果 | 证据 | 状态 |
| --- | --- | --- | --- | --- |
| A | 生产健康 / 登录 / capabilities | 健康 200、登录 200、upload/analysis/highlights=true、features=[inline_danmaku,highlights]、profile 合法、worker_enabled=false（独立 Worker 部署） | `backend-capabilities.md`、`evidence/backend-*.txt` | PASS |
| B | aiInt 构建与安装 | 构建成功、独立 applicationId `.aiint`、Fake 关闭、允许主机仅 `api.snh48stats.top`、HTTPS/Cleartext 门禁未降级；最终 APK 安装成功 | `aiint-build.md`、`evidence/aiint-build.txt` | PASS |
| C-01 | Android UI 真实登录与能力展示 | 登录页输入真实地址/账号，UI 登录成功；设置页能力摘要与 capabilities 一致 | `real-login.md`、`evidence/screenshots/` | PASS |
| C-02 | 登录状态持久化 | 切面板/返回首页/强杀冷启动/进程重建后保持登录与任务恢复；Activity 重建由设备测试覆盖 | `real-login.md`、`evidence/api31-ai-export-ui.txt` | PASS |
| C-03 | 登录异常（Fake/测试） | 错误密码/401/403/429/超时/5xx/无效 JSON/版本不兼容由自动化覆盖；真实服务未主动故障注入 | `billing-safety.md`、`regression-report.md` | PASS（自动化） |
| D-01 | 测试素材准备 | 16 分钟短回放真实下载（165 分段）、本地播放正常、346 条弹幕、参数合规 | `real-upload.md`、`evidence/real-source-probe.json` | PASS |
| D-02 | 音频提取与真实上传 | 提取 6,891,211B/963,932ms，1 次授权 + 1 次 OSS PUT + 服务端核验 `verified=true` | `real-upload.md`、`evidence/real-upload-and-task-attempt.json` | PASS |
| D-03 | 创建真实分析任务 | **BLOCKED**：服务端 409 `one_job_limit_reached`（一次性授权门禁已消费）；核验重放同键仍拒；无任务、无费用 | `real-upload.md` §D-03、`real-analysis.md` | BLOCKED（后端授权） |
| D-04 | 真实任务监控 | 无任务可监控 | `real-analysis.md` | BLOCKED |
| E | 分析期间继续编辑 | 待核验状态/编辑期间切面板/改样式/导出区间/重启恢复真实 PASS；真实分析运行中并发时序 BLOCKED；Fake 并发测试 PASS（`AiPanelWorkflowTest` 等） | `concurrent-editing.md`、`evidence/api31-core-ui.txt` | PARTIAL（真实运行中 BLOCKED） |
| F | 真实 AI 高光审核 | 无本轮真实结果；历史真实任务 0 高光候选；高光正例未完成；未新建第二个付费任务；夹具审核/微调通过 | `real-highlights.md` | BLOCKED |
| G | 真实 AI 结果本地导出 | 真实 AI 推荐片段导出 BLOCKED；真实回放普通路线导出 PASS（4,212,152B，1280×720 30fps 8.004s，解码 exit=0）；夹具高光导出 PASS | `real-export.md`、`media-probe-report.md` | PARTIAL（真实 AI 片段 BLOCKED） |
| H-01 | 普通 → AI 素材复用 | 同场回放单次下载、单资产（assets_count=1）、无重复媒体文件、无重复下载 | `cross-route-recovery.md` | PASS |
| H-02 | AI → 普通路线 | 项目切普通面板、改样式、真实导出成功 | `cross-route-recovery.md`、`real-export.md` | PASS |
| H-03 | 历史任务与项目恢复 | 最近项目/任务中心/强杀冷启动恢复；无自动重建任务 | `cross-route-recovery.md` | PASS |
| H-04 | 素材复用证据 | 匿名摘要、文件大小、下载/提取/上传次数分别记录 | `cross-route-recovery.md` §H-04、`evidence/real-upload-and-task-attempt.json` | PASS |
| I | 异常与计费保护 | 真实 409 场景零费用、同幂等键核验、无重复上传/创建；自动化 1141 单测 + 108 设备用例覆盖；修复确定性门禁 409 分类 | `billing-safety.md`、`regression-report.md`、`defect-register.md` | PASS（真实 UNKNOWN 注入未执行） |

## 2. 构建与回归

| 项 | 结果 | 证据 |
| --- | --- | --- |
| `assembleDebug` / `assembleDebugAndroidTest` | PASS | `evidence/regression-host.txt` |
| `testDebugUnitTest` | 1141 / 1141 PASS（147 类） | `evidence/regression-host.txt` |
| `lintDebug` | 0 error（156 warning + 1 hint） | `evidence/regression-host.txt` |
| `assembleAiInt`（真实联调参数） | PASS | `evidence/aiint-build.txt` |
| API31 真机设备测试 | 108 / 108 PASS（4 批次，去重 95 项；失败尝试已分类并重跑通过） | `evidence/api31-*.txt`、`regression-report.md` |
| 主机媒体探测 | 回放源 + 普通导出探测/解码/抽帧通过 | `media-probe-report.md` |

## 3. 关键结论

- 真实服务能力已开启且 Android 真实登录、能力展示、真实回放下载、弹幕、音频提取与 OSS 上传全部通过。
- 唯一阻塞为**生产一次性授权门禁**：`POST /analysis-jobs` 409 `one_job_limit_reached`，且所有者补发授权报 `authorization_gate_unavailable: 授权迁移未完成`。需所有者补齐生产授权策略/迁移并发放 ≤5 元批次后，复用客户端已保留的原幂等键与已上传音频完成 1 个真实任务。
- 真实分析结果、高光正例、真实 AI 片段导出、真实分析运行中并发编辑与计费账本核对仍 **未完成**；不使用 Fake/夹具结果替代。
