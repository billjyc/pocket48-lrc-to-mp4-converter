# P0-1 修复正式接入审批 · 变更摘要

- 变更主题：将 `androidx.media3:media3-effect:1.11.1` 替换为「回移上游 GL 同步对象释放」的最小补丁 AAR
- 关联文档：[12-p0-1-upstream-audit-and-patch.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/12-p0-1-upstream-audit-and-patch.md)（上游审计与补丁）、[13-p0-1-validation.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/13-p0-1-validation.md)（专项验收）
- 当前状态：**已实现、专项验收通过、已在工作区默认启用（未 commit / 未 push）**；R8 装机门禁首轮暴露 `packageScope` 启动崩溃，收窄为 `androidx.**` 后复验**通过**（代价：release 体积相对基线 +10.29%，见 §8）
- 审批请求：批准（或附条件批准）把该补丁纳入正式发布依赖

## 1. 变更目的

修复 P0-1：多输入合成导出约 7～8 分钟后因 GL 同步对象无界累积而失败（`GlUtil$GlException: glError: out of memory`）。该缺陷使真实回放（30 分钟以上）在主场景不可用，是 Phase 10.5 的唯一 A 类发布阻断。

根因（源码级）：`TexIdTextureManager.onInputFrameProcessed` 每帧创建 1 个 `GLsync`，契约要求消费方释放；`MultipleInputVideoGraph.onCompositionVideoFrameProcessorInputFrameProcessed(int textureId, long syncObject)` 接收后从未调用 `GlUtil.deleteSyncObject`。官方 1.11.1、1.12.0-rc01、`main` 分支均未修复。

## 2. 变更范围（将纳入版本控制的文件）

| 类别 | 路径 | 说明 | 体积 |
| --- | --- | --- | --- |
| 构建配置 | [app/build.gradle.kts](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/build.gradle.kts#L29-L36) | release R8 `packageScope` 收窄为 `setOf("androidx.**")`（R8 门禁修复，与补丁本身无耦合）；`signingConfig` 未改动 | 3 行 + 2 行注释 |
| 依赖解析 | [settings.gradle.kts](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/settings.gradle.kts#L20-L42) | 新增文件式 Maven 仓库并默认启用（+30 行）；`-Pmedia3EffectPatch=off` 回退官方依赖 | 30 行 |
| 生产补丁 | [patches/0001-delete-composition-input-sync-object.patch](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/tools/media3-effect-patch/patches/0001-delete-composition-input-sync-object.patch) | 唯一进生产的 diff（+9 行） | 12 KB（含目录） |
| 诊断补丁 | `patches/0002a-*.patch`、`patches/0002b-*.patch` | 仅诊断版使用，不进生产 AAR | 同上 |
| 构建脚本 | [build_patched_aar.sh](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/tools/media3-effect-patch/build_patched_aar.sh) | 下载校验 → 打补丁 → `javac` → 重打包 → 字节码断言 → 写台账（7,874 B） | — |
| 二进制产物 | `repo/`、`repo-diag/`、`repo-count/` | 三个 AAR 变体（各 401,612～401,630 B）+ POM + Apache 2.0 `LICENSE` + 各自 `BUILD-LEDGER.txt` | 424 / 416 / 416 KB |
| 许可证 | [LICENSE](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/tools/media3-effect-patch/LICENSE) | Apache 2.0 全文，随 AAR 一同分发 | 11,358 B |
| 测试代码 | [CompositionGateTest.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/androidTest/java/com/pockt48/lrc_to_cc_video/experiment/CompositionGateTest.kt)、[ResourceSampler.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/androidTest/java/com/pockt48/lrc_to_cc_video/experiment/ResourceSampler.kt) | 门禁参数与资源采样扩展，位于 `androidTest`，不进生产 APK | — |

**不应纳入版本控制**：`tools/media3-effect-patch/.work/`（8.0 MB，解压的完整 upstream 源码、下载的 AAR/JAR、`javac` 中间产物）。**已处理**：`.gitignore` 新增 `tools/media3-effect-patch/.work/`，`git check-ignore` 验证命中，`git status --untracked-files=all` 中无 `.work/` 条目。
**不在本次范围**：`docs/TRAE_CN_Model_Guide.md`、`01-design.md`、`verify_drift.py` 等既有未提交改动与本次补丁无关。

## 3. 变更内容

### 3.1 依赖解析（settings.gradle.kts）

```kotlin
// 默认 "1"（生产补丁）；diag / count 切换诊断与对照变体；off 关闭替换
val media3EffectPatch = providers.gradleProperty("media3EffectPatch").orNull ?: "1"
if (media3EffectPatch != "off") {
    maven {
        name = "media3EffectPatch"
        url = rootDir.resolve(when (media3EffectPatch) {
            "diag" -> "tools/media3-effect-patch/repo-diag"
            "count" -> "tools/media3-effect-patch/repo-count"
            else -> "tools/media3-effect-patch/repo"
        }).toURI()
        content { includeModule("androidx.media3", "media3-effect") }
    }
}
```

- 这是**文件式 Maven 仓库**：`repo/` 目录本身就是 Maven 布局，Gradle 直接读目录，不需要 Maven 服务、内网 Nexus 或 Artifactory。
- 该仓库注册在 aliyun 镜像**之前**，`includeModule` 限定只拦截 `media3-effect` 一个坐标。
- **默认启用**（D3 决策）：任何人执行默认构建都自带修复，不存在「漏传属性 → 发布包仍是有缺陷的官方 1.11.1」的风险。
- `-Pmedia3EffectPatch=off` 是唯一回退入口；`diag` / `count` 仅用于诊断与对照，不用于发布。

### 3.2 生产补丁（0001）

```java
private void onCompositionVideoFrameProcessorInputFrameProcessed(int textureId, long syncObject) {
  checkState(contains(compositorOutputTextureReleases, textureId));
  compositorOutputTextureReleases.get(textureId).release();
  // OnInputFrameProcessedListener requires the sync object to be deleted after use.
  try {
    GlUtil.deleteSyncObject(syncObject);
  } catch (GlException e) {
    handleVideoFrameProcessingException(e);
  }
  compositorOutputTextureReleases.remove(textureId);
  queueCompositionOutputInternal();
}
```

只做所有权归还：不改变纹理释放顺序、输出时钟、队列顺序；**不引入** `glFinish` / `glClientWaitSync`；异常走该类既有的 `handleVideoFrameProcessingException`，不吞异常。

### 3.3 依赖坐标与版本

| 项 | 变更前 | 变更后 |
| --- | --- | --- |
| 版本目录 `gradle/libs.versions.toml` | `media3 = "1.11.1"` | 不变 |
| `app/build.gradle.kts` 依赖声明 | 4 个 `libs.media3.*` | 不变 |
| `media3-effect` 坐标 | `androidx.media3:media3-effect:1.11.1`（Gradle 缓存） | 同坐标，本地 AAR |
| 其余 media3 模块 | 官方 1.11.1 | **不变**（`media3-transformer` / `common` / `exoplayer` 仍取官方） |

已用 init script 打印 `debugRuntimeClasspath` 与 `debugAndroidTestRuntimeClasspath`，确认 `media3-effect` 唯一解析到本地 AAR，**无重复依赖**。

## 4. 明确不改变的内容

- `app/src/main` 生产源集：零改动。
- `applicationId = com.pockt48.lrc_to_cc_video`：未改。
- 签名配置：未改。
- 10.4 冻结的媒体语义：`Composition` 构造、多 sequence 与图层顺序、`Crop`、`FrameCache(2)`、`PreviousFrameEffect`、`DanmuOverlay`、AAC 直通、`ExportClip` 时间映射、非零起点裁剪、纯弹幕路径、取消/失败清理与发布流程均未触碰。
- Gradle 缓存中的 AAR：未修改、未作为输入。
- 未新增任何第三方依赖，APK 体积不变（补丁仅替换既有模块字节码）。

## 5. 验证证据（摘要）

| 项 | 结果 |
| --- | --- |
| 默认构建（不传属性，含补丁） | `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --rerun-tasks` → `BUILD SUCCESSFUL in 2m 54s`（59 tasks executed） |
| 回退构建（`-Pmedia3EffectPatch=off`） | `./gradlew -Pmedia3EffectPatch=off :app:assembleDebug --rerun-tasks` → `BUILD SUCCESSFUL in 52s`（41 tasks） |
| 补丁字节码入包 | `dexdump` 统计全部 18 个 dex 的 `deleteSyncObject`：默认版 **8 处**、`off` 版 **7 处**，差值恰为补丁新增的 1 处；目标方法体内含 `GlUtil.deleteSyncObject:(J)V` 且 `GlException` catch 覆盖该区间 |
| 泄漏消除（NOH-AN00） | `--count-only` 8 min：`created 14,400 / deleted 0 / live 14,400`；`--diag` 30 min：`created = deleted = 54,000 / live 0` |
| 长任务 | 8 / 10 / 30(720P) / 30(1080P) / 60 / 97 分钟全部 `done`（97 min 174,510 帧，末帧 PTS 5,816,966,439 µs） |
| 裁剪 | 97 min 中段（`startUs=2.9e9`）视频 −2.0 / −21.0 ms、音频 NCC 0.963–0.971；尾段（`5.5e9`）−16.0 / −49.0 ms、NCC 0.753–0.940；无 `ambiguous` |
| 同步 / 漂移 | T6 四轮 PASS（late 112.68–129.35 ms、`early_frames` −3.38～−3.88）；12 markers 帧误差 ≤0.067 ms、累计漂移 −0.002 帧 |
| 失败 / 取消 / 恢复 | 6 项全 PASS（正常取消 406 ms、冻结 1,624 ms 取消、输出不可写 `failed 7001`、双取消幂等、写盘 kill `interrupted` 且清理、恢复 `OK`） |
| 资源 | 所有修复轮 FD `start 108 / peak 212–214 / end 154`，不随帧数增长；native 峰值 32.5–33.3 MB |
| 性能回归 | 5 min 720P 各 3 轮：base 中位 68,215 ms vs patched 67,065 ms（**−1.7%**），组内离散 2.98% / 0.37%，六轮成片字节与末帧 PTS 完全一致 |
| T3 纯弹幕 | 720P −10.2%、1080P −11.1%，成片字节两版相同 |
| R8 装机门禁 | 首轮启动 `IllegalAccessError`（`packageScope` 缺陷，与补丁无关）→ 收窄为 `androidx.**` 后复验通过；补丁仍在 dex，体积 +10.29% | **通过**（见 §8） |
| 长片倍率 | 4.84× / 2.51× / 4.66× / 4.75×，无随时长衰减 |

专项验收 10 条全部满足，逐条证据见 `13-p0-1-validation.md` §11。

## 6. 风险与缓解

| 风险 | 等级 | 缓解 |
| --- | --- | --- |
| 上游后续自行修复，本地补丁成为分叉 | 中 | 补丁保留为独立 patch 文件 + `BUILD-LEDGER.txt` 记录 base/patched SHA-256；上游发布修复后评估是否回归官方版本 |
| 仅在 NOH-AN00（Kirin/Mali）实测，原失败设备 iQOO Neo10（Adreno）未复测 | 中 | 修复语义是所有权归还，与 GPU 厂商无关；仍建议接入后在 Adreno 设备补跑 8 / 30 分钟 |
| 字节码级替换绕过上游 CI，编译参数可能与官方不完全一致 | 低 | `javac -source 8 -target 8` 与原始字节码级别一致；AAR 结构、资源、POM 保持原样；`javap`/`dex` 双重断言 |
| 替换依赖后构建可复现性依赖 `tools/media3-effect-patch/` 目录 | 中 | 二进制 AAR 与台账一并入库；目录本身是文件式 Maven 仓库，无需额外服务，见 D2 |
| 同坐标 AAR 变更不被增量构建感知 | 低 | 已固化 `--rerun-tasks` 要求，并写入构建脚本说明与文档 |
| R8 收窄 `packageScope` 带来 release 体积增量 | 中 | 42,229,790 B（相对 10.2 基线 +10.29%）；如不可接受，可单独评估「仅保留 `kotlinx.**` 重打包」与资源压缩，但需重新做启动门禁 |
| 本地仓库缺失时静默回退官方 1.11.1 | 低 | `repo/` 随仓库入库，正常检出必然存在；CI 可用 `--rerun-tasks` 全量构建复核 |

## 7. 回滚方案

| 层级 | 操作 | 影响 |
| --- | --- | --- |
| L1 撤回实验依赖 | 构建加 `-Pmedia3EffectPatch=off` | 解析回 Gradle 缓存官方 1.11.1，`sha256` 与台账 base `aacaf7d4…f0ab` 一致；APK 内 `deleteSyncObject` 由 8 处降为 7 处 |
| L2 完全移除资产 | 删除 `tools/media3-effect-patch/` + 移除 `settings.gradle.kts` 仓库块 | 默认构建通过，生产代码无 diff |
| L3 数据兼容 | 无需操作 | 无数据库 schema 变更、无草稿格式迁移、无导出配置变更 |
| L4 线上回退 | 重装上一版 APK | 历史作品与草稿可正常打开；`restore()` 仅清理 `IS_PENDING` 残留 |

## 8. R8 装机门禁实测结论（修复后通过）

| 步骤 | 结果 |
| --- | --- |
| 第一轮 `:app:assembleRelease --rerun-tasks` | `BUILD SUCCESSFUL in 3m 20s`（51 tasks），38,927,770 B |
| 第一轮临时密钥 + `zipalign` + `apksigner` | 通过，`r8gate-signed.apk` 38,946,317 B（密钥一次性，未写入构建脚本） |
| 补丁是否被 R8 移除 | **未被移除**：mapping 中 `MultipleInputVideoGraph` 内联区间 87:89 / 90:94 / 95:106 对应补丁源码 492 / 508 / 494 行 |
| 第一轮装机启动 | **失败**：`java.lang.IllegalAccessError: Class kotlin.sequences.d extended by class ic2 is inaccessible`（`MainActivity.<init>(MainActivity.kt:181)`） |
| 根因 | `optimization.packageScope` 含 `kotlin.**` 触发重打包，`SequencesKt___SequencesJvmKt`(→`ic2`) 被移到默认包，父类 `SequencesKt__SequenceBuilderKt`(→`kotlin.sequences.d`) 留在原包且包级可见。属现有 release 配置缺陷，**与 media3 补丁无关** |
| 修复 | [app/build.gradle.kts](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/build.gradle.kts#L29-L36)：`packageScope = setOf("androidx.**")`（已按方案 A 实施） |
| 第二轮构建/签名 | `BUILD SUCCESSFUL in 5m 33s`，42,229,790 B；`r8gate2-signed.apk` 42,253,941 B，`apksigner verify` 通过 |
| 第二轮装机启动 | **通过**：`am start -W` 返回 `TotalTime: 292`，`pidof` 命中，`topResumedActivity=.../.MainActivity`，`logcat -s AndroidRuntime:E` 为空，`IllegalAccessError` 0 次，截图确认首页正常渲染 |
| 补丁复检 | mapping 仍含 `deleteSyncObject` 内联（87:89 / 90:94 / 95:106），`classes.dex` 内 `glDeleteSync` 3 处 |
| 设备还原 | 已完整还原：旧包 `adb install -t` 重装 + `run-as tar -xf` 还原数据，启动正常，无 FATAL |
| 代价 | release APK 38,927,770 → **42,229,790 B（+8.48%）**，相对 10.2 基线 +10.29%（原 +1.42%）；增量在 `classes*.dex`，属放弃 Kotlin/KotlinX 重打包的必然结果 |
| release 内真实链路 | **通过**：同一 `r8gate2-signed.apk` 用 `adb shell input` 驱动，走通「HTTP 导入 LRC → 纯弹幕导出 83.29 MB / 36,929 帧 / 1280×480」与「导入 60 s 视频 → 合成导出 157 MB / 36,929 帧 + AAC 60 s 原声」，MediaStore 与 `ffprobe` 双向校验，`GlException`/`ExportException`/`FATAL` 均 0 次（详见 `08-release-validation.md` §5.6） |
| 仍未覆盖 | release 内未触发多输入（≥2 sequence）合成；相册播放与剪映导入已于 2026-12-13 补测通过（97 min 2.69 GB / 180 min 5.18 GB 成片在华为视频播放、跨 2 GB/4 GB 偏移 seek、片尾结束正常，剪映识别时长并成功导入时间轴；剪映内大文件预览播放与剪映再导出未做），详见 `13-p0-1-validation.md` §12 第 7 项 |

## 9. 接入后仍需补齐的发布门禁（不属 P0-1）

1. ~~R8 装机门禁~~ **已完成**：修复 `packageScope` 后启动验证通过，并在同一签名包内跑通真实创作/导出链路；待审批方确认接受 +10.29% 体积代价。
2. ~~依赖坐标 CVE 联网审计~~ **已完成**：153 个最终解析组件经 OSV 查询，仅 `guava 33.3.1-android` 与 FFmpeg 6.1.4 命中且判定不可达，无阻断级漏洞（`08-release-validation.md` §4.1）。
3. 升级 / 回滚覆盖安装验证（数据备份/还原链路已实测可用，跨签名升级因签名不同无法共存，仍为环境限制项）。
4. ~~180 分钟真实回放~~ **已完成**：`live180.mp4`（10,800 s）跑完 41.1 min，`done`，5,185,990,702 B / 324,000 帧 / 末帧 PTS 10,799.966 s；Adreno 设备复跑仍建议排期。

## 10. 需审批方决策的事项

| ID | 决策项 | 可选项 | 建议 | 状态 |
| --- | --- | --- | --- | --- |
| D1 | `.work/` 构建中间产物是否入库 | 加 `.gitignore` / 入库 | **加 `.gitignore`**（含完整 upstream 源码与 8 MB 中间产物，无复现价值） | **已处理**：`.gitignore` 新增 `tools/media3-effect-patch/.work/`，`git check-ignore` 验证命中；`tools/` 下 17 个待跟踪文件全部为补丁/脚本/AAR/POM/台账/许可证，且每个变体目录只有一份 `BUILD-LEDGER.txt` |
| D2 | 补丁 AAR 分发方式 | 仓库内 `repo/` 入库 / 搭建内网 Maven / 仅 CI 现场构建 | **仓库内入库**（体积约 1.2 MB，可离线复现，台账可追溯；已确认无内网 Maven，故不走私服） | **已确定**：`repo/` 为文件式 Maven 仓库，随仓库入库，不依赖任何 Maven 服务 |
| D3 | 正式构建如何启用 | 默认仓库条目（不依赖属性）/ 发布流水线固定传 `-Pmedia3EffectPatch=1` | **默认启用，属性只切变体**（避免漏传属性导致发布包仍是有缺陷的官方 1.11.1；回退用 `off`） | **已实施**：`settings.gradle.kts` 默认注册本地仓库，`-Pmedia3EffectPatch=off\|diag\|count` 分别用于回退与诊断 |
| D4 | 诊断变体是否保留 | 保留三变体 / 只留 count / 只留生产版 | **保留三变体**（AAR 不可字节复现，删除后台账哈希无法复核；Adreno 复测与 180 分钟采样仍需计数对照；诊断变体仅在显式传属性时参与解析） | **已确定**：`repo/`(424 KB) + `repo-diag/`(416 KB) + `repo-count/`(416 KB) 共约 1.26 MB 一并入库，默认构建只解析 `repo/` |

> D1 说明：`build_patched_aar.sh` 自行 `mkdir -p .work` 并重新下载、解压、编译全部输入，删除 `.work/` 不影响任何构建步骤；被忽略的目录也不会出现在 `git status` 与归档包中。

> D4 说明：三个变体的 AAR **不可字节级复现**——上游内容为确定性打包（`02-01-1980`），但重打包的 `classes.jar` 条目带本次构建时间（如 `12-12-2026 23:32`），脚本用 `zip -X` 只剥离额外字段、未固定 mtime，重建必然得到不同 SHA-256。因此入库的 AAR 是台账哈希的唯一可信来源；删除任一目录都等于让对应 `BUILD-LEDGER.txt` 失效。

## 11. 审批签署

| 角色 | 结论 | 备注 |
| --- | --- | --- |
| 开发（MuKe Developer） | 建议接入 | 专项验收 10 条全部满足 |
| 技术审批 | 待填 | D1–D4 均已落定，仅需确认或提出修改 |
| 发布审批 | 待填 | 接入后补 §8 三项门禁 |

> 当前代码已实现并验证，`settings.gradle.kts` 已在工作区默认启用补丁依赖（`-Pmedia3EffectPatch=off` 回退）；**未 commit、未 push、未进入下一 Phase**。审批通过后执行提交与发布工程门禁（§8）。
