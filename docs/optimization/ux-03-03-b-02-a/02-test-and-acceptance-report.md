# UX-03-03-B-02-A 测试与验收报告

## 1. 执行命令与结果

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | BUILD SUCCESSFUL；**404** 个测试，0 失败，0 错误，0 跳过（基线 374，新增 30） |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL（含 Hilt 编译期图校验） |
| `./gradlew :app:lintDebug` | BUILD SUCCESSFUL；111 条均为既有 warning/note（110 warning + 1 note），0 error；未命中本轮改动/新增文件 |
| 定向连接设备测试（RegistrySerializationCrossPlatformTest） | BUILD SUCCESSFUL：5/5 通过（PGFM10 / API 16/36） |
| 定向连接设备测试（AndroidCapabilitySmokeTest） | BUILD SUCCESSFUL：1/1 通过（PGFM10 / API 36） |

既有 374 项测试未删除、未弱化、未跳过；仅按新不可变 API/快照来源调整了夹具与调用签名。

## 2. 新增 JVM 测试清单（30 项）

| 测试类 | 数量 | 覆盖 |
|---|---:|---|
| `domain/registry/RegistryImmutabilityTest` | 6 | records 不可变、嵌套 avcEncoders 不可变、输入列表/集合变更隔离、无 copy/公开构造旁路、无效记录不能产出快照、版本与 records 同源重建一致 |
| `data/capability/CapabilityQueryEvaluatorTest` | 8 | 编码器投影保留真实身份、去重排序、完整扫描不支持→Unsupported、空列表→Unsupported、枚举失败→QueryFailed、查询失败无支持→QueryFailed、部分失败有支持→Supported、API 28/29 分支 |
| `data/capability/EnvironmentResolutionEvaluatorTest` | 5 | 完整采集→Ready 指纹、incomplete→Incomplete、API 28→Incomplete、空编码器/缺指纹/非法 pipeline→Incomplete、fingerprintOf 非 Ready 返回 null |
| `data/capability/BuiltinVerifiedRegistrySourceTest` | 4 | 内置空 Registry 哈希与记录为空、无 VERIFIED 匹配、构建失败抛出不被掩盖、成功快照原样包装 |
| `domain/cache/CapabilityQueryCoordinatorTest`（+6） | 28 | 验证上下文携带同一快照与声明、默认 lookup 按 Supported 过滤、令牌检查后写入前失效不污染、快照中途变化无显式失效也 Superseded、64 并发协程与失效一致、非 Ready 环境 Unsupported 前置 |
| `domain/cache/RequestGenerationTrackerTest`（+1） | 4 | 8 线程并发 begin 令牌唯一且单调 |

## 3. Android 运行时验证证据

### 3.1 跨平台 Registry 序列化一致性

`app/src/androidTest/.../domain/registry/RegistrySerializationCrossPlatformTest.kt`，设备 `PGFM10`（API 36 / Android 16）：

- 5 个用例全部通过：空 Registry、单记录、多记录有效、Unicode/控制字符（含规范化文本逐字比较）、literal null 与 schemaVersion=2。
- 断言值均与 JVM 黄金向量一致（如空 Registry `dc57290c...f62e8`、单记录 `04822531...0fac848`、多记录 `7a890034...bdddd38`、Unicode `39802acb...4fdc`）。
- 结果文件：`app/build/outputs/androidTest-results/connected/debug/TEST-PGFM10 - 16.xml`（已由后续 smoke 运行覆盖为 smoke 结果；两次运行均 BUILD SUCCESSFUL）。

### 3.2 环境采集与声明能力查询 smoke

`app/src/androidTest/.../data/capability/AndroidCapabilitySmokeTest.kt`，设备 `PGFM10`：

- 设备：`OPPO / PGFM10`，API 36。
- 环境：`Ready`，`pipelineVersion=1`，`media3Version=1.11.1`；
  `buildFingerprint=OPPO/PGFM10/OP528F:16/BP2A.250605.015/T.11aeffb_11bdc32_11b4f98:user/release-keys`；
  AVC 编码器：
  - `OMX.MTK.VIDEO.ENCODER.AVC`（硬件 true）
  - `OMX.google.h264.encoder`（软件 false）
  - `c2.android.avc.encoder`（软件 false）
  - `c2.mtk.avc.encoder`（硬件 true）
- 声明查询结果：
  - `720p@30` → `Supported([OMX.MTK.VIDEO.ENCODER.AVC(true), c2.mtk.avc.encoder(true)])`
  - `1080p@30` → `Supported([OMX.MTK.VIDEO.ENCODER.AVC(true), c2.mtk.avc.encoder(true)])`
- 记录了 device、API、编码器列表、环境指纹来源（Build.FINGERPRINT、Media3 1.11.1、pipelineVersion 1）与查询结果。
- 该 smoke 未执行编码、未写入 Registry、未认定为 Bootstrap。

### 3.3 追加真机验证（HUAWEI NOH-AN00 / API 31）

- 设备：`HUAWEI / NOH-AN00`，API 31（Android 12），序列号 `PQY5T20B19007228`。
- 命令与结果：
  - `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pockt48.lrc_to_cc_video.domain.registry.RegistrySerializationCrossPlatformTest` → 5/5 通过（BUILD SUCCESSFUL）。
  - `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pockt48.lrc_to_cc_video.data.capability.AndroidCapabilitySmokeTest` → 1/1 通过（BUILD SUCCESSFUL）。
- 环境采集：`Ready`，`pipelineVersion=1`，`media3Version=1.11.1`；
  `buildFingerprint=HUAWEI/NOH-AN00/HWNOH:12/HUAWEINOH-AN00/104.2.0.196C00:user/release-keys`；
  AVC 编码器：
  - `OMX.google.h264.encoder`（硬件 false）
  - `OMX.hisi.video.encoder.avc`（硬件 true）
  - `c2.android.avc.encoder`（软件 false）
- 声明查询结果：
  - `720p@30` → `Supported([OMX.google.h264.encoder(false), OMX.hisi.video.encoder.avc(true), c2.android.avc.encoder(false)])`
  - `1080p@30` → `Supported([OMX.google.h264.encoder(false), OMX.hisi.video.encoder.avc(true), c2.android.avc.encoder(false)])`
- 日志证据：`app/build/outputs/androidTest-results/connected/debug/NOH-AN00 - 12/logcat-...AndroidCapabilitySmokeTest...txt`（tag `B02ASmoke`）。
- 该 smoke 未执行编码、未写入 Registry、未认定为 Bootstrap。

## 4. Git 前后状态与完整变更范围

由于采用 commit + 未跟踪文件模式，`git diff HEAD` 仅覆盖已跟踪改动；以下同时列出完整未跟踪清单。

### 4.1 前（开工时）

```text
$ git branch --show-current
main
$ git rev-parse HEAD
0d86fdab5857a720a0c465ce0671aaa171571a25
$ git status --short
（空，工作区干净）
```

执行期间远端合入文档归档提交（`bd8d3d5 Merge pull request #7 ...`），仅移动 docs，不影响源码；当前 HEAD 为 `bd8d3d5e0fb56b9c83ceb3e4a7def46b947a3b2b`。本轮未执行 commit/push/merge。

### 4.2 后（当前）

已跟踪修改（`git diff --stat` / `--check` 无空白错误）：

```text
 data/export/AvcEncoderCapabilities.kt          | 45 +
 domain/cache/CapabilityQueryCoordinator.kt     | 35 +-
 domain/cache/RegistryVersionSource.kt          | 10 +-
 domain/model/VerifiedOutputRegistry.kt         | 40 +-
 domain/registry/RegistrySnapshotBuilder.kt     | 18 +-
 test/.../cache/CacheTestFixtures.kt            | 14 +-
 test/.../cache/CapabilityQueryCoordinatorTest.kt | 149 +-
 test/.../cache/RequestGenerationTrackerTest.kt | 22 +
 test/.../policy/VerifiedRecordLookupTest.kt    | 24 +-
 9 files changed, 313 insertions(+), 44 deletions(-)
```

未跟踪新增完整清单：

```text
app/src/main/java/com/pockt48/lrc_to_cc_video/data/capability/AndroidApiCompatibility.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/data/capability/AndroidDeclarationCapabilityQuery.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/data/capability/AndroidEnvironmentCollector.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/data/capability/BuiltinVerifiedRegistrySource.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/data/capability/CapabilityQueryEvaluator.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/data/capability/EnvironmentResolutionEvaluator.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/CompositionPipelineVersion.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/di/CapabilityModule.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/domain/cache/VerificationQueryContext.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/DeviceEnvironmentCollection.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/domain/registry/RegistrySnapshotPreparation.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/domain/repository/CapabilityQueries.kt
app/src/test/java/com/pockt48/lrc_to_cc_video/data/capability/BuiltinVerifiedRegistrySourceTest.kt
app/src/test/java/com/pockt48/lrc_to_cc_video/data/capability/CapabilityQueryEvaluatorTest.kt
app/src/test/java/com/pockt48/lrc_to_cc_video/data/capability/EnvironmentResolutionEvaluatorTest.kt
app/src/test/java/com/pockt48/lrc_to_cc_video/domain/registry/RegistryImmutabilityTest.kt
app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/capability/AndroidCapabilitySmokeTest.kt
app/src/androidTest/java/com/pockt48/lrc_to_cc_video/domain/registry/RegistrySerializationCrossPlatformTest.kt
docs/optimization/ux-03-03-b-02-a/01-implementation-report.md
docs/optimization/ux-03-03-b-02-a/02-test-and-acceptance-report.md
```

## 5. 契约验收情况

| 验收项 | 状态 |
|---|---|
| N01 Registry 快照不可变、无绕过路径、输入/返回集合隔离 | PASS（6 JVM 测试） |
| N02 版本与 records 同源快照、声明结果一致、Supported 过滤、默认复用 VerifiedRecordLookup、乱序/ABA/失效不污染 | PASS（协调器测试） |
| N03 声明查询异常与明确不支持区分、不把空列表/异常当 Unsupported、部分失败有支持证据按契约 | PASS（8 JVM 测试 + 真机查询） |
| Android 环境采集：真实身份、Build.FINGERPRINT、实际 Media3 版本、维护型 pipelineVersion、编码器身份 | PASS（JVM + 真机 smoke） |
| API 28 兼容分支处理（不猜测、不完整/失败） | PASS（JVM）；NOT TESTED 真机 |
| 正式空 Registry 数据源，不写黄金向量/假版本，失败不掩盖 | PASS（4 JVM 测试） |
| DI 与作用域、单一协调器 Mutex/令牌、缓存不可绕过 | 编译期 Hilt PASS；真机容器注入 NOT TESTED |
| 原有 374 项回归 | PASS（404 全过） |
| Debug 构建 / Lint | PASS |
| 跨平台 Registry 字节一致性（Android 运行时） | PASS（5 项） |
| 真机环境采集与声明查询 smoke | PASS（PGFM10 API 36） |

## 6. 未验证事项（NOT TESTED）

1. **API 28 真机**：无 API 28 设备；该分支仅通过纯 JVM 单测覆盖。
2. **Hilt 运行时注入**：`assembleDebug` 已验证 Hilt 图编译；smoke 直接实例化组件，未通过应用容器从 Hilt 获取验证。
3. **真机编码器 VERIFIED 认证 / Bootstrap**：未执行（明确禁止，不把 smoke 等同 Bootstrap）。
4. **真实多线程形式化证明**：仅 JVM 并发测试 + Mutex/AtomicLong 设计，未做形式化并发验证。
5. **真实环境变化触发失效**：协调器提供失效 API，但环境变化检测/调用接线属 B-02-B，未实现。
6. **UI/ViewModel/生产导出路径**：按禁止范围未修改、未验证。
