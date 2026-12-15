# UX-03-03-B-01-B 匹配与规范化报告

## 1. VERIFIED 记录查找

实现：`domain/policy/VerifiedRecordLookup.kt`
数据：`domain/model/VerifiedOutputRegistry.kt`（`version: RegistryVersion` + `records: List<VerifiedOutputRecord>`）

### 1.1 查找流程（§4.2 / §4.3 / §4.6.2）

1. `EnvironmentResolution.Pending` → `EnvironmentPending`；`Incomplete` → `EnvironmentIncomplete`；`Ready(fingerprint)` → 继续。
2. Registry 快照版本 ≠ 当前 Registry 版本 → `NotMatched`（旧版本记录不跨版本复用）。
3. 按查找键过滤候选：`device` + `environment == fingerprint` + `spec` + `mode`。
   - 记录中的 `encoder` 不参与查找键。
4. 仅当 `CapabilityQueryResult.Supported(encoders)` 时，按 `record.encoder ∈ encoders` 过滤。
   - `QueryFailed` / `NotQueried` / `Unsupported` 不执行编码器过滤，不假装拥有可用编码器列表（§4.6.4）。
5. 对候选执行稳定排序（见 §3）。
6. 结果：0 条 → `NotMatched`；1 条 → `Matched(record)`；多条 → `Ambiguous(sortedCandidates)`。

### 1.2 测试覆盖

`VerifiedRecordLookupTest`（9 个用例）：

- 单条匹配 → `Matched(record)`；
- 无候选 → `NotMatched`；
- 设备/规格/模式/环境指纹任一不匹配 → `NotMatched`；
- 环境未就绪 → `EnvironmentPending` / `EnvironmentIncomplete`；
- Registry 版本不一致 → `NotMatched`，一致 → `Matched`；
- 两条不同编码器记录 → `Ambiguous`，输入顺序颠倒结果一致；
- `Supported` 编码器列表变化 → 过滤结果正确变化；
- `QueryFailed` 不做编码器过滤：单条 → `Matched`，多条 → `Ambiguous`；
- 歧义结果永不为 `Matched`（含输入顺序颠倒）。

## 2. EncoderIdentity 规范化

实现：`domain/policy/EncoderIdentityNormalizer.kt`
环境映射：`domain/policy/DeviceEnvironmentResolutionMapper.kt`

### 2.1 规则（§6.2）

| 输入情况 | 处理 |
|---|---|
| 完全相同（`codecName` + `hardwareAccelerated` 都相同） | 去重，保留一条 |
| 同名但硬件属性不同 | `EncoderNormalizationResult.Conflict(conflictingCodecNames)`；环境映射为 `EnvironmentResolution.Incomplete`，不生成有效指纹 |
| 不同编码器身份 | 独立保留 |
| 稳定排序 | `codecName` 升序 → `hardwareAccelerated`（false < true），不依赖输入顺序 |
| 同名同硬件但其他关键属性不同 | 两字段模型无法表达；不伪造区分（§6.3 PENDING） |

### 2.2 环境映射

`DeviceEnvironmentResolutionMapper.resolve(buildFingerprint, rawEncoders, media3Version, pipelineVersion)`：

- 规范化成功 → `EnvironmentResolution.Ready(DeviceEnvironmentFingerprint(..., avcEncoders = normalized, ...))`
- 冲突 → `EnvironmentResolution.Incomplete`

进入 `ExportPolicyResolver` 后：`Incomplete` 对非 `Unsupported` 输入返回 `Resolved(Block)`，`Unsupported` 仍优先返回 `Resolved(Block)`，不会复用旧 VERIFIED。

### 2.3 测试覆盖

`EncoderIdentityNormalizerTest`（7 个用例）+ `DeviceEnvironmentResolutionMapperTest`（2 个用例）：

- 完全相同去重；
- 同名不同硬件 → `Conflict`（冲突名列表排序、记录详情）；
- 不同编码器独立保留并稳定排序；
- 同名同硬件不同「其他属性」在模型下不可表达（文档化测试，不伪造区分）；
- 不同输入顺序得到相同规范化列表与相同指纹；
- 冲突结果不被当作规范化结果；
- 冲突映射为 `EnvironmentIncomplete`；规范化成功映射为 `Ready`。

## 3. Ambiguous.candidates 与记录稳定排序

实现：`domain/policy/VerifiedOutputRecordOrder.kt`

### 3.1 比较顺序（§4.6.6 / §4.7.1）

```text
device(manufacturer → model → androidApi)
→ spec(width → height → fps)
→ mode(name)
→ encoder(codecName → hardwareAccelerated)
→ verifiedAtUtc
→ environment(buildFingerprint → avcEncoders → media3Version → pipelineVersion)
→ evidenceRef
```

- 同一查找键下 `device/spec/mode` 相同，实际等价于 §4.6.6：
  `encoder.codecName → encoder.hardwareAccelerated → verifiedAtUtc → environment → evidenceRef`。
- `avcEncoders` 先按 `codecName`、再按 `hardwareAccelerated` 规范化排序后逐项比较；前缀较短者在前。
- nullable 字段 `null` 排在非 `null` 之前。
- String 使用 `String.compareTo`（UTF-16 码元序），不依赖 Locale。
- Boolean：`false < true`；数值按数值比较；List 逐项比较。
- 不使用时间戳（生成时）、内存地址、随机数、HashMap/HashSet 遍历顺序。
- `ExportMode` 排序细节契约未规定，实现使用枚举名 UTF-16 字典序（与输入顺序无关；对 Ambiguous 候选无影响，因同键 mode 相同）。

### 3.2 测试覆盖

`VerifiedOutputRecordOrderTest`（7 个用例）：

- 两条不同编码器记录颠倒输入顺序，结果一致；
- 4 条候选全部 24 种排列产生完全相同输出，且集合无丢失（数量与集合断言）；
- `codecName` → `hardwareAccelerated(false < true)` 顺序；
- `verifiedAtUtc` 在编码器之后比较（优先于 `evidenceRef`）；
- `environment` 各字段 tie-breaker（`buildFingerprint` null 优先、`avcEncoders`、`media3Version` null 优先、`pipelineVersion`）；
- `avcEncoders` 规范化后逐项比较（前缀短者在前）；
- 全字段相同后由 `evidenceRef` 决定顺序。
