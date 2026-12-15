# Phase 9.2 · Media3 生产渲染引擎迁移设计

> 依据 `requirements/Phase9.2_Engine_Migration.md` 与 Phase 9.1 实测结论。
> **状态：负责人已批准三项变更（依赖转 `implementation`、`ExportJournal.Record.engine`、体积方案 B），接缝与候选引擎已落地。负责人已决定切换默认引擎为 Media3（保留旧引擎与内部回退开关）。**

## 1. 门禁状态

Phase 9.1 八项门槛全部闭环（详见 `../phase-9.1/05-render-engine-selection.md`）：

| 门槛 | 结果 |
|---|---|
| 功能完整 / 时间映射 / 画质 / 30 分钟稳定 / 配置隔离 / 旧引擎回归 | ✅ |
| 剪映兼容 | ✅（人工实测：无绿边、无误抠、差异轻微可接受） |
| 取消及资源释放 | ⚠️ 行为已查明，需适配层补清理 |

## 2. 迁移边界

**改**：导出管线内部的"渲染 + 编码 + 封装"实现。
**不改**：LRC 解析、`VideoStyle`/`ExportClip` 时间轴、`CommentRenderer`、`RenderTimeline`、`ExportRange`、草稿/历史/相册发布、UI 流程、`ExportService` 前台服务契约。

即：`ExportCoordinator.encodeAndPublish()` 之后的那一段换成可切换实现，其余复用。

## 3. 架构方案

### 3.1 新增接缝

实际落地（与设计初稿的差异已标注）：

```text
domain/model/ExportEngineKind.kt           （新增枚举 Legacy / Media3 + restore 回落）
data/export/engine/ExportEngine.kt         （新增接口，落在 data 而非 domain）
    suspend fun encode(file: File, plan: ExportPlan, images: BackgroundImageFiles?, onProgress: (Int) -> Unit)

data/export/engine/LegacyExportEngine.kt   → 委托现有 Mp4Exporter（原样保留）
data/export/engine/Media3ExportEngine.kt   → 新实现（Media3 只出现在此文件）
data/settings/ExportEngineSwitch.kt        → DataStore 内部开关，默认 Media3
```

差异说明：接口签名需要 `File` 与 `BackgroundImageFiles`（Android 类型），放进 Domain 会违反"Domain 禁止依赖 Android"，故落在 `data/export/engine/`。`ExportCoordinator` 构造器直接注入两个实现并按快照选择，未新增 `@Binds`——两个实现同时存在、运行期按任务选择，`@Binds` 单绑定无法表达，避免空转抽象。

### 3.2 引擎选择与快照

- `EngineSwitch`（Data，读 DataStore）：取值 `Legacy` / `Media3`。
- `ExportCoordinator.submit()` 在**提交时**读一次开关，把 `engine` 写入 `ExportJournal.Record` 快照并固定该任务使用的实现；运行中不切换。
- `restore()` 按 `record.engine` 恢复；旧记录无该字段时按 `Legacy` 处理（向后兼容，不迁移历史作品）。
- 回退：把开关改回 `Legacy` 即可，旧实现与 `EncoderSurface` **不删除**。

### 3.3 时间映射契约

```text
Media3 presentationTimeUs = 输出时间轴（从 0 起）
projectTimeUs = plan.clip.startUs + presentationTimeUs     // 偏移只应用一次
```

`Presentation.createForWidthAndHeight(plan.style.size)` 固定输出尺寸，禁止被输入图片尺寸覆盖；帧率由 `EditedMediaItem.Builder.setFrameRate(plan.clip.frameRateFps)` 指定，与旧引擎一致。

### 3.4 取消语义（关键）

Phase 9.1 实测：`Transformer.cancel()` 不回调 `onCompleted`/`onError`，且留下已写入字节的残片（实测 1,007,250 字节）。

适配层必须实现状态机：

```text
用户取消 → markCancelling(id) → 协程取消 → media3Engine 收到 CancellationException
  → NonCancellable { transformer.cancel(); 轮询等待写入停止; file.delete(); 复核不存在 }
  → 状态置 Cancelled（不伪造 Failed）
```

不得依赖 Media3 回调判断取消完成。实测两个必须遵守的细节（均已写入实现）：

1. `Transformer.cancel()` 后仍会继续写出残片，删除必须轮询文件大小直至稳定（100 ms 采样，最多 3 s），删除后再次确认未被重新创建。
2. `withContext(NonCancellable + X)` 的**块会执行**，但返回时向已取消的父协程恢复仍会抛 `CancellationException`，从而跳过同一 `catch` 中其后的语句。整段清理必须包在**同一个** `withContext(NonCancellable) { ... }` 内，其余派发作为其内层。

### 3.5 进度映射

- `Transformer.getProgress(ProgressHolder)` 必须在应用 Looper 上轮询（250ms）。
- 进度未知阶段（准备图片、等待首帧、封装尾段）**只上报阶段**，不伪造百分比。
- 对外仍是现有的单调 0~100 整数契约，重复上报需去重。
- 首帧产出后进入编码阶段，按 `progress * 100` 映射。

### 3.6 资源与线程

- `Transformer` 在应用主 Looper 创建与 `start/cancel`；渲染与编码在其内部线程。
- `CanvasOverlay` 复用同一个 `CommentRenderer` 实例，布局走 `LruCache`，**不新建 Bitmap、不生成中间弹幕 MP4**。
- 每帧 `PorterDuff.CLEAR` 后重绘；后续可选优化：`RenderTimeline.needsRedraw` 为 false 时跳过绘制，需先验证 Media3 是否复用同一 Bitmap。

## 4. 三项变更（已批准并落地）

| 项 | 内容 | 影响 | 实测 |
|---|---|---|---|
| A. 依赖 | `media3-transformer/effect/common` 由 `debugImplementation` 改为 `implementation` | Release APK 增大约 3 MB | **实测 +3,174,436 B（+51.7%）：6,144,246 → 9,318,682 B**；Release APK 内含 14 个 `res/*.glsl` |
| B. 数据结构 | `ExportJournal.Record` 增加 `engine` 字段 | 仅导出日志，旧记录缺省按 `Legacy`，**不涉及草稿与历史作品迁移** | 已落地 |
| C. 体积策略 | 采用方案 B（见 §5） | 用户存储占用增加 | 已批准 |

## 5. 体积策略（已决策：方案 B）

| 方案 | 做法 | 预期体积 | 风险 | 结论 |
|---|---|---|---|---|
| A | 自实现 `Codec.EncoderFactory` 接管码率 | 与基线接近 | 需自行处理编码器选择与能力校验 | **否决**（自定义编码器工厂复杂度高） |
| **B（采纳）** | 接受 Media3 默认码率 | +22%~49%（30 分钟样例多 41.6 MB） | 用户存储占用上升，但切换引擎对用户不可见 | **已由负责人采纳** |
| C | 不迁移，保留旧引擎 | 1.0× | 放弃 9.1 性能收益与 Phase 10 复用 | 否决 |

Phase 9.1 已实证 `VideoEncoderSettings.setBitrate()` 无效（300 kbps → 685,627 B，6 Mbps → 703,641 B，仅差 2.6%；`CodecDbLite` 开关无影响），故方案 A 是唯一能真正对齐体积的路径。负责人评估后选择方案 B，接受体积回退。

**已决策（最终）**：不做用户可见的体积提示。引擎切换是内部实现细节，用户应无感知；导出结果页、历史页与设置页均不新增说明文案。

## 6. 实施步骤与进度

| 步骤 | 内容 | 状态 |
|---|---|---|
| 1 | `ExportEngine` 接口 + `LegacyExportEngine` 抽取（行为零变化） | ✅ 已落地 |
| 2 | `media3` 转 `implementation`；`Media3ExportEngine` 实现渲染 + 编码 + 进度 + 取消清理 | ✅ 已落地，Debug/Release 均编译通过 |
| 3 | `ExportEngineKind` + `ExportJournal.Record.engine` + `ExportEngineSwitch` + 快照固定 | ✅ 已落地 |
| 4 | 体积策略 spike（方案 A） | ⛔ 按决策取消，改为方案 B |
| 5 | 全量回归（JVM 单测 / Lint / Debug+Release / 真机双引擎矩阵） | 🔄 静态部分已完成，真机待跑 |
| 6 | 切换默认引擎（开关默认 `Media3`，保留 `Legacy` 回退） | ✅ 已切换并验证默认提交走 Media3 |

## 7. 验收标准

- 旧引擎可独立工作，开关回退有效。
- 1/5/30 分钟、1280×480/720P/1080P、零及非零起点全部通过，耗时回退 ≤ 5%。
- 取消后无残留文件、无残留 MediaStore 记录。
- 配置快照隔离、进程重启恢复、失败重试可用。
- 内存、热状态、画质与剪映兼容复测通过。

## 8. 风险

1. `@UnstableApi` 随版本漂移，需锁定 1.11.1 并集中在 `data/export/engine/Media3ExportEngine.kt` 内，禁止扩散。
2. 体积策略若最终选 B，需产品侧接受存储增长（已采纳，见 §5）。
3. 本阶段不删除原生引擎；删除需另立任务并经稳定性验证批准。
4. Media3 的 `Transformer` 只能在创建它的应用线程上访问；后续任何改动（含新增效果或参数）都必须在主线程调用，否则抛 `Accessed on the wrong thread`。

## 9. 实施期发现并修复的缺陷

| # | 现象 | 根因 | 修复 |
|---|---|---|---|
| 1 | 真机首跑抛 `IllegalStateException: Transformer is accessed on the wrong thread` | `transformer.addListener()` 在非主线程调用 | `awaitCompletion` 整体切到 `Dispatchers.Main.immediate` 后再注册监听 |
| 2 | 自定义图片背景导出失败，报 `Asset loader error` | `BackgroundImageFiles` 存储文件名不带扩展名，Media3 的 `DefaultAssetLoader` 依赖扩展名判定 MIME 类型 | 导出前按文件头嗅探格式（png/jpg/webp/heic）复制为带扩展名的 `cacheDir/engine-bg-*.ext` 临时文件，任务结束删除 |
| 3 | 取消后输出残片始终残留（实测 1.2~1.6 MB） | `withContext(NonCancellable + main)` 返回时向已取消父协程恢复会再次抛取消异常，后续删除语句被跳过；且 `cancel()` 后 Media3 仍会继续写 | 清理整段包进单个 `withContext(NonCancellable)`；删除前轮询等待写入停止，删除后复核 |
