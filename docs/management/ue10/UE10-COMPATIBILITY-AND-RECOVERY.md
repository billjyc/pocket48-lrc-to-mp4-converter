# UE10 兼容性与恢复（#108 第七阶段 / 第五阶段）

## 1. 旧编辑入口清理分析（不删页面，先验证）

### 1.1 五项核查

| 核查项 | 方法与结果 |
| --- | --- |
| 新工作台是否覆盖旧入口能力 | 覆盖。`WorkspacePage.Style` = 统一工作台（预览/时间轴/样式/视频/画面/剪辑/AI/导出设置）；`Preview` 仅通栏全屏预览；`Render` 为导出进度页。旧独立「样式页 + 输出工具」能力已并入工作台 |
| 是否仍有历史导航依赖 | 有且已适配：`EditorScreen` 用 `taskDetailReturn` / `taskCenterReturn`（`rememberSaveable`）保留「任务详情 → 返回来源」语义；`ExportResultScreen` 按 `ResultOrigin.TaskDetail` 决定返回文案；`EditorViewModel.pendingOpenTarget` 保留打开请求 |
| 是否仍有外部 Intent / Deep Link 依赖 | **无**。Manifest 仅 `MAIN/LAUNCHER`，无 `android:scheme`、无 `VIEW/SEND` 过滤、无 `shortcuts.xml`、无 FileProvider；应用只有出向 Intent（分享/播放已导出 MP4）。因此无需保留深链兼容层 |
| 是否存在旧项目打开路径 | 存在且统一：最近项目、作品库、任务结果、AI 回填均走 `OpenTarget(projectId/requestId)` → `openTarget()` → 统一工作台；无 ID 的历史项目由 `ProjectDraftStore` 按「同名不同源」规则迁移（`ProjectDraftStoreRecoveryTest` 覆盖） |
| 是否有尚未迁移的设置/功能 | 无。设置页 = 外观 / 创作偏好 / 输出与存储 / AI 服务 / 支持与关于；全局帧率入口已按 UX-03-04 移除（项目级输出规格是唯一入口），`export_frame_rate` 仅作为迁移来源读取 |

### 1.2 清理前置条件判定

| 条件 | 判定 |
| --- | --- |
| 新工作台能力已覆盖 | 满足 |
| 所有内部调用已迁移 | 满足（`WorkspacePage` 14 个值全部有跳转来源；0 个无引用顶层 Composable） |
| 历史项目仍可正常打开 | 满足（真实 48 条作品 + 2 个旧项目数据回放；本地 16/16） |
| 深链及导航兼容已验证 | 满足（无外部深链；内部返回语义有测试与真机走查） |
| 对应测试通过 | 满足（`UnifiedWorkspaceTest` 7/7、`ProjectDraftStore*` 16/16、`D3OrientationDeviceTest` 等） |

### 1.3 本轮处置

**不删除任何页面**。理由：

1. `Preview`（全屏预览）、`Render`（导出进度）、`TemplateEditor`（模板编辑）、`TaskCenter/TaskDetail/TaskResult`（任务闭环）仍被真实入口使用，属有效页面。
2. UE100-C 已删除的 `PreviewScreen`、`OutputTool` 在当前代码中无残留；不存在可删的「旧编辑器」重复入口。
3. 无外部深链，无需兼容层；内部返回语义依赖 `pendingOpenTarget` 与返回来源状态，属**保留的兼容层**，本轮不动。

详细静态分析与引用计数：[evidence/old-entry-analysis.txt](evidence/old-entry-analysis.txt)。

## 2. 旧项目兼容

| 场景 | 结果 |
| --- | --- |
| 升级前历史数据（48 条作品目录 + 2 个「直播回放」项目 + 样式/默认值） | 回放到当前构建后 SHA-256 一致，应用冷启动正常 |
| 首页最近项目 | 2 个旧项目正常显示 |
| 作品库 | 48 项全部保留；失效媒体进入「文件失效」分组，提示「不会自动删除」 |
| 打开旧链接项目 | 明确错误「无法连接到链接，请检查网络后重试」，不崩溃、不覆盖 |
| 旧项目编辑与再次保存 | 通过（`ProjectDraftStoreTest`、`ProjectDraftStoreRecoveryTest`） |
| 旧时间轴/旧任务记录 | 通过（任务中心与草稿恢复用例） |
| 损坏/高版本数据 | 隔离处理，其它项目仍可打开（`m2CorruptAndHigherVersionAreIsolatedWhileOtherProjectsStayOpenable`） |
| iQOO Neo 10 真机旧数据（不同签名旧包） | PASS：备份旧 `workspace_preferences.preferences_pb`（1797 B，SHA-256 `09c89b0c…`）→ 卸载旧临时签名包 → 全新安装当前构建 → `run-as` 恢复 → 冷启动首页显示旧最近项目「SNH48-闫娜 · 12-20 · 16:9」；旧项目进入统一工作台正常 |
| iQOO Neo 10 存储/草稿用例 | PASS：16/16（`ProjectDraftStore*`、`AppPreferencesLegacyFrameRateTest`） |

数据与哈希明细：[evidence/legacy-data-compat.txt](evidence/legacy-data-compat.txt)、
iQOO 明细 [evidence/vivo-execution.txt](evidence/vivo-execution.txt) 第二节。

> 边界：本轮真机为「同版本号、不同签名」的数据备份/恢复回放（上一包为 RELEASE-06 临时签名，无法覆盖安装），
> **不等于 OS 级升级**；OS 级升级探针见 `docs/management/ue100-c/README.md`。
> 同证书覆盖安装已在 `docs/management/release-116/README.md` 的 API 35 ARM64 模拟器上验证
> （`firstInstallTime` 保持），真机同签名升级仍待正式签名真机验证。

## 3. 异常恢复

| 场景 | 结果 | 证据 |
| --- | --- | --- |
| 回放下载进程被杀（真实 `am force-stop`） | PASS：`reused=3 / redownloaded=7 / httpRequests=8`，未整段重下 | H10 两阶段 |
| 下载取消后重提 | PASS：`h11_cancel_resubmit.mp4` 校验通过 | 真实 HLS |
| AI 片段导出进程被杀 | PASS：阶段 2 新进程恢复，仅重试未完成片段 | `AiClipRecoveryDeviceTest` 两阶段 |
| 导出取消/失败清理 | PASS：不发布半成品，清理临时文件 | `Ue07ProjectExportDeviceTest` 07 项 |
| 草稿迁移中断 | PASS：分阶段幂等重放 | `m2InterruptedMigrationReplaysEachStageIdempotently` |
| 导出前台中断门禁 | 产品行为：切后台/锁屏中断并提示，恢复后可重试 | 真机导出提示 |
| vivo 真机 instrumentation 前台约定 | 非产品缺陷：vivo 拦截后台启动 Activity，需先拉起 MainActivity；导出类用例单进程连跑可能停滞，拆分后 107 项全部通过 | [evidence/vivo-execution.txt](evidence/vivo-execution.txt)、Issue #173 |

## 4. 未验证

- 真实账号切换下的跨账号素材/任务隔离（无真实登录态）
- 升级过程中断电/存储写满等系统级故障注入
- 真机同签名旧 APK 覆盖安装（同证书升级已在 API 35 模拟器由 #116 验证；真机不同签名旧包仅做备份恢复）
