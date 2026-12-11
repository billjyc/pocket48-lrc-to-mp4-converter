# Phase 9.2 · Media3 生产渲染引擎迁移实施报告

> 对应需求：`docs/roadmap/muke-next/requirements/Phase9.2_Engine_Migration.md`
> 设计文档：`01-migration-design.md`
> 验证设备：OPPO PGFM10（`Q8798X794L65TS9P`），Android 16 / API 36，MT6985，arm64-v8a

## 1. 实现摘要

在 Phase 9 稳定管线之后引入可切换的导出引擎接缝，`ExportCoordinator` 在**任务提交时**读取内部开关并固定引擎快照，运行中不再变化。旧引擎（`Mp4Exporter` + `EncoderSurface`）行为与代码路径完全不变并保持为默认；Media3 引擎复用同一份 `ExportPlan`、`CommentRenderer`、`RenderTimeline` 与时间映射，只替换「渲染 + 编码 + 封装」这一段。

未改动：LRC 解析、`VideoStyle`/`ExportClip` 时间轴、草稿与模板、相册发布、前台服务契约、`applicationId` 与签名配置。

## 2. 修改文件清单

新增（生产）：

- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ExportEngineKind.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/ExportEngine.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/LegacyExportEngine.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/Media3ExportEngine.kt`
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

### 4.2 双引擎画面对比（8 s，同一 `ExportPlan`）

| 尺寸 | 文字框偏移 | 平均像素差 | 旧引擎体积 | Media3 体积 | 体积比 |
|---|---|---|---|---|---|
| 1280×480 | 0 px | 0.094 | 308,701 B | 792,637 B | 2.57× |
| 1280×720 | 0 px | 0.058 | 314,074 B | 800,594 B | 2.55× |
| 1920×1080 | 1 px | 0.052 | 605,564 B | 1,206,097 B | 1.99× |

平均像素差 < 0.1（0–255 尺度），可视为渲染一致；体积差异为已知且已批准的方案 B 结果。

### 4.3 未执行

- `./gradlew :app:connectedDebugAndroidTest`：本机不可用，改为手动 `adb install` + `am instrument`，等价用例已按上表执行。
- 导出过程中被系统低内存杀死（当前只验证了「任务记录存在但进程已死」的恢复路径，未验证编码中途被杀）。
- 通知栏进度与取消按钮的交互（服务链路已跑通，通知点击未人工核对）。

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

尚未在 UI 或产品说明中体现体积差异（用户已批准方案 B，提示范围待确认）。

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
- [x] 开关回退路径存在，默认 `Legacy`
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
- [x] 仅 debug 可见的引擎切换入口，release 不含该组件
- [ ] 真实后台服务被杀与重启恢复
- [ ] 体积差异的用户可见说明

## 9. 后续建议

1. 用调试入口在真机上做一段时间的 Media3 小范围启用，重点观察长片体积与发热，再评估默认值切换。
2. 补齐编码中途被系统杀死、通知栏交互的用例。
3. 按方案 B 决定体积提示的落地位置（导出前提示、产品说明或设置页）。
