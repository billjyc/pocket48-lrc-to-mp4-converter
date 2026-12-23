# UE-FINAL-01：统一工作台最终验收、历史问题收尾及旧代码清理

- 执行日期：2026-12-23（Asia/Shanghai）
- 基线：`origin/main` @ `f3ab729`（已包含 PR #176、PR #178）
- 分支：`chore/ue-final-01-workspace-acceptance`
- 本轮代码提交：`ec35868`（测试清理）、`ddd3033`（旧代码清理）；文档提交：`d68a3f6`、`609b424`、`bd91df2`、`3b7f5f9`
- 第二轮整改：日志脱敏与验收文档一致性（以普通新增提交完成，不重写历史；提交与 CI 结果见 PR #179 提交列表与检查页）
- PR：[#179](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/179)（Draft）；GitHub CI `Unit tests, Lint and Debug APK` PASS（第一轮 run [51270052131](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/actions/runs/51270052131) 4m54s、run [51270978555](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/actions/runs/51270978555) 6m29s）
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

| 环境 | 执行次数 | 去重用例数 | 通过 | 失败 | 跳过 | 证据 |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| JVM 单元测试 | 1139（147 类） | 1139 | 1139 | 0 | 0 | [regression-report.md](regression-report.md) |
| Lint (`lintDebug`) | — | — | 0 error | 0 | — | [regression-report.md](regression-report.md) |
| API 28 模拟器 `UE10_API28` | 96 | 86 | 96 | 0 | 0 | [device-matrix.md](device-matrix.md) |
| API 36 模拟器 `UE10_API36` | 128 | 118 | 128 | 0 | 0 | [device-matrix.md](device-matrix.md) |
| API 31 真机 NOH-AN00 | 173 | 140 | 173 | 0 | 0 | [device-matrix.md](device-matrix.md) |
| #171 回归脚本自测 | 24 | 24 | 24 | 0 | 0 | [evidence/compose-script-selftest.txt](evidence/compose-script-selftest.txt) |

> 口径说明：设备侧 **397 为执行次数**（96 + 128 + 173），其中包含 53 次重复执行（API 28 稳定性 10 + API 36 稳定性 10 + API 31 批次 B 与 AI 批次重叠的 33 次）。各设备内去重后合计 344 项（86 + 118 + 140）。同一用例在不同设备上分别计数，现有日志无法精确统计跨设备唯一用例数。API 28/36 稳定性各对 2 个关键方法重复 5 次；API 31 的 `AiPanelWorkflowTest` 与 `ClipsPanelWorkflowTest` 在 UI 批次与 AI 批次各执行一次。
>
> API 36 首次运行时因 AVD `hw.keyboard=yes` 导致 `EditorImeLayoutTest` 13 项无法弹出系统软键盘而失败（环境配置，非产品缺陷；该次 31 项运行不计入上表）；按既有验收约定临时设置 `hw.keyboard=no` 后重跑通过，验收完成后已恢复原配置。完整说明见 [device-matrix.md](device-matrix.md) §5。
>
> 人工端到端流程与自动化/生产管线测试分别记录：本轮实际执行的是自动化 UI/组件测试、真实 Media3 生产管线导出与主机文件探测；完整人工 UI 逐项走查、剪映导入/再导出、相册人工播放未在本轮复跑，沿用既有证据并单独标注（见 [ordinary-workflow.md](ordinary-workflow.md)、[qa-gap-reconciliation.md](qa-gap-reconciliation.md)）。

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
  -s <serial> -r 5 --device-alias DEVICE-API36-01 -o <TEMP_DIR>/stab \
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

### 5.1 第二轮整改脱敏检查结果

- 扫描目录：`docs/management/ue-final-01/`（含 `evidence/` 全部文本日志与 Markdown 文档）。
- 扫描文件数量：17 个 Markdown 文档 + 20 个 `evidence/` 文本日志（共 37 个文件；不含二进制/截图）。
- 发现问题类型：
  1. 3 个构建/Lint 日志包含开发机项目绝对路径（`file://<PROJECT_ROOT>` 原始形式为 macOS 用户目录下的项目绝对路径），共 97 处；
  2. `media-probe-report.md` 含本机 Homebrew 路径 1 处；
  3. `README.md` 复现示例含本机临时目录前缀 1 处。
- 修改文件数量：5 个（`evidence/build-initial.log`、`evidence/build-after-cleanup.log`、`evidence/lint-after-cleanup.log`、`media-probe-report.md`、`README.md`）。
- 替换数量：99 处（97 处项目根目录 → `<PROJECT_ROOT>`；1 处 `<HOMEBREW_PREFIX>/bin`；1 处 `<TEMP_DIR>` 前缀）。
- 脱敏后剩余匹配数量：0（macOS/Linux/Windows 用户目录前缀、真实设备序列号、adb 设备标识、私有 IP、Authorization 真实凭据、Token、手机号等均为 0；仅保留匿名占位符与公开设备型号/API）。
- 人工排除的误报类型：
  - `ai-workflow.md` 中接口契约示例 `Authorization: Bearer <token>`（占位符非真实凭据）；
  - `README.md` 复现命令中的 `<serial>`、`<TEMP_DIR>` 等占位符；
  - 匿名设备标识 `DEVICE-API28-01` / `DEVICE-API31-01` / `DEVICE-API36-01` 与公开设备型号/Android API/分辨率；
  - 文档中的路径说明占位符 `<PROJECT_ROOT>`、`<USER_HOME>`、`<ANDROID_SDK>`、`<GRADLE_USER_HOME>`、`<TEMP_DIR>`、`<JAVA_HOME>`、`<HOMEBREW_PREFIX>`。
- 日志完整性：3 个日志整改前后行数不变（217 / 116 / 46 行）；仅路径前缀替换；Gradle Task、编译警告条数、测试统计、BUILD SUCCESSFUL 与 Lint 结果均保持不变（对整改前后做归一化逐行比对一致）。
- 历史 Git 提交说明：已推送的旧提交中仍保留原始开发机路径；本轮通过普通新增提交脱敏当前版本，不执行 `filter-repo`/`filter-branch`/force push，不重写历史。设备侧真实序列号从未进入 `ue-final-01` 新增证据（历史仓库其他文档的遗留已在 defect-register 记录）。
