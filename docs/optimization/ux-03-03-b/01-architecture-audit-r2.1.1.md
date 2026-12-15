# UX-03-03-B-00-R2.1.1 · 输出规格浮层架构审计（R2.1.1 修订）

- 阶段：UX-03-03-B-00-R2.1.1。
- 基线核实：分支 `main`，HEAD `c7c3dafea6ef031aac7238c74d43ea52f876ce83`；工作区仅未跟踪 `docs/optimization/ux-03-03-b/`（文档），无生产代码/测试/Gradle/资源改动。
- 权威关系：`04-decision-log-r2.1.1.md` 是产品/技术决策权威来源；本 R2.1.1 在其上做一致性修订，不推翻已确认决策。
- 关系：本文档取代 R2/R2.1 旧版（旧版已在文档清理中移除）。

## 0. 本轮修订摘要

| 问题 | 结论 |
|---|---|
| P0-01 | 24/25 FPS 为独立硬性开放门禁，优先于 D-007/D-019；Custom 不能绕过 |
| P0-02 | 兼容导出（AllowWithWarning）用「默认编码器选择 + 捕获 + 产物验证」路径，不约束已验证编码器、不升级 Registry |
| P1-01 | 缓存拆两层：声明查询缓存（DeviceEnvironment+OutputSpec）、最终状态缓存（+ExportMode+RegistryVersion） |
| P1-02 | 新增 `DeviceEnvironmentFingerprint`，与 `DeviceIdentity` 分离；环境变化使 VERIFIED 失效 |
| P1-03 | Bootstrap 九步闭环，区分请求/实际/已验证编码器，独立测试机制不依赖 B-04 |
| P1-04 | 区分容器验证与解码验证；`-c copy -f null -` 非解码验证；用 `ffmpeg -v error -i ... -f null -`；帧率 PTS 间隔验证 |
| P1-05 | 清理决策日志 DECIDED/PENDING 冲突 |
| P1-06 | D-004~D-015 完整继承自 R1，编号保留并标注修订关系 |

## 1. 24/25 FPS 硬性门禁优先级（P0-01）

### 1.1 规则（DECIDED，PD-4 直接推论）

24/25 FPS 是**独立硬性开放门禁**，优先于 D-007（QueryFailed 允许尝试）与 D-019/PD-6（历史/自定义兼容尝试）。

| FPS | 验证状态 | 处理 |
|---|---|---|
| 24/25 | 无匹配 VERIFIED | **禁止**（无论标准/历史/自定义/QueryFailed/Supported） |
| 24/25 | 有匹配 VERIFIED | 允许 |
| 30/50/60 | Available | 允许 |
| 30/50/60 | Unverified（标准规格） | 禁止 |
| 30/50/60 | QueryFailed | 按 D-007（允许尝试 + 运行时/产物校验） |
| 30/50/60 | 历史/自定义 Unverified | 按 PD-6（兼容尝试 + 提示 + 运行时/产物校验） |

- 优先级：**FPS 硬门禁 > 规格类别策略 > 能力状态**。
- `Custom(854,480)` 或 `Custom(任意)` 入口不能绕过 24/25 FPS 门禁（按 fps 归一化识别，与分辨率入口无关）。
- 该规则由 PD-4 直接导出，属已确认决策，不标 PENDING。

## 2. 兼容导出的编码器选择（P0-02）

两条导出路径：

### 2.1 路径 A（Available）

- 用匹配 VERIFIED 记录中的编码器；
- `EncoderSelector` 限定候选编码器；
- 捕获实际编码器；
- 发布前核对编码器身份；
- 产物验证通过后发布。

### 2.2 路径 B（AllowWithWarning，PD-6 历史/自定义兼容）

- **Supported**：从设备声明支持该规格的编码器中选择候选（用默认 `EncoderSelector.DEFAULT` 或「声明支持列表」选择器，不限定已验证编码器）；
- **QueryFailed**：使用受控的默认编码器选择机制（Media3 默认工厂，纯弹幕回退尚未关闭）；
- 捕获实际使用的编码器（`Codec.getName()`，UNCONFIRMED 是否恒等于 `MediaCodecInfo.name`）；
- 执行运行时检查；
- 执行产物验证（含解码验证，见 §6）；
- 验证失败不发布；
- **不写入正式 Registry**；
- **本次成功导出不认定为 VERIFIED**。

- Unsupported 始终禁止。
- 限制（UNCONFIRMED，不伪造确定性）：Media3 无法保证 `EncoderSelector` 返回的编码器一定被实际采用（取决于内部回退/选择逻辑）；因此路径 B 以「捕获实际编码器 + 产物验证」为事实依据，不以「请求了某编码器」为依据。

## 3. 缓存分层（P1-01）

两层缓存（进程内，均带设备环境指纹，见 §4）：

- **第一层：声明能力查询缓存**。Key = `DeviceEnvironment + OutputSpec(width,height,fps)`。与 ExportMode 无关。
- **第二层：最终验证状态缓存**。Key = `DeviceEnvironment + OutputSpec + ExportMode + RegistryVersion`。PureDanmu/Composition 不互继承；声明支持 ≠ VERIFIED。

缓存失效：

- 声明缓存：设备环境指纹变化即失效；同设备同规格长有效。
- 最终状态缓存：RegistryVersion 变化即失效；FPS/模式变化触发重算（key 不同自然重查）。
- 项目切换：请求携带「当前项目规格快照」，返回时不匹配则丢弃重查（防旧结果覆盖新状态）。
- Loading 竞态：无可信缓存必须等待；UI 禁用不替代业务层校验；`Generate` 与 `ExportCoordinator` 执行前各校验一次。

## 4. 设备环境指纹（P1-02）

### 4.1 模型分离（DECIDED）

```kotlin
/** 设备身份：稳定标识，用于验证记录归属。 */
data class DeviceIdentity(val manufacturer: String, val model: String, val androidApi: Int)

/** 验证环境指纹：判断一条 VERIFIED 记录是否仍在当前设备环境有效。 */
data class DeviceEnvironmentFingerprint(
    val buildFingerprint: String?,      // Build.FINGERPRINT
    val avcEncoders: List<EncoderIdentity>,  // 实际 AVC surface 编码器列表（有序）
    val media3Version: String?,         // Media3 库版本
    val pipelineVersion: Int,           // 合成管线版本（CompositionPlan 版本）
)
```

- `DeviceIdentity` 与 `DeviceEnvironmentFingerprint` 分离：前者回答「这是哪台设备」，后者回答「该设备当前验证环境是否与记录一致」。
- `VerifiedOutputRecord` 增加 `environment: DeviceEnvironmentFingerprint`（验证时记录）。

### 4.2 失效规则（部分 UNCONFIRMED）

- 已明确（DECIDED）：`avcEncoders` 列表变化（编码器消失/新增）→ 对应编码器绑定记录失效；`media3Version` 变化 → 可能改变编码器选择逻辑，记录失效；`buildFingerprint` 变化（系统升级）→ 触发重验证。
- UNCONFIRMED：`pipelineVersion` 变化的确切失效范围（哪些管线改动影响编码器选择）缺乏证据。
- 降级（DECIDED）：环境指纹无法获取时，视为环境不匹配 → 不复用认证记录 → Unverified（不错误复用）。

## 5. Bootstrap 首次编码器验证（P1-03）

九步闭环（独立于生产导出，非普通用户绕过入口）：

1. 查询候选编码器：`avcSurfaceEncoders()` 列出声明支持目标规格的 AVC 编码器；
2. 选择候选：独立测试入口指定候选编码器（独立测试 `EncoderSelector` 或独立 MediaCodec 测试机制，先核实 API 能力）；
3. 确保测试导出使用指定编码器：测试路径用独立 `EncoderSelector` 限定候选；
4. 捕获实际编码器身份：测试路径临时捕获 `Codec.getName()` 或 logcat codec 实例化行，并**绑定到具体测试任务 ID**；
5. 验证产物：MediaExtractor + ffmpeg 解码验证（见 §6）；
6. 归档证据：设备身份、环境指纹、请求编码器、实际编码器、产物校验结果、日志；
7. 人工审核；
8. 审核通过后，随后续 App 版本内置 Registry；
9. 未通过/未审核：不进入 Registry。

关键区分（DECIDED）：**请求编码器 ≠ 实际编码器 ≠ 已验证编码器**。只有「实际使用编码器 + 产物验证通过 + 人工审核」三者一致才构成 Verified 编码器。

依赖修正（DECIDED）：B-02.5 不依赖 B-04 的生产 `CodecFactoryDecorator`，用独立测试捕获机制；B-03 五态 UI 测试用测试夹具覆盖五态，不依赖正式 Registry 记录。

## 6. 产物完整性验证（P1-04）

### 6.1 职责分离（DECIDED）

| 层 | 工具 | 职责 |
|---|---|---|
| 容器解析 | MediaExtractor | 轨道数量、MIME、宽高、时长、Sample 读取、PTS、音轨信息 |
| 视频解码验证 | ffmpeg `-v error -i output.mp4 -f null -` | 完整解码走读，验证视频可解码（非流复制） |
| 音轨一致性 | MediaExtractor 轨道 MIME | 与 `plan.audio` 比对 |

- `ffmpeg -c copy -f null -` 是**流复制**，不能证明解码成功；不可用作解码完整性证据（修正 R2 方案）。
- `ffmpeg -v error -i output.mp4 -f null -` 才是完整解码验证（ffmpeg，非 ffprobe，符合 min 包能力）。

### 6.2 验证清单（10 项）

1. 容器解析成功；
2. 视频轨道信息（MIME=video/avc、宽高）；
3. 音频轨道信息；
4. Sample 读取无异常；
5. PTS 单调性检查；
6. 实际输出帧率（见 §6.3）；
7. 视频完整解码（ffmpeg 全量解码无错误）；
8. 音画轨道与 `plan.audio` 一致；
9. 临时文件清理；
10. 验证取消与超时。

### 6.3 帧率验证（DECIDED + PENDING）

- `sampleCount / durationUs` 只给**平均帧率**，不能单独证明 CFR 正确。
- 需检查 PTS 间隔：重复时间戳、非单调时间戳、帧间隔异常、丢帧。
- **CFR 语义**：逐帧 PTS 间隔应稳定接近 `1/fps`；**VFR 语义**：允许变化但需记录。
- 容差阈值：**无依据不编造，标 PENDING**。
- 产品要求 CFR 时，验证逐帧间隔与目标 FPS 关系（PENDING 确认 CFR/VFR 产品语义）。

### 6.4 性能与资源

- ffmpeg 全量解码增加长视频耗时/资源 → 保留性能测试项目（UNCONFIRMED 具体影响）。
- Fail Closed：验证失败或无法完成必要验证，不得发布。

## 7. 决策日志清理（P1-05）与原始决策完整性（P1-06）

- D-028（五态模型）已 DECIDED：仅「实现绑定」细节 PENDING，模型本身不再列 PENDING。
- D-030（Bootstrap）已 DECIDED：仅「验证入口实现/证据审核细节」PENDING。
- D-031/D-032/D-033/D-034/D-035 与实施文档对齐（见 04-R2.1.1）。
- **D-004~D-015 完整继承自 R1**（R1 决策日志，旧版已移除），R2/R2.1 未重新列举但保留继承关系；编号保留，修订关系见 04-R2.1.1 §原始决策继承表。

## 8. 风险与未解决

| # | 风险 | 状态 |
|---|---|---|
| R1 | 24/25 FPS 硬门禁使首版几乎无档位可用（依赖 Bootstrap） | 设计允许 |
| R2 | 兼容导出编码器选择无法保证确定性 | UNCONFIRMED |
| R3 | 环境指纹各字段失效范围 | 部分 UNCONFIRMED |
| R4 | CFR/VFR 帧率验证容差阈值 | PENDING |
| R5 | ffmpeg 全量解码长视频耗时 | UNCONFIRMED |

## 9. UNCONFIRMED 清单

1. NOH-AN00 1080p 实际编码器名（720p 有 `OMX.hisi.video.encoder.avc`，1080p 未绑定）。
2. `Codec.getName()` 是否恒等于 `MediaCodecInfo.name`。
3. `EncoderSelector` 返回候选是否保证被实际采用。
4. ffmpeg-kit-lts-min release ABI 下 `-i`/完整解码稳定性。
5. `Mp4Probe` 扩展 `KEY_FRAME_RATE` 在 VFR 下可靠性。
6. 长视频全量解码/MediaExtractor 扫描耗时、内存、取消响应。
7. `DeviceEnvironmentFingerprint.pipelineVersion` 变化的失效范围。
