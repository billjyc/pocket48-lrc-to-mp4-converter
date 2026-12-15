# UX-03-03-B-01-C Git 变更范围审计

## 1. 执行命令与原始输出

```text
$ git branch --show-current
main

$ git rev-parse HEAD
26751422bf17ec51908dcfde274c7a973044d602

$ git status --short
 M app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftStore.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/domain/repository/ProjectDrafts.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/cache/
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
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/cache/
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

## 2. 本轮新增文件（B-01-C）

生产代码（`domain/cache/`）：

- `CapabilityQueryCoordinator.kt`
- `CapabilityResolution.kt`
- `DeclarationCache.kt`
- `DeclarationCacheKey.kt`
- `InMemoryDeclarationCache.kt`
- `InMemoryVerificationCache.kt`
- `RegistryVersionSource.kt`
- `RequestGenerationTracker.kt`
- `VerificationCache.kt`
- `VerificationCacheKey.kt`

测试代码：

- `domain/cache/CacheKeyTest.kt`
- `domain/cache/CacheTestFixtures.kt`
- `domain/cache/CapabilityQueryCoordinatorTest.kt`
- `domain/cache/RequestGenerationTrackerTest.kt`

本轮修改的未跟踪文件：

- `domain/policy/DeviceEnvironmentResolutionMapper.kt`（环境完整性判断，位于已存在的未跟踪 `domain/policy/` 目录内）
- `domain/policy/DeviceEnvironmentResolutionMapperTest.kt`（扩展 4 个用例）

报告：`docs/optimization/ux-03-03-b-01-c/`（本目录）。

## 3. 变更范围核对

- 已跟踪修改仍仅为 B-01-A 遗留的 `ProjectDraftStore.kt`、`ProjectDrafts.kt`（`git diff --stat HEAD` 显示 2 个文件 +26/-1）。
- 本轮新增均集中在 `domain/cache/`（纯 Kotlin）与测试、文档。
- 未修改 `Media3ExportEngine`、`CompositionPlan`、`ExportCoordinator`、`Mp4Exporter`、FFmpeg/GL 同步代码。
- 未修改 UI、ViewModel、`app/build.gradle.kts`、`gradle/libs.versions.toml`、Manifest、资源。
- 未实现 MediaCodec 探测、编码器选择、缓存持久化、Registry SHA-256/序列化、`VerificationCacheKey` 之外的生产接线。
- 未 commit；未执行 `git reset` / `git clean` / `git stash`；B-01-A/B 未提交改动完整保留。
