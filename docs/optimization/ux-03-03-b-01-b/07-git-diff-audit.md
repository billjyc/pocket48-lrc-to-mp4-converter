# UX-03-03-B-01-B Git 变更范围审计

## 1. 执行命令与原始输出

```text
$ git branch --show-current
main

$ git rev-parse HEAD
26751422bf17ec51908dcfde274c7a973044d602

$ git status --short
 M app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftStore.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/domain/repository/ProjectDrafts.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/CapabilityQueryResult.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/CapabilityState.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/DeviceEnvironmentFingerprint.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/DeviceIdentity.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/EncoderIdentity.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/EnvironmentResolution.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ExportPolicy.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ExportPolicyResolution.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/OutputPresets.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/OutputSpec.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/RegistryVersion.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ResolutionPreset.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/SpecCategory.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/VerifiedMatchResult.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/VerifiedOutputRecord.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/VerifiedOutputRegistry.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/policy/
?? app/src/test/java/com/pockt48/lrc_to_cc_video/data/settings/FrameRateJsonTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/model/CapabilityQueryResultTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/model/CapabilityStateTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/model/DeviceEnvironmentFingerprintTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/model/DeviceIdentityTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/model/EncoderIdentityTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/model/EnvironmentResolutionTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/model/ExportPolicyResolutionTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/model/OutputPresetsTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/model/RegistryVersionTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/model/VerifiedMatchResultTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/model/VerifiedOutputRecordTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/policy/
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/repository/ProjectDraftFrameRateTest.kt
?? docs/optimization/ux-03-03-b-01-a/
?? docs/optimization/ux-03-03-b-01-b/

$ git diff --stat HEAD
 .../data/settings/ProjectDraftStore.kt             | 25 +++++++++++++++++++++-
 .../domain/repository/ProjectDrafts.kt             |  2 ++
 2 files changed, 26 insertions(+), 1 deletion(-)

$ git diff --check HEAD
（无输出，无空白/格式错误）
```

## 2. 未跟踪文件清单

### 2.1 B-01-A 遗留（本轮保留，未覆盖）

- `domain/model/` 15 个模型文件（CapabilityQueryResult、CapabilityState、DeviceEnvironmentFingerprint、DeviceIdentity、EncoderIdentity、EnvironmentResolution、ExportPolicy、ExportPolicyResolution、OutputPresets、OutputSpec、RegistryVersion、ResolutionPreset、SpecCategory、VerifiedMatchResult、VerifiedOutputRecord）
- `domain/model/*Test.kt` 12 个测试、`domain/repository/ProjectDraftFrameRateTest.kt`、`data/settings/FrameRateJsonTest.kt`
- `docs/optimization/ux-03-03-b-01-a/` 5 份报告

### 2.2 B-01-B 新增

生产代码：

- `domain/model/VerifiedOutputRegistry.kt`
- `domain/policy/CapabilityStateMapper.kt`
- `domain/policy/DeviceEnvironmentResolutionMapper.kt`
- `domain/policy/EncoderIdentityNormalizer.kt`
- `domain/policy/ExportPolicyResolver.kt`
- `domain/policy/VerifiedOutputRecordOrder.kt`
- `domain/policy/VerifiedRecordLookup.kt`

测试代码：

- `domain/policy/CapabilityStateMapperTest.kt`
- `domain/policy/DeviceEnvironmentResolutionMapperTest.kt`
- `domain/policy/EncoderIdentityNormalizerTest.kt`
- `domain/policy/ExportPolicyResolverTest.kt`
- `domain/policy/VerifiedOutputRecordOrderTest.kt`
- `domain/policy/VerifiedRecordLookupTest.kt`

报告：`docs/optimization/ux-03-03-b-01-b/`（本目录）。

### 2.3 本轮修改的已跟踪文件

| 文件 | 变更 |
|---|---|
| `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/repository/ProjectDrafts.kt` | B-01-A 遗留的 `ProjectDraft.frameRateFps` 字段 |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftStore.kt` | B-01-A 遗留的 `frameRateFps` 读写 + 本轮 `parseFrameRateFps` warning 诊断回调及 `restore()` 日志调用 |

## 3. 禁止范围核对

- 未修改 `Media3ExportEngine`、`CompositionPlan`、`ExportCoordinator`、`Mp4Exporter`、FFmpeg/GL 同步代码。
- 未修改任何 UI/ViewModel、输出规格浮层、导出执行路径。
- 未修改 `app/build.gradle.kts`、`gradle/libs.versions.toml`、Manifest、资源文件。
- 未实现 MediaCodec 探测、编码器选择、缓存持久化、Registry SHA-256/序列化、`VerificationCacheKey`。
- 未实现 B-01-C 内容；未修改产品决策或枚举值。
- 未 commit；未执行 `git reset` / `git clean` / 强制推送；B-01-A 未提交改动完整保留。
