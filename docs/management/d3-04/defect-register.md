# 缺陷登记与整改（D3-04）

## 分级定义（依据任务要求）

- P0：数据丢失、跨账号隐私泄露、重复付费、未确认收费提交、错误删除用户素材、覆盖已保存作品。
- P1：关键功能不可用、任务永久处理中、导出/下载错误恢复、重复发布、断点续传复用错误分片、切换错误项目、Unknown 绕过核验、Activity 重建后业务状态错误、无法取消/恢复。
- P2：UI 异常、错误提示不清晰、返回位置丢失、大字体/深色/无障碍问题、非核心交互缺陷、测试与交付证据缺口。

## 缺陷清单

| 编号 | 优先级 | 问题 | 位置 | 复现步骤 | 根因 | 修复措施 | 回归结果 | 状态 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| D3-04-D01 | P1 | 中断任务分片校验失败时，用户点击“重新下载”无法继续，持续提示“分片完整性校验未通过，请重新解析并下载” | `data/replay/ReplayDownloadCoordinator.kt` `submit`；`ui/editor/EditorViewModel.kt` `submitReplayDownload` | 1) 下载中断/重启后本地恢复为 `Interrupted`；2) 分片损坏或旧版 manifest 导致 `checkResumable=NeedsReparse`；3) 点击“重新下载”→重新解析→确认提交 | 普通提交与显式重新下载共用严格续传前置门禁；UI 已区分状态但提交层未传递重下意图 | 新增 `ReplayDownloads.redownload()`、`ReplayDownloadCoordinator.redownload()`（`submitInternal(allowUnverifiedRedownload=true)`）；显式重下跳过前置硬门禁，下载器仍按当前播放列表逐片 `canReuse` 校验复用/重下；普通 `submit` 保持严格校验 | `EditorViewModelTest.redownloadReplayFromNeedsReparseUsesExplicitRedownloadPath`；`ReplayNetworkMatrixDeviceTest.interruptedTaskWithCorruptSegment...`、`legacyManifestWithoutSourceIdentity...` 真机通过 | 已修复 |
| D3-04-D02 | P2 | 进程重启恢复失败/取消任务时删除任务分片目录，重试需全量重下，与失败保留分片重试语义不一致 | `data/replay/ReplayDownloadCoordinator.kt` `restore()` | 1) 下载因分片 503 失败，已完成分片保留；2) 重建协调器（模拟进程重启）执行 `restore()`；3) 目录被清空，重试全量请求 | 终态分支无条件 `files.pruneExcept(null)` | `restore()` 对 `FAILED/CANCELLED` 保留对应任务目录并仅清理派生大文件；成功与孤儿目录继续回收 | `ReplayNetworkMatrixDeviceTest.failedDownloadKeepsValidSegmentsAcrossRestartAndReusesThemOnRetry`：重启后仅请求失败分片并成功 | 已修复 |
| D3-04-D03 | P2（证据缺口） | 缺少可控真实 HTTP 测试服务，A01–A28 无法真实注入断流/超时/错误/Range/播放列表变化；存储不足无法可控触发 | 测试基础设施；`ReplayDownloadFiles` | 原测试使用 OkHttp 拦截应答，非真实 socket 传输；无空间注入入口 | 仅有拦截器式假应答；可用空间直接读取系统 | 新增 `TestHlsHttpServer`/`DeviceHlsHttpServer` 真实 socket HTTP/1.1 服务（请求计数、延迟、断流、状态码、Range）；为 `ReplayDownloadFiles` 增加内部可用空间注入构造（仅测试） | `ReplayNetworkRecoveryTest` 14 项 JVM + `ReplayNetworkMatrixDeviceTest` 11 项真机全部通过；A01–A28 每项有对应场景 | 已修复/加固 |
| D3-04-D04 | P1（Review Fix 01 P1-01） | 下载前台服务 `startService` 抛异常（FGS 限制/权限/IllegalState）后状态永久卡在 `Working`，`activeId`/Journal 长期 ACTIVE；同 liveId 重试缺少运行身份，旧启动失败/旧服务终态可能覆盖新任务或已终态 | `data/replay/ReplayDownloadCoordinator.kt` `submitInternal`/`finish`；`ReplayDownloadService.kt` | 注入 startService 抛 `IllegalStateException`/`SecurityException`/`ForegroundServiceStartNotAllowedException`；或旧回调迟到 | 启动异常未回滚；仅按 taskId 匹配终态；无 attempt/generation | 新增 attempt 运行身份、启动异常分类与互斥回滚（保留有效分片/可信 manifest、清理派生大文件、落 Failed/Cancelled 并持久化）；服务 Intent/取消回执携带 attempt；仅匹配当前 attempt 生效；新增内部 Journal/Workspace 端口便于真实协调器 JVM 测试 | `ReplayDownloadCoordinatorStartFailureTest` T01–T15：修复前 11/15 失败、修复后 15/15 通过；JVM 全量 1139 通过；既有设备回归通过 | 已修复（PASS） |
| D3-04-D05 | P1（Review Fix 01 EXTRA-01） | 显式重新下载/存在可复用素材时会无条件清除手动素材保护并改写/替换当前底片，与“不会自动替换当前项目已选择的素材”文案不一致；提交失败也会改写绑定 | `ui/editor/EditorViewModel.kt` `submitReplayDownload`/`resolveReplayVideo` | 1) 手动选择视频；2) 触发重新下载（或解析到可复用素材）；3) 完成/失败后观察绑定 | 手动保护在提交前无条件清为 Automatic，且未区分普通下载与显式重下；可复用快捷路径直接 attach | 显式重新下载绝不清除手动保护；普通下载仅在提交成功且绑定未被并发改选时清除；`resolveReplayVideo` 仅在非重下且 `Automatic` 时自动复用，否则走确认流程；`adoptDownloadedReplay` 仍校验项目/代次/选择 | `EditorViewModelTest` 新增 6 项（手动保护保留、可复用不静默替换、取消确认框、提交失败不改绑定、解析/下载期间更换、切换项目隔离）全部通过 | 已修复（PASS） |
| D3-04-D06 | P2（Review Fix 01 P2-01/P2-02/P2-03） | 证据缺口：真实 HLS 媒体链路、后端隔离测试与幂等计费矩阵、390dp/横屏/真实权限撤销/无障碍语义未执行 | 测试与验收范围 | 仅有模拟 TS/替身、旧环境缺 pytest、缺少 390dp/权限/横屏夹具 | 测试基础设施与证据缺口 | 新增真实 FFmpeg HLS 夹具脚本与 H01–H14 设备测试、独立 Python 3.12 环境与 AI01–AI20 矩阵脚本、390dp/横屏/权限/无障碍设备测试与 Debug 受控权限 Provider；AI 恢复按钮高度 `heightIn(min=48.dp)` | H01–H14（含 H10 真实强杀）PASS；14 个 MP4 ffprobe/ffmpeg PASS；后端 775 passed/3 skipped；AI 矩阵 21 行 PASS；新增 21 项设备测试 PASS | 已补齐（PASS WITH NOTES：TalkBack 人工听审/物理 Android↔隔离后端跨进程 NOT TESTED） |

## 审查中发现但未构成缺陷/已记录事项

| 项 | 说明 | 处理 |
| --- | --- | --- |
| 真实回放供应商外网链路 | 无授权真实回放素材、环境无外网 | 记录 BLOCKED；以可控本地 HTTP 真实传输完整覆盖协议/异常/恢复 |
| 连接超时黑洞注入 | 读取超时已真实注入；连接超时共用同一 OkHttp 客户端配置 | 记录 NOT TESTED（单独场景）；未夸大结论 |
| 真实 OS 杀进程后回放恢复 | 本轮以新协调器 + 真实 journal/分片目录验证重启恢复路径 | 记录 NOT TESTED（真实强杀复跑）；历史强杀覆盖导出/AI 片段 |
| 真实系统权限撤销 | `TaskVideoAccess.Denied` 分支存在且重新检查逻辑完整，但未在真机注入系统权限撤销 | 记录 NOT TESTED；不标记 PASS |
| 横屏/人工 TalkBack/键盘遮挡 | 未逐页人工走查 | 记录 NOT TESTED（见 E 文档） |
| 后端测试离线不可运行 | `uv run --offline` 缺缓存依赖；默认 python 无 pytest | 记录 NOT TESTED/BLOCKED；未修改后端源码，仅静态契约核对 |

## 本轮未发现但重点复核的高危类别

- 跨账号短暂泄露：未发现（`TaskCenterViewModel` 每帧作用域校验 + 代次隔离测试）。
- 重复发布/重复计费：未发现（未知任务/部分成功重试/重复恢复对账；AI 同键复用与冻结请求）。
- 错误删除用户素材/覆盖作品：未发现（取消只清理派生与临时文件；`DismissReplayResult` 丢弃分片不影响已登记素材；测试仅操作测试创建的作品）。
