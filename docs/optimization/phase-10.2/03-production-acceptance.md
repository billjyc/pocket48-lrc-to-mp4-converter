# Phase 10.2 · FFmpeg 生产接入与专项验收报告

版本 v1（2026-12-11）。范围：把 FFmpeg stream copy 从 PoC 提升为 **Phase 10.2 生产 remux 引擎** 的接入实现与真机专项验收。
配套文档：[01-design.md](01-design.md)、[02-ffmpeg-remux-poc.md](02-ffmpeg-remux-poc.md)、[ADR-0010](../../adr/ADR-0010-Use-FFmpeg-For-Replay-Remux.md)。

> **验收结论（先说结论）**：remux 引擎 **P0 通过**——7 个真实样本档位（29.8s ~ 97 分钟）与 7 个取消/异常用例全部实测通过。
> **但 Phase 10.2 整体仍不具备「生产就绪」结论**：HLS 分片下载、断点续传、任务 journal、前台服务均**尚未实现**，
> 本轮交付的是「生产级 remux 引擎 + 契约 + 装配」，不是完整的下载链路。

## 1. 范围与前置

- 本轮授权范围：FFmpeg 生产业务接入代码、依赖调整、自动化测试、Debug/Release 构建验证、真机测试、需求与设计更新。
- 明确不做：替换其他 Phase 的渲染引擎、提前实施 10.3 / 11、修改签名或发布配置、把 APK 发布到应用市场。
- **与需求的差异（必须记录）**：用户指令中的「保留现有 HLS 下载、分片管理、重试和断点恢复逻辑」在当前代码库中**不存在**——
  `app/src/main/java/.../data/replay/` 在本轮之前只有一个实验类 `NativeMp4Remuxer.kt`，全仓库没有任何 `m3u8`/`EXTINF`/HLS 下载实现
  （`grep -rln "m3u8\|EXTINF\|EXT-X" app/src/main/java` 无结果）。因此本轮按「以实际实现为准」，只交付 remux 环节，
  未凭空编写下载器。

## 2. 交付内容

### 2.1 代码

| 文件 | 类型 | 说明 |
|---|---|---|
| `domain/model/ReplayRemux.kt` | 新增 | `RemuxProgress`（Probing/Remuxing/Verifying，含单调 `fraction`）、`RemuxTrack`、`RemuxResult`、`RemuxException` |
| `domain/repository/ReplayRemuxer.kt` | 新增 | 无重编码封装契约，不暴露 FFmpeg 概念 |
| `data/replay/ffmpeg/FfmpegEngine.kt` | 新增 | **唯一** FFmpegKit 静态 API 调用点：参数数组执行、统计轮询、取消诊断、无进展看门狗、日志尾部 |
| `data/replay/ffmpeg/FfmpegRemuxCommand.kt` | 新增 | 纯 Kotlin 参数组装（JVM 可单测） |
| `data/replay/ffmpeg/FfmpegRemuxer.kt` | 新增 | 生产 remux：磁盘预检 → 探测 → 执行 → 校验 → 原子发布 |
| `data/replay/Mp4Probe.kt` | 新增 | 输入容器探测 + 输出全量 sample 校验（MediaExtractor，不依赖 FFmpeg） |
| `data/replay/NativeMp4Remuxer.kt` | 改 | 改为实现 `ReplayRemuxer`，**不绑定生产、不自动兜底**，仅作实验对照 |
| `di/ReplayModule.kt` | 新增 | `ReplayRemuxer` → `FfmpegRemuxer` 绑定 |
| `app/build.gradle.kts` | 改 | FFmpeg 依赖 `androidTestImplementation` → `implementation`；release 增加 ABI 过滤 |
| `app/src/test/.../FfmpegRemuxCommandTest.kt` | 新增 | 4 个 JVM 单测（无编码器、map 规则、中文/空格路径、faststart） |
| `app/src/test/.../RemuxProgressTest.kt` | 新增 | 3 个 JVM 单测（fraction 边界） |
| `app/src/androidTest/.../FfmpegRemuxerProductionTest.kt` | 新增 | 8 个仪器化用例（指标、取消、失败、无音轨、连续任务、旧 partial） |
| `app/src/androidTest/.../RemuxTestSupport.kt` | 新增 | 样本定位、容器摘要、`VmHWM`/CPU ticks/热状态采样 |
| `app/src/androidTest/.../FfmpegRemuxPocTest.kt` | 删除 | PoC 直调 `FFmpegKit` 的旁路测试，由生产路径测试取代 |

### 2.2 生产命令

```
-hide_banner -nostdin -y -i <joined.ts>
-map 0:v:0 -map 0:a:0?
-c copy
-movflags +faststart
-f mp4 <target.mp4.partial>
```

- 参数以**数组**传递（`executeWithArgumentsAsync`），不做字符串拼接，中文/空格路径不被二次解释。
- `-map 0:a:0?` 让无音轨回放不因缺少音频而失败。
- 不指定 `-copyts`：由 mp4 muxer 默认行为把非零起点归零（实测 `gap.ts` 源 129.4s → 输出 0）。
- `+faststart` 把 moov 前置，代价是封装结束后重写一遍文件；这也是无进展看门狗取 5 分钟（而非 2 分钟）的原因。

### 2.3 关键行为

| 关注点 | 实现 | 证据 |
|---|---|---|
| 进度 | FFmpeg `Statistics.getTime()`（**毫秒**）×1000 → 微秒，任务内单调 | 7 档样本进度回调 2–13 次、`单调=true` |
| 取消 | 协程取消 → `FFmpegKit.cancel(sessionId)` → 等待 native 退出并记录耗时/返回码 → 删除 `.partial` | 见 §6：返回码 255、157ms 退出、文件停止增长 |
| 无进展看门狗 | 300s 无媒体时间推进即取消并报 `FfmpegStalledException` | 代码路径，未被触发 |
| 校验后发布 | `Mp4Probe.verify` 通过才 rename；失败/取消删 `.partial` | 失败/取消用例断言见 §6 |
| 磁盘预检 | 可用空间 ≥ 源字节 + 64MB | 代码路径 |
| 编码白名单 | 仅 H.264 + AAC，其余抛 `RemuxException` | 代码路径 |

## 3. 依赖审计

### 3.1 坐标与真实内容

| 项 | 实测值 | 获取方式 |
|---|---|---|
| 坐标 | `io.github.jamaismagic.ffmpeg:ffmpeg-kit-lts-min-16kb:6.1.4` | `app/build.gradle.kts` |
| **包版本** | FFmpegKit **6.1.4** | AAR 名 |
| **FFmpeg 核心** | **n6.1.4**（`Lavc60.31.102` / `Lavf60.16.100` / `Lavu58.x`） | `strings libavcodec.so \| grep Lavc`、`strings libavutil.so \| grep "FFmpeg version"` |
| 构建工具链 | NDK **r27d**，`--cross-prefix=aarch64-linux-android-`，`--cc=aarch64-linux-android23-clang` | `strings libavutil.so \| grep -m2 -- "--enable"` |
| 许可证 | **LGPL-3.0**（`--enable-version3`，**无** `--enable-gpl`） | configure 串 + AAR `res/raw/license.txt` + POM `licenses` |
| 关键构建开关 | `--enable-shared`、`--disable-static`、`--disable-programs`、`--enable-jni`、`--enable-mediacodec`、`--enable-zlib`、`--disable-autodetect`、`--enable-small`、`--enable-lto` | 同上 |
| Maven 完整性 | AAR 29,256,643 B；sha256 `2d0a77c6a27beac9f0acd328ce943ebcd5a97d0ca1047570f6bcff2f228e308a`；sha1 `6440e093…` | Gradle module metadata（POM 中亦声明 LGPL-3.0、GPL 未声明） |
| AAR 内容 | 4 ABI × 9 个 `.so`，未压缩合计 61,241,664 B；另有 `classes.jar` 57,718 B、`res/raw/license.txt`、`license_cpu_features.txt`、`source.txt` | `unzip -l` |
| minSdk | AAR `minSdk 23`（项目 28，兼容） | aar-metadata / compile 成功 |
| 传递依赖 | `com.arthenica:smart-exception-java:0.2.1`（runtime） | POM |

### 3.2 16KB 内存页

**不能仅凭依赖名或 NDK 版本判定**，本轮做了两层实测：

1. **ELF 层**：arm64-v8a 全部 9 个 `.so` 的 `LOAD` 段对齐均为 `0x4000`（16KB）。
   `llvm-readelf -l` 输出 `LOAD_align=0x4000`（9/9 文件一致）。
2. **打包层**：release APK 以 `zipalign -c -P 16 -v 4` 校验 → `Verification successful`（exit 0，166 项 OK）。
   说明 `.so` 以**未压缩**方式存储且按 16KB 对齐（`unzip -v` 显示 `Stored`）。

未验证：16KB 页设备的**实机运行**（当前设备未确认页大小，本轮不宣称已验证运行期兼容）。

### 3.3 维护状态与风险

| 风险 | 事实 | 影响 |
|---|---|---|
| 上游退休 | arthenica/ffmpeg-kit 已归档 | 无官方安全更新 |
| 依赖个人 fork | JamaisMagic/ffmpeg-kit-16KB 由个人维护，2025 年起发布 | 更新不可预期；需锁定版本并定期审计 |
| AAR 内 `source.txt` 未更新 | 仍指向 arthenica 的 Source wiki 与 `open-source@arthenica.com` | **合规缺口**：需自行补充 fork 源码地址与获取方式 |
| LGPL-3.0 | 动态库随 APK 分发 | 需保留许可证、提供源码获取途径、保证库可被替换 |
| 体积 | release arm64+armv7 = 28,560,356 B | 见 §4 |

### 3.4 依赖边界

- `com.arthenica.ffmpegkit.*` 的 import 只出现在 `FfmpegEngine.kt`（1 个文件）。
- 其余代码通过 `ReplayRemuxer` 契约访问；替换发行版只需改依赖坐标 + 该文件。

## 4. 构建与 APK 体积

| 构建 | 命令 | 结果 | 体积 |
|---|---|---|---|
| 单元测试 | `./gradlew :app:testDebugUnitTest` | 通过（含新增 7 个用例） | — |
| Debug | `./gradlew :app:assembleDebug` | 成功 | **105,976,850 B**（含四 ABI 的 FFmpeg `.so` 61,241,664 B） |
| Release | `./gradlew :app:assembleRelease` | 成功（未签名） | **38,290,601 B**（含 arm64+armv7 的 FFmpeg `.so` 28,560,356 B） |
| Lint | `./gradlew :app:lintDebug` | 通过 | — |

**体积增量**：APK 内 `.so` 以 `Stored` 方式存放（`extractNativeLibs=false`），因此增量等于 `.so` 字节数：

- release：**+28,560,356 B（27.2 MiB）**，其中 arm64 14,624,232 B、armeabi-v7a 13,936,124 B。
- debug：**+61,241,664 B（58.4 MiB）**（四 ABI 全量，便于模拟器/多设备调试）。

减小体积的措施：release 增加 `ndk.abiFilters = [arm64-v8a, armeabi-v7a]`（手机 ABI），
debug 保留四 ABI 以免影响模拟器与既有调试流程。**未修改签名配置与 applicationId。**

> 未做「移除依赖后再构建」的对照构建（会因代码引用 FFmpegKit 而无法编译）。增量数值基于
> 「APK 内 `.so` 以 Stored 存放、增量恰等于 `.so` 字节数」这一可验证事实，而非估算。

## 5. 真机专项测试

环境：**HUAWEI NOH-AN00**，Android 12（API 31），arm64-v8a。
> 上一轮 PoC 使用 vivo V2463A（Android 17）；本轮该设备未连接，全部测试在本机执行，跨设备数据不混用。

方法：`./gradlew :app:assembleDebug :app:assembleDebugAndroidTest` → `adb install -r` →
`adb shell am instrument -w -r -e sample /data/local/tmp/<s>.ts -e class ...#remuxesSampleThreeTimesAndReportsMedian`，
每档 **3 次取中位数**，指标取自测试进程内 `/proc/self/status`（`VmHWM`）、`/proc/self/stat`（utime+stime）、
`PowerManager.currentThermalStatus`。耗时包含「FFmpeg 执行 + 输出全量 sample 校验」。

素材全部为**真实回放**按分片字节边界切分（非循环拼接）：

- 样本 B（`liveId=1337961670523031552`，73 段，423.2s，154,888,500 B）→ `pre` (0–135.2s)、`gap` (135.2–165.1s，含约 4s 内容空洞)、`post` (165.1–423.2s)、`b_full`（全量）。
- 样本 A（`liveId=1327018188228857856`，995 段，5817s ≈ 97 分钟，2,148,800,896 B）→ `a_30` (1802.3s)、`a_60` (3604.2s)、`a_full`（5817s）。

| 样本 | 媒体时长 | 输入字节 | 输出字节 | 中位耗时 | 实时倍率 | 中位 CPU | 峰值 RSS 增量 | 热状态 | 视频 samples 源→输出 | 音频 samples 源→输出 | 输出时长 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| gap | 29.8s | 9,619,396 | 9,320,553 | 969ms | 31× | 53% | +8.1MB | NONE | 520 → 521 | 471 → 1,233 | 29,881ms |
| pre | 135.2s | 49,938,440 | 48,394,310 | 2,395ms | 57× | 62% | +17.0MB | NONE | 2,704 → 2,705 | 2,596 → 5,823 | 135,205ms |
| post | 258.0s | 95,330,664 | 92,357,203 | 4,338ms | 59× | 62% | +16.2MB | NONE | 5,161 → 5,162 | 4,727 → 11,113 | 258,063ms |
| b_full | 423.2s | 154,888,500 | 150,125,644 | 6,141ms | 68× | 64% | +13.4MB | NONE | 8,387 → 8,388 | 7,794 → 18,169 | 423,249ms |
| a_30 | 1802.3s | 665,222,772 | 644,565,291 | 24,733ms | 73× | 63% | +25.9MB | NONE | 36,045（源未采到） | 77,616（源未采到） | 1,802,291ms |
| a_60 | 3604.2s | 1,330,133,840 | 1,288,812,497 | 48,440ms | 74× | 65% | +29.5MB | NONE | 72,081（源未采到） | 155,218（源未采到） | 3,604,185ms |
| a_full（97 分钟） | 5817.2s | 2,148,800,896 | 2,081,981,344 | 78,513ms | 74× | 66% | +75.8MB | NONE | 116,339 → 116,340 | 78,976 → 250,526 | 5,817,251ms |

结论与解读：

1. **输出时长与播放列表 ΣEXTINF 完全一致**（423.249s / 1802.291s / 3604.185s / 5817.251s vs 423.2 / 1802.3 / 3604.2 / 5817.2），说明墙钟时间轴（含内容空洞）被原样保留。
2. **视频帧数**：TS 经 MediaExtractor 读出的帧数比 MP4 少 1（首尾边界帧归属差异），输出帧数与 FFmpeg 自报值一致，**未丢帧**（97 分钟档 116,339 → 116,340）。
3. **音频 sample 数**：TS 的 AAC 被 MediaExtractor 合并（97 分钟档 78,976 → 250,526），MP4 中每个 AAC frame 独立，属**口径差异**而非增帧。
4. **吞吐随体量线性**：31×→74×（越大越快，固定开销被摊薄），全程 CPU 53–66%、无热压力（thermal NONE）。
   峰值 RSS 增量 +8.1MB → +75.8MB，随体量增长但仍为常量级（校验用的单块 direct buffer 固定 4MiB，不随文件增大）。
5. **97 分钟档通过**：2.15GB 输入、中位 78.5s（含输出全量校验）、进度回调 22 次且单调。
6. 磁盘峰值占用：remux 期间源文件与 `*.partial` 同时存在，实测峰值约 2.15GB + 2.08GB ≈ **4.23GB**，
   与设计中「需约一份源文件空间 + 64MB 余量」的预检口径一致。

## 6. 异常与取消（已实测，7/7 通过）

命令：`adb shell am instrument -w -r -e sample /data/local/tmp/b_full.ts -e class <7 个方法> ...` → `OK (7 tests)`。

| 场景 | 用例 | 实测结果 |
|---|---|---|
| 运行中取消（引擎层） | `cancelStopsNativeFfmpeg` | **通过**。`native 退出=true`，退出耗时 **157ms**，`returnCode=255`；取消时输出 132,644,912 B → 退出时 133,461,121 B（关闭期冲刷）→ 2s 后仍 133,461,121 B（稳定，未继续写入） |
| 运行中取消（remux 层） | `cancelLeavesNoPartialOrTarget` | **通过**。`partial=false target=false`，异常类型 `JobCancellationException`（`CancellationException` 子类） |
| 损坏源 | `corruptedSourceIsRejectedWithoutOutput` | **通过**。抛 `RemuxException: 无法读取 remux 源容器：corrupted.ts`，无输出 |
| 截断 TS | `truncatedSourceNeverPublishesInvalidMp4` | **通过**。FFmpeg 正常封装了前 1/3（按分片边界截断仍是合法 TS），输出 50,033,639 B 且可被 MediaExtractor 读取、有视频 sample；未发布损坏产物 |
| 无音轨 | `sourceWithoutAudioTrackProducesVideoOnlyMp4` | **通过**。输出轨道仅 `video/avc`（146,917,213 B），`-map 0:a:0?` 未失败 |
| 连续多个任务 | `sequentialRemuxesBothSucceed` | **通过**。两次输出均 150,125,644 B（一致），耗时 5,623ms / 5,735ms |
| 进程被杀遗留 `.partial` | `stalePartialIsCleanedBeforeRemux` | **通过**。旧 `.partial` 被清理（`partial=false`），新任务输出 150,125,644 B |
| 磁盘不足 | 无专门用例 | 代码路径按 `StatFs` 预检失败报 `RemuxException`；**未实测** |
| 应用切后台 | 无 | 生产需由 dataSync 前台服务承载；**当前无服务层，未验证** |
| 进程重启恢复 | 无 | 依赖下载层 journal；**未实现** |
| Native 崩溃 | 无 | 未注入 native 崩溃；协程层能捕获异常并清理 `.partial`（代码路径，未实测） |

取消的关键证据链：**协程取消 → `FFmpegKit.cancel` → 157ms 内 native 以返回码 255 退出 → 文件不再增长**。
注意：`sizeAtCancel`（发出取消瞬间）与退出时大小相差 816,209 B，这是 FFmpeg 关闭时的缓冲冲刷，属正常行为；
因此「是否真的停止」必须用**退出之后**的大小做基线——这一点已修正测试用例（原断言用取消瞬间做基线，误判为未停止）。

## 7. 正确性证据与仍未证实的事项

- ✅ 轨道 MIME 不变（H.264 / AAC）、轨道数量符合源（无音轨时输出无音轨）。
- ✅ 视频帧数与 FFmpeg 自报值一致；输出可被 MediaExtractor 全量遍历。
- ✅ 输出时长与 ΣEXTINF 一致；首帧从 0 开始。
- ❌ **字节级一致未证实**：v1 报告用「文件大小相同」推出「字节级无损」，已撤回。本轮改用
  「帧数 + 时长 + 轨道」交叉校验，但**尚未执行 streamhash / 解码内容哈希**，因此只能说「无重编码且未观察到丢帧」，
  不能说「与源逐字节等价」。
- ❌ 剪映实际导入未验证。
- ❌ seek / ExoPlayer 播放未在本轮用生产产物做端到端验证（10.3 未实现）。
- ❌ 16KB 页设备实机运行未验证。

## 8. 缺陷与改进

| 级别 | 问题 | 处理 |
|---|---|---|
| P1（已修） | `Statistics.getTime()` 被当作秒解析，30s 样本被判成 29,926s 并导致校验失败 | 改为毫秒 → 微秒（`×1000`），真机回归通过 |
| P2（已修） | 校验对「视频帧数严格相等」过于苛刻（TS/MP4 差 1 帧） | 改为与 FFmpeg 自报值比对（容差 2 帧或 0.1%） |
| P2（已修） | 测试对 TS `KEY_DURATION` 采用 ±5s 绝对容差，30 分钟档（TS 估算偏差 9.6s）误报 | 改为 ±1% 或 5s，并注明 TS 时长为估算 |
| P2（已修） | 看门狗 120s 可能误杀 `+faststart` 阶段 | 提升到 300s 并注明原因 |
| P2（已修，测试缺陷） | 取消用例以「发出取消瞬间」的文件大小做基线，把 FFmpeg 关闭期缓冲冲刷（+816,209 B）误判为「Native 未停止」 | 改以 **native 退出后**的大小做基线；产品行为本身正确（返回码 255、157ms 退出） |
| P3 | `+faststart` 使封装耗时增加约一倍文件重写 | 保留（剪映/流式播放需要），在文档中记录代价 |
| P3 | 真机 USB 连接在高负载下多次掉线，一度导致 97 分钟档指标需要重采 | 已重采成功（78.5s / 74× / 输出 2,081,981,344 B）；属环境问题，记录备查 |

## 9. 验收清单

- [x] FFmpeg stream copy 为 10.2 生产 remux 引擎，且有独立适配层
- [x] 不重编码（命令无编码器参数，单测断言）
- [x] 不自动兜底到 MediaExtractor+MediaMuxer
- [x] 保留 ExoPlayer / Transformer 的 Playback、Composition 角色
- [x] 非零起点归零、内容空洞不压实、音画同步保持
- [x] 真实进度（FFmpeg 统计，毫秒→微秒）、单调、不伪造百分比
- [x] 不阻塞主线程（`Dispatchers.IO` + FFmpeg 自身工作线程）
- [x] 校验通过才发布，失败/取消清理 `.partial`
- [x] JVM 单测、Lint、Debug/Release 构建通过
- [x] 依赖审计（核心版本、构建参数、许可证、ABI、16KB ELF/APK、Maven 完整性）
- [x] 6/7 档真实样本真机通过（29.8s ~ 60 分钟）
- [x] **97 分钟真实回放通过**（2.15GB，中位 78.5s / 74×，输出 2,081,981,344 B，视频 116,340 帧、音频 250,526 samples）
- [x] **取消与异常 7/7 用例通过**（取消返回码 255、157ms 退出、无 `.partial`、损坏源拒绝、无音轨、连续任务、旧 partial 清理）
- [ ] 磁盘不足、切后台、native 崩溃：无用例，未验证
- [ ] **180 分钟真实回放无样本，未测**
- [ ] 剪映导入、16KB 设备实机运行、LGPL 法务确认、streamhash 字节级校验：未验证

## 10. 结论与下一步

1. **remux 引擎可判定为 P0 通过**：7 个真实样本档位（29.8s/135s/258s/423s/30min/60min/97min）与 7 个取消/异常用例全部实测通过，
   非零起点、内容空洞、音画同步、真实进度、可取消、校验后发布均有实测证据。
2. 仍建议补齐（不阻塞引擎判定）：磁盘不足与 native 崩溃注入、产物用 ExoPlayer 播放与 seek 冒烟、剪映实际导入、streamhash 字节级校验。
3. Phase 10.2 真正的缺口在**下载层**（HLS 分片下载、断点续传、journal、dataSync 前台服务），
   本轮未实现——**不能因为 remux 通过就认为 10.2 完成**，下一步应先实现下载层再谈端到端验收。
4. Phase 11.2 音频提取：本轮不实现；FFmpeg 仅在需要转码时考虑复用，无损重封装优先系统 API。
