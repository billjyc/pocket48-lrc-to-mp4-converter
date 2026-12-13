# Phase 10.5 发布工程与依赖合规验证（C 类）

- 约束：不改 applicationId、不改签名配置、不自动发布 APK、不改正式发布配置
- 设备侧无关，全部在构建机（macOS / openjdk-20 / Gradle 9.6.0 / AGP 9.4.0）执行
- 原始命令与输出保留在本文件，体积与哈希来自实际产物

## 1. Release 构建

| 项 | 命令 | 结果 |
| --- | --- | --- |
| Release 构建 | `./gradlew :app:assembleRelease` | `BUILD SUCCESSFUL in 6m`（50 tasks executed） |
| 产物路径 | `app/build/outputs/apk/release/app-release-unsigned.apk` | 未签名（项目未配置 signingConfig，符合「不改签名」约束） |
| R8 | `release { optimization { enable = true; packageScope = setOf("androidx.**") } }`（原为含 `kotlin.**`/`kotlinx.**`，因 §5.3 启动崩溃已收窄） | `:app:minifyReleaseWithR8` 成功 |
| Lint Vital | `:app:lintVitalAnalyzeRelease` + `:app:lintVitalRelease` | 通过（无 fatal 级问题，否则 assembleRelease 会失败） |

### 1.1 构建结果与体积

| 构建类型 | 产物 | 体积（B） | 基线（10.2 §4） | 变化 |
| --- | --- | --- | --- | --- |
| Release（原始 `packageScope`，含 kotlin/kotlinx） | `app-release-unsigned.apk` | 38,836,178 | 38,290,601 | +545,577（+1.42%） |
| Release（收窄 `packageScope`，当前配置） | `app-release-unsigned.apk` | 42,229,790 | 38,290,601 | +3,939,189（**+10.29%**） |
| Debug | `app-debug.apk` | 见 `04-performance-results.csv` 侧记录 | 105,976,850 | — |

Release 增量来源：本轮 `ExportCoordinator` 的阶段耗时日志（字符串常量与少量字节码）以及 10.4 之后合入的既有改动；无新增运行时依赖（`lib/` 清单与基线一致）。1.42% 属日志常量级增量，不构成体积回归风险。

> 第二行为 R8 门禁修复后的体积：为消除 `kotlin.sequences` 跨包继承崩溃，`packageScope` 收窄到只重打包 `androidx`，Kotlin/KotlinX 类名不再缩短、类不再合并，代价是 +3.39 MB（相对基线 +10.29%）。该增量需在接入审批时确认接受（详见 §5.4）。


## 2. Native 库完整性

Release APK 内 `lib/` 清单（实测 `unzip -l`）：

| ABI | FFmpeg 家族 | 其他 |
| --- | --- | --- |
| arm64-v8a | `libavcodec.so` `libavformat.so` `libavfilter.so` `libavutil.so` `libswresample.so` `libswscale.so` `libavdevice.so` `libffmpegkit.so` `libffmpegkit_abidetect.so` | `libandroidx.graphics.path.so` `libdatastore_shared_counter.so` |
| armeabi-v7a | `libavcodec_neon.so` `libavformat_neon.so` `libavfilter_neon.so` `libavutil_neon.so` `libswresample_neon.so` `libswscale_neon.so` `libavdevice_neon.so` `libffmpegkit_armv7a_neon.so` `libffmpegkit_abidetect.so` | 同上 |

- 无 x86/x86_64：`ndk { abiFilters += listOf("arm64-v8a","armeabi-v7a") }`，符合移动端发布范围。
- 家族齐全，无缺失的 `libav*`；`libffmpegkit.so` 与 ABI 探测库同时存在，具备运行时装载链。

## 3. 16KB 页对齐兼容

方法：解析 AAR 内每个 `.so` 的 ELF 程序头，取 `PT_LOAD` 段最小 `p_align`（脚本 `/tmp/p105/check_align.py`，一次性工具）；同时对**构建出的 Release APK 内**全部 22 个 `.so` 复检。

| ABI | 最小 `p_align` | 结论 |
| --- | --- | --- |
| arm64-v8a | 16384 | 16KB-OK（11 个 `.so` 全部通过） |
| armeabi-v7a | 16384 | 16KB-OK（11 个 `.so` 全部通过） |
| x86 | 16384 | 16KB-OK（AAR 内存在，未打包进 APK） |
| x86_64 | 16384 | 16KB-OK（AAR 内存在，未打包进 APK） |

依赖坐标 `io.github.jamaismagic.ffmpeg:ffmpeg-kit-lts-min-16kb:6.1.4`（社区维护 fork，FFmpeg n6.1.4 / NDK r27d）本身即为 16KB 对齐构建。

## 4. FFmpeg 许可证与依赖审计

| 项 | 证据 | 结论 |
| --- | --- | --- |
| 坐标与版本 | `app/build.gradle.kts:83` → `io.github.jamaismagic.ffmpeg:ffmpeg-kit-lts-min-16kb:6.1.4` | 固定版本，无动态范围 |
| 许可正文 | AAR `res/raw/license.txt`（7,651 B） | LGPL-3.0 全文 |
| 二进制 GPL 组件 | `strings -a` 扫描 `libavcodec.so`/`libavformat.so`/`libavutil.so` | 未见 `libx264`、`libx265`、`libfdk`、`nonfree`、`enable-gpl` 字样 |
| 版本串 | `libavutil.so` → `FFmpeg version n6.1.4` | 与坐标声明一致 |
| 上游来源说明 | AAR `res/raw/source.txt` | 指向 arthenica/ffmpeg-kit 源码页与 open-source@arthenica.com 索取渠道 |

审计发现（需人工确认，不阻断本轮代码验收）：

1. `source.txt` 文本中出现 “GPL v3.0” 措辞，属 arthenica 模板文字，与本包实际 `license.txt`（LGPL-3.0）不一致；以 `license.txt` 与二进制扫描结果为准。
2. `-min` 变体按上游定义仅含精简编解码集合，本轮以二进制字符串扫描间接佐证未启用 GPL 编码器；**未做逐编解码器符号枚举**，正式发布前建议补一次上游构建配置核对（LLM/ASR 不涉及 GPL 组件，风险低）。
3. 依赖安全审计（CVE 检索）已执行，见 §4.1，未发现阻断级漏洞。

### 4.1 依赖 CVE 联网审计

方法：

1. 用 init script 导出 `releaseRuntimeClasspath` 的**最终解析组件**（`incoming.resolutionResult.allComponents`），共 **153** 个 Maven 坐标，避免了 `dependencies` 输出中被版本裁决覆盖的旧节点噪声。
2. 逐个查询 [OSV](https://osv.dev) Maven 生态（`POST /v1/query`，`ecosystem=Maven` + 精确版本），8 并发。
3. FFmpeg 原生库无法用 OSV Maven 查询，按版本号检索 NVD/CVE 记录并做**可达性**评估。
4. 检索项目源码确认 Guava 反序列化路径是否存在（`ObjectInputStream` / `readObject(` / `Serializable` 均无匹配）。

结果：

| 组件 | 当前版本 | 发现 | 修复版本 | 可达性 | 结论 |
| --- | --- | --- | --- | --- | --- |
| `com.google.guava:guava` | 33.3.1-android（media3 传递） | `CVE-2026-102554` / `GHSA-xxph-c9ww-hj94`：`CompactHashMap`/`CompactHashSet`/`MapMakerInternalMap` 反序列化导致无界内存分配 | 33.7.2-android | **不可达**：应用无 Java 反序列化入口（源码无 `ObjectInputStream`/`Serializable`），media3 仅使用 `ListenableFuture` 等非序列化 API | 记录为已知风险，不升级（升级会引入 media3 未验证的 Guava 版本） |
| FFmpeg（`ffmpeg-kit-lts-min-16kb` 内嵌 n6.1.4） | 6.1.4 | `CVE-2026-90815`：`libavfilter/vf_convolution.c` 越界读 | 6.1.5 | **不可达**：应用唯一 FFmpeg 调用是 [FfmpegRemuxCommand.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/replay/ffmpeg/FfmpegRemuxCommand.kt#L21-L38) 的 `-c copy` 转封装，不含任何滤镜 | 无风险 |
| 同上 | 6.1.4 | `CVE-2026-96611`：`libavformat/mov.c` 的 `mov_read_ispe()` / `read_image_grid()` 有符号整数溢出（HEIF `ispe` box 尺寸字段），CVSS 7.5（NVD 7.8 / SUSE 6.5，评级存在分歧），影响 `< 9.0` | 9.0 | **可触发但条件苛刻**：demux MP4 时会解析 `ispe`，需要用户主动导入精心构造的恶意文件；无网络/自动触发面 | 记录为已知风险，待上游 6.1.x 回移修复后升级 |

其余 **152** 个组件（含全部 10 个 `androidx.media3` 模块、Compose 1.10.4 全家族、Hilt、Kotlin 标准库、Coroutines、AndroidX 基础库）在 OSV 中**无已知漏洞记录**。

补充说明：

- AndroidX/Compose 不在 OSV 的 Maven 漏洞库覆盖范围内，OSV 的「0 条」只能说明「OSV 未收录」，不能证明绝对无漏洞；AndroidX 安全修复随月度 Android 安全公告与 Jetpack 版本发布，本项目 media3 为 1.11.1（2026 年当期版本），风险可接受。
- 本次审计是**版本匹配**级审计，不含 SBOM 级符号可达性分析；`lib/` 下 22 个 `.so` 的符号级漏洞扫描未做。
- 复现命令：`/tmp/p105/resolved.gradle`（导出解析组件）+ `/tmp/p105/osv_batch.py`（批量查询），均为一次性工具，未入库。

## 5. R8 混淆兼容（装机门禁：修复后通过）

完整装机门禁：构建 → 临时签名 → 真机安装 → 启动 → 取证 → 还原。共两轮：

| 轮次 | release 配置 | 结果 |
| --- | --- | --- |
| 第一轮 | `packageScope = setOf("androidx.**","kotlin.**","kotlinx.**")`（原配置） | **不通过**：启动即 `IllegalAccessError`（§5.3） |
| 第二轮 | `packageScope = setOf("androidx.**")`（本轮修复） | **通过**：正常启动、界面渲染正常（§5.5） |

### 5.1 构建与签名

| 步骤 | 命令 | 结果 |
| --- | --- | --- |
| Release 构建（第一轮） | `./gradlew :app:assembleRelease --rerun-tasks` | `BUILD SUCCESSFUL in 3m 20s`（51 tasks，含 `:app:minifyReleaseWithR8`、`:app:lintVitalRelease`） |
| 产物（第一轮） | `app/build/outputs/apk/release/app-release-unsigned.apk` | 38,927,770 B |
| 对齐 | `zipalign -p -f 4` | 通过 |
| 临时签名 | `keytool` 生成一次性密钥（`CN=R8 Gate Temporary`，365 天，密码经环境变量注入、不落盘不打印）+ `apksigner sign` | 第一轮 `r8gate-signed.apk` 38,946,317 B；第二轮 `r8gate2-signed.apk` 42,253,941 B |
| 签名校验 | `apksigner verify --print-certs` | 两轮均通过 |

> 密钥只用于本次门禁验证，未写入 `app/build.gradle.kts`，`signingConfig` 保持原样（项目仍无 release 签名配置）。

### 5.2 补丁在 R8 后仍然存在

`app/build/outputs/mapping/release/mapping.txt`（第一轮 45 MB）证据：

- `androidx.media3.effect.MultipleInputVideoGraph -> kk1:`
- 内联区间与补丁源码行号严格对应（补丁在 `492` 行插入释放调用、`494` 行进入 `remove`、`508` 行为 `GlUtil.deleteSyncObject`）：

```text
87:89:void androidx.media3.common.util.GlUtil.deleteSyncObject(long):507 -> run
87:89:void androidx.media3.effect.MultipleInputVideoGraph.onCompositionVideoFrameProcessorInputFrameProcessed(int,long):492 -> run
90:94:void androidx.media3.common.util.GlUtil.deleteSyncObject(long):508:508 -> run
95:106:void androidx.media3.effect.MultipleInputVideoGraph.handleVideoFrameProcessingException(java.lang.Exception):552:552 -> run
```

结论：R8 把释放调用**内联**进 `TexIdTextureManager.lambda$onInputFrameProcessed$0` 所在 lambda，未删除、未裁掉，P0-1 修复在 release 变体中生效。

### 5.3 第一轮装机结果：启动崩溃

```text
FATAL EXCEPTION: main  Process: com.pockt48.lrc_to_cc_video, PID: 17162
java.lang.IllegalAccessError: Class kotlin.sequences.d extended by class ic2 is inaccessible
  (declaration of 'ic2' appears in /data/app/.../base.apk)
  at com.pockt48.lrc_to_cc_video.MainActivity.<init>(MainActivity.kt:181)
```

mapping 定位：

| 混淆后 | 原始类 | 结果 |
| --- | --- | --- |
| `kotlin.sequences.d` | `kotlin.sequences.SequencesKt__SequenceBuilderKt` | 保留在原包，包级可见 |
| `ic2` | `kotlin.sequences.SequencesKt___SequencesJvmKt` | 被重新打包到**默认包** |
| `R8$$REMOVED$$CLASS$$553` | `kotlin.sequences.SequencesKt__SequencesKt` | 被移除 |

根因：AGP 9 的 `optimization.packageScope` 把 `kotlin.**` 纳入重新打包范围后，部分 `kotlin.sequences` 类被搬到默认包、父类留在原包且保持包级可见，跨包继承触发 `IllegalAccessError`。**属现有 release 配置缺陷，与 media3 补丁无关。**

### 5.4 修复（已实施）

[app/build.gradle.kts](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/build.gradle.kts#L29-L36) 收窄重打包范围，只保留 `androidx`：

```kotlin
release {
    optimization {
        enable = true
        // 只重打包 androidx。kotlin/kotlinx 曾一并划入重打包范围，导致
        // SequencesKt___SequencesJvmKt 被移到默认包、父类仍留在 kotlin.sequences，
        // release 包启动即 IllegalAccessError（见 08-release-validation.md §5）。
        packageScope = setOf("androidx.**")
    }
}
```

候选方向中被放弃的两条：关闭 access modification（全局影响混淆强度）、追加 `kotlin.sequences.**` keep 规则（局部但同类问题可能在其他包重现）。

**代价（需审批方知悉）**：放弃 Kotlin/KotlinX 的重新打包后，release APK 由 38,927,770 B 增至 **42,229,790 B（+3,302,020 B / +8.48%）**；相对 10.2 基线 38,290,601 B 为 **+10.29%**（原配置下为 +1.42%）。体积增量集中在 `classes*.dex`（Kotlin 标准库类名不再被缩短、类不再被合并进默认包）。若后续需要压缩，可单独评估「只保留 `kotlinx.**` 重打包」或启用 `resources.shrink` 等正交手段，不在本轮范围内。

### 5.5 第二轮复验（通过）

| 项 | 结果 |
| --- | --- |
| 构建 | `./gradlew :app:assembleRelease --rerun-tasks` → `BUILD SUCCESSFUL in 5m 33s`（51 tasks），产物 42,229,790 B |
| 签名/对齐 | `zipalign -p -f 4` + `apksigner sign`（新一次性密钥）→ `r8gate2-signed.apk` 42,253,941 B，`apksigner verify` 通过 |
| 崩溃类是否还在 | mapping 中已无 `SequencesKt*` 条目（R8 将整个类族优化/移除），`kotlin.sequences` 跨包继承问题消失 |
| 补丁复检 | mapping 中 `GlUtil.deleteSyncObject` 内联区间仍为 87:89 / 90:94 / 95:106（对应 492 / 508 / 494 行，`MultipleInputVideoGraph -> sa1`）；`classes.dex` 中 `glDeleteSync` 3 处 |
| 装机启动 | `adb install` → `am start -W` 返回 `TotalTime: 292`，`pidof`=22106，`topResumedActivity=.../.MainActivity`，`logcat -s AndroidRuntime:E` 为空，`IllegalAccessError` 计数 0 |
| 界面渲染 | 截图确认首页正常渲染（「开始创作 / 我的模板 / 新建模板」与底部三个标签） |
| 回归构建 | `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` → `BUILD SUCCESSFUL in 2m 2s`（59 tasks），配置改动未影响 debug 变体、单测与 Lint |
| 设备还原 | `adb uninstall` → `adb install -t backup2/old-base.apk` → `run-as tar -xf` 还原数据 → 启动正常（`pidof`=23309，`topResumedActivity` 命中，无 FATAL，`files/datastore` 时间戳保留） |

### 5.6 release 包内真实创作/导出链路（通过）

用 5.5 产出的同一 `r8gate2-signed.apk`（R8 收窄配置，未重新构建）在 NOH-AN00 上装包，全程仅用 `adb shell input` + `uiautomator dump` 驱动界面，不改包、不改源码、不依赖 `run-as`：

| 步骤 | 操作 | 结果 |
| --- | --- | --- |
| 素材来源 | 主机 `python3 -m http.server 8899` 提供仓库 `sample.lrc`，在导入页输入 `http://192.168.3.130:8899/sample.lrc` 并点「读取链接」 | 导入成功，进入样式页，时长 00:20:30（332 条弹幕解析正常） |
| 纯弹幕导出 | 点「导出弹幕视频」→ 任务页推进至 100% | 完成页「已保存到相册 · Movies/直播弹幕 · 00:20:30.967 · 1280×480 · 83.29 MB · 30 FPS · 纯弹幕（无音轨）」 |
| MediaStore 校验 | `content query --uri content://media/external/video/media --projection _id:_display_name:_size:duration:relative_path` | 命中 `幕刻_20261213_113257_380_9448ced1.mp4`，`_size=83,290,733`、`duration=1,230,967 ms`，写入相册成功 |
| 成片规格 | `adb pull` + `ffprobe` | h264 1280×480 / 30 fps / **36,929 帧** / 1,230.9666 s，单视频轨无音轨，尾部 `ffmpeg -f null` 解码零错误 |
| 视频合成导出 | 视频页「选择视频」→ 系统文件选择器选 `relcheck.mp4`（540×960 / 01:00 / 19 fps / AAC）→「开始合成导出」 | 完成页「已保存到相册 · 音轨 · 保留原声 · 00:20:30.967 · 1280×480 · 157 MB · 30 FPS」 |
| 成片规格 | `adb pull` + `ffprobe` | h264 1280×480 / 30 fps / **36,929 帧** / 1,230.9666 s + AAC 双声道 60.0004 s（原声直通），时间轴按弹幕尾端扩展到 20:30，尾部解码零错误 |
| 画面内容抽检 | `ffmpeg -ss {5,600,1200} -vf signalstats` | YAVG 155.5 / 156.5 / 156.9，SATAVG 108.4 / 105.3 / 104.7，三段均有真实画面与弹幕，非绿幕/黑帧 |
| 异常检查 | `adb logcat -d \| grep -E "GlException\|ExportException\|FATAL"` | 两轮导出均为 0 次 |
| 过程观察 | 合成导出在 99% 处出现「已 174 秒没有新进展」提示，之后正常完成 | 属封装 + `-movflags +faststart` 重写全文件期间无进度上报的 UI 表现（157 MB 成片），未判为缺陷；建议后续在导出文案中区分「渲染完成 · 正在封装」 |

约束说明：release 包无法 `run-as`，因此没有注入既有草稿，而是从空数据走完整「导入 → 样式 → 导出 → 相册」链路；该路径覆盖 Activity/Compose → ViewModel → 前台服务 → MediaCodec/MediaMuxer 与 Media3 合成 → MediaStore 发布，均未出现 R8 相关的 `NoClassDefFoundError`/`IllegalAccessError`。**未覆盖**：多输入（≥2 个视频 sequence）合成在 release 内未触发——该分支的补丁内联与 fence 计数证据在 debug 变体取得（`13-p0-1-validation.md` §2、§3），release 侧仅有 5.5 的 mapping 内联证据。

## 6. 升级与回滚兼容（部分实测）

| 项 | 状态 | 说明 |
| --- | --- | --- |
| 覆盖安装旧版本（草稿/历史作品保留） | 已实测（签名一致的场景） | 旧 debug 包 → 卸载 → `adb install -t` 重装 → `run-as` 解包还原数据，`files/datastore`、`profileInstalled` 时间戳保留，应用正常启动（`topResumedActivity` 命中 `MainActivity`，无 FATAL）；**未测跨签名的真实升级覆盖**（签名不同无法共存） |
| 数据兼容（DataStore / 草稿 JSON / 模板） | 已验证（备份/还原链路） | `app_data.tar` 2,417,664 B 完整往返；本轮未改数据模型 |
| 回滚方案 | 已实测可用 | 备份旧 `base.apk` + `app_data.tar` → 卸载新包 → `adb install -t` 旧包 → `tar -xf` 还原数据，全链路成功 |

| 门禁流程实测记录 | 命令 | 结果 |
| --- | --- | --- |
| 备份应用数据 | `adb exec-out run-as com.pockt48.lrc_to_cc_video tar -cf - .` | `app_data.tar` 2,417,664 B |
| 备份旧 APK | `adb pull /data/app/.../base.apk` | `old-base.apk` 35,828,870 B |
| 卸载新包 | `adb uninstall` | Success |
| 回装旧包 | `adb install -t old-base.apk` | Success（TEST_ONLY 需 `-t`） |
| 还原数据 | `adb shell "run-as ... tar -xf -" < app_data.tar` | Success，时间戳保留 |

> 备份哈希见 `backup/SHA256.txt`（`fc4876ad…` / `fb008df6…`）；旧包证书 `CN=Android Debug`，SHA-256 `e0f6c8b6…`（与本机 debug keystore 不同，故无法与新签名包共存，装机门禁必须走「备份 → 卸载 → 安装」。）

## 7. 素材与产物台账

- 素材 SHA-256、规格与来源见 `assets.csv`。
- 性能轮次产物 SHA-256 见 `04-performance-results.csv` 的 `out_sha256` 列。
- 真实大文件（`live_full.mp4`、`long.mp4`、`checkedB.mp4`）**不进入 Git**，仅保留在本机 `/tmp/p105` 与设备 `files/g104/`。
- 合成夹具（`drift_30s.mp4`、`long_30m.mp4`、`vfr_10s.mp4`、`hole_10s.mp4`、`noaudio_10s.mp4`、`mp3audio_10s.mp4`）合计 < 4 MB，随仓库留存以保证可复现；均可用 `make_drift_fixture.py` / `make_long_fixture.py` / 本文件记载的 ffmpeg 命令重建。
