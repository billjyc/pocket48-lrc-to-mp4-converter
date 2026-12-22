# Issue #152 [D3-08] 跨页回归、前台真机与防重复计费验收 — 最终验收结论

- 基线：`origin/main` `0d66ab7`；分支：`fix/d3-04-final-acceptance`
- 设备：HUAWEI NOH-AN00 / Android 12 / API 31 / HarmonyOS 4.2.0.196
- 详细内容：[acceptance-matrix.md](acceptance-matrix.md)、[cross-page-regression.md](cross-page-regression.md)、[export-lifecycle-acceptance.md](export-lifecycle-acceptance.md)、[ai-idempotency-and-billing.md](ai-idempotency-and-billing.md)、[account-isolation.md](account-isolation.md)、[ui-accessibility.md](ui-accessibility.md)、[media-verification.md](media-verification.md)

## 结论

**建议关闭（PASS WITH NOTES）**：X1–X8 全部 8 组验收在本轮有可核查证据；四类导出与前台生命周期、AI 幂等与账号隔离、真实媒体质量均通过。真实付费 ASR/LLM 计费与生产数据库对账按范围禁止，零费用验证通过；局部真机人工场景（真实系统权限撤销、分屏、横屏新页面、人工 TalkBack）明确列为 NOT TESTED，不影响本阶段关闭但需后续补充。

## X1–X8 验收结果

| 用例 | 结果 | 本轮主要证据 |
| --- | --- | --- |
| X1 | PASS | 首页/作品/中心无后台导出进度、失败直达详情、取消消失；`D3CrossPageUiTest`、`ExportHistoryScreenTest`、`TaskCenterScreenTest`、`TaskCenterViewModelTest` |
| X2 | PASS（权限撤销真实注入 NOT TESTED） | 空库入口、搜索/筛选/锚点往返恢复、文件移除/隐藏；`ExportHistoryScreenTest`、`TaskCenterBackNavigationTest`、`GalleryViewModelTest`；权限分支代码审查 |
| X3 | PASS | 下载恢复三态与确认、取消去重、项目隔离、损坏分片不续传；`D3RecoveryUiTest`、`EditorViewModelTest`、`ReplayNetworkMatrixDeviceTest` |
| X4 | PASS | 未知创建核验、中心往返零提交、切号/退出/服务关闭无旧数据；`AiWorkspaceViewModelTest`、`D3AiRecoveryUiTest`、`AiPanelWorkflowTest`、`TaskCenterNavigationStateTest` |
| X5 | PASS | 前台进度/取消确认/继续导出/后台与锁屏取消资格/重启核对不自动重做；`RenderTaskScreenTest`、`ProjectExportUiTest`、`ExportForegroundSessionTest`、`ProjectExportCoordinatorTest`、本轮真实进程冻结脚本 |
| X6 | PASS | 批次/AI 片段运行中不可离开、失去前台不启动下一项、未知子项核对与仅重试允许项；`ProjectExportUiTest`、`AiClipBatchExportDeviceTest`、`ProjectExportCoordinatorTest`、`AiClipExportCoordinatorTest` |
| X7 | PASS（真实杀进程沿用历史证据） | 重建/删除/快速返回/无自动播放/返回路径一致；`TaskCenterNavigationStateTest`、`TaskCenterBackNavigationTest`、`D3TaskFoundationDeviceTest`、`D3CrossPageUiTest`；历史 `AiClipRecoveryDeviceTest` |
| X8 | PASS（人工 TalkBack 见 E3） | 360dp/1.5/2.0 字体、浅深色、长标题、空/错误/离线态、弹窗返回顺序；128+7+12 项设备回归 + `TaskCenterScreenTest` + `D3RecoveryUiTest` 新增用例 |

## 专项 C/D/E/F 结果摘要

- **C 导出生命周期**：本轮 41 项导出/日志/验证器/门禁设备测试通过；真实进程冻结 200s 脚本通过（`Failed(Timeout)`、临时文件清理、WakeLock 释放、不发布、手动重试成功）；四类导出真实产物 19 个 MP4 全量解码 OK。
- **D AI 幂等与计费**：D01–D25 客户端/Mock 可验证项全部 PASS；新增 D14 重复核验超时与 D17 同键不同参数防绕过回归；零真实付费调用；真实供应商计费与生产后端验证 BLOCKED（按范围禁止）。
- **D5 账号隔离**：任务列表、详情、上传状态、结果、附件/文件地址、导出队列、确认弹窗、导航目标、本地快照、项目绑定均验证隔离；未发现短暂泄露。
- **E UI/无障碍**：360dp+2.0 字体、浅/深色、长标题、空/错误/离线、48dp 触控代码审计通过；横屏新页面、真实权限撤销、人工 TalkBack、键盘遮挡 NOT TESTED。
- **F 媒体质量**：本轮 19 个 MP4（合并/分别/原声/纯弹幕/长视频中尾段/非帧对齐/失败重试/AI 片段串行/部分失败重试/唯一命名）`ffprobe`/`ffmpeg` 全量校验通过：H.264、PTS 单调无重复、0 黑段、帧数/时长/分辨率符合预期、无重复发布/半成品。

## #152 状态统计

| 分类 | 数量/说明 |
| --- | --- |
| PASS | X1–X8 共 8 组；设备回归 128 + 7 + 12 项；导出批次 41 项；冻结脚本 1 项；JVM 全量（见 `test-results.md`） |
| FAIL | 0 |
| BLOCKED | 真实付费 ASR/LLM 与真实供应商计费核验（按范围禁止）；后端离线依赖缺失导致跨进程端到端未运行 |
| NOT TESTED | 真实系统权限撤销与恢复、真机分屏失焦、横屏新页面布局、人工 TalkBack 听审、键盘遮挡、真实供应商回放外网链路、真实 OS 杀进程回放重启复跑 |
| OUT OF SCOPE | #153 历史库与长期保留策略、真实生产部署、正式签名发布 |

## 关闭条件核对

1. X1–X8 全部有对应验收证据：满足。
2. 四类导出、前台生命周期、发布临界点、HarmonyOS #129 回归：满足（详见导出文档；部分历史设备证据已明确标注）。
3. 零重复计费/幂等/账号隔离：满足（零真实付费；Mock/Fake 证据边界已明确）。
4. 真实导出媒体质量：满足（19 个本轮 MP4 + 历史强杀 3 个）。
5. UI/无障碍：核心显示矩阵与 Compose 语义通过；人工/横屏子项 NOT TESTED 已记录，建议后续补齐但不阻塞本阶段关闭。

## Review Fix 01 更新（PR #158 独立审核整改）

| 原缺口/问题 | 本轮整改与证据 | 更新状态 |
| --- | --- | --- |
| 后端隔离验证/AI 防重复计费未执行（P2-02） | 独立 Python 3.12 环境（`/tmp/pocket48-d3-04-review-python`）安装锁定依赖；后端完整 pytest **775 passed / 3 skipped / 0 failed**；隔离 API + 临时 SQLite + 隔离 Worker + Fake ASR/LLM 的 AI01–AI20 矩阵 **21 行 PASS**；真实调用 0、付费 0 元。详见 [backend-isolated-verification.md](backend-isolated-verification.md) | 后端隔离与矩阵 **PASS**；真实供应商计费仍 BLOCKED（范围禁止）；物理 Android 客户端↔本地 API 跨进程联调 **NOT TESTED** |
| 390dp 独立夹具、横屏新页面、真实权限撤销、分屏、TalkBack（P2-03） | 新增 390dp×3 字体×浅深色 11 项、844×390 横屏 1 项、真机旋转/重建 1 项、真实 URI `SecurityException`/权限撤销恢复 3 项、Compose 无障碍语义 5 项，共 **21 项设备/Compose 测试通过**；真机分屏主窗入口 dumpsys + 截图；AI 恢复按钮触控高度修复为 ≥48dp。详见 [ui-accessibility-review-fix.md](ui-accessibility-review-fix.md) | 390dp/横屏/权限/Compose 语义 **PASS**；分屏入口已实测，导出中动态切换全组合 **NOT TESTED**（人工步骤已给出）；真实 TalkBack/语音听审 **NOT TESTED**（设备无 TalkBack，未擅自启用） |
| 下载服务启动失败永久卡住（P1-01） | attempt 运行身份 + 启动失败回滚 + 服务回执身份校验；T01–T15 回归；保留有效分片/manifest。详见 [service-start-failure-recovery.md](service-start-failure-recovery.md) | 修复并回归 **PASS** |
| 重新下载与素材绑定违反确认文案（EXTRA-01） | 修复手动保护提前清除、重下路径清除保护、可复用素材静默替换；新增 6 项 JVM 回归 | 修复并回归 **PASS** |

更新后结论：**建议关闭（PASS WITH NOTES）**；X1–X8 与 Review Fix 01 项均有本轮证据；真实付费/真实供应商外网链路按范围 BLOCKED，真实 TalkBack 人工听审与分屏长导出人工组合为 NOT TESTED（提供步骤），无未解决 P0/P1。
