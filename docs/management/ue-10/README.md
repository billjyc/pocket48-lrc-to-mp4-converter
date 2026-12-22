# UE-10 统一工作台真机回归与旧编辑入口清理（Issue #108）

- 验收日期：2026-12-23（Asia/Shanghai）
- 验收范围：Epic #100 收尾项 #108；复测 #92/#94/#95/#96/#97/#98/#99 的关联能力
- 基线：Android `main` @ `2417695cba15a8a501f9586b2e2813abe0ab3256`（PR #168 合并）
- 结论：**PASS WITH NOTES（功能与设备回归通过；真实付费 AI 与目标设备矩阵仍 BLOCKED）**
- 本轮**未修改生产代码**；新增内容仅为本文档与 `evidence/`、`screenshots/`

## 1. 基线核对（为什么可以复用既有证据）

| 项 | 结果 |
| --- | --- |
| 上一轮 UE 全量验收基线 | `4b43a86`（PR #158，[ue-final](../release/ue-final/feature-acceptance.md)） |
| 当前 `main` | `2417695`（PR #168） |
| `git diff 4b43a86..HEAD -- app/src/main` | **空**：生产代码零差异 |
| 该区间实际差异 | `.github/workflows`、`app/src/androidTest`（Release05 E2E 测试）、`docs/**` |
| 结论 | #105/#107/UE100-E 的**代码结论**继续有效；本轮补的是**当前构建的真实设备执行证据**与 #108 特有缺口 |

工作区开始时干净（`git status` 无改动），无未提交业务修改被覆盖。

## 2. 证据矩阵

| 验收领域 | 已完成证据（可复用） | 缺失证据 | 本轮动作与结果 |
| --- | --- | --- | --- |
| 普通编辑（纯弹幕） | UE07/UE100-B 8 个真实 MP4 + `ffprobe`/`ffmpeg` | 当前构建设备复跑 | **本轮重跑生产管线**：`Ue07ProjectExportDeviceTest` 7/7，含 `04-pure-danmu-720p30`（1280×720@30、60 帧、无音轨）并断言相册发布 |
| 普通编辑（带原声合成） | `CompositionMediaRegressionTest` 2/2（历史） | 当前构建 30s 全片 | **本轮重跑**：2/2 通过；另有 **真机 UI 手工导出** 30s 原声合成，`ffprobe` 1920×1080@30/900 帧/AAC 29.977s，全量解码 OK |
| AI 创作 | AI-CLOSEOUT、AI-03、Release-05（模拟/隔离后端） | 当前构建设备复跑；真实付费正例 | 设备复跑 `Ue06EndToEnd`/`AiPanelWorkflow` 15/15/`ClipsPanelWorkflow`/`AiClipExport`/`Ai03Closeout` + 两阶段强杀恢复；**真实付费 BLOCKED** |
| 跨路线素材 | #97 `SharedReplayDownloadDeviceTest`、D3-04 真实 HLS | 当前构建下载/复用证据 | 本轮 2/2 + 真实 HLS 13/13 + H10 两阶段；H10 `reused=3, redownloaded=7, httpRequests=8` |
| 旧项目恢复 | #107 `ProjectDraftStore*`、UE100-C 升级探针 | 真实设备历史数据 + 当前构建 | 恢复 48 条历史作品/2 个旧项目数据文件（SHA-256 一致）后新构建正常打开；本地 16/16 |
| 统一导出 | #105 UE07 多片段/分别导出 | 当前构建 UI 全流程 | UI 导出设置（原片剪辑/完整合成、范围、1080p30、保留原声、目录/命名）→ 导出 → 相册核验 |
| 旧入口清理 | UE100-C 已删 `PreviewScreen`/`OutputTool` | 页面可达性与死代码 | 静态扫描 0 个无引用顶层 Composable；14 个 `WorkspacePage` 全部可达；单 Activity 单工作台 |
| 小屏/大字体/深浅色 | D3-04 390dp 矩阵、Ue100e 截图 | 物理小屏 + 2.0 字体 | 真机 360dp + 2.0 字体 + 深色实拍；节点边界校验无裁切 |

## 3. 设备与构建

| 项 | 值 |
| --- | --- |
| 设备 | HUAWEI NOH-AN00（HarmonyOS 4.2.0.196） |
| 系统 | Android 12 / API 31 |
| 屏幕 | 1344×2772，560dpi（约 384dp 宽）；另以 `wm size 1080x2340` + `wm density 480` 模拟 360dp |
| 应用 | `com.pockt48.lrc_to_cc_video.debug`，versionName 1.0 / versionCode 1，minSdk 28 / targetSdk 37 |
| 构建 | `:app:assembleDebug`、`:app:assembleDebugAndroidTest` **BUILD SUCCESSFUL**（2m26s） |
| 安装 | 旧包与新包签名不一致（上一包为 RELEASE-06 临时测试签名），先卸载再安装；历史数据已先行导出并在安装后回放 |
| 时间 / 电源 | 关闭省电模式、`svc power stayon usb`、加入 doze 白名单（见 harness 说明） |

> 设备矩阵：本轮仅有 NOH-AN00（API 31）。OPPO PGFM10（API 36）、iQOO Neo 10、API 28 与 API 36 模拟器**未连接/不可用**，记为 **BLOCKED**，未以其它设备结果替代。

本轮设备用例执行：**95 项通过 + 2 项按设计跳过（assumption），0 项产品失败**；另有 3 次由测试编排导致的假失败，已在正确模式下复跑通过（见 §10.2）。逐批记录见 [device-test-execution.txt](evidence/device-test-execution.txt)。

## 4. 普通编辑路线（真机）

### 4.1 无登录导入与统一工作台

真机操作：首页「开始创作」→「导入本地视频」→ 选择 `release02_drift_30s.mp4`（30s、640×360、AAC）→ 自动进入统一工作台。

核验到的界面元素（`uiautomator` 层级）：

- 预览画布「弹幕视频输出区域」、播放 `00:00 / 00:30`、「保留原声」、「全屏预览」
- 「项目时间轴」、参数面板高度可拖动
- 五个面板：`样式 / 视频 / 画面 / 剪辑 / AI`
- 顶部：项目名、输出规格「1080p」、`开始合成导出 / 导出`
- 样式面板：预设 / 字体 / 颜色 / 滚动 四个子页；配色预设、字号、字体
- 画面面板：分辨率（960×540 / 720p / 1080p）、画面比例（8:3、16:9、9:16、3:4、4:3、1:1）、自定义宽高

**全程未登录**，普通编辑与导出不受影响（与 AI 面板「登录后使用 AI 分析」提示一致）。

### 4.2 真实 UI 导出（完整合成 + 保留原声）

导出设置页实际字段：`导出内容`（原片剪辑 / 完整合成）、`导出范围`（全片，1 段 00:30，1 个 MP4）、`输出规格 1920×1080 · 30 FPS`、`声音：保留原声`、`输出目录：直播弹幕`、`文件名称：自动命名`、前台提示「导出时请保持幕刻在前台，切换应用或锁屏会中断导出」。

执行导出后页面显示「已保存到相册 / 音轨 · 保留原声 / 保存位置 · Movies/直播弹幕」。

相册实际文件：`幕刻_20261223_004915_010_0d3ce19b.mp4`（492,667 B）

`ffprobe`：`h264 1920x1080 @ 30/1，nb_frames=900，30.000s`；`aac 29.977s`；`ffmpeg -xerror` 全量解码 `exit=0`；SHA-256 `552190c007ec5874146030035c6e020ade78f4bd0dd891ce4c41b275c4a83104`。详见 [media-verification.txt](evidence/media-verification.txt)。

作品页（深色）：已完成作品 1 项，显示 `00:00:30.000 · 1920×1080 · 493 KB`。

### 4.3 生产管线导出矩阵（设备测试，真实文件）

`Ue07ProjectExportDeviceTest` 7/7 通过，产物从设备拉取后逐项 `ffprobe` + `ffmpeg -xerror` 全量解码：

| 产物 | 规格 | 帧数/时长 | 音频 | 解码 |
| --- | --- | --- | --- | --- |
| 01 多片段合并 | 1280×720@30 | 285 帧 / 9.500s | AAC | OK |
| 02 分别导出 1 / 2 | 1280×720@30 | 各 45 帧 / 1.500s | AAC | OK |
| 03 原片（1080p） | 1920×1080@30 | 60 帧 / 2.000s | AAC | OK |
| 04 纯弹幕 | 1280×720@30 | 60 帧 / 2.000s | **无音轨** | OK |
| 05 长视频中尾段合并 | 1280×720@30 | 120 帧 / 4.000s | AAC | OK |
| 06 非帧对齐合并 | 1280×720@30 | 91 帧 / 3.033s | AAC | OK |
| 08 失败后重试 | 1280×720@30 | 180 帧 / 6.000s | AAC | OK |
| 07 取消清理 | 不发布半成品，临时文件清理 | — | — | — |

`CompositionMediaRegressionTest`：非零起点（5s→8s）与 **30s 全片 + 原声** 均通过，音视频轨时长收敛在容差内。

## 5. AI 创作路线（模拟数据 + 真实导出；真实服务 BLOCKED）

| 验证点 | 证据 | 结果 |
| --- | --- | --- |
| 入口与未登录门禁 | 真机 AI 面板：「登录后使用 AI 分析 / AI 分析需要登录并确认授权；普通编辑和导出无需登录」+「登录并使用 AI」 | PASS |
| 面板状态与授权/进度/失败/结果 | `AiPanelWorkflowTest` 15/15 | PASS |
| 高光→片段审核/调整/重排/重开 | `ClipsPanelWorkflowTest`、`Ue06EndToEndFlowTest` | PASS |
| 单片段真实切片导出 | `AiClipExportDeviceTest` 1/1（真实导出链路） | PASS |
| 批量导出（2 片段、真实 Media3/相册发布） | `Ai03CloseoutDeviceTest` 1/1（夹具高光，非云端结果） | PASS |
| 进程强杀恢复（3 片段，仅重试未完成项） | `AiClipRecoveryDeviceTest` 两阶段：阶段 1 真实 `Process.killProcess`，阶段 2 新进程恢复 | PASS |
| 账号隔离/迟到回调 | `TaskCenterNavigationDeviceTest`、`D3AiRecoveryUiTest` | PASS |
| 真实 ASR/LLM/OSS 与计费 | 未授权（`REAL_PAID_TEST_AUTHORIZED=false`） | **BLOCKED** |

说明：本条路线的高光候选、任务状态与网络响应均为夹具/脚本化，**不得表述为真实 AI 服务验收**；上游结论见 [ai-acceptance.md](../release/ue-final/ai-acceptance.md)。

## 6. 跨路线素材共享（#97 复测）

- `SharedReplayDownloadDeviceTest` 1/1：普通编辑与 AI 两个入口**并发提交同一来源只启动 1 个下载任务**、完整链路只登记 1 份素材、完成后另一入口复用（0 新任务/0 重复登记）、素材失效后才允许重下（仍只登记 1 份）。
- `ReplayAssetReuseTest` 1/1：最新可读素材复用；删除后失效。
- 真实 HLS 端到端 13/13 + H10 两阶段（真实 `am force-stop`）：`reused=3, redownloaded=7, httpRequests=8`，未见整段重下。
- 14 个 HLS 产物（含 H10 进程死亡恢复、H11 取消后重提、H14 用下载素材实际导出 1280×480@30/150 帧/5.013s）主机全量解码通过，见 [realhls-verification.txt](evidence/realhls-verification.txt)。
- 未验证：真实账号切换下的跨账号素材隔离（无真实登录态），沿用 #97 组件级与隔离后端证据。

## 7. 旧项目兼容与恢复（#107 最终复核）

1. 升级前先从设备导出私有 DataStore：`files/datastore/workspace_preferences.preferences_pb`（14,691 B，SHA-256 `7588db2b…6057108`），其中含 **48 条作品目录** 与 2 个旧「直播回放」项目。
2. 因签名变化必须卸载重装；安装当前构建后把同一数据文件回放到新包（SHA-256 一致），冷启动。
3. 结果：
   - 首页「最近项目」正常显示 2 个旧项目；
   - 作品页显示 **48 项**，文件已失效的记录进入「文件失效」分组并提示「文件已移除或失效的记录单独列出，不会自动删除」——**无静默丢失、无自动删除**；
   - 打开旧「直播回放」链接项目时给出「无法连接到链接，请检查网络后重试」，停留首页，**不崩溃、不覆盖原项目**。
4. 本地回归：`ProjectDraftStoreRecoveryTest` 6/6、`ProjectDraftStoreTest` 2/2、`ProjectDraftStoreFrameRateTest` 5/5、`AppPreferencesLegacyFrameRateTest` 3/3。

边界说明：本轮是「同版本号、不同签名」的数据回放，**不等于 OS 级覆盖安装升级**；OS 级升级探针证据沿用 [UE100-C](../ue100-c/README.md)（旧/新 APK 同签名，`firstInstallTime` 保持、数据与任务记录保持）。

## 8. 小屏与交互

| 项 | 结果 | 证据 |
| --- | --- | --- |
| 390dp × 字体 1.0/1.5/2.0 × 深浅色 | PASS | `D3ReviewFix390DpUiTest` 11/11 |
| 844×390 横屏 | PASS | `D3LandscapeFixturesReviewTest` 1/1 |
| 真机旋转/重建/返回 | PASS | `D3OrientationDeviceTest` 1/1 |
| 360dp + 2.0 字体（真机覆盖） | PASS（截图 + 节点边界：`滚动` 文本 `[918,1280][1032,1355]` 未越界） | `screenshots/04-small-360dp-font20.png` |
| 深色主题 | PASS（截图；设置页主题模式 跟随系统/浅色/深色） | `screenshots/02-workspace-dark.png`、`03-settings-dark.png` |
| 软键盘遮挡 | PASS：点击直播链接输入框后 `mInputShown=true`，「进入编辑器」「导入本地视频」仍位于键盘上方 | `screenshots/05-ime-sheet.png` |
| 返回键 | 工作台 → 首页 → 退出应用（两级） | 真机操作记录 |
| 五个面板可达 | PASS | `UnifiedWorkspaceTest`（含 360dp/2.0 与 844×390） |
| 权限拒绝/重新授权、后台切换、导出期页面状态 | 复用 D3-04（受控真实异常注入） | [ui-accessibility-review-fix.md](../d3-04/ui-accessibility-review-fix.md) |

本轮**未做**：真实 TalkBack 听审、系统权限弹窗点击、导出过程中分屏/锁屏组合人工走查（沿用 D3-04 的 NOT TESTED 标注）。

## 9. 旧编辑入口清理核查

静态与运行期核查结论（详见 [old-entry-analysis.txt](evidence/old-entry-analysis.txt)）：

- **单 Activity**：Manifest 只有 `.MainActivity`；导航由 `EditorScreen` 内 `WorkspacePage` 状态机驱动，无 Navigation-Compose 遗留路由。
- **单工作台**：`WorkspacePage.Style` 承载统一工作台（五面板 + 时间轴 + 导出），`WorkspacePage.Preview` 是通栏全屏预览，`Render` 是导出进度页，均从统一入口进入。
- **入口收敛**：底部只有 `创作 / 作品 / 设置` 三个入口（`WorkspaceNavigation`，≥600dp 自动切换 NavigationRail）；首页只有「开始创作」「分析任务」「最近项目」「我的模板」「帮助」。
- **14 个 `WorkspacePage` 全部被跳转引用**（无不可达页面）。
- **死代码扫描**：315 个生产 Kotlin 文件中，**0 个** public/internal 顶层函数仅在本文件内被引用；仅同文件引用的类型为 Hilt 模块（`AiModule`/`ReplayModule`/…）、`CommentsApplication`（Manifest）与测试内存实现，非 UI 页面。
- UE100-C 已删除的 `PreviewScreen`、`OutputTool` 在当前代码中无残留（仅存在 AI 的 `AiPreviewScreen`，仍在用）。

**结论**：当前 main 不存在重复旧编辑器入口或无调用页面，无需在本轮删除代码。

## 10. 本轮发现

### 10.1 产品缺陷

**无**。本轮未发现需要修改生产代码的缺陷。

### 10.2 测试编排问题（非产品缺陷，已复跑通过）

首轮混跑出现 3 个失败，定位为运行方式问题，而非产品回归：

| 失败 | 原因 | 复跑方式 | 结果 |
| --- | --- | --- | --- |
| `AiClipExportDeviceTest` / `Ai03CloseoutDeviceTest`「导出需要保持幕刻在前台」或队列不进入终态 | 同一批中先跑了 Compose 测试，测试 Activity 占据前台，`ExportForegroundSession` 判定宿主未 resumed；强制拉起 MainActivity 后又会等待「进度界面可见」 | 单独批次、**不拉起** MainActivity | 1/1、1/1 通过 |
| `AiPanelWorkflowTest` 某条「TestTag 未显示」 | 为规避 HarmonyOS 冻结而强拉 MainActivity，抢走 Compose 测试 Activity 焦点，断言落到非前台窗口 | 单独批次、**不拉起** MainActivity | 15/15 通过 |
| `CompositionMediaRegressionTest` 30s 用例卡住（首轮） | 无前台 Activity 时 HarmonyOS `PG_ash` 冻结进程（`FREEZE pkg=…`，CPU 0%），Media3 编码停滞 | 关闭省电 + doze 白名单 + 拉起 MainActivity | 9.2s 通过 |

约定：**无 UI 的编码/导出测试**需前台 Activity 防冻结；**Compose 测试**禁止抢占前台；**依赖导出前台门禁的用例**不要人为 attach 宿主。详见 [harness-notes.txt](evidence/harness-notes.txt)。

## 11. 未验证 / BLOCKED 清单（不得视为 PASS）

| 项 | 状态 | 说明 |
| --- | --- | --- |
| OPPO PGFM10（Android 16 / API 36） | **BLOCKED** | 设备未连接；不以其历史结果替代当前构建 |
| iQOO Neo 10 | **BLOCKED** | 设备未连接（项目主要参考设备） |
| Android API 28（minSdk） | **NOT TESTED** | 无设备 |
| API 36 模拟器 | **BLOCKED** | 本机无 API 36 镜像 |
| 真实付费 AI（多高光正例、计费流水） | **BLOCKED** | 未获授权，不产生真实调用 |
| 真实账号切换下的素材/任务隔离 | **NOT TESTED** | 无真实登录态；组件级/隔离后端证据可用 |
| 剪映实际导入、相册人工播放 | **NOT TESTED（本轮）** | 历史人工证据存在；本轮以 `ffprobe`/`ffmpeg` 全量解码替代 |
| 60/120/180 分钟长视频 | **NOT TESTED** | 沿用 RELEASE-02 历史范围 |
| TalkBack 人工听审、系统权限弹窗 | **NOT TESTED** | 沿用 D3-04 标注 |
| 操作次数统计（#108 提到的点击次数） | **PARTIAL** | 仅记录关键路径步骤，未做全流程计数 |

## 12. 验收判定

- **#108 功能与设备回归：PASS WITH NOTES**。普通编辑（无登录）、带原声合成、统一导出、AI 模拟链路与切片导出、跨路线单次下载复用、旧项目数据兼容、小屏/大字体/深浅色/键盘/返回均在本轮当前构建真机通过。
- **发布门禁仍不因此转 READY**：设备矩阵（OPPO/iQOO/API28/API36）与真实付费 AI 仍 BLOCKED，正式签名与生产运维门禁见 [FINAL-GO-NO-GO](../final-release/FINAL-GO-NO-GO.md)。
- 建议：#108 在所有者补齐设备与授权后关闭；如需先关闭功能项，可在 Issue 中引用本报告并保留设备矩阵缺口说明。

## 13. 证据索引

- [device-test-execution.txt](evidence/device-test-execution.txt)：各批次类名、用例数、结果
- [media-verification.txt](evidence/media-verification.txt)：设备导出与 UI 导出的 `ffprobe`/`ffmpeg` 结果、SHA-256
- [realhls-verification.txt](evidence/realhls-verification.txt)：真实 HLS 14 个产物校验与 H10 统计
- [legacy-data-compat.txt](evidence/legacy-data-compat.txt)：历史数据备份/回放与处理结果
- [old-entry-analysis.txt](evidence/old-entry-analysis.txt)：入口与死代码静态分析
- [harness-notes.txt](evidence/harness-notes.txt)：HarmonyOS 冻结与前台门禁的运行方式
- `screenshots/`：真机界面截图（深色工作台、设置、360dp/2.0 字体、键盘、作品页）
