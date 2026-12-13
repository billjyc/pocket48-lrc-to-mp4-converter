# P0-1 长视频合成 GL 同步对象泄漏 —— 修复候选方案（待授权）

- 阻断项来源：`09-known-issues.md` P0-1
- 状态：**候选方案，未实施**。本阶段不改 `app/src/main` 任何业务行为，待批准后再动。
- 冻结前提：不修改 `applicationId`、签名配置、`CompositionPlan` 的时间轴/几何映射规则、`CommentRenderer` 的弹幕布局规则。

## 1. 结论

**推荐「方案 A：单输入自定义合成器」，作为唯一真正消除根因的修复；以「方案 B'：分段视频合成 + 连续音频复用」为低风险过渡备选。**

| 方案 | 是否消除根因 | 是否触碰 10.4 冻结构造 | 音频/同步风险 | 工程量 | 建议 |
| --- | --- | --- | --- | --- | --- |
| A. 单输入自定义合成器 | 是 | 是（替换 `Composition` 多输入为单输入 + 自定义 `GlShaderProgram`） | 低（音频走单输入直通，同纯弹幕已验路径） | 中 | **推荐** |
| B'. 分段视频 + 连续音频复用 | 否（绕过） | 否（`composition()` 构造原样复用） | 低（音频整段直通不切） | 中 | 过渡备选 |
| C. Vendor Media3 源码 + 一行补丁 | 是 | 否 | 低 | 极高 | 排除 |
| D. 升级 media3 | 未知 | 否 | 低 | 极低 | **已实测排除**（1.12.0-rc01 同症） |

## 2. 根因（源码级定论）

泄漏点全部位于 `androidx.media3.effect`（1.11.1，已从本地 `-sources.jar` 提取核对）：

1. `TexIdTextureManager.onInputFrameProcessed(GlTextureInfo)`：
   ```java
   .onInputFrameProcessed(inputTexture.texId, GlUtil.createGlSyncFence())
   ```
   每消费一个合成帧就 `glFenceSync` 创建一个 GL fence。

2. `MultipleInputVideoGraph.onCompositionVideoFrameProcessorInputFrameProcessed(int textureId, long syncObject)`：
   ```java
   compositorOutputTextureReleases.get(textureId).release();
   compositorOutputTextureReleases.remove(textureId);
   queueCompositionOutputInternal();
   ```
   `syncObject` 参数**被丢弃、未 `GlUtil.deleteSyncObject()`**，违反 `OnInputFrameProcessedListener` 契约（「sync object 用后必须删除」）。

3. 对照：`DefaultVideoCompositor` 自己的输出 fence 在 `releaseOutputTextureInternal()` 里正确 `GlUtil.deleteSyncObject(syncObjects.remove())`，所以泄漏**不是合成器输出侧**，而是「合成器输出 → 合成 VFP 输入」这段的输入侧 fence。

4. `InputSwitcher` 只在 `INPUT_TYPE_TEXTURE_ID` 时实例化 `TexIdTextureManager`；单输入管线（`SingleInputVideoGraph`）的 VFP 输入是 `INPUT_TYPE_SURFACE` → `ExternalTextureManager`，**无此泄漏路径**。这解释了两个实测现象：
   - 纯弹幕/单输入不限时长、不泄漏；
   - 多输入 `Composition` 约 7~8 分钟（≈1.4 万帧，30 fps）后 `glFenceSync` 返回 0 → `glError: out of memory`。

5. `Native Heap` 线性增长（+1.4 MB/s）而 `Graphics`/`GL mtrack`/`EGL mtrack` 持平：fence 是驱动侧对象，不进 GL mtrack，与「每帧泄漏一个 fence」完全吻合。

结论：这是 **Media3 多输入合成管线的上游缺陷**，本项目侧无可用开关规避（已用 `overlayOff` / `noCache` / `nohold` 逐项排除本项目构造成分）。

## 3. 为什么常见思路不成立

### 3.1 升级 media3（方案 D）
- 已实测 `1.12.0-rc01`（当前 Google Maven 最新可用版本）**症状完全相同**（`diagRc01_20m` / `diagRc01_20m2`），上游未修。
- 截至 2026-12-12，`media3-transformer` 最新稳定版仍为 **1.11.1**，无更高稳定版可升。
- 结论：升级不可行，且 RC 不满足稳定依赖发布要求。

### 3.2 分段合成 + 直接拼接（朴素方案 B）
- 朴素分段若**同时切音频**：音频直通是连续 AAC，切割必须落在 AAC 帧边界（1024 采样 ≈ 23.22 ms @44.1 kHz），与视频帧边界（33.33 ms @30 fps）不互质，每段边界最多累积 ~23 ms 漂移，违反冻结阈值 T5（≤50 ms）/T7（≤2 帧）。
- 朴素分段若**同进程顺序跑多段**：fence 泄漏进 native heap，跨段不清，段 2 起点即背着段 1 的 ~9000 个泄漏 fence，仍会 OOM。因此必须「每段独立释放 EGL/进程」或「换方案」。

### 3.3 Vendor 源码 + 一行补丁（方案 C）
- 正确补丁只需在 `onCompositionVideoFrameProcessorInputFrameProcessed` 里加一句 `GlUtil.deleteSyncObject(syncObject)`。
- 但 vendor 需把 `media3-effect`/`media3-common`/`media3-transformer` 及其跨模块内部依赖整链源码化，构建与长期维护成本远超收益，**排除**。

## 4. 方案 A（推荐）：单输入自定义合成器

### 4.1 思路
不再用 `Composition`（多输入），改为 `Transformer.start(EditedMediaItem, path)` 的**单输入**视频管线，把「不透明背景在视频之下」用自定义 `GlShaderProgram` 在片段着色器里完成，弹幕仍用现有 `OverlayEffect(DanmuOverlay)` 叠加在最上层。这样彻底绕开 `MultipleInputVideoGraph` / `TexIdTextureManager` 泄漏路径。

### 4.2 目标结构（单输入）
```
EditedMediaItem(source=video clip)
  .setFrameRate(plan.frameRateFps)          // CFR 网格，替代时钟输入驱动
  .setEffects(videoEffects = [
      Crop(...),                            // 沿用 CompositionPlan 几何
      BackgroundCompositeGlEffect(...),     // 新增：背景在视频之下
      PreviousFrameEffect(...),             // 沿用 hold 语义（见 4.4 风险）
  ])
  .setRemoveAudio(false)                    // 音频作为单输入音轨，直通
```

`Transformer.Builder` 侧音频处理与纯弹幕/单输入路径一致（AAC 直通、不强制重编码），合成输出几何、锚点、缩放全部复用 `CompositionPlan.of()` 的现有映射，不重算。

### 4.3 新增组件（本项目侧）
- `BackgroundCompositeGlShaderProgram`（`GlShaderProgram`）：
  - `configure()` 里上传背景（纯色 → 常量 uniform；背景图 → 一次性上传 `sampler2D`），`release()` 释放。
  - 片段着色器：按 `CompositionPlan` 的 `crop/scale/anchor` 把视频采样映射到区域，区域外输出背景色/背景图。
  - 只做「背景 + 视频」两层；弹幕仍走 `OverlayEffect`，不并入着色器，避免重写 `CommentRenderer` 的 Canvas 布局。
- 不新增网络/存储/Data 层改动；`CompositionPlan`、`CommentRenderer`、`DanmuOverlay`、`ExportCoordinator`/`ExportService` 编排不变。

### 4.4 已知风险与需复核点
1. **`hold`/CFR 语义**：现 `PreviousFrameEffect` 依赖「预滚前驱 + 两槽 `FrameCache`」在多输入副流上按 `outputUs = index * 1_000_000 / fps` 定格重采样。单输入下需确认它能否作为单输入视频 effect 直接工作；若不能，需用 Media3 帧率转换或单输入版 hold 替换。**这是本方案最大的不确定点**，须先在 androidTest 门禁里验证「首帧/非关键帧起点/空洞定格」三态（G3/G8）。
2. **音频直通保留空洞**：现 `setTransmuxAudio(true)` 为多输入 Composition 专属；单输入靠「不施加音频 effect + 不强制 `setAudioMimeType`」实现 AAC 直通，须验证「源空洞不被打平」这一条（`06-sync-and-drift-report.md` §4 已作为回归判据）。
3. **几何回归**：`Crop` + `Presentation` + 自定义着色器的区域映射，必须逐帧复核与 10.4 的 `overlayAnchor/scale/crop` 完全一致（720p 与 1080p 各一轮）。

### 4.5 优点
- 真正消除根因，任意时长可连续合成，不需分段、不引入 seam。
- 单输入管线是 Media3 最成熟路径（纯弹幕已在用），避开多输入的所有 `TexIdTextureManager`/合成器同步语义。
- 复用 `CompositionPlan` 几何、`CommentRenderer` 弹幕布局、音频直通语义，改动边界收敛在「渲染装配」一层。

### 4.6 缺点
- 属「替换生产合成渲染引擎」，触碰 10.4 冻结构造（`composition()` 与 `PreviousFrameEffect`/`FrameCache` 用法），需重新过 10.4 门禁。
- 需新增一个 GL 着色器程序（项目此前用 Canvas 绘制，GL 着色器是新增面）。

## 5. 方案 B'（备选）：分段视频合成 + 连续音频复用

### 5.1 思路
保留冻结的 `composition()` 多输入构造原样不动，只做「视频分段 + 音频整段」：

1. 视频按 ≤5 分钟切成 N 段，逐段走 `encodeComposition`（每段 `setTransmuxAudio(false)`、仅视频），每段都落在安全区（≤5 分钟 < 7 分钟阈值）。
2. **关键**：每段之间必须彻底销毁 Transformer/EGL 上下文（或每段跑独立进程），否则跨段 fence 累积仍 OOM（见 §3.2）。这一点**必须先做原型验证**：实测「段 1 结束销毁 EGL 后，段 2 起点 native heap 是否回落」。
3. 音频**不切**：整段 AAC 直通，与拼接后的视频一次性 mux（`MediaExtractor` 读音频 + `MediaMuxer` 写，视频 PTS 按段偏移累计）。
4. 视频拼接：每段输出 PTS 从 0 起（`PreviousFrameEffect` 网格 `floor(n*1e6/30)`），拼接时按累计帧偏移，`MediaExtractor`+`MediaMuxer` 无损拼接，并在每段首帧强制 IDR。

### 5.2 优点
- `composition()` 构造、`CompositionPlan`、`PreviousFrameEffect` 全部原样，10.4 冻结面不动。
- 音频整段直通，规避 §3.2 的音频切割漂移。

### 5.3 缺点与风险
- **跨段 fence 是否可回收未验证**，是本方案成立前提；若 EGL 销毁不能回收泄漏 fence，则必须「每段独立进程」，编排复杂度显著上升（前台服务需串行拉起子进程/重启）。
- 每段是独立编码，段边界存在编码质量/码率台阶（每 5 分钟一个关键帧可见跳动，非正确性缺陷，需人工确认可接受）。
- 进度、取消、失败恢复需改为「多段聚合」语义，触碰 `ExportCoordinator`/`ExportService` 编排（但仍属编排层，不碰渲染内核）。
- 单段视频 PTS 偏移拼接需逐段验证无丢帧/重帧（`verify_drift.py probe_pts` 全片网格）。

## 6. 验证计划（两方案共用，获批后执行）

1. **先短后长**：720p 30 分钟（`long_30m` L3）先过 → 再 97 分钟真实回放（`long.mp4` L1）→ 再 180 分钟（`live_full`）。
2. **正确性回归**（复用 10.5 脚本）：
   - `verify_drift.py probe_pts`：全片 PTS 网格零误差、首帧对齐、时长 ≤1 帧。
   - 音频脉冲 PCM 定位：≤50 ms（最大 100 ms），源 20 fps 前提不变。
   - 累计漂移 T7：≤2 帧/小时。
   - 源空洞、非关键帧起点裁剪、`startUs` 偏移三项（`06` §4 判据）。
3. **10.4 门禁重跑**：`g62a`/`g63a`/`g64a`/`g86a`/`g93a` 与几何/锚点复验。
4. **资源**：30 分钟导出的 native heap / Graphics / EGL mtrack 趋势应不再线性增长（`05-resource-samples.csv` 同口径采样）。
5. **发布工程**：Release 构建 + 体积 + Native 完整性不回归。

## 7. 回滚

- 两方案均为「新增/替换合成装配」，不迁移草稿、不改 `ExportJournal` 格式、不改导出任务 ID 与文件名规则；回退到当前 `main` 即可恢复 10.4 行为（≤7 分钟可用，长视频仍阻断）。
- 方案 B' 若引入多段编排，回滚需同步回退 `ExportCoordinator`/`ExportService` 的聚合逻辑（该逻辑应独立提交，便于单独 revert）。

## 8. 授权与决策请求

需要确认后再动手：

1. 采用 **方案 A（推荐）** 还是 **方案 B'（过渡）**？
2. 方案 A 会替换 `composition()` 的多输入装配（保留 `CompositionPlan` 几何/`CommentRenderer` 布局/音频直通语义），是否批准按此推进？
3. 是否允许先做**不改 main 的原型验证**（androidTest 门禁内：单输入 + 背景着色器 + `PreviousFrameEffect` 三态复验）再进入正式实现？

在获得授权前，本阶段不对 `app/src/main` 做任何改动。
