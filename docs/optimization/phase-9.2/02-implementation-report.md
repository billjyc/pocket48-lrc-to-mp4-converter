# Phase 9.2 · Media3 生产渲染引擎迁移实施报告

> 对应需求：`docs/roadmap/muke-next/requirements/Phase9.2_Engine_Migration.md`
> 设计文档：`01-migration-design.md`
> 验证设备：OPPO PGFM10（`Q8798X794L65TS9P`），Android 16 / API 36，MT6985，arm64-v8a

## 1. 实现摘要

在 Phase 9 稳定管线之后引入可切换的导出引擎接缝，`ExportCoordinator` 在**任务提交时**读取内部开关并固定引擎快照，运行中不再变化。旧引擎（`Mp4Exporter` + `EncoderSurface`）代码路径完全保留，可通过调试入口回退；**默认引擎已切换为 Media3**。Media3 引擎复用同一份 `ExportPlan`、`CommentRenderer`、`RenderTimeline` 与时间映射，只替换「渲染 + 编码 + 封装」这一段。

未改动：LRC 解析、`VideoStyle`/`ExportClip` 时间轴、草稿与模板、相册发布、前台服务契约、`applicationId` 与签名配置。

## 2. 修改文件清单

新增（生产）：

- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ExportEngineKind.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/ExportEngine.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/LegacyExportEngine.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/Media3ExportEngine.kt`
  （后续修复：静态图片输入下 `Transformer.getProgress()` 恒报 100，改用弹幕层已渲染时间轴估算真实进度）
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/ExportEngineSwitch.kt`

修改（生产）：

- `gradle/libs.versions.toml`：新增 `media3 = 1.11.1` 及 transformer / effect / common 别名
- `app/build.gradle.kts`：media3 由 `debugImplementation` 改为 `implementation`
- `app/src/main/java/.../data/export/ExportCoordinator.kt`：引擎注入、快照、按引擎派发、终态记录带引擎
- `app/src/main/java/.../data/export/ExportJournal.kt`：`Record.engine` 字段 + 旧记录回落 `Legacy`
- `app/src/main/java/.../data/image/BackgroundImageFiles.kt`：新增 `path(image)`，供引擎读取背景图文件

新增（测试）：

- `app/src/test/java/.../domain/model/ExportEngineKindTest.kt`（JVM，2 例）
- `app/src/androidTest/java/.../data/export/engine/ExportEngineParityTest.kt`（仪器化，9 例）
- `app/src/androidTest/java/.../data/export/ExportJournalTest.kt`（仪器化，3 例）
- `app/src/androidTest/java/.../data/export/ExportCoordinatorEngineTest.kt`（仪器化，3 例）

新增（仅 debug）：

- `app/src/debug/AndroidManifest.xml`
- `app/src/debug/java/.../debug/DebugExportEngineReceiver.kt`
- `app/src/debug/java/.../debug/DebugExportEntryPoint.kt`

修改（测试）：

- `app/src/androidTest/java/.../experiment/JianyingSamplesTest.kt`：`@RequiresApi` → `@SdkSuppress`（修 Lint 错误）

## 3. 关键技术决策

1. **接口落在 data 层**：`ExportEngine.encode(file, plan, images, onProgress)` 需要 `File` 与 `BackgroundImageFiles`，放进 Domain 会引入 Android 依赖，违反分层约束。
2. **不用 `@Binds`**：两个实现需同时存在并在运行期按任务选择，单绑定无法表达；改由 `ExportCoordinator` 构造器直接注入。
3. **提交时快照**：`ExportEngineKind` 在 `submit()` 内读取一次，写入 `ExportJournal.Record` 并固定为 `Work.engine`，保证运行中切换开关不影响进行中的任务。
4. **体积按方案 B**：不自实现 `Codec.EncoderFactory`，接受 Media3 默认码率（见 §5）。
5. **背景图按扩展名暂存**：Media3 依赖扩展名判定 MIME，导出前按文件头嗅探格式并复制为 `cacheDir/engine-bg-*.ext`，任务结束删除。

## 4. 构建与测试结果

### 4.1 已通过

| 项 | 命令 / 方式 | 结果 |
|---|---|---|
| JVM 单元测试 | `./gradlew :app:testDebugUnitTest` | **60 例全部通过**（含新增 `ExportEngineKindTest` 2 例） |
| Lint | `./gradlew :app:lintDebug` | **BUILD SUCCESSFUL**，0 error |
| Debug 构建 | `./gradlew :app:assembleDebug` | 成功，44,626,427 B |
| Release 构建 | `./gradlew :app:assembleRelease` | 成功，9,318,682 B；含 14 个 `res/*.glsl` |
| 旧引擎回归 | `ExportEngineParityTest#legacyEngineStillProducesValidVideo` | 通过：H.264 / 无音轨 / 尺寸时长正确 |
| 三分辨率双引擎对比 | `#media3EngineMatchesLegacyAcrossSizes` | 通过，见下表 |
| 非零起点 | `#media3EngineHonoursNonZeroStartOffset` | 通过（startUs=120 s，弹幕正常绘制，时长 8 s） |
| 自定义图片背景 | `#media3EngineRendersCustomBackgroundInsideRegion` | 通过（区域外背景色不变，区域内绘制弹幕） |
| 进度契约 | `#media3EngineProgressIsMonotonicAndBounded` | 通过（非空、0..100、单调不减） |
| 取消清理 | `#media3EngineCancelLeavesNoOutput` | 通过（`job.join()` 后 5 s 内输出文件不存在，无残留缓存） |
| 30 分钟长片 | `#media3EngineSurvivesThirtyMinutes` | 通过，**351.0 s / 205,854,814 B / 堆峰值 11,465 KB** |
| 导出日志引擎快照 | `ExportJournalTest` | 3 例全部通过（写读回、缺字段回落、未知值回落） |
| 字体族 × 文本格式 | `ExportEngineParityTest#bothEnginesAgreeOnFontFamilyAndTextFormats` | 6 组合（3 字体 × 普通/粗斜下划线）全部通过，偏移 ≤ 1px，平均像素差 ≤ 0.14 |
| 1 / 5 分钟档位 | `#media3EngineHandlesOneAndFiveMinuteRanges` | 通过（尺寸、帧率、时长、无音轨均符合契约） |
| 生产路径端到端（Media3） | `ExportCoordinatorEngineTest#media3EngineCompletesFullExportWithSnapshot` | 通过：`ExportRepository.submit` → `startForegroundService` → `ExportService` → 编码 → 相册 → `Saved`；**提交后切换开关为 Legacy，本任务仍记录 `Media3`（快照生效）** |
| 生产路径端到端（旧引擎） | `#legacyEngineCompletesFullExport` | 通过：真实前台服务链路，`Saved`，日志记录 `Legacy` |
| 进程重建恢复等价 | `#restoreMarksActiveRecordAsInterrupted` | 通过：`active` 记录在 `restore()` 后标记为 `Interrupted` |
| 调试引擎切换入口 | `app/src/debug` 广播 `DEBUG_EXPORT_ENGINE` | 真机验证：回读 `Legacy` → 写 `media3` → 回读 `Media3` → 恢复 `Legacy` |
| 模板草稿 + 自定义背景 + 非零起点 | `ExportEngineParityTest#bothEnginesAgreeOnCustomBackgroundWithOffset` | 通过：1920×1080、起点 30 s、自定义背景与区域裁剪，双引擎平均像素差 0.65 |
| 真实进程杀死后恢复 | `adb`：写入 `active` 记录 → `am force-stop` → `am start` | 通过：重启后日志变为 `interrupted`，`engine=Media3` 保留 |
| 编码中途被杀死 | `ExportKillProbeTest` + 外部 `am force-stop`（见 §4.5） | 通过：残余 5,798,352 B 中间文件在重启后被清除，状态 `active` → `interrupted`，相册无残留记录 |
| 通知栏进度 | `ExportCoordinatorEngineTest#notificationReportsRealProgressDuringExport` | 修复后通过：采样 `[5, 10, 20, 25]`，单调且落在 1..99 |
| 取消按钮（通知同名路径） | `#cancelsRunningExportAndLeavesNoResidue` | 通过：状态 `Cancelled`、无中间文件、相册无记录 |
| 通知点击跳转 | 真机下拉通知栏 + `uiautomator` + `input tap` | 通过：前台落回 `MainActivity`，导出任务未被打断 |
| 通知内「取消」按钮 | 真机点击通知按钮 | 通过：`status=cancelled`、无中间文件、无相册记录、`engine=Media3` |
| 前台服务抗误杀 | `adb shell am kill` | 进程未被杀（PID 不变），前台服务保护生效 |
| 发布阶段被杀的相册残留 | `#restoreDeletesPendingGalleryRecordLeftByKilledProcess` | 通过：`IS_PENDING=1` 残留记录在 `restore()` 后计数为 0，状态 `Interrupted` |

### 4.2 双引擎画面对比（8 s，同一 `ExportPlan`）

| 尺寸 | 文字框偏移 | 平均像素差 | 旧引擎体积 | Media3 体积 | 体积比 |
|---|---|---|---|---|---|
| 1280×480 | 0 px | 0.094 | 308,701 B | 792,637 B | 2.57× |
| 1280×720 | 0 px | 0.058 | 314,074 B | 800,594 B | 2.55× |
| 1920×1080 | 1 px | 0.052 | 605,564 B | 1,206,097 B | 1.99× |

平均像素差 < 0.1（0–255 尺度），可视为渲染一致；体积差异为已知且已批准的方案 B 结果。

### 4.3 未执行

- `./gradlew :app:connectedDebugAndroidTest`：本机不可用，改为手动 `adb install` + `am instrument`，等价用例已按上表执行。
- 真实低内存回收（LMK）：`am kill` 被前台服务保护拦截（PID 不变），无法在不影响设备的前提下制造内核级内存压力；已用「编码完成但写入相册途中被杀」的等价场景覆盖最有价值的风险——`IS_PENDING=1` 残留记录的清理。
- 通知栏在真机上的「取消」操作只在 ColorOS 上点过一次，其他厂商 ROM 的按钮布局未核对。

## 4.6 通知进度缺陷与修复

真机采样发现：静态图片输入下 `Transformer.getProgress()` 从第一帧起就返回 `PROGRESS_STATE_AVAILABLE` + `100`，导致通知与界面进度条一启动即显示 100%，属于伪造百分比。

修复（[Media3ExportEngine.kt](file:///Users/xli62/AndroidStudioProjects/Lrctoccvideo/app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/Media3ExportEngine.kt)）：

- `DanmuOverlay` 记录最近一次绘制的输出时间轴位置 `renderedUs`；
- 仅当 `getProgress()` 落在 1..99 时才采用其值；
- 否则用「已渲染时长 / 总时长」估算，上限 99，由协调器在发布阶段补到 99 并进入终态。

修复后通知进度实测为 5 → 10 → 20 → 25，单调递增，不再是恒定 100%。

## 4.5 编码中途被杀验证步骤

`ExportKillProbeTest#submitLongExportForKillProbe` 带 `@Ignore`，仅手动执行：

```sh
# 1. 提交 60 秒导出并保持进程存活（后台运行）
adb shell am instrument -w -r \
  -e class com.pockt48.lrc_to_cc_video.data.export.ExportKillProbeTest#submitLongExportForKillProbe \
  com.pockt48.lrc_to_cc_video.test/androidx.test.runner.AndroidJUnitRunner

# 2. 约 6~8 秒后确认处于编码中：status=active、cache 有 comments-*.mp4、ExportService 运行
adb shell "run-as com.pockt48.lrc_to_cc_video cat no_backup/last_export.json"
adb shell "run-as com.pockt48.lrc_to_cc_video ls -l cache" | grep comments-

# 3. 模拟系统回收
adb shell am force-stop com.pockt48.lrc_to_cc_video

# 4. 重启应用，确认恢复
adb shell am start -n com.pockt48.lrc_to_cc_video/.MainActivity
```

实测结果：中途记录 `status=active, engine=Media3`，残留中间文件 5,798,352 B；重启后 `status=interrupted`、中间文件被清除、相册无未完成记录。

## 4.4 调试引擎切换入口

仅 debug 构建可用，位于 `app/src/debug/`（`DebugExportEngineReceiver` + `DebugExportEntryPoint`），已确认 release 合并清单与 dex 均不包含它们。

```sh
# 回读当前引擎
adb shell am broadcast -a com.pockt48.lrc_to_cc_video.DEBUG_EXPORT_ENGINE \
  -n com.pockt48.lrc_to_cc_video/.debug.DebugExportEngineReceiver

# 切换为 Media3（或 legacy）
adb shell am broadcast -a com.pockt48.lrc_to_cc_video.DEBUG_EXPORT_ENGINE \
  -n com.pockt48.lrc_to_cc_video/.debug.DebugExportEngineReceiver --es engine media3
```

开关只影响**新提交**的任务；结果通过 logcat 标签 `DebugExportEngine` 回显。未新增任何用户可见 UI。

`DebugExportEntryPoint` 同时供端到端测试使用：androidTest 源集不参与 Hilt 聚合处理，`@EntryPoint` 声明在测试源集不会被生成实现，因此统一放在 debug 源集。

## 5. 体积影响（方案 B，已批准）

| 项 | 数值 |
|---|---|
| Release APK 基线（HEAD） | 6,144,246 B（5.86 MiB） |
| Release APK 迁移后 | 9,318,682 B（8.89 MiB） |
| 安装包增量 | **+3,174,436 B（+3.03 MiB，+51.7%）** |
| 30 分钟成片 | 205.8 MB（旧引擎同条件约 164 MB，+41.6 MB） |

**产品决策（最终）**：不做任何用户可见的体积提示。引擎切换属于实现细节，用户应无感知；结果页与历史页均不新增说明文案，也不展示体积差异对比。

## 6. 实施中修复的缺陷

| # | 现象 | 根因 | 修复 |
|---|---|---|---|
| 1 | `IllegalStateException: Transformer is accessed on the wrong thread` | `addListener()` 在非主线程调用 | `awaitCompletion` 整体切到 `Dispatchers.Main.immediate` 后注册监听 |
| 2 | 自定义背景导出失败 `Asset loader error` | 背景图存储文件名无扩展名，Media3 依赖扩展名判定 MIME | 按文件头嗅探格式复制为带扩展名的临时文件 |
| 3 | 取消后残片永久残留（1.2–1.6 MB） | ①`withContext(NonCancellable + X)` 返回时向已取消父协程恢复会再抛取消异常，跳过后续删除；②`cancel()` 后 Media3 仍在写 | 清理整段包进单个 `NonCancellable`；删除前轮询写入停止，删除后复核 |

## 7. 已知风险

1. `@UnstableApi` 随 Media3 版本漂移，已锁定 1.11.1 并集中在 `Media3ExportEngine.kt`。
2. Media3 引擎体积显著大于旧引擎（2.0–2.6×），长片存储占用上升明显。
3. `Transformer` 只能在创建它的应用线程访问，后续任何改造都必须遵守。
4. 默认仍为旧引擎；在完成端到端生产路径回归前，不建议切换默认值。
5. 背景图每次导出需复制一次（最大 32 MB），属可接受的额外 I/O。

## 8. 验收清单

- [x] 旧引擎可独立工作（`legacyEngineStillProducesValidVideo`）
- [x] 开关回退路径存在，默认 `Media3`（可用调试入口切回 `Legacy`）
- [x] 未设置时默认 `Media3`；无法识别的值回落到默认值
- [x] 默认提交实测走 Media3 并成功保存
- [x] 任务提交时固定引擎快照，运行中不切换
- [x] 旧导出记录缺 `engine` 时回落 `Legacy`，不迁移草稿/历史作品
- [x] 三分辨率（1280×480 / 1280×720 / 1920×1080）画面与时间契约一致
- [x] 非零起点偏移语义正确（只应用一次）
- [x] 自定义图片背景与区域裁剪正确
- [x] 取消后无残留输出
- [x] 进度单调且不越界
- [x] 30 分钟长片可完成
- [x] 单元测试、Lint、Debug/Release 构建通过
- [x] 全生产路径（`ExportRepository` → `startForegroundService` → `ExportService` → 相册 → 终态）双引擎端到端回归
- [x] 字体族 / B/I/U 逐项真机核对
- [x] 模板草稿 + 自定义背景 + 非零起点组合核对
- [x] 真实进程杀死后的恢复验证（`active` → `interrupted`，引擎快照保留）
- [x] 编码中途被杀死：中间文件清理与状态恢复
- [x] 通知栏进度真实递增（修复了恒为 100% 的缺陷）
- [x] 取消路径（与通知按钮同一 `cancelIntent`）无残留
- [x] 通知点击跳转与通知内「取消」按钮真机验证
- [x] 前台服务抗 `am kill` 误杀
- [x] 仅 debug 可见的引擎切换入口，release 不含该组件
- [x] 体积提示：经产品决策不做用户可见提示（引擎切换对用户无感知）
- [x] 发布阶段被杀的相册残留（`IS_PENDING=1`）清理
- [ ] 真实低内存回收（LMK）场景

## 9. 后续建议

1. 用调试入口在真机上做一段时间的 Media3 小范围启用，重点观察长片体积与发热，再评估默认值切换。
2. 补齐真实 LMK 场景与更多厂商 ROM 的通知栏交互核对。
