# UX-03-03-B-01-A 模型清单

全部位于 `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/`，`internal` 可见性，纯 Kotlin。

## 设备与编码器模型

| 模型 | 字段 | 说明 |
|---|---|---|
| `DeviceIdentity` | `manufacturer: String`、`model: String`、`androidApi: Int` | 设备身份，用于验证记录归属 |
| `EncoderIdentity` | `codecName: String`、`hardwareAccelerated: Boolean` | 两字段身份模型，未经批准不扩展 |
| `DeviceEnvironmentFingerprint` | `buildFingerprint: String?`、`avcEncoders: List<EncoderIdentity>`、`media3Version: String?`、`pipelineVersion: Int` | 验证环境指纹，与设备身份分离 |

## 输出规格模型

| 模型 | 字段 | 说明 |
|---|---|---|
| `ResolutionPreset` | `width: Int`、`height: Int`、`label: String` | 标准分辨率预设 |
| `OutputSpec` | `width: Int`、`height: Int`、`fps: Int` | 输出规格 |
| `OutputPresets` | `RESOLUTIONS: List<ResolutionPreset>`、`FRAME_RATES: List<Int>` | 冻结预设：`[854x480, 1280x720, 1920x1080]`、`[24, 25, 30, 50, 60]` |
| `ProjectDraft.frameRateFps` | `Int? = null` | 项目级帧率（PD-1），位于 `domain/repository/ProjectDrafts.kt` |

## Registry 模型

| 模型 | 字段 | 说明 |
|---|---|---|
| `VerifiedOutputRecord` | `device`、`environment`、`encoder`、`spec`、`mode: ExportMode`、`evidenceRef: String`、`verifiedAtUtc: String` | 一条已审核通过的 VERIFIED 记录 |
| `RegistryVersion` | `schemaVersion: Int`、`contentHash: String` | 整份 Registry 的版本属性，不冗余存于单条记录 |

## 能力查询与策略结果类型

| 模型 | 取值 | 说明 |
|---|---|---|
| `CapabilityQueryResult` | `NotQueried` / `QueryFailed` / `Unsupported` / `Supported(encoders)` | 四态，声明查询产出 |
| `CapabilityState` | `Available` / `Unverified` / `Unsupported` / `NotQueried` / `QueryFailed` | 五态，最终状态 |
| `EnvironmentResolution` | `Pending` / `Incomplete` / `Ready(fingerprint)` | 环境采集结果 |
| `VerifiedMatchResult` | `EnvironmentPending` / `EnvironmentIncomplete` / `NotMatched` / `Matched(record)` / `Ambiguous(candidates)` | 五态查找结果 |
| `SpecCategory` | `StandardPreset` / `Historical` / `Custom` | 规格类别 |
| `ExportPolicy` | `Allow` / `AllowWithWarning` / `Block` / `ResolveThenDecide` | 四值策略 |
| `ExportPolicyResolution` | `Resolved(policy)` / `PendingDecision(decisionId, reason)` | 策略决议包装，区分已决与待决 |

## 数据契约函数

| 函数 | 位置 | 说明 |
|---|---|---|
| `parseFrameRateFps(record: JSONObject): Int?` | `data/settings/ProjectDraftStore.kt` | 仅类型/范围解析，不含业务校验 |
