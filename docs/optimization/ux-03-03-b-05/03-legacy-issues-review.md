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
| N1 | P1（建议） | Media3 引擎非整秒裁剪帧数不一致导致导出 fail-closed | 650ms→1651ms（1001ms@30fps），`plan.frameCount=31`；Media3 纯弹幕与完整合成实际输出 30 帧，生产 `inspectContainer` 返回 `video-frame-count-mismatch:actual=30:expected=31:missing=1:extra=0`。iQOO（API37/c2.qti）与 NOH（API31/OMX.hisi）均复现；Legacy `ExportClipTest` 输出 31 帧通过。证据：`evidence/perf/media3-comp-trim-nonint-720p30-pathB/result.json`、`media3-pure-trim-nonint-720p30-pathB/result.json`、`noh-media3-*-trim-nonint-720p30-pathB/result.json`。 | 使用 Media3 引擎的用户在非整秒裁剪边界会导出失败（验证器正确 fail-closed，未发布错误产物），且 Media3 与 Legacy 行为不一致。 | **已修复（待全设备回归）**：`CompositionPlan` 增加 `frameCount/presentationEndUs/outputDurationMs`，Media3 纯弹幕与合成路径为图片/时钟输入设置精确 `setDurationUs(presentationEndUs)` 并同步毫秒时长；NOH 验证 31/31 帧通过（`evidence/perf/fix-noh-media3-{pure,comp}-trim-nonint-720p30/result.json`）。iQOO 本轮未连接（NOT TESTED）。 |
| N2 | P1（建议） | NOH-AN00 854x480@30 导出实际宽度 856 被验证器阻断 | NOH `declarationQuery=Supported(OMX.google.h264.encoder, c2.android.avc.encoder)`，实际 Media3 选择 `OMX.hisi.video.encoder.avc`，产物 `video-width-mismatch:856:expected=854`；iQOO 同规格使用 `c2.qti.avc.encoder` 输出 854x480 通过。证据：`evidence/perf/noh-media3-pure-480p30-pathB/result.json`、`media3-pure-480p30-pathB/result.json`。 | NOH 上 480p 预设导出失败（fail-closed）；反映 Media3 选码器未与声明过滤集合一致或对齐处理不兼容 854 宽。 | **已修复（待全设备回归）**：路径 B 在引擎内按与 Legacy 同口径筛选「精确支持请求宽/高/FPS」的编码器并关闭 `enableFormatFallback`，通过 `AllowedVideoEncoderSelector` 保持硬件优先且不回退到不对齐编码器；NOH 480p 实际选择 `c2.android.avc.encoder` 输出 854x480，60/60 帧通过（`evidence/perf/fix-noh-media3-pure-480p30/result.json`）。iQOO 本轮未连接（NOT TESTED）。 |
| N3 | 环境/流程 P2 | iQOO Neo 10 后台冻结 instrumentation 进程 | 未拉前台 Activity 时大量用例在启动数秒后停滞，`wchan=do_freezer_trap`；拉起 `MainActivity` 后 1/5/30 分钟导出与相册发布均恢复通过。Phase 10.5 E5 已有同类记录。 | 影响测量与自动化，不是产品导出逻辑缺陷；需在设备测试脚本中保持前台或调整测试宿主。 | 已登记；UI 项仍需补测。 |

## 3. 候选 Registry 与门禁说明

- N1/N2 修复回归证据：NOH 顺序执行 `fix-noh-*` 取证单元（排除并行干扰后）与 8 类导出仪器化测试、`ExportCoordinatorEngineTest` 全部通过；完整门禁 `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --rerun-tasks` 结果 BUILD SUCCESSFUL（546 tests、0 errors、110 warnings、1 hint），日志 `evidence/gradle/gradle-fix-n1-n2.log`。iQOO 未连接，N1/N2 修复在 iQOO 上仍为 NOT TESTED；候选 Registry 未更新为修复后记录（需重新取证后再审核）。
- `candidate-registry-records.json` 仅包含设备真实验收产生的候选记录（8 条 primary + 6 条 supplemental），均为 `PENDING_HUMAN_REVIEW`、`verified=false`，未写入 `VerifiedOutputRegistry`；正式 Registry 保持为空。
- 候选记录包含设备、环境指纹（buildFingerprint / AVC 编码器列表 / media3Version 1.11.1 / pipelineVersion 1）、实际编码器身份、规格、模式、证据引用、verifiedAtUtc 与 PTS/解码核验快照；审核人应再次核对环境指纹与审核时构建一致性。
- 夹具 Registry 仅用于 `ExportCoordinatorGateTest` 门禁逻辑测试，未作为任何候选记录的依据。
