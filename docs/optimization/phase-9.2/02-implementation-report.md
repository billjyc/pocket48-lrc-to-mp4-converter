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
- `app/src/androidTest/java/.../data/export/engine/ExportEngineParityTest.kt`（仪器化，7 例）
- `app/src/androidTest/java/.../data/export/ExportJournalTest.kt`（仪器化，3 例）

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

### 4.2 双引擎画面对比（8 s，同一 `ExportPlan`）

| 尺寸 | 文字框偏移 | 平均像素差 | 旧引擎体积 | Media3 体积 | 体积比 |
|---|---|---|---|---|---|
| 1280×480 | 0 px | 0.094 | 308,701 B | 792,637 B | 2.57× |
| 1280×720 | 0 px | 0.058 | 314,074 B | 800,594 B | 2.55× |
| 1920×1080 | 1 px | 0.052 | 605,564 B | 1,206,097 B | 1.99× |

平均像素差 < 0.1（0–255 尺度），可视为渲染一致；体积差异为已知且已批准的方案 B 结果。

### 4.3 未执行

- `./gradlew :app:connectedDebugAndroidTest`：本机不可用，改为手动 `adb install` + `am instrument`，等价用例已按上表执行。
- 通过 `ExportCoordinator` → `ExportService` → 相册发布的**完整生产路径**双引擎端到端回归（开关默认 Legacy 且不暴露 UI，需人工改 DataStore 值或另加调试入口）。
- 字体族切换（SansSerif/Serif/Monospace）、B/I/U 组合、模板草稿的逐项真机核对（本次覆盖默认字体与昵称加粗）。
- 进程被杀后的恢复验证（`restore()` 已有既有逻辑，本次未改动其分支）。
- 1 分钟 / 5 分钟时长的独立用例（已由 8 秒矩阵与 30 分钟长片覆盖两端，中间档未单独跑）。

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
- [ ] 全生产路径（含前台服务与相册发布）双引擎端到端回归
- [ ] 字体族 / B/I/U / 模板草稿逐项真机核对
- [ ] 进程被杀后的恢复验证
- [ ] 体积差异的用户可见说明

## 9. 后续建议

1. 增加一个仅调试可见的引擎切换入口（或 BuildConfig 开关），完成全生产路径双引擎回归后再评估默认值。
2. 补齐字体族、B/I/U、模板草稿、进程重启恢复的仪器化用例。
3. 按方案 B 决定体积提示的落地位置（导出前提示、产品说明或设置页）。
4. 清理设备 `Movies/MuKe/` 下 Phase 9.1 的剪映验证样片。
