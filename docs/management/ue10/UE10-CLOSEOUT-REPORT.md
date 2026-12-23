# UE10 收尾报告（#108）

- 日期：2026-12-23
- 基线：`main` @ `2417695`；集中验收 PR #169、iQOO 验收与 vivo Skill PR #174 已合并；#172/#173 修复见 PR #175（不自动合并、不发布）
- 验收轮未修改生产代码；#172（片段对话框 IME 适配）与 #173（vivo fast_freezer 测试运行工具）已在 PR #175 修复

## 1. 证据矩阵

| 验收领域 | 已完成证据 | 缺失证据 | 本轮动作 |
| --- | --- | --- | --- |
| 普通编辑 | UE07/UE100-B 历史 8 个 MP4 | 当前构建设备复跑 | 补测：Ue07 7/7 + 真机 UI 走查 + 真机导出 |
| AI 创作 | AI-CLOSEOUT / AI-03 / RELEASE-05 | 当前构建设备复跑；真实付费 | 补测模拟链路；真实服务记 BLOCKED |
| 跨路线素材 | #97 组件 + D3-04 真实 HLS | 当前构建下载/复用 | 补测：复用 2/2、真实 HLS 13/13 + H10 |
| 旧项目恢复 | #107 / UE100-C 探针 | 真实设备历史数据 | 补测：48 条作品 + 2 旧项目数据回放 |
| 统一导出 | #105 设备矩阵 | 真机 UI 全流程 | 补测：UI 导出 + 相册核验 + ffprobe |
| 旧入口清理 | UE100-C 已删旧页 | 可达性/死代码/深链 | 核查：0 死代码、14 页全可达、无深链 |
| 小屏/交互 | D3-04 390dp 矩阵 | 物理小屏、2.0 字体 | 补测：360dp + 2.0 字体 + 深色 + 键盘；iQOO Neo 10 物理 360dp 复测，发现片段对话框 IME 遮挡（#172） |
| vivo/iQOO 真机 | UE07/D3-04/API 36 模拟器预检 | iQOO Neo 10 真机安装与全套复跑 | 新增 `muke-vivo-install-automation` + `tools/vivo-install-automation.sh`；iQOO Neo 10 完成 107 项 + 21 个真实媒体产物验收 |

## 2. 结果摘要

- 设备：NOH-AN00 / Android 12 / API 31（真机）；**iQOO Neo 10 / Android 17 / API 37（真机，vivo V2463A，Funtouch 17.0，360dp 物理小屏）**；API 36（Android 16）模拟器与 API 28（Android 9）模拟器
- 设备用例：NOH-AN00 **95 通过 + 2 按设计跳过 + 0 产品失败**；**iQOO Neo 10 107 通过 + 2 夹具失败（#171）+ 0 产品失败**；API 36 模拟器 **107 通过 + 2 夹具失败**；API 28 模拟器 **70 通过 + 1 夹具失败 + 编解码 BLOCKED**
- 真实媒体：真机 44 个（NOH-AN00 UI 导出 1 + 生产管线 8 + HLS 14；iQOO Ue07 8 + 真实 HLS 13）+ API 36 模拟器生产管线 8 个，全部 `ffprobe`/全量解码通过
- 构建：`assembleDebug` + `assembleDebugAndroidTest` 成功；PR #169 CI `Unit tests, Lint and Debug APK` pass
- 新增 vivo/iQOO 安装自动化：`tools/vivo-install-automation.sh` + Skill `muke-vivo-install-automation`，已在 iQOO 实测（自动点击「继续安装」安装 debug/androidTest APK）
- 设备细节见 [evidence/emulator-execution.txt](evidence/emulator-execution.txt)、[evidence/vivo-execution.txt](evidence/vivo-execution.txt) 与 [UE10-DEVICE-ACCEPTANCE.md](UE10-DEVICE-ACCEPTANCE.md) §5

## 3. 新发现缺陷与 Issue

未发现产品功能阻断缺陷。本轮登记 3 个 Issue：

- [#172](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/172)（**P2，UX**）：小屏 360dp 打开输入法时，统一工作台「新建/编辑片段」`AlertDialog` 底部「取消 / 保存片段」被 IME 遮挡（1.0 字体部分覆盖，2.0 字体内容与按钮均遮挡）；收起键盘后仍可操作，不阻断流程。**已修复**：改为全屏 `Dialog` + `WindowInsets.safeDrawing` + 可滚动内容区，iQOO 360dp 1.0/2.0 字体真机复验通过，并新增 2.0 字体用例（`ClipsPanelWorkflowTest` 18/18）。
- [#171](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/171)（**P3，测试夹具**）：统一工作台/作品库 Compose 夹具在 API 28、API 36 模拟器与 iQOO 真机上存在滚动与可见性假设问题（`performScrollTo` 空边界 / LazyColumn 条目未组合）。产品功能经手动与探针复核正常，本轮未改测试。
- [#173](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/173)（**P3，测试执行环境**）：vivo/iQOO 真机单次 instrumentation 连续执行导出/下载用例可能中途停滞，按类/按方法拆分重跑全部通过；无应用崩溃栈或失败断言。**已定位并修复**：根因为 vivo `fast_freezer` 冻结无可见 Activity 的 headless instrumentation 进程（`am_app_frozen ... from fast_freezer`，线程 `do_freezer_trap`）；新增 `tools/vivo-device-test.sh` 按方法隔离独立进程运行，Ue07 7/7、RealHls 13/13 复验通过。

首轮混跑的 3 次失败均为测试编排问题（HarmonyOS 无前台冻结、导出前台门禁、Compose 测试焦点被抢），已按正确模式复跑通过，记录于 [evidence/harness-notes.txt](evidence/harness-notes.txt)，不计缺陷。vivo 需先拉起 MainActivity 保持前台（写入 [evidence/vivo-execution.txt](evidence/vivo-execution.txt)）。

## 4. 阻塞项

| 阻塞 | 影响 | 解除条件 |
| --- | --- | --- |
| OPPO PGFM10 真机未连接 | 目标设备矩阵仍缺 OPPO 真机（API 31 真机、API 37 iQOO 真机与 API 36 模拟器已覆盖） | 提供 OPPO 真机 |
| API 28 模拟器编解码不可用（codec2 初始化失败） | API 28 上导出/解码类用例 BLOCKED（UI/存储/复用/AI-UI 已通过） | 真机 API 28 或可用编解码器镜像 |
| 真实付费 AI 登录被服务端拒绝（401） | 真实 ASR/LLM/OSS 与计费未验 | 提供可登录账号/服务地址与费用授权 |
| 上一版 APK 为临时签名 | 真机无法 OS 级覆盖安装验证（同证书升级已在 API 35 模拟器由 #116 验证；iQOO 旧包数据经备份恢复验证） | 正式签名真机升级验收 |
| 真实账号切换无登录态 | 跨账号隔离仅有组件级证据 | 提供测试账号 |
| 剪映导入/相册人工播放未复跑 | 依赖人工 | 人工验收 |

## 5. #108 完成标准逐条判定

| 条件 | 判定 |
| --- | --- |
| 普通编辑路线通过 | ✅ |
| 带原声合成通过 | ✅ |
| AI 路线真实服务验收通过，或明确列出阻塞与授权条件 | ⚠️ 未通过：已获口头授权但服务器 401 拒绝登录，已列 BLOCKED 与授权条件 |
| 跨路线素材共享通过 | ✅ |
| 旧项目恢复通过 | ✅ |
| 关键异常恢复通过 | ✅ |
| 目标设备验收通过 | ⚠️ 部分：API 31 真机 + API 37 iQOO 真机 + API 36 模拟器通过；仅 OPPO 真机 BLOCKED，API 28 模拟器仅非媒体路径通过 |
| MP4 真实媒体证据完整 | ✅（44 个真机产物 + 8 个 API 36 产物，均主机解码校验） |
| 旧编辑入口迁移及兼容性确认 | ✅（不删页面，兼容层保留） |
| GitHub CI 通过 | ✅（PR #169；PR #174 见检查页） |
| 不存在未处理 P0/P1 | ✅（0 产品功能阻断缺陷；P2 #172 已修复，P3 #171 夹具未改测试、#173 已由运行工具解决） |

**结论：仍不建议关闭 #108。** iQOO Neo 10（Android 17 / API 37）真机已通过 107 项自动化用例与 21 个真实媒体产物校验，API 31 真机与 API 36 模拟器已 GREEN，API 28 非媒体路径通过，设备覆盖显著补强；但 OPPO 真机与真实付费 AI 仍未满足，属发布级阻塞；需在设备与可用账号补齐后复核，再决定关闭。真实服务验收应单独标记 BLOCKED，且**阻止 Issue 关闭**。

## 6. 交付物

- 本目录 4 份文档 + `evidence/`（含 `vivo-execution.txt`）+ `screenshots/`（含 iQOO 360dp 截图 11–16）
- PR [#169](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/169)（已合并）；PR [#174](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/174)（vivo Skill + iQOO 验收证据，已合并）；PR [#175](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/175)（#172/#173 修复，不自动合并）
- 修复工具：[tools/vivo-device-test.sh](../../../tools/vivo-device-test.sh)（vivo/iQOO 按方法隔离运行仪器化用例）
- vivo 安装自动化：Skill `muke-vivo-install-automation`（`.trae/skills/` 与 `docs/ai-skills/skills/` 同步）+ `tools/vivo-install-automation.sh`
- Issue [#108 验收留痕](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/108#issuecomment-7959722249)；新 Issue #171 / #172 / #173
- #100 Epic：保持 OPEN（存在其他依赖与上述阻塞）

## 7. 后续建议

1. 接入 OPPO PGFM10 真机，复跑 `D3ReviewFix390DpUiTest`、`UnifiedWorkspaceTest`、UI 导出与相册核验（可复用 `tools/oppo-install-bypass.sh`；iQOO 与 API 36 结果可作预检基线，AVD `UE10_API36` 启动需加 `-feature -Vulkan`）。
2. 授权真实 AI 后补：真实 ASR/LLM 正例、计费流水、网络中断重试、账号切换隔离。
3. 正式签名真机升级验收（#116 已在 API 35 模拟器验证同证书覆盖安装）。
4. 后续修复 #171 Compose 夹具滚动/可见性假设（P3）；vivo 真机导出/下载类用例统一使用 `tools/vivo-device-test.sh` 按方法隔离运行，UI 用例可按类运行前短暂拉起 MainActivity；#172 片段对话框 IME 适配与 #173 fast_freezer 规避已在修复 PR 完成。
5. 设备就绪后复用本目录脚本化命令，仅补差异化场景。
