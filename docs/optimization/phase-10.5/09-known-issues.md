# Phase 10.5 已知问题与限制

状态：随测量推进持续更新。分类沿用 `01-design.md` 的 A（媒体正确性/稳定性）、B（性能/设备适配）、C（发布工程）。

## 1. 阻断级（P0，必须修复才能发布）

### P0-1 长视频合成在约 7～8 分钟后必然失败（GL 同步对象耗尽）

**结论**：在 iQOO Neo10（SM8750 / Android 17 / Adreno）上，生产合成路径（`Media3ExportEngine.encodeComposition`，10.4 冻结构造）连续合成超过约 7 分钟即稳定失败，`ExportException: Video frame processing error`，根因异常 `GlUtil$GlException: glError: out of memory`。因此 L1/L3 的 30/60/97/180 分钟项在本轮**无法测量**，属发布阻断。

**复现证据**（均为真机实测，`composition gate` 直连生产引擎，`hold`/`height` 为变量）

| 轮次 | 源 | 分辨率 | 时长 | hold | 结果 | 耗时 |
| --- | --- | --- | --- | --- | --- | --- |
| `neoReal30_720` r1 | live（真实回放 243.6 分钟） | 720 | 30 分钟 | yes | **failed** | 33,086 ms |
| `diagReal30b` | live | 720 | 30 分钟 | yes | **failed** | 31,754 ms |
| `diagLong30` | long_30m（L3 夹具） | 720 | 30 分钟 | yes | **failed** | 31,472 ms |
| `diag10m` | long_30m | 720 | 10 分钟 | yes | **failed** | 31,265 ms |
| `diag8m1080` | long_30m | 1080 | 8 分钟 | yes | **failed** | 45,013 ms |
| `diag8m` | long_30m | 720 | 8 分钟 | yes | **failed** | 34,300 ms |
| `diag7m` | long_30m | 720 | 7 分钟 | yes | done | 31,866 ms |
| `diag10m_nohold` | long_30m | 720 | 10 分钟 | no | done | 37,913 ms |
| `diag30m_nohold` | long_30m | 720 | 30 分钟 | no | **failed** | 36,766 ms |

**判读**

- 与素材无关：真实回放与合成夹具同样失败。
- 与分辨率无关：720 与 1080 都失败（1080 失败的绝对耗时更长，但媒体区间更短）。
- 与 `hold` 无关：`hold=no` 的 30 分钟也失败；`hold=yes` 的可通过区间更窄（7 分钟 done / 8 分钟 failed）。
- 与挂起/冻结无关：失败发生在前台且界面可见时（本轮已规避 E5），失败后进程存活、可继续下一轮。
- 失败轮**未产出成片**（`<id>-result.mp4` 不存在），`partial` 已正确清理，未发布错误作品。

**异常栈**（`Gate104`，完整原文见 `/tmp/p105/diag8m.logcat.txt`）

```text
androidx.media3.transformer.ExportException: Video frame processing error
  at androidx.media3.transformer.VideoSampleExporter$VideoGraphWrapper.onError(VideoSampleExporter.java:333)
  at androidx.media3.effect.MultipleInputVideoGraph.handleVideoFrameProcessingException(MultipleInputVideoGraph.java:545)
Caused by: androidx.media3.common.util.GlUtil$GlException: glError: out of memory
```

失败点位于 `TexIdTextureManager.onInputFrameProcessed` → `GlUtil.createGlSyncFence()`（`glFenceSync` 返回 0），即每处理一个输入帧创建一个 GL 同步对象时耗尽。`media3` 版本 **1.11.1**（Google Maven 当前最新稳定版，1.12.0 仅为 rc01）。

**内存趋势（`memReal30`，live / 720 / 30 分钟 / hold，`dumpsys meminfo` 约 1.4 秒一次）**

| 时刻 | Native Heap | Graphics | GL mtrack | EGL mtrack | TOTAL PSS |
| --- | --- | --- | --- | --- | --- |
| 起步 | 17.9 MB | 21.2 MB | 0.38 MB | 20.4 MB | 181.0 MB |
| 第 2 次采样 | 27.4 MB | 59.7 MB | 2.25 MB | 50.9 MB | 307.1 MB |
| 末次采样（失败前） | 29.2 MB | 60.2 MB | 2.28 MB | 50.9 MB | 351.5 MB |

- `Graphics` / `GL mtrack` / `EGL mtrack` 在起步后即稳定，**GPU 显存没有持续增长**，排除纹理或位图泄漏。
- `Native Heap` 持续线性增长（稳定段约 **+1.4 MB/s**），直到 `glFenceSync` 失败；按此速率 30 分钟导出需额外约 2.5 GB native 内存，即使不触发 GL 错误也会撞上 OOM。
- 弹幕叠加层 `DanmuOverlay` 只在 `Canvas` 上绘制，无逐帧 `Bitmap` 分配（`Media3ExportEngine.kt:494-501`），泄漏点在 Media3 帧处理管线，不在本项目渲染代码。

**定位实验（只改 androidTest 源集与依赖版本号，main 构造保持 10.4 冻结不变）**

为确认泄漏归属，在 `CompositionGateTest` 增加 `-e diag105 overlayOff|noCache` 开关，逐项削减本项目的构造成分，全部用 `long_30m` / 720 / `startUs=0` / 20 分钟 / `hold=yes`，判据为是否仍在 30 秒级触发同一 `GlException`。

| 实验 | 削减内容 | 结果 | 耗时 | 异常 |
| --- | --- | --- | --- | --- |
| 基线 `diag8m` / `diag10m` | 无（生产构造） | failed | 34,300 / 31,265 ms | `glError: out of memory` |
| `diagOverlayOff` | 去掉顶层 `OverlayEffect`（即去掉弹幕叠加层） | **failed** | 29,867 ms | 同左 |
| `diagOverlayOff2`（复现） | 同上 | **failed** | 35,232 ms | 同左（流式 logcat 取证） |
| `diagNoCache` | `hold` 下去掉 `FrameCache(2)` | **failed** | 33,833 ms | 同左 |
| `diag30m_nohold` | 去掉 `hold` 全部效果（`FrameCache` + `PreviousFrameEffect`） | **failed** | 36,766 ms | 同左 |
| `diagRc01_20m` | 生产构造，依赖换 **media3 1.12.0-rc01** | **failed** | 30,761 ms | 同左 |
| `diagRc01_20m2`（复现 + 内存采样） | 同上 | **failed** | 32,501 ms | 同左；Native Heap 29,380→33,160 KB 线性增长 |

**定位结论**

1. 泄漏与 `DanmuOverlay` / `OverlayEffect` **无关**（去掉后 20 分钟仍失败）。
2. 泄漏与 `FrameCache` **无关**（去掉后仍失败）。
3. 泄漏与 `hold` 的 `PreviousFrameEffect` **无关**（`diag30m_nohold` 30 分钟仍失败；`hold=no` 只是把失败阈值从约 7 分钟推到 10～30 分钟之间）。
4. **上游未修**：media3 `1.12.0-rc01` 表现相同（同样 `glError: out of memory`，同样 native 线性增长），因此「升级版本即可修复」不成立，且 RC 版本不满足发布依赖要求，已回退至 `1.11.1`。
5. 由此推断剩余可疑面为 Media3 多输入合成管线自身的 GL 同步对象/缓冲区管理（`TexIdTextureManager.onInputFrameProcessed` → `GlUtil.createGlSyncFence`），本项目侧无可用开关规避。
6. 实验后已回退 `gradle/libs.versions.toml`（`media3 = "1.11.1"`）与 `settings.gradle.kts`（移除临时 `dl.google.com` 仓库），`git status` 确认两文件无改动，并重装 1.11.1 的 main 与 androidTest APK。

**主矩阵实测（iQOO Neo10，全部 `failed`，均无成片产出）**

| 批次 | 轮数 | 时长 | 720P 耗时 | 1080P 耗时 |
| --- | --- | --- | --- | --- |
| `neoReal30`（真实回放） | 3 + 3 | 30 分钟 | 30,501 / 30,990 / 31,646 ms | 46,984 / 47,068 / 47,169 ms |
| `neoLong30`（L3 夹具） | 1 + 1 | 30 分钟 | 45,430 ms | 45,669 ms |
| `neo60m` | 1 + 1 | 60 分钟 | 36,023 ms | 50,523 ms |
| `neoFull97` | 1 + 1 | 96.95 分钟 | 48,578 ms | 55,589 ms |
| `neo180m` | 1 | 180 分钟 | 47,985 ms | — |

**影响范围**

- 直播回放是本产品主场景，30 分钟以上合成在当前引擎上**不可用**；这是发布硬阻断，也阻断 11.7 批量导出的前置性能结论。
- 10.4 已验收的 ≤7 分钟区间（1/5 分钟、样本 B 423 秒）不受影响，已完成的 `done` 轮次有效。

**最小修复候选（均需授权后执行，详见 `11-p0-1-fix-proposal.md`）**

1. ~~**试验性升级 media3 1.12.0-rc01**~~：**已实测排除**（见上「定位实验」`diagRc01_20m` / `diagRc01_20m2`），症状完全相同，上游未修；且 RC 版本不满足「稳定依赖」发布要求。
2. **分段合成 + 拼接**：每段控制在安全区（≤5 分钟）后拼接。改动涉及导出编排、音频直通、弹幕时间轴与进度，属生产行为变更，需设计与复验。
3. **改造 hold 构造以降低逐帧 GL 对象**（例如不再用 `FrameCache`/`PreviousFrameEffect` 定格，改用静态帧叠加）。直接改 10.4 冻结构造，需重新做 10.4 门禁。
4. **单输入自定义合成器（推荐）**：绕开 Media3 多输入 `MultipleInputVideoGraph` 泄漏路径，用单输入 + 自定义背景着色器 + `OverlayEffect` 完成「背景在视频下、弹幕在视频上」。属替换生产合成渲染引擎，需重新过 10.4 门禁。

**根因定论（源码级，2026-12-12 从本地 `media3-effect-1.11.1-sources.jar` 提取核对）**：泄漏点在 `TexIdTextureManager.onInputFrameProcessed` 每帧 `GlUtil.createGlSyncFence()` 创建的 fence，被 `MultipleInputVideoGraph.onCompositionVideoFrameProcessorInputFrameProcessed` 的 `syncObject` 参数**丢弃且从未 `GlUtil.deleteSyncObject()`**；而单输入管线走 `ExternalTextureManager`（`INPUT_TYPE_SURFACE`）无此路径，故纯弹幕不泄漏、多输入合成必泄漏。详见 `11-p0-1-fix-proposal.md` §2。

**当前处置**：主矩阵中所有 ≥30 分钟项已按原参数各跑完并全部失败（原始记录保留在 `04-performance-results.csv`，未删除任何失败轮）；≤7 分钟的 1/5 分钟与样本 B 复验轮全部 `done`，数据有效。长视频项的 A/B 类结论在修复前一律为「阻断」，不得以短片结果外推。修复方向需授权后再动 main 源集。

**10.5.1 修复验证（P0-1 专项，完整证据见 `13-p0-1-validation.md`）**

- 上游三向核对：`1.11.1`、`1.12.0-rc01` 的 `media3-effect` 源码与官方 `main` 分支的 `MultipleInputVideoGraph.java` 均**不含** `deleteSyncObject`；相关 Issue 已标 Closed 但正文写明 main 仍复现。因此「升级到含修复的稳定版」不可行，采用**在 1.11.1 源码上回移最小官方修复**（路线 B）。
- 载体：`tools/media3-effect-patch/`（补丁 + 构建脚本 + 文件式 Maven 仓库 + 许可证），`settings.gradle.kts` 默认启用该仓库（`-Pmedia3EffectPatch=off` 回退官方 1.11.1，`diag|count` 切换诊断变体），限定 `includeModule("androidx.media3","media3-effect")`，依赖图无重复版本。
- 泄漏定量（NOH-AN00 / Kirin / Mali）：对照版（同源同编译参数，仅缺 `deleteSyncObject`）8 分钟 `fence_created=14,400 / deleted=0 / live=14,400`；诊断版（含修复）30 分钟 `created=deleted=54,000 / live=0`。
- **设备无关性**：Mali 的 `GLsync` 不占 FD，未修复版本在 NOH-AN00 上不报 `glError: out of memory` 且能跑完 30 分钟（`base30m720` done），但 `native_peak` 114,948 KB 是修复版（36,752 KB）的 3.1 倍。因此**不能用「该设备没报错」否定 P0-1**，正确判据是 `fence_live` 是否随帧数线性增长、native 峰值是否有界。
- 修复版长任务全部 `done`：8 分钟（110.3 s / 14,400 帧）、10 分钟（135.3 s / 18,000 帧）、30 分钟 720P（371.7 s）/ 1080P（718.2 s）、60 分钟（771.9 s / 108,000 帧）、97 分钟（1,225.8 s / 174,510 帧，末帧 PTS 5,816,966,439 µs）；成片帧数与 PTS 网格一致。
- 裁剪复验（同源 `long.mp4`）：97 分钟中段（`startUs=2.9e9`，10 分钟）与尾段（`startUs=5.5e9`，10 分钟）均 `done`，视频内容互相关 −2.0 ms（中段头）/ −21.0 ms（中段尾）/ −16.0 ms（尾段头）/ −49.0 ms（可用素材尾），音频 NCC 0.75–0.97，无一处 `ambiguous`；尾段请求超出素材 317.3 s 的部分按末帧保持处理，产品侧由 `ExportRange.resolve` 的 `end > projectDurationUs → return null` 拦截。
- 同步复验：L2/L3 12 markers PASS（帧误差 ≤0.067 ms、累计漂移 −0.002 帧）；T6 弹幕首见四轮重跑全部 PASS（late 112.68–129.35 ms、`early_frames` −3.38～−3.88，`offsetMs` 0→1000 精确后移 30 帧，hold 开关无影响）。
- 失败/取消矩阵：`p01cancel3` 3 ms 请求→406 ms `Cancelled`；`p01stall` 冻结 1,624 ms→`cancelled`（draws=0、bytes=0）；`p01a` 输出不可写→`failed code=7001` 且无成品；`p01b` 双取消幂等；`p01f` 写盘中 kill→`interrupted` 且 partial 已清理；`p01rec` 恢复用例 `OK`。
- 性能回归（同机同参数 5 分钟 720P，各 3 轮）：base 中位 68,215 ms（均值 68,520.7）vs patched 中位 67,065 ms（均值 66,977.3），**−1.7%**，组内离散 2.98% / 0.37%；六轮成片字节 23,366,676 B 与末帧 PTS 完全一致。T3 纯弹幕 base vs patched：720P −10.2%、1080P −11.1%，成片字节两版相同。
- 状态变更：P0-1 从「无候选修复」变为「**专项验收 10 条全部满足，建议正式接入**」。在正式接入前，发布结论仍按阻断处理（阻断原因从「无修复方案」变为「修复未进正式依赖」）。

**10.5.1 仍未关闭的发布门禁（不属于 P0-1 缺陷）**：R8 装机门禁已通过——首轮发现 release 启动即 `IllegalAccessError: Class kotlin.sequences.d extended by class ic2 is inaccessible`（`optimization.packageScope` 含 `kotlin.**` 导致重打包跨包继承），收窄为 `setOf("androidx.**")` 后复验通过，代价是 release 体积由 38,836,178 B 增至 42,229,790 B（相对基线 +10.29%），需审批确认；依赖 CVE 联网审计已执行（153 个最终解析组件，仅 `guava 33.3.1-android` 与 FFmpeg 6.1.4 命中且不可达，无阻断级）；180 分钟真实回放已补测通过（41.1 min、324,000 帧、末帧 PTS 10,799.966 s），并已补跑全量资源采样轮（`fix180s2`，41.0 min、2,248 个采样点，`native_peak` 31,484 KB / `graphics_peak` 86,352 KB / `pss_peak` 301,431 KB / `FD 108→163`，各项均不高于 97 分钟轮）；release 包内真实创作/导出链路已在同一签名包内跑通；相册播放与剪映导入已实测通过（97 min 2.69 GB 与 180 min 5.18 GB 成片在华为视频正常播放、跨 2 GB/4 GB 偏移 seek 与片尾结束均正常，剪辑类应用识别时长并成功导入时间轴；限制为剪映内大文件预览播放与剪映再导出未做）；升级/回滚覆盖安装仅完成「备份 → 卸载 → `adb install -t` 重装 → `tar -xf` 还原数据」链路，跨签名真实升级因签名不同无法共存。真实 `ENOSPC`、相册发布失败直接注入、16 KB 运行时行为仍为等价覆盖或未验证。逐项见 `13-p0-1-validation.md` §12。

## 2. 环境与设备限制（影响结论范围，非缺陷）

| ID | 类别 | 事实 | 影响 | 处理 |
| --- | --- | --- | --- | --- |
| E1 | B | 主测试设备改为 **iQOO Neo10（V2463A，Android 17 / API 37，SM8750，arm64-v8a）** | 现有 B 类数据分两组：`neo*` 为 iQOO Neo10（主设备，用于 T1/T2/T3 结论），`p720*/p1080*/sampleB_*` 为 NOH-AN00（辅助），跨设备不做定量比较 | 报告分列，不合并统计 |
| E2 | B | 跨设备不做直接性能回退定量比较 | 替代设备数字仅用于绝对阈值参考与回归相对趋势 | 报告中分列，不合并统计 |
| E3 | C | release 包无签名配置，且设备已装签名不同的旧包 | 需临时密钥 + 备份/卸载才能装机，且覆盖安装无法用 `-r` | 已用一次性密钥完成 R8 装机门禁（首轮暴露 `packageScope` 崩溃，修复后通过）；旧包与数据已备份还原 |
| E4 | C | 依赖 CVE 审计未联网检索 | 安全审计不完整 | **已执行**：153 个最终解析组件经 OSV 查询，仅 `guava 33.3.1-android`、FFmpeg 6.1.4 命中且判定不可达（`08-release-validation.md` §4.1） |
| E5 | A/B | **iQOO Neo10 系统冻结**：无可见界面的进程会被系统冻结（`dumpsys` `isFrozen=true`、47 线程全部 `wchan=do_freezer_trap`、`oom_score_adj=0`、`curProcState=4` FGS），冻结期间 MediaCodec 编码完全停摆（`neo720_5m` 首次两轮分别在 51.6 s / 46.0 s 媒体位置停住，`.partial` 不再增长） | 门禁测试用 `am instrument` 直跑、无 Activity，属**测量环境**问题；解除冻结（`am start` 拉起主界面）后同一轮 6 秒内由 46.0 s 推进到 207.0 s 并 `done`，证明**不存在引擎死锁**。但 FGS 状态下仍被冻结，需在 V4「锁屏/后台导出」项用真实前台服务导出复核是否同样受影响 | 已规避：`run_matrix.py` 每轮 `am instrument` 后 3 秒由 shell `am start` 拉起主界面；另设 `svc power stayon true`、`screen_off_timeout` 最大化、`cached_apps_freezer=disabled`。原始轮次保留为 `neo720_5m_freezeA/ freezeB`。**2026-12-12 复现于常规仪器化套件**：`ExportCoordinatorEngineTest#repeatedExportsKeepResourcesBounded` 在第 1 轮结束后的 `Thread.sleep` 期间被冻结（`isFrozen=true`、`rssProcState=4`、`lastActivityTime=-10m52s`），冻结约 10 分钟完全无进展，`am start` 拉起主界面后同一进程立即继续并跑完剩余用例。因此「只有门禁测试会被冻结」不成立，**所有**仪器化长套件都须保持主界面可见；被冻结污染的采样（FD 126→137→211、graphics 204→192→21444）记为无效并重跑 |
| E6 | A | **`POST_NOTIFICATIONS` 未被授予**：adb 安装的 debug 包 `dumpsys package` 显示 `POST_NOTIFICATIONS: granted=false`（`FOREGROUND_SERVICE*` 三项均 `granted=true`），导致 `ExportCoordinatorEngineTest#notificationReportsRealProgressDuringExport` 首轮报「通知未出现：[]」 | 属**测量环境**问题，非产品缺陷：正式流程由 App 运行时申请该权限 | 已核实：`pm grant … POST_NOTIFICATIONS` 后同一用例 `OK (1 test)`（9.17 s）；后续涉及通知断言的用例先授权再跑 |
| E7 | A | **10.4 夹具 `b.mp4` 不在主设备上**：`files/g104/` 里已有 10.5 的 `sampleB.mp4`（152,038,456 B / 423.299 s），但没有 10.4 的 `b.mp4`（150,125,644 B）；`Gate104ReliabilityTest` 硬依赖 `b.mp4` | 10.4 可靠性门禁在 10.5 复跑需要同名夹具；硬链接被 SELinux 拒绝（`link()` 返回 EACCES），只能复制 | 已用 `sampleB.mp4` 复制出 `b.mp4` 作为**兼容别名**（同源真实回放，同一 `startUs`/片长窗口）。文件字节数与原 10.4 夹具不同，故门禁结论按「同源不同切片封装」复跑，不宣称与 10.4 字节级同构 |
| E8 | A | **熄屏后设备进入 suspend，观察窗被拉长**：`exportKeepsProgressingWhileScreenOff` 请求熄屏 15 s，实测 `elapsedMs=69834`（`elapsedRealtime` 含深睡时间），期间无法取中途进度采样 | 只能给出「熄屏期间任务完成（`Saved`）」的终态证据，**不能**声称「熄屏期间进度逐秒单调推进」 | 结论按终态判定；如需中途采样，应加 `PARTIAL_WAKE_LOCK` 或缩短观察窗后重测（列入 `07` §12） |

## 3. 测量工具缺口（已修或待修）

| ID | 类别 | 事实 | 状态 |
| --- | --- | --- | --- |
| T1 | 工具 | `run_matrix.py` 曾把 `hashlib` 对象写入 `out_sha256` 列（写入 `<sha256 HASH object>`） | **已修**（改 `digest.hexdigest()`）；已产出的行由暂存产物回填真实 SHA-256 |
| T2 | 工具 | 门禁测试直连 `Media3ExportEngine`，不经 `ExportCoordinator`，因此 `ExportCoordinator` 的阶段日志在门禁轮次中不出现 | **已补**：在 `CompositionGateTest` 内加 `stage=composition_built/started/first_frame/done` 日志（纯日志，不改行为）；已重建 APK，需重装后补测取证 |
| T3 | 工具 | Media3 公共 API 不暴露 decode/composite/encode 子段耗时 | `decode/composite/encode` 细分一律标 **N/A**，不伪造 |
| T4 | 工具 | 资源采样线程每秒 `Debug.getMemoryInfo` 有可观测开销 | **已量化**（`05-resource-samples.csv`）：采样组 21,883 / 23,180 / 20,183 ms（中位 21,883，极差 14.8%），无采样组 22,688 / 20,365 / 20,298 ms（中位 20,365，极差 11.8%）。中位差 **+7.5%**，但组内波动更大，无法与噪声区分 | **按规则分离**：性能基准（T1/T2）一律只取**无采样轮**，资源诊断单独执行；资源行不参与吞吐结论 |
| T5 | 工具 | `run_matrix.py` 的 `adb logcat -d` 偶发整段返回空：`neo1080_5m` r2/r3 因此 `elapsed_ms`、编码器与产物字段全空。**该两轮实际已完成**——instrument `OK (1 test)`、journal=`done`、设备侧产物 89,852,753B / 89,740,747B。手工同参数复现正常（`elapsedMs=28977 state=done`），故属 harness 取证失败而非引擎问题 | **已修**：logcat 空结果重试 3 次；每轮把 instrument stdout/stderr 落盘 `<id>-instrument.txt`；无日志时 `state=no_log` 并记录 `logcat_len`。异常两轮已保留为 `neo1080_5m` r2a/r3a 并按原参数重跑 |
| T6 | 工具 | `killDuringWrite` 的注入判据依赖「连续 3 次 250ms 轮询都观察到输出超过 512KB 且继续增长」。iQOO Neo10 上 3 s 片长越过阈值后不足 750 ms 就写完，**首次尝试未触发杀进程**（`OK (1 test)`、`state=done`、产物 763,386 B） | 属**测试侧注入窗口**问题，非产品缺陷；同一门禁在 10.4 的 NOH-AN00（较慢）可稳定触发 | 不改判据、不改生产代码，仅把 `-e durationMs` 调到 30000 给足写入窗口后命中（`killProcess bytes=1685726 elapsedMs=1251`）。未触发的 `g105d` 与命中的 `g105f` 两次尝试都保留在 `07` §5 |

## 4. 素材侧问题（源固有，不计为幕刻缺陷）

| ID | 事实 | 处理 |
| --- | --- | --- |
| S1 | 真实回放 HLS 下载时 ffmpeg 报 `corrupt input packet in stream 0` 与 5 处 `Non-monotonic DTS` | 属源流问题；报告中与幕刻引入误差分开陈述，同步判据以「源内标记位置」为基准 |
| S2 | `long.mp4` 与 `live_full.mp4` 为 540×960 竖屏 20fps、码率较低 | 分辨率低于输出目标，属于放大路径，性能数字偏乐观；报告中注明源规格 |
| S3 | 真实大文件（5.2 GB / 2.1 GB / 150 MB）不入 Git | 仅本机 `/tmp/p105` 与设备 `files/g104/`，以 SHA-256 + URL 台账追溯 |

## 5. 性能观察（待解释）

| ID | 类别 | 事实 | 状态 |
| --- | --- | --- | --- |
| P1 | B | `p1080_5m` 三轮 162,548 / 163,649 / 122,114 ms，组内极差 25.6%，第 3 轮快 25% | 记录在案（thermal=0、电池 30℃，非热降频）；已排 `p1080_5m_rep` 三轮复跑并列保留，不重跑筛数据。若复跑无法复现，结论按「波动来源未定，取最坏值保守判定」 |
| P2 | B | `neoMid_720` 原组 22,813 / 33,480 / 25,479 ms（41.9%） | 已按合规复跑 `neoMid_720_rep`：21,434 / 21,889 / 22,183 ms（3.5%），慢轮未复现。新旧两组均保留，按最坏值保守判定 |
| P3 | A | **音画差 = 视频 floor 取帧的系统性量化偏差**，上限 = 源帧间隔。L2 实测 Mid −37.4 ms、Tail −48.4 ms（源 20 fps → 50 ms 网格），Tail 距 T5 目标仅 1.6 ms | 见 `06-sync-and-drift-report.md` §6。**T5 通过结论仅在源帧率 ≥20 fps 时成立**；若改用 ≤15 fps 素材同构造会超过 50 ms 目标。改造取帧策略需授权且触及 10.4 冻结构造 |
| P4 | B | **连续导出资源回收的判定口径需要区分冷启动**：3 轮 × 3 采样点实测，第 1 轮 FD 126 → 144 → 198（12 s 内未回落），第 2、3 轮 212 → 210 完全持平、Graphics 21,592 KB 持平、线程 49 → 50、PSS 132,114 → 142,478 KB（+7.9%） | 第 1 轮含 Media3/EGL/相册/帧缓存首次初始化，用「r1 12 s vs r3 12 s」比较测的是冷启动收敛速度而非泄漏（旧断言两次失败：`[126,137,211]`、`[126,128,208]`，原始数据全部保留；判定改为**热态 r2→r3** 比较（FD 容差 8、线程容差 8、PSS ≤1.5×），通过；冷启动轮「12 s 内未回落」作为独立事实记录。**未证明无泄漏**：仅 3 轮 1 次运行，线程 +1/轮与 PSS +7.9% 不足以定论，需 8–10 轮 + heap dump。<br>**10 轮复验（2026-12-13，`-e resourceRounds 10`；用例新增该参数，默认仍为 3 轮，阈值未放宽）**：用时 138.079 s，`OK (1 test)`。热态 9 个采样点 FD 恒为 112（0 增长）、线程 33→35（+2，容差 8）、PSS 92,624→92,573 KB（−0.06%）、graphics 恒定 1,660 KB；native 非单调（峰值 18,780 KB 在第 4 轮，第 10 轮 16,968 KB），未随轮次单调增长。判定：**10 轮内未发现 FD / 线程 / PSS 线性泄漏**；未做 heap dump，native 抖动来源未逐个归因 |

## 6. A 类正确性发现（非阻断，需跟进）

| ID | 事实 | 证据 | 判定与处置 |
| --- | --- | --- | --- |
| A1 | **1080p 纯弹幕引擎一致性偏差 5 px（容差 4 px）**：`ExportEngineParityTest#media3EngineMatchesLegacyAcrossSizes` 在 1920×1080 断言失败 | legacy `textBox` top=773、Media3 top=768，left/right/bottom 完全一致；`meanAbsDiff` 通过。同用例连跑两次数值完全一致（非抖动）。1280×720 与其余 9 个用例通过 | Media3 经 GL Surface 绘制文字相对 legacy Bitmap/Canvas 路径在 1080p 顶部边界差 5 px，疑为抗锯齿边缘阈值差异，底部一致。生产路径只用 Media3，故不影响成片正确性；**未修改断言或容差**，列为 A 类非阻断待查。<br>**2026-12-13 复验（NOH-AN00 / API 31）**：同一用例实测 drift `0 / 0 / 1 px`（640×360 / 1280×720 / 1920×1080），三项均 ≤4 px 容差，用例通过，**本机不复现 5 px**。结合 `textBoxIn` 以固定容差 `colorDistance <= 24` 判定背景、失败时 `meanAbsDiff` 仍通过这两点，5 px 更可能是文字边缘抗锯齿像素在更大画布下的边界判定差异，而非渲染位移。结论仍为 A 类待查：历史失败记录未标注设备，须在 API 37 设备复跑同一用例才能定论，本机结果只证明 API 31 通过 |

## 7. 功能与范围限制（非本阶段缺陷）

| ID | 事实 |
| --- | --- |
| F1 | 180 分钟场景依赖 `live_full.mp4`（243.6 分钟真实回放），本轮具备执行条件；若未跑完则明确标「未验证」，不以 97 分钟结果外推 |
| F2 | 长素材中段/尾段短片（L2）只证明 Seek 与时间映射，不证明持续编码累计漂移；漂移结论只取 L1 与 L3 长时连续合成 |
| F3 | 相册播放与剪映导入已实测通过（2026-12-13，`13-p0-1-validation.md` §12 第 7 项）；语音识别、绿幕/蓝幕实际抠像仍需人工验证，无法自动化，作「待人工验证」 |
| F4 | ASR 字幕、批量导出（11.7）、AI 业务不在本阶段范围，未实现也未验证 |
| F5 | VFR 输入、非 AAC 音轨拒绝等边界行为的**产品级**表现取决于 UI 层校验，本轮仅验证引擎级行为 |
