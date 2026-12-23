# UE10 真机验收（#108）

- 日期：2026-12-23
- 基线：`main` @ `2417695`（与上一轮验收基线 `4b43a86` 相比 `app/src/main` 零差异）
- 结论：普通编辑 / 合成导出 / 跨路线素材 / 旧项目 / 异常恢复 **通过**；目标设备仅 OPPO PGFM10 与真实付费 AI **BLOCKED**（iQOO Neo 10 真机已验收）

## 1. 环境

| 项 | 值 |
| --- | --- |
| 设备 | HUAWEI NOH-AN00（HarmonyOS 4.2.0.196） |
| 系统 | Android 12 / API 31 |
| 屏幕 | 1344×2772 @560dpi（约 384dp）；另用 `wm size 1080x2340` + `wm density 480` 模拟 360dp |
| 应用 | `com.pockt48.lrc_to_cc_video.debug`，1.0 / versionCode 1，minSdk 28，targetSdk 37 |
| 构建 | `:app:assembleDebug` + `:app:assembleDebugAndroidTest` BUILD SUCCESSFUL |
| 测试方式 | instrumentation（95 项通过 + 2 项按设计跳过）+ 真机 UI 手工走查 |

运行约定（HarmonyOS 冻结 / 导出前台门禁）见 [evidence/harness-notes.txt](evidence/harness-notes.txt)。

## 2. 普通编辑路线

全程**未登录**，普通编辑与导出不受影响。

| 检查 | 结果 | 证据 |
| --- | --- | --- |
| 导入本地视频并进入统一工作台 | PASS：`release02_drift_30s.mp4`（640×360/30s/AAC） | [02-workspace-light.png](screenshots/02-workspace-light.png) |
| 五面板（样式/视频/画面/剪辑/AI） | PASS：`UnifiedWorkspaceTest` 7/7（含 360dp/2.0 字体与 844×390） | [03-workspace-dark.png](screenshots/03-workspace-dark.png) |
| 弹幕样式（预设/字体/颜色/滚动，昵称/正文/字号） | PASS：面板可控且实时预览 | 同上 |
| 背景、画面比例、分辨率 | PASS：8:3/16:9/9:16/3:4/4:3/1:1 与 960×540/720p/1080p | [02-workspace-light.png](screenshots/02-workspace-light.png) |
| 导出门禁与设置 | PASS：原片剪辑/完整合成、范围、1080p30、保留原声、输出目录/命名、前台提示 | [07-export-progress.png](screenshots/07-export-progress.png) |
| 无登录纯弹幕导出 | PASS（生产管线）：`04-pure-danmu-720p30` 1280×720@30、60 帧、**无音轨**、已发布相册 | [UE10-REAL-MEDIA-EVIDENCE.md](UE10-REAL-MEDIA-EVIDENCE.md) |
| 带原声合成（UI 全流程） | PASS：相册文件 1920×1080@30、900 帧、30.000s、AAC 29.977s，全量解码 OK | [08-export-result.png](screenshots/08-export-result.png) |
| 30s 全片 + 原声（生产管线） | PASS：`CompositionMediaRegressionTest` 2/2（含非零起点 5s→8s） | [evidence/media-verification.txt](evidence/media-verification.txt) |
| 多片段合并/分别导出/1080p 原片/长视频中尾段/非帧对齐/失败重试/取消清理 | PASS：`Ue07ProjectExportDeviceTest` 7/7，8 个真实 MP4 全部校验 | 同上 |
| 作品库落账 | PASS：作品页显示新导出（00:00:30.000 · 1920×1080 · 493 KB） | [09-works-dark.png](screenshots/09-works-dark.png) |

## 3. AI 创作路线

**真实服务与模拟服务严格区分**：本轮 AI 数据来自夹具/脚本化响应，导出链路为真实 Media3 + 相册发布；真实 ASR/LLM/OSS 与计费**未调用**。

| 检查 | 类型 | 结果 |
| --- | --- | --- |
| 入口与登录授权门禁 | 真实 UI | PASS：AI 面板提示「登录后使用 AI 分析 / 授权确认；普通编辑和导出无需登录」[10-ai-panel-logged-out.png](screenshots/10-ai-panel-logged-out.png) |
| 面板状态（未登录/未授权/不可用/无音轨/同步中/失败/就绪） | 模拟状态 | PASS：`AiPanelWorkflowTest` 15/15 |
| 上传与分析进度、后台运行、前台恢复 | 模拟后端/夹具 | PASS：`Ue06EndToEndFlowTest` 1/1 |
| 高光推荐与片段审核/起止调整/排序/重开 | 夹具高光 | PASS：`ClipsPanelWorkflowTest` |
| 单片段真实切片导出 | 夹具 + 真实导出 | PASS：`AiClipExportDeviceTest` 1/1 |
| 批量导出多片段 | 夹具 + 真实导出 | PASS：`Ai03CloseoutDeviceTest` 1/1（9.5s） |
| 进程被杀后恢复（仅重试未完成片段） | 真实强杀 | PASS：两阶段（阶段 1 `Process.killProcess`） |
| 任务中心/账号隔离/迟到回调 | 真实 UI + 组件 | PASS：`TaskCenterNavigationDeviceTest`、`D3AiRecoveryUiTest` |
| 真实 ASR/LLM/OSS、真实计费、真实网络中断 | 真实服务 | **BLOCKED（未授权）** |

## 4. 小屏 / 大字体 / 主题

| 项 | 结果 | 证据 |
| --- | --- | --- |
| 390dp × 字体 1.0/1.5/2.0 × 深浅色 | PASS：`D3ReviewFix390DpUiTest` 11/11 | — |
| 844×390 横屏 | PASS：`D3LandscapeFixturesReviewTest` 1/1 | — |
| 真机旋转/重建/返回 | PASS：`D3OrientationDeviceTest` 1/1 | — |
| 360dp + 2.0 字体（真机覆盖） | PASS：文字节点 `滚动` 边界 `[918,1280][1032,1355]`，未越界 | [05-small-360dp-font20.png](screenshots/05-small-360dp-font20.png) |
| 物理 360dp 小屏（iQOO Neo 10，1080×2376@480dpi） | PASS：首页 / 工作台 / 深色 / 2.0 字体布局完整；2.0 字体下预览时间码尾部与音量图标轻微重叠 | [11-iqoo-home-360dp.png](screenshots/11-iqoo-home-360dp.png)、[12-iqoo-workspace-dark-360dp.png](screenshots/12-iqoo-workspace-dark-360dp.png)、[13-iqoo-workspace-dark-font20-360dp.png](screenshots/13-iqoo-workspace-dark-font20-360dp.png) |
| 深色主题 | PASS | [03-workspace-dark.png](screenshots/03-workspace-dark.png)、[04-settings-theme-dark.png](screenshots/04-settings-theme-dark.png)、iQOO 见上 |
| 软键盘遮挡 | 新建项目弹层 PASS（`mInputShown=true`，主操作仍在键盘上方）；**新建/编辑片段对话框 PASS（#172 已修复）**：全屏 `Dialog` + `WindowInsets.safeDrawing`，IME 弹出时对话框收缩到键盘上方、内容区滚动、底部按钮固定可见（360dp 下 1.0/2.0 字体 iQOO 真机复验；修复前见 15/16，修复后见 17/18） | [06-ime-sheet.png](screenshots/06-ime-sheet.png)、[14-iqoo-ime-newproject-360dp.png](screenshots/14-iqoo-ime-newproject-360dp.png)、[15-iqoo-clip-dialog-ime-font10.png](screenshots/15-iqoo-clip-dialog-ime-font10.png)、[16-iqoo-clip-dialog-ime-font20.png](screenshots/16-iqoo-clip-dialog-ime-font20.png)、[17-iqoo-clip-ime-fixed-font10.png](screenshots/17-iqoo-clip-ime-fixed-font10.png)、[18-iqoo-clip-ime-fixed-font20.png](screenshots/18-iqoo-clip-ime-fixed-font20.png) |
| 返回键 | 工作台 → 首页 → 退出应用（两级） | 真机操作记录 |
| 权限拒绝/重新授权、导出期页面状态 | 复用 D3-04 受控异常注入 | `docs/management/d3-04/` |

## 5. 设备矩阵

| 设备/版本 | 状态 | 说明 |
| --- | --- | --- |
| NOH-AN00 / API 31（真机） | PASS | 主体验收设备 |
| **API 36 模拟器（Android 16）** | **PASS（编解码、导出、HLS、AI 导出全绿）** | UE10_API36；107 项通过，2 项测试夹具问题（见下） |
| **API 28 模拟器（Android 9）** | **部分通过 + 编解码 BLOCKED** | UE10_API28；UI/存储/复用/AI-UI 70 项通过；镜像 codec2 不可用，导出类无法执行 |
| **iQOO Neo 10 / API 37（真机，vivo）** | **PASS** | V2463A / Android 17 / Funtouch 17.0 / 360dp 物理小屏；107 项通过，2 项 #171 夹具问题 |
| OPPO PGFM10（真机） | **BLOCKED**（未连接） | 仍缺 OPPO 真机 |

### 5.1 API 36 模拟器（UE10_API36，sdk_gphone64_arm64，1080×2340@420dpi）

启动参数：`-no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048 -cores 4 -feature -Vulkan`；区域 zh-CN。

| 批次 | 结果 |
| --- | --- |
| 存储/旧项目 | 16/16 |
| 素材复用 | 2/2 |
| AI 工作台 UI（模拟数据） | 33/33 |
| 媒体回归 + 产物校验 | 12/12 |
| Ue07 导出矩阵 | 7/7；8 个真实 MP4 拉取主机校验全部解码通过 |
| 真实 HLS 端到端 | 13/13 |
| AI 切片导出 + 任务中心 | 6/6 |
| 统一工作台/适配 UI | 18/20（2 项为测试夹具滚动/可见性假设，产品手动复核正常） |

注：首次启用 Vulkan 跑 Ue07 时模拟器进程异常退出（exit 134），关闭 Vulkan 后稳定。

### 5.2 API 28 模拟器（UE10_API28，Android SDK built for arm64，1080×2340@420dpi）

镜像 `system-images;android-28;default;arm64-v8a`；区域 zh-CN。

| 批次 | 结果 |
| --- | --- |
| 存储/旧项目 | 16/16 |
| 素材复用 | 2/2 |
| AI 工作台 UI（模拟数据） | 33/33 |
| 统一工作台/适配 UI | 19/20（1 项为测试夹具 scroll 空边界问题，手动复核正常） |
| 导出/媒体 | **BLOCKED**：`c2.android.avc.encoder/decoder` 初始化失败（`Failed to find matching codec … error 0x80000000`），应用 fail-closed 报「设备无法编码」 |

区域说明：en-US 下 `android.R.string.cancel` 为 "Cancel"，会使 `redownloadConfirmDialogAt390DpAllFontsThemes` 失败；切 zh-CN 后通过（测试的区域假设，非产品缺陷）。

完整记录：[evidence/emulator-execution.txt](evidence/emulator-execution.txt)。测试夹具问题见 GitHub Issue（P3）。

### 5.3 iQOO Neo 10 真机（V2463A，Android 17 / API 37，Funtouch OS 17.0，1080×2376@480dpi = 360dp）

安装与运行：
- vivo 安装拦截页（`PackageInterceptActivity`，文案「安全守护提示您 / 外部来源应用 / 继续安装」）由新增脚本
  [tools/vivo-install-automation.sh](../../../tools/vivo-install-automation.sh) 自动点击「继续安装」，
  debug 与 androidTest APK 均 `Success`；配套 Skill 为 `muke-vivo-install-automation`。
- 设备原有旧测试包为不同签名（8f01299a）→ `INSTALL_FAILED_UPDATE_INCOMPATIBLE`；先用 `run-as` 备份
  DataStore（1797 B，SHA-256 `09c89b0c…`），卸载后全新安装并恢复，冷启动后首页显示旧最近项目。
- vivo 拦截后台启动 Activity：需先 `am start -W MainActivity` 并等待 2s，再执行 `am instrument`；
  运行脚本为 `/tmp/ue10/run_vivo.sh`（窗口前台约定写入 evidence）。

| 批次 | 结果 |
| --- | --- |
| 存储/旧项目 | 16/16 |
| 素材复用 | 2/2 |
| AI 工作台 UI（模拟数据） | 33/33 |
| 媒体回归 + 产物校验 | 12/12（2 + 1 + 9） |
| Ue07 导出矩阵 | 7/7（逐方法运行）；8 个真实 MP4 拉取主机校验全部解码通过 |
| 真实 HLS 端到端 | 13/13（批次 11 项 + h08/h13/h14/h07 逐方法）；13 个输出主机校验 0 失败 |
| AI 切片导出 + 任务中心 | 6/6 |
| 统一工作台/适配 UI | 18/20（2 项为 #171 夹具问题，与 API 36 模拟器一致） |

现象与缺陷：
- **#173 已定位并修复**（P3）：根因是 vivo `fast_freezer` 冻结无可见 Activity 的后台 instrumentation 进程
  （`am_app_frozen ... from fast_freezer`，全部线程 `do_freezer_trap`）；新增
  [tools/vivo-device-test.sh](../../../tools/vivo-device-test.sh) 按方法隔离独立进程运行，
  复验 `Ue07ProjectExportDeviceTest` 7/7、`RealHlsMediaDeviceTest` 13/13 均通过。
- **#172 已修复**（P2）：360dp 下「新建/编辑片段」对话框改为全屏 `Dialog` + `safeDrawing` inset，
  IME 弹出时内容区滚动、操作按钮固定可见；`ClipsPanelWorkflowTest` 18/18（含新增 2.0 字体用例）与
  iQOO 真机 1.0/2.0 字体复验通过。
- 旧夹具问题 #171 在 iQOO 复现（line 347 / line 230），产品经手动复核正常。

完整记录：[evidence/vivo-execution.txt](evidence/vivo-execution.txt)。

## 6. 用例统计

真机 NOH-AN00：Ue07 7/7、Composition/PureDanmu/Workspace/Verifier 19/19、AI 片段导出 1/1、AI03 1/1、AI 面板 15/15、
AI 恢复与任务中心 4/4（+2 跳过）、旧项目 16/16、素材复用 2/2、适配 13/13、真实 HLS 13/13、
H10 与 AI 强杀两阶段 2/2 + 2/2。逐批命令与结果见 [evidence/device-test-execution.txt](evidence/device-test-execution.txt)。

模拟器：API 36 通过 107 / 夹具失败 2；API 28 通过 70 / 夹具失败 1 / 编解码 BLOCKED。见 [evidence/emulator-execution.txt](evidence/emulator-execution.txt)。

真机 iQOO Neo 10：通过 107 / 夹具失败 2（#171）/ 0 产品失败；8 个 Ue07 MP4 与 13 个真实 HLS 输出主机校验通过。见 [evidence/vivo-execution.txt](evidence/vivo-execution.txt)。
