# Issue #5 剩余项跟进（2026-12-23）

- 基线：`main` @ `a5ac126`
- 分支：`fix/issue-5-followup`
- 关联：Issue #5（历史回归与发布证据缺口）

## 本轮已处理

### 1. OBS-05：AI 面板定位高光列表未反映审核调整后的范围（P3，已修复）

- 现象：编辑器 AI 面板“定位高光”列表显示 AI 原始推荐范围，与结果页/审核页/加入片段使用的有效范围不一致。
- 修复：
  - `AiPanelState.kt` 新增 `resolveAiPanelLocateHighlights`：基于审核记录计算有效范围；有效编辑值覆盖展示/定位，非法编辑回退原推荐（与 `AiHighlightReviewRules.effectiveRange` 一致）；
  - `AiPanel.kt` / `AiPanelWorkflow.kt` 透传审核记录，定位列表显示且定位到有效范围，原推荐范围仍保留在结果对象中用于审计；
  - `AiPanelStateTest` 新增 `locateHighlightsUseReviewedEffectiveRangeAndFlagInvalidEdits`。

### 2. README 状态过时修正

- 更新 `README.md` §验证记录：
  - 增加 UE-FINAL-02（PR #180/#181）真实 AI 全链路与最终回归记录；
  - 修正“#116 正式 Release 签名资料仍缺失…BLOCKED”的过时表述为 release-116 已完成的本地正式签名 APK/AAB、指纹校验与 API35 模拟器安装/同签名覆盖升级/6s 导出验收（#116 已关闭）；Release 默认仍关闭真实 AI 网络。

### 3. 多设备当前基线覆盖尝试（环境阻塞）

尝试启动本机 AVD `UE10_API36` 复跑当前主线多设备回归，模拟器初始化因宿主虚拟化被拒绝失败：
`HVF error: HV_DENIED` / `failed to initialize HVF: Invalid argument`（exit 137）。属于本机运行环境限制，未产生产品测试结果；未修改 AVD/系统配置，未将其计为通过。

## 验证结果

| 项 | 结果 |
| --- | --- |
| JVM 单测 | **1145 / 1145 PASS**（148 类；含新增定位范围测试） |
| Lint | 0 error（156 warning + 1 hint） |
| 构建 | `assembleDebug`、`assembleDebugAndroidTest` BUILD SUCCESSFUL |
| API31 真机核心 UI 回归 | **62 / 62 PASS**（`AiPanelWorkflowTest`、`UnifiedWorkspaceTest`、`EditorImeLayoutTest`、`ClipsPanelWorkflowTest`、`TaskCenterScreenTest`） |
| 证据 | [evidence/api31-core-ui.txt](evidence/api31-core-ui.txt) |

## 仍保留 / 需外部条件

- 60/120/180 分钟长回放当前基线真机编码（未执行；需专用长素材与设备时间）。
- 真实 ENOSPC/低存储、LMK、系统权限撤销人工注入（需专用测试环境）。
- 剪映大文件导入/预览/再导出、系统相册人工播放（人工步骤）。
- 正式签名真实设备安装/覆盖升级、远端受保护正式构建、Release 完整媒体矩阵、16KB 设备与 AAB/bundletool 链路（需正式签名环境/设备/授权）。
- 当前主线 OPPO/iQOO/API28/API36 设备矩阵（本机 HVF 受限无法启动 AVD，无其他真机连接）。
- 生产运维真实核验（SSH/DB/日志/env、OSS RAM 最短权限、真实告警送达、备份恢复/蓝绿演练、责任人/渠道决策）与生产 BSS/账本实际扣费核对（需所有者提供/执行）。
- 真实 UNKNOWN 生产注入（授权单任务，不适合主动故障注入；由自动化覆盖）。
