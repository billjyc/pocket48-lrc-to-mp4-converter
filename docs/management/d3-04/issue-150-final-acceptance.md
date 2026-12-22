# Issue #150 [D3-06] 回放下载与导出异常处理 — 最终验收结论

- 基线：`origin/main` `0d66ab7`（含 PR #144、#154、#155、#156、#157）
- 本轮工作分支：`fix/d3-04-final-acceptance`
- 设备：HUAWEI NOH-AN00 / Android 12 / API 31；JVM + 真机本地真实 HTTP 测试服务
- 详细矩阵与逐项证据：[replay-network-recovery.md](replay-network-recovery.md)、[acceptance-matrix.md](acceptance-matrix.md)

## 结论

**建议关闭（PASS）**：功能实现、异常恢复、前端真实网络链路（本地可控 HTTP）与跨页回归均通过；仅真实回放供应商外网链路与真实 OS 杀进程复跑为外部/范围限制，已在剩余问题中单独标注，不阻塞功能验收。

## 原始未完成项补齐情况

| 遗留项 | 本轮执行 | 结论 |
| --- | --- | --- |
| 真实网络下载链路验证 | 新建真实 socket 本地 HTTP/1.1 测试服务（JVM 14 项 + 真机 11 项），完整下载/计数/字节/证明/Temp 清理 | PASS |
| 远端播放列表或分片链接失效后的恢复 | 播放列表 403、分片 403/404/410/429/5xx、读取超时、签名过期重新解析、404/410 场景真实注入 | PASS |
| 回放来源身份变化与旧分片复用安全 | 同索引不同 URL（相同 SHA 仍拒绝）、media sequence 变化、查询参数变化、历史缺身份 manifest、单分片失效仅重下该片、残片身份隔离、并发证明合并 | PASS |
| 下载与导出异常的完整跨页面回归 | 回放恢复 UI 三态/确认弹窗/窄屏大字、项目隔离/快速切换/取消去重、任务中心/成片/作品库/导出恢复 128 + 7 + 12 项设备回归 | PASS |
| 基准源码第三批修复有效性 | 分片完整性（长度+全包同步字节+SHA-256）、来源身份（URL 指纹+media sequence）、协调器串行合并证明均在最新 main 保持有效，并由本轮测试重新验证 | PASS |

## 本轮发现并修复的缺陷

| 编号 | 优先级 | 问题 | 根因 | 修复 | 回归 |
| --- | --- | --- | --- | --- | --- |
| D3-04-D01 | P1 | 中断任务分片校验失败时，显式“重新下载”被协调器严格续传校验拒绝，用户无法继续下载 | 普通 `submit` 与显式重新下载共用严格续传门禁，未区分 UI 已确认的重下意图 | 新增 `ReplayDownloads.redownload()` / `ReplayDownloadCoordinator.redownload()`；仅显式重下跳过前置硬门禁，下载器仍逐片校验复用/重下；普通提交保持严格 | `EditorViewModelTest.redownloadReplayFromNeedsReparseUsesExplicitRedownloadPath`；`ReplayNetworkMatrixDeviceTest.interruptedTaskWithCorruptSegment...`、`legacyManifestWithoutSourceIdentity...` |
| D3-04-D02 | P2 | 进程重启恢复失败/取消任务时清空任务分片目录，重试无法复用有效分片 | `restore()` 对 Failed/Cancelled 终态无条件 `pruneExcept(null)` | 保留 Failed/Cancelled 对应任务目录并仅清理派生大文件；成功/孤儿继续回收 | `ReplayNetworkMatrixDeviceTest.failedDownloadKeepsValidSegmentsAcrossRestartAndReusesThemOnRetry` |
| D3-04-D03 | P2 | 缺少可控真实 HTTP 网络测试服务，异常矩阵无法真实注入；存储不足分支不可测 | 仅有拦截器式测试；空间读数不可注入 | 新增真实 socket HTTP 测试服务（JVM/设备）与 `ReplayDownloadFiles` 内部可用空间测试构造 | `ReplayNetworkRecoveryTest` 14 项、`ReplayNetworkMatrixDeviceTest` 11 项 |

## 验收结论明细（按状态统计）

- PASS：A01–A28 全部 28 项；附加验收要求 10 项；`D3RecoveryUiTest`/`VideoAssetPanelTest`/`EditorViewModelTest`/`ReplayResumeDeviceTest`/`SharedReplayDownloadDeviceTest`/`ReplayAssetReuseTest` 全部通过。
- FAIL：0。
- BLOCKED：真实供应商回放外网下载与播放列表切换（无授权真实素材且环境无外网；以本地真实 HTTP 链路完整替代验证）。
- NOT TESTED：真实 OS 杀进程后回放恢复复跑（本轮以新协调器 + 真实 journal/分片目录等价验证 `restore()`）；连接超时黑洞单独注入（读取超时已真实注入，连接超时共用客户端配置）。
- OUT OF SCOPE：无。

## 证据

- 日志：`evidence/test-logs/d3-04-targeted-jvm.log`、`d3-04-replay-device.log`、`d3-04-device-regression.log`、`d3-04-ui-evidence.log`、`d3-04-ui-supplement.log`。
- 截图：`evidence/screenshots/14_replay_reparse_required.png`、`11_home_task_dynamics.png`。
- 文档：`replay-network-recovery.md`、`defect-register.md`、`test-results.md`。

## Review Fix 01 补充（PR #158 独立审核整改）

- **P1-01 下载服务启动失败**：成立并修复（缺陷 D3-04-D04）。新增 attempt 运行身份、启动异常分类与互斥回滚、保留有效分片/可信 manifest、服务回执携带 attempt 防旧终态覆盖；`ReplayDownloadCoordinatorStartFailureTest` T01–T15 修复前 11/15 失败、修复后全部通过。详见 [service-start-failure-recovery.md](service-start-failure-recovery.md)。
- **P2-01 真实 HLS 媒体**：补齐真实 FFmpeg m3u8/MPEG-TS 夹具与 H01–H14 设备链路；H10 通过 `adb am force-stop` 真实强杀后恢复；14 个真实 MP4 经主机 `ffprobe`/`ffmpeg` 全量校验通过。H09 明确同 URL 内容替换缺少 ETag/版本证明时不可检测，不夸大能力。详见 [real-hls-media-verification.md](real-hls-media-verification.md)。
- **EXTRA-01 重新下载与素材绑定**：成立并修复 P1（缺陷 D3-04-D05）——显式重新下载不再清除手动保护、可复用素材不再静默替换当前手动素材、提交失败不改写绑定；新增 6 项 JVM 回归。
- 更新后结论：**建议关闭**；#150 全部 A01–A28 + Review Fix 01 项 PASS；真实供应商外网链路仍 BLOCKED，真实付费仍 BLOCKED（按范围禁止）。
