# P0-1 上游审计与最小补丁

状态：Phase 10.5.1 专项。审计时间 2026-12-12。本文只记录可复核的事实与可回滚的改动，不改动 Phase 10.4 已冻结的媒体语义。补丁的验收实测（长矩阵、裁剪、同步、失败矩阵、性能回归、回滚）见 [13-p0-1-validation.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/13-p0-1-validation.md)，结论为「10 条验收全部满足，建议正式接入」。

## 1. 上游核对结果

| 核对项 | 方法 | 结果 |
| --- | --- | --- |
| 是否存在含修复的官方稳定版 | `https://dl.google.com/dl/android/maven2/androidx/media3/media3-effect/maven-metadata.xml` | **不存在**。`<latest>` / `<release>` 均为 `1.12.0-rc01`，尚无 `1.12.0` 正式版；1.11.1 为最新稳定版 |
| 1.11.1 源码是否含释放 | 本地解压 `effect-1.11.1-sources.jar`，统计 `MultipleInputVideoGraph.java` 中 `deleteSyncObject` | **0 次**；方法体只接收 `syncObject` 参数，从不使用 |
| 1.12.0-rc01 源码是否含释放 | 同上，`effect-1.12.0-rc01-sources.jar` | **0 次**，与 1.11.1 完全一致 |
| 官方 main 分支是否已修 | 抓取 `https://raw.githubusercontent.com/androidx/media/main/libraries/effect/src/main/java/androidx/media3/effect/MultipleInputVideoGraph.java` | **未修**：`syncObject` 仅出现在 lambda 与方法签名两处，无 `deleteSyncObject`。Issue 正文亦写明「reproduced ... in 1.9.2 and 1.11.1 and main」 |
| 贡献者提交 | `TuskEnd/media` 的 `a44565888e1917079c44a1723dd16818888ea0e5`、`0b047e9a99fd7b13cb0b879b50f6c6471ed01f2f` | 两个提交内容相同（同一处最小 diff），属于个人 fork，**未进入官方分支**，因此不能作为「已发布」依据 |

**结论**：Task 书中「官方 main 已包含释放逻辑」的描述与实际源码不符。本轮按下述事实推进：

- Issue `androidx/media#3519` 确实描述同一缺陷（`MultipleInputVideoGraph` 泄漏传给 `onInputFrameProcessed` 的 sync object，Adreno 上表现为 FD 耗尽）。
- 官方任何已发布版本（含 1.12.0-rc01）与 main 分支都**没有**这段释放逻辑。

因此走路线 B：在 1.11.1 对应源码上回移最小修复，官方 main 仅作对照。

## 2. 根因确认（源码级）

调用链（`media3-effect:1.11.1`）：

```text
TexIdTextureManager.onInputFrameProcessed(...)                  // 每个输入纹理帧
  -> GlUtil.createGlSyncFence()                                  // 创建 1 个 GLsync
  -> frameProcessedListener.onInputFrameProcessed(texId, sync)    // 契约：调用方负责 delete
     -> MultipleInputVideoGraph.onCompositionVideoFrameProcessorInputFrameProcessed(texId, sync)
        -> sync 参数从未使用，直接丢弃                             // 泄漏点
```

`MultipleInputVideoGraph.java:485-491` 原文（1.11.1）：

```java
private void onCompositionVideoFrameProcessorInputFrameProcessed(int textureId, long syncObject) {
  checkState(contains(compositorOutputTextureReleases, textureId));
  compositorOutputTextureReleases.get(textureId).release();
  compositorOutputTextureReleases.remove(textureId);
  queueCompositionOutputInternal();
}
```

- `OnInputFrameProcessedListener` 的 javadoc 明确要求实现方在用完后删除 sync object。
- 同一份 AAR 内其它 fence 站点是自平衡的：`FinalShaderProgramWrapper`（预处理器输出）与 `DefaultVideoCompositor.releaseOutputTextureInternal` 都正确 `deleteSyncObject`。仅 composition 输入这一处漏掉。
- 只有 `INPUT_TYPE_TEXTURE_ID` 输入才会走 `TexIdTextureManager`；纯弹幕路径是单输入 `INPUT_TYPE_SURFACE`，走 `ExternalTextureManager`，**不经过该路径**。这解释了「纯弹幕正常、多输入合成必泄漏」。
- 每帧 1 个 fence、30 fps 即 30 个/s。iQOO Neo10（Adreno）上每个 GLsync 占一个 FD，约 3.2 万帧（≈7～8 分钟）耗尽；失败点是 `glFenceSync` 返回 0，最终以 `GlUtil$GlException: glError: out of memory` 抛出。**这不是物理内存不足**，而是驱动侧同步对象累积。

## 3. 设备无关性（本轮新增实测）

10.5 的全部失败样本都出现在 iQOO Neo10。10.5.1 在 NOH-AN00（Kirin/Mali）上用**未修复**依赖 + 计数插桩复测，结果如下：

| 版本 | 用例 | 输出帧 | fence created | fence deleted | fence live | native_peak | 终态 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 未修复 + 计数（`--count-only`） | `long_30m` / 720 / `hold=yes` / 8 分钟 | 14,400 | 14,400 | **0** | **14,400** | 51,708 KB | `done` |
| 已修复 + 计数（`--diag`） | 同上参数但 30 分钟 | 54,000 | 54,000 | 54,000 | **0** | 35,088 KB | `done` |

判读：

- 泄漏与 SoC 无关：Mali 上同样每帧 +1、删除数为 0，`fence_live` 与帧数严格线性。
- Mali 的 GLsync 不按 FD 计数，因此 8 分钟不会报错，而是把资源记在 native/GPU 侧（未修复 8 分钟 native 已 51.7 MB，且 30 分钟基线峰值 114.9 MB）。
- 结论：**不能用「NOH-AN00 上不报错」否定 P0-1**；正确判据是 `fence_live` 是否随帧数无界增长，而不是是否抛出 `GL_OUT_OF_MEMORY`。

## 4. 最小补丁

文件：`tools/media3-effect-patch/patches/0001-delete-composition-input-sync-object.patch`

```diff
--- a/androidx/media3/effect/MultipleInputVideoGraph.java
+++ b/androidx/media3/effect/MultipleInputVideoGraph.java
@@ -51,6 +51,7 @@
 import androidx.media3.common.VideoGraph;
+import androidx.media3.common.util.GlUtil;
 import androidx.media3.common.util.GlUtil.GlException;
@@ -486,6 +487,12 @@
     checkState(contains(compositorOutputTextureReleases, textureId));
     compositorOutputTextureReleases.get(textureId).release();
+    // OnInputFrameProcessedListener requires the sync object to be deleted after use.
+    try {
+      GlUtil.deleteSyncObject(syncObject);
+    } catch (GlException e) {
+      handleVideoFrameProcessingException(e);
+    }
     compositorOutputTextureReleases.remove(textureId);
```

设计约束与理由：

- 只增加「释放调用 + 异常转交」，不改变纹理释放顺序、不改变输出时钟、不改变队列顺序。
- **不加入 `glFinish` / `glClientWaitSync`**：本修复只做所有权归还，不引入任何等待，因此不会带来同步语义变化或额外帧延迟。
- `GlException` 走既有的 `handleVideoFrameProcessingException`，与相邻 `MultipleInputVideoGraph` 的错误路径一致，不吞异常。
- 与 `DefaultVideoCompositor.releaseOutputTextureInternal` 的既有写法同构，属于同一套上游约定。

### 4.1 诊断补丁（不进生产）

| 文件 | 内容 | 使用条件 |
| --- | --- | --- |
| `0002a-diag-fence-counter-created.patch` | 在 `TexIdTextureManager` 记录 fence 创建次数 | `--count-only`、`--diag` |
| `0002b-diag-fence-counter-log.patch` | 在释放点后记录删除次数并每 1000 帧打一条日志 | 仅 `--diag` |

- 计数补丁可单独落在**未修复**源码上，`--count-only` 因此成为「同源、同编译参数、只差一行释放」的对照 AAR。
- 计数用 `AtomicLong` + 反射读取（`ResourceSampler`），不打印逐帧日志，避免日志本身改变性能。
- 三个变体写各自的本地 maven 仓库（`repo` / `repo-diag` / `repo-count`），互不覆盖。

## 5. 构建方式

```sh
tools/media3-effect-patch/build_patched_aar.sh               # 生产补丁 → repo/
tools/media3-effect-patch/build_patched_aar.sh --diag        # 修复+计数 → repo-diag/
tools/media3-effect-patch/build_patched_aar.sh --count-only  # 未修复+计数 → repo-count/
```

脚本行为：

1. 下载并校验 `media3-effect:1.11.1` 的 AAR / sources / POM，以及 `media3-common`、`annotation`、`guava`、`checker-qual` 编译依赖。
2. 解压 sources，按序应用补丁（`--diag` 顺序为 0002a → 0001 → 0002b）。
3. `javac -source 8 -target 8 -cp "$ANDROID_JAR:$CP"` 编译（与原始字节码级别一致；JDK 20 不再允许 `-source 11 -bootclasspath`，Android `android.jar` 也缺 `LambdaMetafactory`，故不使用 `-bootclasspath`）。
4. 覆盖回 `classes.jar` 并重打包 AAR，保持坐标 `androidx/media3:media3-effect:1.11.1`。
5. 用 `javap -c` 断言：生产版必须含 `GlUtil.deleteSyncObject:(J)V` 调用；`--count-only` 必须**不含**该调用（否则对照无效）。
6. 复制 Apache 2.0 全文（`tools/media3-effect-patch/LICENSE`）到仓库目录，并写 `BUILD-LEDGER.txt`（base AAR / patched AAR / sources / 各补丁的 SHA-256）。

**不改动 Gradle 缓存中的 AAR**，也不使用 `~/.gradle/caches` 里的任何文件作为输入。

**产物不可字节级复现**：上游内容为确定性打包（条目时间 `02-01-1980`），但重打包的 `classes.jar` 条目带本次构建时间（实测 `repo-count` 为 `12-12-2026 23:32`），脚本用 `zip -X` 只剥离额外字段、未固定 mtime。因此同一份源码重跑脚本会得到不同 SHA-256，入库的 `repo*/` 是台账哈希的唯一可信来源，不应用「重新构建」来校验历史哈希（Phase 10.5.1 D4 决策：三个变体全部保留入库）。

## 6. 依赖替换方式

`settings.gradle.kts` 增加本地文件式仓库（不经任何 Maven 服务，Gradle 直接按 Maven 目录布局读取仓库内的 `repo/`）：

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

- **默认启用**（Phase 10.5.1 D3 决策）：不传属性即使用补丁 AAR，避免发布流水线漏传属性而静默退回有缺陷的官方 1.11.1。
- `includeModule` 限定只替换这一个模块，不改变其它 media3 构件（`media3-common`、`media3-transformer`、`media3-exoplayer` 仍取官方 1.11.1）。
- 构建命令：`./gradlew :app:assembleDebug :app:assembleDebugAndroidTest`；诊断变体加 `-Pmedia3EffectPatch=diag|count`，回退官方依赖加 `-Pmedia3EffectPatch=off`。
- **切换变体必须加 `--rerun-tasks`**：实测增量构建不感知同坐标 AAR 内容变化，先打补丁再打原版会得到字节完全相同的 APK（`sha256` 相同），从而把「原版」误判为「已修复」。

### 6.1 解析与字节码校验

| 校验 | 方法 | 结果 |
| --- | --- | --- |
| 解析到本地 AAR 且不重复 | 临时 init script 打印 `debugRuntimeClasspath` 中 `media3-effect` 的 `file` | 默认唯一一条指向 `tools/media3-effect-patch/repo/.../media3-effect-1.11.1.aar`；`count` 指向 `repo-count`；`off` 指向 Gradle 缓存原版。**未出现重复 media3-effect** |
| 补丁进入 APK 字节码 | `dexdump -d` 反汇编全部 18 个 dex 并统计 `deleteSyncObject` | 默认版共 8 处（其中 `classes17.dex` 为目标类），`off` 版 7 处，**差值恰为补丁新增的 1 处**；目标方法体内含 `invoke-static ... GlUtil.deleteSyncObject:(J)V` 且 `catches: ... GlUtil$GlException` 覆盖该区间 |
| 对照版确实未修复 | 同上，定位 `onCompositionVideoFrameProcessorInputFrameProcessed` 方法体 | 无 `deleteSyncObject` 调用 |
| 与 1.11.1 同一版本号 | `BUILD-LEDGER.txt` 记录 base/patched 两个 AAR 的 SHA-256 | 已记录，可回溯 |

> 注：`build-tools/37.0.0` 不含 `dexdump`，取证使用 `build-tools/35.0.0/dexdump`；目标类在 `classes17.dex`（共 18 个 dex）。

## 7. 回滚方案

| 场景 | 操作 | 验证 |
| --- | --- | --- |
| 撤回依赖替换 | 构建加 `-Pmedia3EffectPatch=off` | 解析回 Gradle 缓存中的官方 1.11.1 AAR，`sha256` 与 `BUILD-LEDGER.txt` 中 base `aacaf7d4…f0ab` 一致；APK 内 `deleteSyncObject` 由 8 处降为 7 处 |
| 完全移除实验资产 | 删除 `tools/media3-effect-patch/` 并移除 `settings.gradle.kts` 中的仓库块 | 默认构建通过；`git diff` 不含其它模块改动 |
| 正式接入后回滚 | 加 `off` 重新构建发布包 | 需重跑 10.5 的失败用例以确认复现（预期 iQOO 上 8 分钟失败） |

由于补丁不改动 `settings.gradle.kts` 之外的任何生产代码，回滚不涉及业务代码、草稿、模板或导出配置。

## 8. 与「四项候选方案」的关系

`11-p0-1-fix-proposal.md` 中的方案 1（升级 rc01）已被实测排除；方案 2（分段合成）与方案 4（单输入自定义合成器）都会改变 10.4 冻结的媒体语义或需重做 10.4 门禁。本轮的最小依赖补丁**不触碰任何生产源集**，若验收通过，应作为首选接入路径；方案 2 / 4 保留为「上游长期不修时的替代路线」。
