# UX-03-03-B-00-R2.1.1 · 输出规格浮层实施方案（R2.1.1 修订）

- 阶段：UX-03-03-B-00-R2.1.1。
- 权威来源：`04-decision-log-r2.1.1.md`。
- 关系：本文档取代 R2/R2.1 旧版（旧版已移除）。冲突以本 R2.1.1 为准。

## 1. 最终领域模型（`domain/model/`，纯 Kotlin）

```kotlin
data class DeviceIdentity(val manufacturer: String, val model: String, val androidApi: Int)

data class EncoderIdentity(val codecName: String, val hardwareAccelerated: Boolean)

/** 验证环境指纹（区别于设备身份）。 */
data class DeviceEnvironmentFingerprint(
    val buildFingerprint: String?,
    val avcEncoders: List<EncoderIdentity>,
    val media3Version: String?,
    val pipelineVersion: Int,
)

data class ResolutionPreset(val width: Int, val height: Int, val label: String)
data class OutputSpec(val width: Int, val height: Int, val fps: Int)

data class VerifiedOutputRecord(
    val device: DeviceIdentity,
    val environment: DeviceEnvironmentFingerprint,
    val encoder: EncoderIdentity,
    val spec: OutputSpec,
    val mode: ExportMode,
    val evidenceRef: String,
    val verifiedAtUtc: String,
)
object VerifiedOutputRegistry { val records: List<VerifiedOutputRecord> = emptyList() }

sealed interface CapabilityQueryResult {
    data object NotQueried : CapabilityQueryResult
    data object QueryFailed : CapabilityQueryResult
    data object Unsupported : CapabilityQueryResult
    data class Supported(val encoders: List<EncoderIdentity>) : CapabilityQueryResult
}

enum class CapabilityState { Available, Unverified, Unsupported, NotQueried, QueryFailed }
enum class ExportPolicy { Allow, AllowWithWarning, Block, ResolveThenDecide }

data class ProjectOutputSpec(val size: VideoFrameSize, val fps: Int)

object OutputPresets {
    val RESOLUTIONS = listOf(
        ResolutionPreset(854, 480, "480p"),
        ResolutionPreset(1280, 720, "720p"),
        ResolutionPreset(1920, 1080, "1080p"),
    )
    val FRAME_RATES = listOf(24, 25, 30, 50, 60)
}
```

- `ProjectDraft.frameRateFps: Int? = null`（项目级 FPS，PD-1）。
- `VerifiedOutputRecord` 增加 `environment`（P1-02）。

## 2. Resolver 判定（含 FPS 硬门禁优先级）

### 2.1 状态组合

| CapabilityQueryResult | 验证证据 | CapabilityState |
|---|---|---|
| NotQueried | — | NotQueried |
| QueryFailed | — | QueryFailed |
| Unsupported | — | Unsupported |
| Supported | 无匹配（含环境不匹配） | Unverified |
| Supported | 匹配（device+environment+encoder+spec+mode） | Available |

### 2.2 ExportPolicy（P0-01 优先级修正）

优先级：**FPS 硬门禁 > 规格类别 > CapabilityState**。

```text
resolvePolicy(fps, specCategory, capabilityState):
  if fps in {24, 25}:
     return if (hasMatchedVerified(fps)) Allow else Block   // 硬门禁，Custom 不能绕过
  // 30/50/60
  return when (capabilityState):
     Available            -> Allow
     Unverified           -> if (specCategory == STANDARD_PRESET) Block
                             else AllowWithWarning           // PD-6 历史/自定义
     Unsupported          -> Block
     NotQueried           -> ResolveThenDecide
     QueryFailed          -> if (specCategory == STANDARD_PRESET) AllowWithWarning  // D-007
                             else AllowWithWarning           // D-019
```

- 规范化识别：按 `OutputSpec(width,height,fps)` 归一化；`Custom(1920,1080)` 与 `LANDSCAPE_LARGE` 等价，且**无论从哪个入口创建，fps∈{24,25} 都走硬门禁**。

## 3. 缓存分层（P1-01）

- 声明查询缓存：`Map<CacheKey1, CapabilityQueryResult>`，Key1 = `(DeviceEnvironmentFingerprint, OutputSpec)`。
- 最终状态缓存：`Map<CacheKey2, CapabilityState>`，Key2 = `(DeviceEnvironmentFingerprint, OutputSpec, ExportMode, RegistryVersion)`。
- 失效：环境指纹变化 → 两层全失效；RegistryVersion 变化 → 第二层失效；FPS/模式变化 → Key 变化自然重算。
- 项目切换竞态：查询请求携带 `ProjectOutputSpec` 快照；返回时快照不匹配则丢弃重查。

## 4. 兼容导出编码器路径（P0-02）

- **路径 A（Allow）**：`EncoderSelector` 限定验证编码器 → 捕获 `Codec.getName()` → 发布前核验一致 → 产物验证 → 发布。
- **路径 B（AllowWithWarning）**：
  - Supported：`EncoderSelector.DEFAULT`（或「声明支持列表」选择器）选候选；
  - QueryFailed：受控默认编码器（Media3 默认工厂，纯弹幕回退尚未关闭）；
  - 捕获实际编码器；
  - 运行时检查 + 产物验证；
  - 失败不发布；不写 Registry；不认定 VERIFIED。
- Unsupported 禁止。
- 限制记录（UNCONFIRMED）：无法保证 `EncoderSelector` 指定编码器被实际采用；以捕获+验证为准，不伪造确定性。

## 5. Bootstrap 首次验证流程（P1-03）

见 01-R2.1.1 §5。实现要点：

- 独立测试入口（非生产导出路径）；
- 独立测试 `EncoderSelector`/MediaCodec 测试机制（先核实 Media3 1.11.1 API）；
- 捕获实际编码器并绑定测试任务 ID；
- 区分「请求/实际/已验证」三层；
- 证据归档 + 人工审核 + 发版内置；
- B-02.5 不依赖 B-04；B-03 五态 UI 测试用测试夹具。

## 6. 产物验证流程（P1-04）

发布前（`ExportCoordinator` 阶段，本轮不改）：

1. MediaExtractor 容器验证（轨道/MIME/宽高/时长/PTS 单调/Sample 读取/音轨一致）；
2. **ffmpeg 完整解码验证**：`ffmpeg -v error -i output.mp4 -f null -`（非 `-c copy` 流复制）；
3. 帧率验证：平均帧率 + PTS 间隔/重复/非单调/丢帧检查（CFR/VFR 语义 PENDING，容差阈值 PENDING）；
4. 编码器核验（路径 A）；路径 B 只记录不核验；
5. 全部通过 → `gallery.publish`；失败 → 清理临时文件、不发布；
6. Fail Closed；取消/超时/长视频资源影响保留性能测试。

## 7. 顶栏规则 + Loading 竞态（P0-05/P1）

- 顶栏按钮按 `resolvePolicy` 结果：Allow → 可用；AllowWithWarning → 可用+提示；Block → 禁用；ResolveThenDecide → 等待查询。
- 竞态：无缓存必须等待；UI 禁用不替代业务层；`Generate` 与 `ExportCoordinator` 执行前各校验一次；查询结果带规格快照，切换即丢弃。

## 8. 测试计划（R2.1.1 增补）

- 单元：`resolvePolicy` 优先级表（含 24/25 硬门禁、Custom 绕过拦截）；缓存 Key 与失效；环境指纹匹配/失效/降级；`CapabilityQueryResult` 四类；帧率 PTS 校验。
- 集成：兼容导出路径 B 不写 Registry、不认定 VERIFIED；编码器捕获与核验；ffmpeg 解码验证失败不发布。
- 仪器化：五态渲染（测试夹具）、24/25 禁用、AllowWithWarning 提示、Loading 竞态、防误改二次确认、关闭零影响。
- 真机：Bootstrap 补验（NOH-AN00）、多设备验证。

## 9. B-01 ~ B-05 依赖（不变，R2.1 结论）

```text
B-01 → { B-02 → { B-03, B-04 },  B-02.5（与 B-02 并行，不依赖 B-04）}
B-03 → B-05
B-04 → B-05
```

- B-01 只加字段、不写迁移逻辑（迁移策略 PENDING）。
- B-02.5 用独立测试捕获机制；B-04 用生产 `CodecFactoryDecorator`。

## 10. 验收清单（R2.1.1）

- [ ] 24/25 FPS 硬门禁优先于 D-007/D-019，Custom 不能绕过。
- [ ] 兼容导出路径 B 有明确编码器选择机制，不写 Registry、不认定 VERIFIED。
- [ ] 两层缓存 Key 统一；环境指纹变化失效。
- [ ] DeviceEnvironmentFingerprint 与 DeviceIdentity 分离；失效规则明确（部分 UNCONFIRMED）。
- [ ] Bootstrap 九步闭环；请求/实际/已验证编码器区分。
- [ ] 产物验证含 ffmpeg 完整解码（非 `-c copy`）；帧率 PTS 校验（容差 PENDING）。
- [ ] 决策日志 DECIDED/PENDING 无冲突；D-004~D-015 完整性记录。
- [ ] 六项 PD 原始决策完整保留。
- [ ] 无生产代码/测试/Gradle/资源改动。
