# UX-03-03-B-05 遗留问题复核

复核时间：2026-12-16  
基线：`1d2c6cc0f997591e3a66541df85d33d593ee2792`  
原则：按 B-05 任务要求，测试、证据与兼容性验证为主；P2/P3 非阻塞问题登记结果，不反复中断主线；发现 P0/P1 缺陷记录并集中处理建议。

## 1. P2 遗留问题登记

| Issue | 状态 | 复核结果 | B-05 处理 | 建议 |
| --- | --- | --- | --- | --- |
| #13 `[P2] Bootstrap 预备及归档 IO 异常缺少统一记录保障` | OPEN | 涉及 `app/src/debug/.../bootstrap/BootstrapRunner.kt` 调试 Bootstrap 路径；本轮未改动。B-05 取证用例使用自己的 `B05AcceptanceTest`，在 `try/catch/finally` 中写入 `result.json` 并记录阶段与异常，但未统一 Bootstrap 归档行为。 | 登记，不修改（P2，非阻塞；不影响正式导出链路）。 | 后续统一 Bootstrap 归档 IO 异常记录；或将取证用例结果写入并入同一规范。 |
| #14 `[P2] Bootstrap 临时目录清理检查未按任务隔离` | OPEN | 仍为 Bootstrap 调试工具的临时目录清理风险；本轮 B-05 每个单元独立使用 `cache/comments-<taskId>.mp4`，执行后显式删除并校验不存在（所有通过单元 `cleanup.deleted=true`），测试相册行也删除。 | 登记，不修改 Bootstrap（P2，非阻塞）。 | 后续按任务隔离 Bootstrap 临时目录并断言清理。 |
| #16 `[P2] 24/25 FPS 已验证候选档未来不能从其他 FPS 直接选择` | OPEN | 当前 24/25 FPS 禁用策略仍生效：`ExportPolicyResolverTest.fpsGateBlocksUnmatched24And25AcrossQueryStatesAndSpecCategories`、`OutputSpecPresentationTest.frameRateGateDisables24And25UnlessCurrentSpecIsVerifiedAndAllowed` 通过；NOH 真机 `OutputSpecOverlayTest` 9/9 通过；`ExportCoordinatorGateTest` 20/20 通过（含 FPS 门禁拒绝）。正式 Registry 仍为空，候选记录未包含 24/25。 | 登记，不修改策略（P2，非阻塞；需等人工审核 24/25 验证记录后再处理）。 | 保持禁用，禁止写入 24/25 候选/正式记录，待真实 24/25 验证流程明确后处理跨 FPS 选择规则。 |
| #17 `[P2] B-03 帧率滑条点击禁用档可能误选其他帧率` | OPEN | `OutputSpecOverlay.kt` 自 B-03 提交 `e77d187` 后未变更，问题代码仍在（`DiscreteSpecSlider` 离散档位点击/提交逻辑）。NOH 现有 UI 回归通过，但现有用例未覆盖点击禁用档位轨道的点击路径；本轮未复现或修复。Issue 正文曾标注"B-05 UI 联合回归前修复"，与 B-05 任务"P2/P3 登记、不打断主线"存在范围冲突。 | 登记，不修改（P2，非阻塞）；未在 iQOO 验证（UI 仪器化 BLOCKED）。 | 需人工/ChatGPT 确认是否在 B-05 收尾内修复；若不修复，补一条禁用档位点击回归用例。 |
| #5 `[P2][QA] 历史回归与发布证据缺口` | OPEN | B-05 补齐：主测 iQOO 1/5/30 分钟 720p/1080p 合成与 Legacy 纯弹幕证据、NOH API31 兼容证据、实际编码器身份、FFmpeg 完整解码、有/无音轨、VFR/旋转源、非整秒裁剪缺陷发现、相册发布与临时文件清理。 | 部分关闭；保留未覆盖项见下。 | 见下方剩余缺口。 |

### #5 剩余缺口（本轮未覆盖 / BLOCKED / NOT TESTED）

1. OPPO PGFM10（Android 16 / API 36）真机未连接：全部 NOT TESTED。
2. Pixel 模拟器：本轮未启动成功，UI 逻辑回归改由 NOH-AN00 完成；Pixel 项 NOT TESTED。
3. iQOO Neo 10 UI 仪器化（输出规格浮层、选择、警告、项目 FPS 持久化）因后台冻结环境挂起，未取得通过证据：BLOCKED。
4. iQOO Neo 10 `ExportCoordinatorEngineTest`（取消/恢复/重复导出）在执行中设备 USB 断开：BLOCKED（仅首用例通过）。
5. NOH-AN00 `ExportEngineParityTest` 30 分钟方法超时未完成：NOT TESTED；其余 9 个方法通过。
6. 相册人工播放、剪映导入（NOH/iQOO）未执行：NOT TESTED（仅自动校验发布 URI 可读后删除）。
7. 同帧数但时间轴异常的真机独立反例未构造：仅有 JVM `PtsInspector` / `ExportVerificationTest` 逻辑覆盖；CFR/VFR 容差保持 PENDING。
8. 24/25 FPS 与正式 Registry 人工审核：未写入正式 Registry，候选记录待审核。

## 2. 本轮新增缺陷

| 编号 | 建议级别 | 标题 | 现象与证据 | 影响 | 状态 |
| --- | --- | --- | --- | --- | --- |
| N1 | P1（建议） | Media3 引擎非整秒裁剪帧数不一致导致导出 fail-closed | 650ms→1651ms（1001ms@30fps），`plan.frameCount=31`；Media3 纯弹幕与完整合成实际输出 30 帧，生产 `inspectContainer` 返回 `video-frame-count-mismatch:actual=30:expected=31:missing=1:extra=0`。iQOO（API37/c2.qti）与 NOH（API31/OMX.hisi）均复现；Legacy `ExportClipTest` 输出 31 帧通过。证据：`evidence/perf/media3-comp-trim-nonint-720p30-pathB/result.json`、`media3-pure-trim-nonint-720p30-pathB/result.json`、`noh-media3-*-trim-nonint-720p30-pathB/result.json`。 | 使用 Media3 引擎的用户在非整秒裁剪边界会导出失败（验证器正确 fail-closed，未发布错误产物），且 Media3 与 Legacy 行为不一致。 | **最终构建 `5677c01` iQOO 复验 PASS**：纯弹幕/合成均 31/31 帧、PTS 0→1,000,000us 严格递增、容器与 FFmpeg 完整解码通过（`evidence/perf/final-iqoo-n1-{pure,comp}/result.json`）。NOH 最终构建未复测（NOT TESTED）。 |
| N2 | P1（建议） | NOH-AN00 854x480@30 导出实际宽度 856 被验证器阻断 | NOH `declarationQuery=Supported(OMX.google.h264.encoder, c2.android.avc.encoder)`，实际 Media3 选择 `OMX.hisi.video.encoder.avc`，产物 `video-width-mismatch:856:expected:854`；iQOO 同规格使用 `c2.qti.avc.encoder` 输出 854x480 通过。证据：`evidence/perf/noh-media3-pure-480p30-pathB/result.json`、`media3-pure-480p30-pathB/result.json`。 | NOH 上 480p 预设导出失败（fail-closed）；反映 Media3 选码器未与声明过滤集合一致或对齐处理不兼容 854 宽。 | **最终构建 `5677c01` iQOO 复验 PASS**：480p/720p/1080p@30 纯弹幕与合成共 6 组实际输出规格与请求一致，编码器 `c2.qti.avc.encoder`，60/60 帧、容器与 FFmpeg 完整解码通过（`evidence/perf/final-iqoo-n2-*/result.json`）。修复中间构建 NOH 480p 复测通过（`fix-noh-media3-pure-480p30`），但最终构建 NOH 未复测。 |
| O1 | 额外观察（未修复） | 自定义竖屏 2160×4096@30 被验证器 fail-closed 阻断 | iQOO 最终构建该合法自定义尺寸实际输出 4096×2160，验证器报 `video-width-mismatch:4096:expected=2160` / `video-height-mismatch:2160:expected=4096`，未发布错误产物（`evidence/perf/final-iqoo-pathB-empty-candidates-portrait/result.json`）。 | 该极端自定义规格在 iQOO 无法导出；超出本轮标准规格复验范围。 | 仅登记观察，B-05 最终收尾未修改生产代码；建议后续评估。 |
| N3 | 环境/流程 P2 | iQOO Neo 10 后台冻结 instrumentation 进程 | 未拉前台 Activity 时大量用例在启动数秒后停滞，`wchan=do_freezer_trap`；拉起 `MainActivity` 后 1/5/30 分钟导出与相册发布均恢复通过。Phase 10.5 E5 已有同类记录。 | 影响测量与自动化，不是产品导出逻辑缺陷；需在设备测试脚本中保持前台或调整测试宿主。 | 已登记；UI 项仍需补测。 |

## 3. 候选 Registry 与门禁说明

- 最终验收收尾（`5677c01`，iQOO 最终构建）已完成 N1/N2/路径 A/B/空候选/协调器回归复验，结果见报告第 0 节与设备矩阵第 7 节；证据位于 `evidence/perf/final-iqoo-*/`、`evidence/device/final-iqoo-*`、`evidence/gradle/gradle-final-build-5677c01.log`。
- `candidate-registry-records.json`：旧构建（`1d2c6cc`）14 条候选已移入 `expiredCandidates` 并标注 `STALE_BUILD_EVIDENCE`；`candidates` 更新为最终构建 `5677c01` 的 6 条 iQOO 候选（4 primary + 2 supplemental），全部 `PENDING_HUMAN_REVIEW`、`verified=false`，携带最终构建 SHA 与证据快照；未写入正式 `VerifiedOutputRegistry`（保持为空）。
- NOH 修复中间构建回归证据：`fix-noh-*` 取证单元与 8 类导出仪器化测试、`ExportCoordinatorEngineTest` 全部通过（APK SHA `7d5c21d1…`，不等同最终构建 `5195a120…`）；最终构建 NOH 未复测，旧 NOH 候选已标注过期。
- 候选记录包含设备、环境指纹（buildFingerprint / AVC 编码器列表 / media3Version 1.11.1 / pipelineVersion 1）、实际编码器身份、规格、模式、证据引用、verifiedAtUtc 与 PTS/解码核验快照；审核人应再次核对环境指纹与审核时构建一致性。
- 夹具 Registry 仅用于 `ExportCoordinatorGateTest` 门禁逻辑测试，未作为任何候选记录的依据。
