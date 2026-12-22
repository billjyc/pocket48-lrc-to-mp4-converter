# PR #158 独立审核整改 — D3-04 Review Fix 01

- 审核基线：`58529cd85ce384e2d2ef8ea2fe5d32e86945e033`
- 开发分支：`fix/d3-04-final-acceptance`
- 基线 main：`0d66ab7`
- 整改日期：2026-12-22（Asia/Shanghai）
- 测试设备：HUAWEI `NOH-AN00` / Android 12 / API 31 / HarmonyOS 4.2.0.196
- 范围：P1-01、P2-01、P2-02、P2-03、EXTRA-01 定向整改、回归、文档与证据更新；未扩大范围、未创建新 PR、未自动合并、未关闭 Issue。

## 整改总表

| 审核编号 | 原始问题 | 复核结论 | 根因 | 修改文件 | 测试证据 | 最终状态 |
| --- | --- | --- | --- | --- | --- | --- |
| P1-01 | 下载前台服务启动失败后可能永久卡住 | **成立，已修复**。`submitInternal()` 在写入 ACTIVE/设置 `Working` 后直接调用 `startService`，回调抛异常时未回滚，`activeId`/Journal 长期占用；旧启动结果无 attempt 身份，服务终态可能覆盖新任务/已终态。 | 缺少启动失败回滚与运行身份隔离；服务端终态回写仅按 `id` 匹配。 | `ReplayDownloadCoordinator.kt`、`ReplayDownloadPorts.kt`（新）、`ReplayDownloadsImpl.kt`、`ReplayDownloadService.kt`、`ReplayDownloadJournal.kt`、`ReplayDownloadFiles.kt`、`ReplayModule.kt` | `ReplayDownloadCoordinatorStartFailureTest` T01–T15（15 项）：修复前 11/15 失败（`evidence/review-fix-01/service-start/p1-01-prefix-fail.log`），修复后全部通过（`p1-01-and-extra-01-postfix-pass.log`）；JVM 全量 1139 通过 | **PASS** |
| P2-01 | 补齐真实可播放 HLS 媒体完整下载链路 | **成立，已补齐**。原 androidTest 部分用 188 字节模拟 TS 与 `copyTo` 替身 remux，不是真实可解码媒体；缺少真实素材端到端。 | 测试夹具与替身未覆盖真实 FFmpeg HLS → 生产 remux/adopt/预览/导出。 | 新增 `RealHlsMediaDeviceTest.kt`、`RealHlsProcessDeathDeviceTest.kt`、`docs/management/d3-04/scripts/generate-real-hls-fixtures.sh`、`verify-real-hls-outputs.sh`、`run-real-hls-device.sh`；`DeviceHlsHttpServer.kt` 增加真实传输字节计数 | 真机 `RealHlsMediaDeviceTest` 13/13 通过（H01–H09、H11–H14）；H10 真实 `am force-stop` 两阶段通过；主机 `ffprobe`/`ffmpeg` 验证 14 个真实 MP4 全部 PASS（`evidence/review-fix-01/real-hls/`） | **PASS**（真实供应商外网链路仍 BLOCKED） |
| P2-02 | Python 后端隔离验证及 AI 防重复计费补齐 | **成立，已补齐可执行验证**。原环境无 pytest/依赖导致后端测试与跨进程联调未执行；现已建立独立临时 Python 3.12 环境并运行后端完整测试与 AI01–AI20 矩阵。 | 默认解释器缺少锁定依赖；无隔离矩阵脚本。 | 新增 `docs/management/d3-04/scripts/backend-isolated/verify_ai_matrix.py`、`run_isolated_backend_verification.sh`；未修改后端生产代码 | 完整后端 pytest：775 passed / 3 skipped / 0 failed（`evidence/review-fix-01/backend-isolated/pytest-full.log`）；AI01–AI20 矩阵 21 行 PASS（`ai-matrix.log`/`ai-matrix.json`）；真实供应商调用 0，真实付费 0 元 | **PASS**（物理 Android 客户端 ↔ 本地隔离 API 跨进程联合执行 NOT TESTED，见边界说明） |
| P2-03 | UI、权限及无障碍专项补验 | **成立，已补齐设备/夹具验证**。原 390dp、横屏、真实权限撤销、分屏、TalkBack 为 NOT TESTED。 | 缺少 390dp 独立夹具、受控权限夹具、横屏/重建与无障碍节点验证。 | 新增 `D3ReviewFix390DpUiTest.kt`、`D3LandscapeFixturesReviewTest.kt`、`D3OrientationDeviceTest.kt`、`D3PermissionAccessReviewTest.kt`、`D3AccessibilityReviewTest.kt`、Debug 专用 `ReviewPermissionProvider.kt` 与 debug Manifest 声明；`AiWorkspaceScreens.kt` 两处恢复按钮触控高度 `heightIn(min=48.dp)` | 新增 21 项设备/Compose 测试全部通过（`evidence/review-fix-01/device/ui-review-fix-tests.log`）；390dp×3 字体×浅深色、844×390 横屏、真机旋转/重建、真实 `SecurityException`/URI 撤销恢复、Compose 语义均通过；真实分屏入口 dumpsys/截图见 `device/`、`screenshots/` | **PASS WITH NOTES**（真实 TalkBack 人工听审、人工语音听审 NOT TESTED；分屏下长导出主动切换未全量自动化，见文档） |
| EXTRA-01 | 重新下载与素材绑定一致性 | **成立，发现并修复 P1 级缺陷**。①`submitReplayDownload()` 在提交前无条件把手动保护改为 `Automatic`，且对显式重新下载同样处理；提交失败也会改写绑定，重新下载完成会覆盖手动素材，与确认文案“不会自动替换当前项目已选择的素材”不一致。②`resolveReplayVideo()` 在存在可复用素材时无条件 `attachReplayAsset()`，显式重新下载/手动选择场景会静默替换当前素材。 | 未区分普通下载确认（承诺自动成为底片）与显式重新下载确认（承诺不自动替换）；手动保护清除时机早于提交成功；可复用快捷路径未检查保护状态。 | `EditorViewModel.kt`（`submitReplayDownload`、`resolveReplayVideo`） | `EditorViewModelTest` 新增 6 项：手动视频下重下不清保护/不替换；可复用文件不静默替换且取消确认框不改绑定；普通/重下提交失败不改绑定；解析与下载期间手动更换不被覆盖；下载完成前切换项目不串台；`p1-01-and-extra-01-postfix-pass.log` 通过 | **PASS** |

## 历史证据与本轮新增证据区分

- 历史（58529cd 及之前）：`docs/management/d3-04/evidence/test-logs/d3-04-*.log`、19 个历史导出 MP4 校验、历史设备批次 187 项；未在本轮重复执行的部分继续标注为历史/未重跑。
- 本轮新增：`docs/management/d3-04/evidence/review-fix-01/`（service-start、real-hls、backend-isolated、device、accessibility、screenshots、test-logs）。
- 本轮未偷换证据口径：新增 HLS 测试为真实 FFmpeg 生成真实 H.264/AAC + MPEG-TS，由真实 `FfmpegRemuxer` 转封装并经主机 `ffprobe`/`ffmpeg` 校验；AI 矩阵为隔离 SQLite + Fake/Mock 供应商，非真实计费；UI/无障碍为真机 Compose 执行/语义断言，不等价真实人工 TalkBack 语音听审。

## 已知风险与未验证事项

| 项 | 状态 | 说明 |
| --- | --- | --- |
| 真实回放供应商外网链路 | BLOCKED | 无授权真实素材/外网；使用真实 FFmpeg 本地媒体 + 真实 HTTP + 真实 remux 验收替代 |
| H09 同 URL 远端内容变化 | PARTIAL（契约边界） | 当前权威身份为 URL 指纹 + mediaSequence + 本地长度/SHA-256；同 URL 内容替换无 ETag/版本证明时不可检测；已在 `real-hls-media-verification.md` 明确，不声称识别所有远端变更 |
| 物理 Android 客户端 ↔ 隔离本地后端跨进程联调 | NOT TESTED | 本轮以真实 FastAPI 应用/Repository/Worker + 临时 SQLite + Fake 供应商的隔离 Python 客户端执行 AI01–AI20；Android 客户端幂等/账号隔离由既有 JVM 测试覆盖，未搭建 adb reverse 跨进程联合脚本 |
| 真实 TalkBack 读屏与人工语音听审 | NOT TESTED | 设备 `accessibility_enabled=0` 且未安装 TalkBack；未擅自启用第三方无障碍服务；已提供人工步骤与预期结果 |
| 分屏下运行中长导出主动切换/锁屏/旋转全组合 | PARTIAL / NOT TESTED | 已验证真机分屏入口、应用可见与 resumed，及旋转/重建/生命周期规则（JVM + 设备）；完整导出中动态切换分屏未自动化，提供人工步骤 |
| 60 秒 1080p30 真实夹具 | PASS（生成与探测） | 已生成 m3u8/TS 15 段并通过脚本 ffprobe 记录；设备端 H01–H14 使用 30s 720p30 与 variant 内容，未额外跑 60s 1080p 设备下载 |
| 真实供应商计费流水 | BLOCKED（按范围禁止） | 真实付费 0 元、零真实 ASR/LLM/OSS 调用 |

## 下一阶段依赖建议

1. 若需彻底覆盖 H09，需要回放/对象存储服务端提供 ETag/版本号或清单签名（当前本地契约无法独立证明同 URL 内容替换）。
2. 如需真实供应商最终验收，应单独获得授权后执行，不在本 PR 范围内。
3. 真实 TalkBack 人工听审与分屏长导出全流程建议在 UE 最终验收环境由人工按文档步骤执行。
