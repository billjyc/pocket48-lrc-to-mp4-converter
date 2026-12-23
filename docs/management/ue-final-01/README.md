# UE-FINAL-01：统一工作台最终验收、历史问题收尾及旧代码清理

- 执行日期：2026-12-23（Asia/Shanghai）
- 基线：`origin/main` @ `f3ab729`（已包含 PR #176、PR #178）
- 分支：`chore/ue-final-01-workspace-acceptance`
- 本轮代码提交：`ec35868`（测试清理）、`ddd3033`（旧代码清理）；文档提交：`d68a3f6`、`609b424`、`bd91df2`
- PR：[#179](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/179)（Draft）；GitHub CI `Unit tests, Lint and Debug APK` PASS（run [51270052131](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/actions/runs/51270052131)，4m54s）
- 关联 Issue：[#100](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/100)、[#108](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/108)、[#171](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/171)、[#5](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/5)、[#177](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/177)
- 范围：验收与证据审计、必要的最小修复、无引用旧代码清理、端到端与跨版本回归、Issue 关闭建议草稿。**未关闭任何 Issue、未合并 PR、未改生产服务器、未调用真实付费 AI。**

## 1. 结论摘要

| 项 | 结论 |
| --- | --- |
| 统一工作台核心功能 | 完整可用：普通弹幕/合成/片段/合并导出、AI 模拟全链路、跨路线素材复用、项目恢复均通过（详见 [feature-audit.md](feature-audit.md)） |
| 阻塞性问题 | 本轮未发现新的 P0/P1 产品缺陷；P3 清理项已处理 |
| 外部阻塞（不阻塞合并本 PR） | 真实付费 AI（无可用账号/费用授权 + 服务端 401 历史）、OPPO PGFM10 真机未连接、API 28 模拟器编解码不可用（环境） |
| #171 建议 | **建议关闭**（原失败项修复、API28/36 复验、脚本严格判定、证据脱敏） |
| #108 建议 | **暂不建议关闭**：真实 AI 服务验收仍 BLOCKED，OPPO 真机未验 |
| #100 建议 | **暂不建议关闭**：依赖 #108 |
| #5 建议 | 保留跟踪：大部分历史缺口已对账，长时性能/人工/外部软件项独立列出 |
| 发布准备 | 本轮验收范围支持继续发布准备；正式 Release 仍受 #116 签名资料/生产配置等既有门禁约束 |
| 合并本 PR | 建议 Review 后合并（仅清理 49 行无引用代码 + 文档，无行为变更） |

## 2. 测试快照（本轮实际执行）

| 环境 | 执行 | 通过 | 失败 | 跳过 | 证据 |
| --- | ---: | ---: | ---: | ---: | --- |
| JVM 单元测试 | 1139（147 类） | 1139 | 0 | 0 | [regression-report.md](regression-report.md) |
| Lint (`lintDebug`) | — | 0 error | 0 | — | [regression-report.md](regression-report.md) |
| API 28 模拟器 `UE10_API28` | 96 | 96 | 0 | 0 | [device-matrix.md](device-matrix.md) |
| API 36 模拟器 `UE10_API36` | 128 | 128 | 0 | 0 | [device-matrix.md](device-matrix.md) |
| API 31 真机 NOH-AN00 | 173 | 173 | 0 | 0 | [device-matrix.md](device-matrix.md) |
| #171 回归脚本自测 | 24 | 24 | 0 | 0 | [evidence/compose-script-selftest.txt](evidence/compose-script-selftest.txt) |

> API 36 首次运行时因 AVD `hw.keyboard=yes` 导致 `EditorImeLayoutTest` 13 项无法弹出系统软键盘而失败（环境配置，非产品缺陷）；按既有验收约定临时设置 `hw.keyboard=no` 后重跑通过，验收完成后已恢复原配置。完整说明见 [device-matrix.md](device-matrix.md) §5。

## 3. 文档索引

| 文档 | 内容 |
| --- | --- |
| [feature-audit.md](feature-audit.md) | #100 Epic 全量功能审计矩阵（B-07） |
| [legacy-code-audit.md](legacy-code-audit.md) | 旧编辑入口与废弃代码清理清单（C-01/C-02/C-03） |
| [issue-171-closure.md](issue-171-closure.md) | #171 最终复核、回归结果与关闭评论草稿（任务 A） |
| [issue-108-closure.md](issue-108-closure.md) | #108 原始验收条件逐项结论与关闭评论草稿 |
| [issue-100-closure.md](issue-100-closure.md) | #100 Epic 完成条件评估与关闭评论草稿 |
| [ordinary-workflow.md](ordinary-workflow.md) | 普通路线端到端验收（任务 D） |
| [ai-workflow.md](ai-workflow.md) | AI 路线模拟与真实服务审计（任务 E） |
| [cross-route-recovery.md](cross-route-recovery.md) | 跨路线素材复用与项目恢复（任务 F） |
| [ui-regression.md](ui-regression.md) | UI/UX 最终回归（任务 G） |
| [device-matrix.md](device-matrix.md) | 设备矩阵与逐批测试记录 |
| [media-probe-report.md](media-probe-report.md) | 主机 ffprobe / ffmpeg 文件探测结果（D-04） |
| [qa-gap-reconciliation.md](qa-gap-reconciliation.md) | #5 历史 QA 证据对账（任务 H） |
| [defect-register.md](defect-register.md) | 本轮缺陷/观察项登记 |
| [regression-report.md](regression-report.md) | 构建、单测、Lint 与脚本自测结果 |
| [acceptance-matrix.md](acceptance-matrix.md) | 最终验收矩阵 |
| [remaining-tasks.md](remaining-tasks.md) | 剩余任务与待决策事项 |
| `evidence/` | 本轮执行日志（已脱敏，仅匿名设备标识） |

## 4. 复现方式

```sh
# 构建与 JVM 检查
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug

# 脚本自测（无需设备）
bash docs/management/ue10-fix-171/scripts/test_compose_regression.sh

# 设备专项稳定性（示例：API 36）
docs/management/ue10-fix-171/scripts/run_compose_regression.sh \
  -s <serial> -r 5 --device-alias DEVICE-API36-01 -o /tmp/stab \
  -t 'com.pockt48.lrc_to_cc_video.ui.editor.UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen' \
  -t 'com.pockt48.lrc_to_cc_video.ui.reviewfix.D3ReviewFix390DpUiTest#galleryReachableAt390DpAllFontScalesAndThemes'
```

模拟器约定（沿用 `docs/management/ue10/evidence/emulator-execution.txt`）：
`UE10_API28` 启动参数 `-port 5556 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048 -cores 4`；
`UE10_API36` 同上并加 `-feature -Vulkan`；两台模拟器区域 `zh-CN`，分辨率 1080×2340 @420dpi。
真机 NOH-AN00（HarmonyOS）无 UI 的编码用例需在 instrumentation 启动后拉起 `MainActivity` 防冻结（详见 `docs/management/ue10/evidence/harness-notes.txt`）。

## 5. 安全与脱敏声明

- 本轮新增文档与日志仅使用匿名设备标识 `DEVICE-API28-01`、`DEVICE-API36-01`、`DEVICE-API31-01`，不包含真实序列号、账号、密码、Token、签名文件。
- 未提交 APK、生成视频、build 目录、私有签名配置；`ffprobe` 仅记录文本结果。
- 历史文档中已存在个别旧设备序列号（见 [defect-register.md](defect-register.md) OBS-02），本轮未改写历史证据，建议后续统一脱敏。
