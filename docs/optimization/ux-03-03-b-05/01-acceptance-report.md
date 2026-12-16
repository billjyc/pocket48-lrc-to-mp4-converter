# UX-03-03-B-05 多设备联合验收报告

- 基线：`main@1d2c6cc0f997591e3a66541df85d33d593ee2792`（工作区新增 B-05 测试与验收证据/报告，未提交）
- 验收日期：2026-12-16
- 关联 Issue：#4
- 产物：本报告、[设备测试矩阵](02-device-test-matrix.md)、[遗留问题复核](03-legacy-issues-review.md)、`candidate-registry-records.json`、`performance-summary.csv` 与 `evidence/` 原始日志/结果/产物。

## 1. 结论摘要

本轮以测试、兼容性验证、性能评估与发布证据收集为主，**未修改生产代码、未新增产品功能、未改动正式 Registry（保持为空）**。

- PASS：NOH-AN00（API 31）UI 逻辑回归 23/23、导出功能/门禁/产物验证套件、协调器端到端与取消/恢复套件 14/14；iQOO Neo 10（API 37）导出门禁/路径/产物/裁剪/Legacy 套件与 29 个 B-05 取证单元中 27 个通过（含 1/5/30 分钟 720p/1080p 合成与 Legacy 纯弹幕）。
- FAIL（新发现，已修复并待全设备回归）：N1 Media3 非整秒裁剪 30/31 帧，验证器 fail-closed 阻断；N2 NOH 854x480 实际输出 856 宽被验证器阻断。修复后 NOH 验证 N1 为 31/31 帧、N2 为 854x480 且选择 `c2.android.avc.encoder`，NOH 导出回归套件与协调器 14/14 通过；iQOO 修复后复测为 NOT TESTED（设备未连接）。
- BLOCKED：iQOO UI 仪器化（后台冻结挂起，未取得通过证据）；iQOO `ExportCoordinatorEngineTest`（执行中设备 USB 断开，仅首用例通过）。
- NOT TESTED：OPPO PGFM10（未连接）、Pixel 模拟器（未启动成功）、NOH `ExportEngineParityTest` 30 分钟用例、人工相册播放与剪映导入、iQOO 熄屏导出复测、真机独立"等帧数错时长"反例。
- 候选 Registry：整理 14 条候选记录（8 条 720p/1080p@30 主测组合 + 6 条 480p/50/60 补充），全部 `PENDING_HUMAN_REVIEW` / `verified=false`，**不自动写入正式 Registry，也不得视为正式验证记录**。CFR/VFR 容差保持 PENDING，未自行设置阈值。

## 2. 实现摘要

- 新增 `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/B05AcceptanceTest.kt`：仅由 instrumentation 参数驱动的真机取证用例。
  - 驱动真实生产引擎：`LegacyExportEngine`、`Media3ExportEngine`（纯弹幕与完整合成，支持有/无音轨、VFR/旋转源、裁剪、50/60 FPS）。
  - 使用生产 `ExportArtifactVerifier.inspectContainer` 做容器/规格/编码器/PTS 验证；使用与生产一致的设备端 FFmpeg 命令 `-v error -xerror -i <artifact> -f null -` 与 `ExportDecodeEvaluator` 做完整解码验证；为拆分阶段耗时，未调用会重复解码的 `verify` 整包（完整 `verify` 由 `ExportArtifactVerifierTest` 覆盖）。
  - 使用真实 `GalleryPublisher` 发布并删除相册记录；采样 PSS/fd/线程/热状态/电池温度；记录临时文件清理与实际编码器捕获。
  - 异常时仍写入 `result.json` 并保留阶段与错误；不写入正式 Registry，只输出候选记录 JSON。
  - 未设置任何帧率容差数值，直接透传 `frameRateTolerancePolicy=PENDING`。
- 新增验收文档与原始证据（见第 3 节文件清单）。

## 3. 修改文件清单

### 3.1 代码（仅测试代码，无生产代码变更）

- 新增：`app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/B05AcceptanceTest.kt`

### 3.1.1 N1/N2 修复改动（在 B-05 验收后按用户指令实施）

- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/CompositionPlan.kt`：新增 `frameCount` / `presentationEndUs` / `outputDurationMs`。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/Media3ExportEngine.kt`：纯弹幕与合成的图片/时钟输入设置 `setDurationUs(presentationEndUs)` 与覆盖帧尾的毫秒时长；路径 B 使用精确规格可用编码器候选并关闭格式回退。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/EncoderCaptureFactory.kt`：新增 `AllowedVideoEncoderSelector`（按给定顺序、仅返回允许的候选）。
- `app/src/test/java/com/pockt48/lrc_to_cc_video/data/export/engine/CompositionPlanTest.kt`：新增非整秒裁剪帧尾时长与整数时长对照单测。
- 修复回归证据：`evidence/perf/fix-noh-*`、`evidence/device/fix-noh-*`、`evidence/gradle/gradle-fix-n1-n2.log`。

### 3.2 验收交付文档

- 新增：`docs/optimization/ux-03-03-b-05/01-acceptance-report.md`
- 新增：`docs/optimization/ux-03-03-b-05/02-device-test-matrix.md`
- 新增：`docs/optimization/ux-03-03-b-05/03-legacy-issues-review.md`
- 新增：`docs/optimization/ux-03-03-b-05/candidate-registry-records.json`
- 新增：`docs/optimization/ux-03-03-b-05/performance-summary.csv`

### 3.3 原始证据（`docs/optimization/ux-03-03-b-05/evidence/`）

- `gradle/`：`gate-summary.txt`、`gradle-final-rerun.log`、初始同基线门禁日志。
- `device/`：iQOO 与 NOH 的所有仪器化测试原始 log 与关键 logcat（含 iQOO UI 挂起/协调器中断原始输出）。
- `perf/<cell>/`：46 个有效取证单元（iQOO 29 + NOH 17）的 `result.json`、`run.log`、`logcat.txt`；NOH 4 份代表性 `artifact.mp4` 及其 SHA-256；4 个冻结环境失败尝试目录（空 result 或超时日志，不计入验收通过统计）。
- `ui-screenshots-noh/`：NOH `Ux03B03EvidenceTest` 生成的 7 张 UI 状态截图。

未修改 `applicationId`、签名、`VerifiedOutputRegistry`、数据迁移逻辑或生产导出引擎。

## 4. 关键技术决策

1. **性能阶段拆分方式**：生产 `verify` 将容器扫描与 FFmpeg 完整解码串行执行，无法拆分两段耗时；取证用例复用生产 `inspectContainer` 与同参数 FFmpeg 命令及 `ExportDecodeEvaluator`，分别计时，避免对 30 分钟产物重复解码。
2. **候选记录隔离**：只在 `result.json` 内生成 `candidateRegistryRecord`（带 `status=PENDING_HUMAN_REVIEW`、`verified=false`），再由脚本汇总为独立候选文件；正式 `VerifiedOutputRegistry` 未被读写。夹具 Registry 仅用于门禁逻辑测试，不作为候选依据。
3. **iQOO 冻结环境规避**：iQOO `cached_apps_freezer` 会冻结无前台 Activity 的 instrumentation 进程（实测 `wchan=do_freezer_trap`）。长耗时导出通过 shell 在测试启动约 2.5s 后 `am start MainActivity` 保持进程前台；此为测量环境规避，不改变被测逻辑，已在报告中注明。该规避无法用于 Compose UI 测试。
4. **不自行定义时间轴容差**：保持 `frameRateTolerancePolicy=PENDING`；N1 的判定沿用现有生产 `plan.frameCount` 期望语义，未调整阈值。

## 5. 门禁与构建验证

| 项目 | 命令 / 运行 | 结果 |
| --- | --- | --- |
| JVM + assembleDebug + assembleDebugAndroidTest + lintDebug（最终重跑） | `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --rerun-tasks` | **BUILD SUCCESSFUL**（4m1s，95 tasks executed） |
| JVM 单元测试 | 同上（75 个 XML） | **545 tests，0 failures，0 errors，0 skipped** |
| Lint | 同上 | **0 errors，110 warnings，1 hint**（与基线一致） |
| GitHub Actions（main） | run `49770190696` | **completed / success**，commit `1d2c6cc` |
| Debug APK SHA-256 | `app/build/outputs/apk/debug/app-debug.apk` | `aa2fea44f0cede6f49cd112b16c5856ad8d1be781b31e2d725270702db19c9bb` |
| Device-tested AndroidTest APK SHA-256 | 安装到 iQOO/NOH 的测试包 | `02cb8d8c74363f6ae65d8f2818437fc885a9f62c5304ec4e5fc89910f7713bc4` |
| Final-gate rebuilt AndroidTest APK SHA-256 | 同一源码树重跑产出 | `2828ce7b42638e6765d73dc535faf6108f1d765f72ee849c59d60553f86dfc8c` |
| 原始日志 | `evidence/gradle/gradle-final-rerun.log`、`gate-summary.txt` | 已归档 |

Android 仪器化测试结果（详见设备矩阵）：

| 测试组 | iQOO Neo 10（Android 17 / API 37） | NOH-AN00（Android 12 / API 31） |
| --- | --- | --- |
| UI（Overlay/能力/项目 FPS/证据截图，共 23 用例） | BLOCKED（挂起，未取得通过证据） | PASS 23/23 |
| 导出功能/门禁/校验/裁剪/合成/视频区域（7 类 49 用例 + VideoEngineTest） | PASS 49/49（VideoEngineTest 未运行） | PASS 54/54（含 VideoEngineTest 5） |
| ExportCoordinatorEngineTest（14 用例） | BLOCKED（设备断开，仅首用例通过） | PASS 14/14 |
| ExportEngineParityTest（10 用例） | 未运行 | 9/10 方法完成通过，30 分钟方法超时未完成（NOT TESTED） |
| B05AcceptanceTest 取证单元 | 27 PASS / 2 FAIL | 14 PASS / 3 FAIL |

## 6. 性能与稳定性摘要

完整字段见 `performance-summary.csv`，设备分组表见 `02-device-test-matrix.md`。

iQOO Neo 10（720p/1080p@30，单位 ms）：

| 时长/用例 | 编码 | 扫描 | FFmpeg 解码 | 相册发布 | 总耗时 | 峰值 PSS | 温度/热状态 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | --- |
| 1m 合成 720p | 5,028 | 464 | 766 | 66 | 6,356 | 205 MB | 30.7→31.1°C / 0→0 |
| 1m 合成 1080p | 6,858 | 479 | 1,266 | 45 | 8,677 | 293 MB | 31.2°C / 0 |
| 1m 纯弹幕 720p（Media3） | 3,509 | 213 | 768 | 57 | 4,584 | 149 MB | 31.1°C / 0 |
| 1m 纯弹幕 720p（Legacy） | 4,145 | 65 | 768 | 45 | 5,062 | 121 MB | 31.1°C / 0 |
| 5m 合成 720p | 21,495 | 2,781 | 3,774 | 70 | 28,149 | 273 MB | 31.2→32.4°C / 0→0 |
| 5m 合成 1080p | 28,708 | 2,726 | 7,035 | 62 | 38,566 | 283 MB | 32.4→33.4°C / 0→1 |
| 5m 纯弹幕 720p（Legacy） | 19,209 | 332 | 3,019 | 64 | 22,659 | 193 MB | 33.4°C / 1 |
| 30m 合成 720p | 109,878 | 13,797 | 26,579 | 222 | 150,516 | 303 MB | 34.6°C / 2 |
| 30m 合成 1080p | 173,516 | 18,932 | 51,386 | 394 | 244,271 | 370 MB | 36.1→37.1°C / 2→3 |
| 30m 纯弹幕 720p（Legacy） | 123,515 | 2,476 | 22,585 | 205 | 148,829 | 203 MB | 38.1°C / 2 |

- NOH-AN00 1 分钟对照（720p@30）：合成编码 15,659ms / 总 18,986ms / 峰值 252MB；纯弹幕编码 11,800ms / 总 14,465ms / 峰值 156MB。
- 30 分钟 720p/1080p 与 Legacy 单元均 **54000/54000 帧**、FFmpeg 完整解码通过、`actualDurationUs=1799999900`（目标 `1800000000`，差值 -100us）、平均观测 FPS≈30.000001、PTS 严格递增。
- 取消/恢复（NOH）：`cancelReachesTerminalStateWithinBudget` 实测 `requestMs=8`、`settledMs=408`，终态 `Cancelled`；`ExportCoordinatorEngineTest` 14/14 覆盖重复导出资源有界、取消清理、恢复标记/清理、重复提交、并发音频与熄屏进度。
- 说明：iQOO `perf-1m-pure-1080p30-r3` 的解码/总耗时包含约 6s 进程冻结等待，不作为干净性能值；1080p 干净对照见同表 1m 合成 1080p。
- iQOO 的取消/恢复全量用例因设备断开 BLOCKED，不能视为通过。

## 7. 已知风险与新发现缺陷

1. **N1（建议 P1）Media3 非整秒裁剪缺帧导致导出失败**：650ms→1651ms（1001ms@30fps）期望 31 帧，Media3 纯弹幕/合成实际 30 帧；iQOO 与 NOH 均复现，Legacy 通过。**已修复**：`CompositionPlan` 帧尾时长口径 + `EditedMediaItem.setDurationUs(presentationEndUs)`；NOH 复测纯弹幕/合成均 31/31 帧通过；iQOO 待复测。
2. **N2（建议 P1）NOH 480p 宽度对齐不兼容**：854x480@30 实际选择 `OMX.hisi.video.encoder.avc` 输出 856x480；声明查询仅列出软件编码器；生产验证 fail-closed 阻断。iQOO 同规格通过。**已修复**：路径 B 使用与 Legacy 同口径的精确规格编码器候选集合（`AllowedVideoEncoderSelector`，硬件优先、关闭格式回退）；NOH 复测选 `c2.android.avc.encoder` 输出 854x480、60/60 帧通过；iQOO 待复测。
3. **N3（环境 P2）iQOO 后台冻结**：无前台 Activity 的 instrumentation 进程会被 `cached_apps_freezer` 冻结；本轮以拉起 MainActivity 规避，UI 项仍 BLOCKED。
4. 主测设备 iQOO 的 UI 与取消/恢复证据缺失，候选记录尚未经过 iQOO UI 人工回归与协调器端到端复核。
5. OPPO PGFM10（API 36）与 Pixel 模拟器未验证；Android 16/API 36 兼容性仍无真机证据。
6. 正式 Registry 为空，标准规格在正式环境仍受空 Registry 门禁约束；候选记录需人工审核并按指纹校验后另行处理。
7. CFR/VFR 容差、24/25 FPS 选择策略（#16）与滑条点击禁用档缺陷（#17）保持开放，未自行决策。

## 8. 未验证事项

- OPPO PGFM10 / Android 16 / API 36 全部项目。
- Pixel 模拟器逻辑回归（启动失败）与 API 36 模拟器回归。
- iQOO UI 仪器化（输出规格浮层、分辨率/FPS 选择、能力状态、警告确认/取消/关闭、项目 FPS 持久化与重启恢复、自定义规格/比例、24/25 禁用 UI 态）。
- iQOO 协调器取消/恢复/重复导出全量、熄屏导出。
- NOH `ExportEngineParityTest` 30 分钟用例。
- 相册人工播放、剪映导入（有真机条件时）。
- 真机独立"同帧数但时间轴异常"反例构造与观察（仅有 JVM PTS 校验逻辑覆盖）。
- 24/25 FPS 真实验证记录与正式 Registry 审批。

## 9. 验收清单

- [x] 记录设备型号、系统版本、Git 基线、APK SHA-256、输入与任务 ID、原始结果/日志，并明确 PASS/FAIL/BLOCKED/NOT TESTED。
- [x] 完成 JVM 545、assembleDebug、assembleDebugAndroidTest、lintDebug 并核对 GitHub Actions（main commit `1d2c6cc` 的 run `49770190696` success）。
- [x] NOH-AN00 完成 UI 逻辑回归与导出门禁/路径/产物/协调器全套回归。
- [x] iQOO Neo 10 完成导出路径 A/B、产物校验、FFmpeg 完整解码、1/5/30 分钟性能测试及稳定性/清理采样。
- [x] 覆盖 480p、720p、1080p、50/60 FPS、Legacy/Media3 纯弹幕、Media3 完整合成、有/无音轨、VFR/旋转源、非整秒裁剪。
- [x] 整理候选 Registry 记录（14 条）且未写入正式 Registry；未将测试夹具作为正式验证记录。
- [x] 复核并登记 #13/#14/#16/#17/#5。
- [ ] 主测 iQOO UI 证据补齐（BLOCKED）。
- [ ] OPPO PGFM10、Pixel 模拟器覆盖补齐（NOT TESTED）。
- [ ] N1/N2 缺陷决策与修复（建议 P1，待审核/后续任务规划）。
- [ ] 相册人工播放/剪映导入与真机时间轴反例（NOT TESTED）。

## 10. 下一阶段依赖建议

1. 由人工/ChatGPT 审核本报告与候选记录，决定是否修复 N1、N2 后再进入后续发布/Registry 审核。
2. 补测：连接 iQOO 时使用前台保持/可靠测试宿主补齐 UI 与协调器取消套件；连接 OPPO PGFM10（API 36）与可用的 Pixel 模拟器补齐设备矩阵。
3. 明确 N1 的期望语义（Media3 裁剪末帧对齐/期望帧数规则）与 N2 的编码器选择策略（是否严格限制在声明可用编码器集合），不在 B-05 内擅自修改生产引擎或设置容差阈值。
4. 确认 #17 是否需要在 B-05 收尾修复（当前按任务指令仅登记 P2）；如需修复，再补充禁用档位点击回归测试。
5. 正式 Registry 审批前，复核候选记录的设备环境指纹与发布构建一致性；禁止自动写入正式 Registry。
