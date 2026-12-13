# Phase 10.5.1 P0-1 修复验证报告

- 上游审计、根因与补丁构造见 `12-p0-1-upstream-audit-and-patch.md`
- 本轮只验证「是否消除 P0-1 泄漏、是否引入回归、是否可用于正式接入建议」，不改变任何生产源码语义
- 主设备：NOH-AN00（PQY5T20B19007228 / Kirin / Android 12 / API 31）；iQOO Neo10 本轮未连接，相关历史数据只作参考
- 全部轮次均为真机实测，原始日志在 `/tmp/p105/out/<id>-logcat.txt`，结构化记录写入 `04-performance-results.csv`、`05-resource-samples.csv`

## 1. 验证用的三种依赖变体

| 变体 | Gradle 属性 | 补丁 | 用途 |
| --- | --- | --- | --- |
| base | `-Pmedia3EffectPatch=off` | 无，使用官方 1.11.1 | 修复前基线 |
| count | `-Pmedia3EffectPatch=count` | 仅 0002a 计数（**不含释放**） | 证明泄漏确实存在于未修复的官方代码 |
| diag | `-Pmedia3EffectPatch=diag` | 0002a + 0001 + 0002b 日志 | 取 fence 创建/释放/未释放计数 |
| patched | 默认（等价 `-Pmedia3EffectPatch=1`） | 仅 0001（释放） | 生产候选，长视频验收全部用该变体 |

> 说明：本轮执行时 base 为默认、patched 需传 `-Pmedia3EffectPatch=1`。Phase 10.5.1 D3 决策后改为**默认使用 patched**、base 需显式传 `off`，以便任何人构建都不漏掉修复；变体本身与产物未变，两种写法等价。

三种变体同源（官方 `media3-effect-1.11.1-sources.jar`）、同 javac 参数（`-source 8 -target 8`）、同 AAR 元数据，坐标统一为 `androidx.media3:media3-effect:1.11.1`，`settings.gradle.kts` 中用 `includeModule` 限定只替换该模块，工程依赖图中不存在第二份 media3-effect。

**切换变体必须带 `--rerun-tasks`**：同坐标 AAR 内容变化不会被增量构建识别，否则会产出与上一变体字节相同的 APK（本轮曾实测到 `sha256` 相同）。

## 2. 泄漏的定量证据（设备无关性）

未修复的官方 1.11.1 在 Kirin/Mali 上不会报 `glError: out of memory`（Mali 的 `GLsync` 不占 FD），因此「是否报错」不能作为判据；判据是**未释放 fence 数是否随帧数线性增长**。

| 轮次 | 依赖 | 媒体时长 | 输出帧 | fence_created | fence_deleted | fence_live | 终态 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `count8m720` | count（无释放） | 480 s | 14,400 | 14,400 | 0 | **14,400** | done |
| `diag30m720` | diag（含释放） | 1,800 s | 54,000 | 54,000 | 54,000 | **0** | done |

- 创建数严格等于输出帧数（每输入帧一次 `GlUtil.createGlSyncFence()`），删除数在未修复版本恒为 0，修复版与创建数完全相等，末态归零。
- 该结论与 GPU 驱动无关：在 Adreno（iQOO Neo10）上同一缺陷以 `glFenceSync` 返回 0 的形式提前暴露，在 Mali 上仅表现为 native 内存与 GL 对象持续增长。

## 3. FD 与 GL 资源生命周期

| 轮次 | FD start | FD end | FD peak | 末态 FD 类型 | native_peak | pss_end |
| --- | --- | --- | --- | --- | --- | --- |
| `base8m720` | 108 | 173 | 238 | `sync_file:24` | 68,108 KB | 269,746 KB |
| `base30m720` | 108 | 172 | 262 | `sync_file:23` | **114,948 KB** | 321,440 KB |
| `count8m720` | 108 | 154 | 213 | `sync_file:20` | 51,708 KB | 232,733 KB |
| `diag30m720` | 108 | 154 | 212 | `sync_file:20` | 35,088 KB | 242,104 KB |
| `fix30m720` | 108 | 154 | 212 | `sync_file:20` | 36,752 KB | 219,232 KB |
| `fix30m1080` | 108 | 154 | 213 | `sync_file:20` | 45,428 KB | 322,465 KB |
| `fix60m720` | 108 | 154 | 213 | `sync_file:20` | 33,644 KB | 105,499 KB |

判读：

- **FD 不随帧数增长**：修复版 8 分钟、30 分钟、60 分钟的 `fd_end` 全部为 154，`fd_peak` 212–213，与媒体时长无关；说明 Mali 的 `GLsync` 不占 FD，**FDSize 与「实际 FD 数量」都不能用来判断本缺陷**（本轮按 `/proc/self/fd` 逐条 `readlink` 分类，见 `ResourceSampler.fdTypeCounts`）。
- **native 峰值有界**：修复版 60 分钟 `native_peak` 33,644 KB 低于 30 分钟的 36,752 KB，不再单调增长；未修复 30 分钟为 114,948 KB。
- **每条 1000 帧里程碑**：`Gate105Sync` 每 1000 帧输出一次 `frames/fence_created/fence_deleted/fence_live`，30 分钟共 54 个里程碑，`fence_live` 全程为 0（`diag30m720-logcat.txt`）。
- `sync_file` 末态 20 条、`dmabuf` 4 条、`mali` 1 条在三种变体中完全一致，属 MediaCodec/EGL 正常句柄，与 fence 泄漏无关。
- 采样本身不参与性能结论：性能基准只取无 `sample105` 的轮次。

## 4. 30 分钟：双分辨率验收

| 轮次 | 输出 | 媒体时长 | 输出帧 | 末帧 PTS | 耗时 | 实时倍率 | 终态 | 成片字节 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `fix30m720` | 1280×720 / H.264 / 30 fps | 1,800 s | 54,000 | 1,799,966,596 µs | 371,661 ms | 4.84× | done | 65,684,931 |
| `fix30m1080` | 1920×1080 / H.264 / 30 fps | 1,800 s | 54,000 | 1,799,966,596 µs | 718,158 ms | 2.51× | done | 66,401,102 |

成片规格由 `ffprobe` 实测：`codec_name=h264`、`r_frame_rate=30/1`、`nb_frames=54000`、`format.duration=1799.999933`（与请求 1,800,000 ms 差 0.067 ms，小于 1 帧）。

- 帧数与 `round(1800000/1000*30)=54,000` 一致；末帧 PTS 与 `floor(53999×1e6/30)` 网格一致，未出现掉帧或时间戳跳变。
- 1080P 的 `graphics_peak` 171,192 KB 约为 720P 的 1.83 倍，符合目标缓冲翻倍预期，不构成泄漏（末态与峰值同时受编码器缓冲影响）。
- 未修复版本在同设备、同参数下同样「done」（`base30m720` 376,304 ms），但 `native_peak` 114,948 KB 是修复版的 3.1 倍——**这正是不能只以「成片是否产出」判定修复有效的原因**。

## 5. 60 分钟连续合成

`fix60m720`（真实回放 `long.mp4` 前 60 分钟 / 720P / hold / AAC 直通）：`done`，耗时 771,880 ms（4.66×），输出 108,000 帧，末帧 PTS 3,599,966,526 µs，成片 1,682,597,471 B，`native_peak` 33,644 KB，`fd_end` 154 / `fd_peak` 213，`pss_end` 回落到 105,499 KB。

判读：1 小时连续合成后 PSS 与 native 均回落，是「泄漏已消除」的最强单轮证据；未修复版本在 Adreno 上于 36,023 ms 即失败，无法到达该时长。

## 6. 97 分钟完整回放

素材：`long.mp4` 全片（5,817.251 s / 540×960 / 20 fps，真实回放）；参数：720P、hold、单待处理帧、AAC 直通、全量资源采样。

| 指标 | 实测 |
| --- | --- |
| 终态 | `done` |
| 媒体时长 | 5,817,000 ms |
| 输出帧（draws） | 174,510（= 5,817 × 30，零掉帧） |
| 末帧 PTS | 5,816,966,439 µs（比请求少 33.6 ms，即 1 帧量化） |
| 耗时 / 实时倍率 | 1,225,786 ms / **4.75×** |
| 成片字节 | 2,693,331,766 |
| pss_peak / pss_end | 306,246 / 213,445 KB |
| rss_peak / rss_end | 403,876 / 328,504 KB |
| native_peak | **32,516 KB** |
| graphics_peak | 99,652 KB |
| FD start / end / peak | 108 / 154 / 213 |
| 末态 FD 类型 | `system:65, dev:25, sync_file:20, anon_inode:14, socket:13, file:5, dmabuf:4, other:3, pipe:2, mali:1, proc:1` |
| 线程 start / end / peak | 22 / 40 / 57 |
| cpu_pct | 253.9 |
| 采样点 | 1,139 |
| 热态 / 电池 | `thermal_end=1`、57 %、33.0 °C |

判读：

- **native 峰值随媒体时长单调下降**：30 分钟 36,752 KB → 60 分钟 33,644 KB → 97 分钟 32,516 KB → 180 分钟 **31,484 KB**。未修复版本在 Adreno 上 36 秒即失败、在 Mali 上 30 分钟已达 114,948 KB，因此该序列是「无累积型内存增长」的直接证据。
- **FD 与帧数完全解耦**：97 分钟与 8 分钟的 `fd_end` 同为 154、`fd_peak` 同为 213，末态 `sync_file` 稳定在 20 条；FD 数量不能用于本缺陷判据，只作为「无句柄泄漏」的旁证。
- 线程末态 40、峰值 57，与 30/60 分钟一致（`threads_peak` 57 vs 58/63），无逐轮累积。
- 生产补丁版不含计数（`fence_created=-1`），fence 生命周期定量结论由 `diag30m720` 提供；两者是同一份源码、同一编译参数的差异仅在于是否含日志计数。

## 6.1 180 分钟完整回放与资源采样

素材：`live180.mp4`（`live_full.mp4` 无损裁出，10,800.032633 s / 3,863,926,111 B / 540×960 / 20 fps）；参数：720P、hold、单待处理帧、AAC 直通。

两轮：回放轮 `fix180`（41.1 min，成片 5,185,990,702 B）与采样轮 `fix180s2`（`sample105=yes`，logcat 环形缓冲扩至 64 MiB，41.0 min，成片 5,186,045,577 B）。首轮采样日志被默认 256 KB 环形缓冲回滚，已通过扩大缓冲重跑关闭。

| 指标 | 97 分钟（`fix97m720`） | 180 分钟（`fix180s2`） |
| --- | --- | --- |
| 媒体时长 / 输出帧 | 5,817,000 ms / 174,510 | 10,800,000 ms / **324,000** |
| 末帧 PTS | 5,816,966,439 µs | 10,799,966,244 µs |
| 耗时 / 实时倍率 | 1,225,786 ms / 4.75× | 2,461,412 ms / 4.39× |
| 成片字节 | 2,693,331,766 | 5,186,045,577 |
| pss_peak / pss_end | 306,246 / 213,445 KB | 301,431 / 247,133 KB |
| rss_peak / rss_end | 403,876 / 328,504 KB | 393,256 / 334,632 KB |
| native_peak | 32,516 KB | **31,484 KB** |
| graphics_peak | 99,652 KB | 86,352 KB |
| FD start / end / peak | 108 / 154 / 213 | 108 / 163 / 284 |
| 线程 start / end / peak | 22 / 40 / 57 | 21 / 44 / 61 |
| cpu_pct | 253.9 | 221.9 |
| 采样点 | 1,139 | 2,248 |
| 热态 / 电池 | `thermal_end=1`、57 %、33.0 °C | `thermal_end=1`、59 %、33.0 °C |

判读：

- native 峰值继续下降（32,516 → 31,484 KB），graphics（99,652 → 86,352 KB）、pss_peak（306,246 → 301,431 KB）、rss_peak（403,876 → 393,256 KB）同步下降，3 小时档无累积型增长。
- FD 在 t=174 s 后进入 269–278 平台，末态回落 163；峰值 284 出现在 t=111 s 与 t=2,354 s 两个点，非单调；末态 `sync_file` 20 条与 97 分钟轮一致。
- 生产补丁版不含 fence 计数（`fence_created=-1`），fence 生命周期定量结论仍由 `diag30m720` 提供。
- `pss_end` 247,133 KB 高于 97 分钟的 213,445 KB，属分片缓存与 GC 时机差异，未随采样点单调增长。
- 成片校验：h264 High / 1280×720 / 30 fps / 324,000 包、AAC 44.1 kHz 立体声 465,117 包、duration 10,799.999578 s、码率 3,841,515 bps、首帧 0.000000 s、末帧 10,799.966244 s、尾部 15 s `ffmpeg -f null` 零错误、`GlException|ExportException` 0 次。

## 7. 97 分钟中段与尾段裁剪

两轮都由生产门禁 `CompositionGateTest` 生成（720P / hold / 单待处理帧 / AAC 直通），成片拉回主机后用 `verify_l2_offsets.py` + `diag97.py` 做内容级对齐，`SRC=/tmp/p105/long.mp4`，结果写入 `/tmp/p105/diag97.json`。

**参考源必须与设备夹具同源**：本轮最初误用另一份 14,615 s 的整场回放 `live_full.mp4` 当参考，得到的偏移（`-702 ms` / `-11,437 ms` / `+5,656 ms`）全部无效并已作废；把设备侧 `files/g104/long.mp4`（2,081,981,344 B / 5,817.301 s / 540×960 / 20 fps）整份拉回作参考后，同一成片的偏移收敛到个位到数十毫秒。源帧网格为 50 ms，输出帧网格为 33.333 ms，判据是「偏移 ≤1 个源帧（50 ms）且与音频同步差 ≤1 个输出帧」。

### 7.1 中段裁剪（`fix97mid`）

请求 `startUs = 2,900,000,000`、`durationMs = 600,000`；`done`、18,000 帧、末帧 PTS 599,966,643 µs、成片 281,328,794 B、耗时 131,899 ms（4.55×）、`native_peak` 33,004 KB。

| 位置（成片内） | 视频偏移 | 相关系数 | 音频偏移 | NCC |
| --- | --- | --- | --- | --- |
| 0.00 s | −2.0 ms | 0.990 | −0.1 ms | 0.963 |
| 0.50 s | −2.0 ms | 0.989 | | |
| 1.00 s | −2.0 ms | 0.990 | | |
| 2.00 s | −2.0 ms | 0.990 | | |
| 3.00 s | −2.0 ms | 0.990 | | |
| 4.00 s | −2.0 ms | 0.990 | | |
| 300.0 s | | | −0.0 ms | 0.971 |
| 594.00 s | −21.0 ms | 0.987 | | |
| 595.00 s | −21.0 ms | 0.966 | −0.1 ms | 0.929 |
| 596.00 s | −21.0 ms | 0.983 | | |
| 597.00 s | −21.0 ms | 0.980 | | |

- 头部 −2.0 ms 仅 0.04 个源帧；尾部 −21.0 ms 在 594–597 s 四点完全一致（0.42 个源帧），是 hold 的 30 fps 输出网格对齐到 20 fps 源帧后的固定相位差，**不随时长累积**。
- 音频三处 ≤0.1 ms，A/V 相对差 ≤21 ms，小于 1 个输出帧（33.3 ms）。
- 全部读数 `ambiguous=False`（峰值领先次峰 ≥0.09），匹配相关系数 ≥0.966。

### 7.2 尾段裁剪（`fix97tail`）

请求 `startUs = 5,500,000,000`、`durationMs = 600,000`；`done`、18,000 帧、末帧 PTS 599,966,643 µs、成片 172,983,118 B、耗时 151,319 ms（3.97×）、`native_peak` 33,316 KB。

素材只剩 `5,817.301 − 5,500 = 317.301 s`，因此 600 s 成片被分成真实回放与末帧保持两段：

| 区间（成片内） | 内容 | 实测 |
| --- | --- | --- |
| 0 – 317.208 s | 真实回放 | 音频 13,661 帧（317.207800 s） |
| 317.2 – 600 s | 末帧保持 | 322.301 s 与 598.0 s 两帧最大像素差 1/255（有损编码量化），判定为静止 |

| 位置（成片内） | 视频偏移 | 相关系数 | 音频偏移 | NCC |
| --- | --- | --- | --- | --- |
| 0.00 s | −66.0 ms（`ambiguous`） | 0.995 | +0.0 ms | 0.753 |
| 0.50–2.00 s | −16.0 ms | 0.995 | | |
| 3.00 s | −16.0 ms | 0.996 | | |
| 4.00 s | −16.0 ms | 0.991 | | |
| 300.0 s | | | +0.1 ms | 0.940 |
| 311.3–314.3 s | −49.0 ms | 0.990–0.995 | +0.1 ms（312.2 s） | 0.915 |

- 头部 −16 ms、可用区尾部 −49 ms 都在 1 个源帧（50 ms）以内；两者相差 33 ms 恰为 1 个输出帧，来自该段起点 5,500 s 与源帧网格的相位，属正常量化。
- 0 s 处 −66 ms 的 `ambiguous=True` 由该段静止画面的自相似引起（峰值领先次峰仅 0.002），结论取 0.5 s 之后 5 个参考点的 −16 ms。
- 音频在 0 / 300 / 312.2 s 三处 ≤0.1 ms：**素材耗尽后音频时间轴不漂移**，只是不再有新样本。
- 头部 NCC 0.753 低于中段 0.940，原因是该段起点音画都是低能量渐入，不影响 ≤0.1 ms 的定位结论。

### 7.3 产品口径

「请求区间超出素材」只在门禁夹具出现（夹具直接传 `durationMs`）。生产入口 [ExportRange.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ExportRange.kt#L10-L16) 对 `end > projectDurationUs` 直接返回 `null`，UI 侧不会提交该区间。因此本节把它记录为**夹具边界行为**，不列为产品缺陷，也不改变导出语义。

## 8. 完整性与同步复验

对 30 分钟合成夹具成片（含 12 个闪光标记 + 12 个变频音频脉冲）执行 `verify_drift.py`（`--flash-threshold 0.2`，生产合成本身会把源缩放进画面区域）：

| 成片 | markers | flash_max_abs_frames | pulse_max_abs_ms | av_max_abs_ms | drift_ms_per_hour | span_s | 结论 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `fix30m720.mp4` | 12 | 0.002 | 0.0 | 0.067 | −0.134 | 1,795 | PASS 12 markers |
| `fix30m1080.mp4` | 12 | 0.002 | 0.0 | 0.067 | −0.134 | 1,795 | PASS 12 markers |

- 帧误差上限 1 帧（33.333 ms），实测最大 0.067 ms；累计漂移判据 ≤2 帧，实测 −0.002 帧。
- 与修复前的短视频同步结论（`06-sync-and-drift-report.md`）一致，说明补丁只释放 GL 同步对象，未改变时间轴、Crop、FrameCache、PreviousFrameEffect 或音频直通语义。

### 8.1 弹幕首见时间（T6）

判据来自 `verify_danmu_first_seen.py`：成片内期望时间戳 `expected_ms = lrcFirstMs + offsetMs − startUs/1000`（门禁默认 `startUs=1012345` µs，LRC 首条 21,583 ms），判据为「不得提前（≤1 帧）且不晚于时间戳 + 上浮动画 250 ms + 1 帧」。像素判据为画面中近白（灰度 >200）像素连续两帧超过阈值即视为弹幕出现。

| 轮次 | offsetMs | hold | 期望时间戳 | 期望帧 | 首见帧 | late_ms | 允许 late_ms | 结论 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `t6p_def` | 250 | yes | 20,820.655 ms | 624.62 | 628 | 112.68 | 283.33 | PASS |
| `t6p_nohold` | 250 | no | 20,820.655 ms | 624.62 | 628 | 112.68 | 283.33 | PASS |
| `t6p_off0` | 0 | yes | 20,570.655 ms | 617.12 | 621 | 129.35 | 283.33 | PASS |
| `t6p_off1s` | 1,000 | yes | 21,570.655 ms | 647.12 | 651 | 129.35 | 283.33 | PASS |

- 四轮 `early_frames` 为 −3.38 / −3.88 帧（负值表示晚于期望），即**没有提前**；延迟 112–129 ms 小于 250 ms 上浮动画 + 1 帧。
- hold 开关（`FrameCache(2)` + `PreviousFrameEffect`）对首见帧没有影响，两轮逐帧一致：定格构造不挪动弹幕时间轴。
- offset 0 → 1,000 ms 使首见帧精确后移 30 帧（621 → 651），时间轴线性，没有被压缩或拉伸。

### 8.2 取消、失败与中断清理

补丁只增加一次 `eglDestroySync`，但必须验证它没有改变异常/取消/结束路径的清理语义。全部用例在补丁版 APK 上执行：

| 用例 | 触发方式 | 期望 | 实测 | 结论 |
| --- | --- | --- | --- | --- |
| `p01cancel3` | `ExportCoordinatorEngineTest#cancelReachesTerminalStateWithinBudget` | 取消请求 ≤3,000 ms、进入终态 ≤3,000 ms | `requestMs=5 settledMs=406 state=Cancelled` | PASS |
| `p01stall` | 渲染端停摆 `stallMs=1600` | 超时进入 cancelled，无残留 | `elapsedMs=1624 state=cancelled`，`draws=0`、`bytes=0` | PASS |
| `p01a` | 输出路径不可写（`outputUnwritable`） | `failed` + 明确错误码 + 无成品 | `state=failed code=7001 ERROR_CODE_MUXING_FAILED`，`targetIsDir=true`，cause `MuxerException`，无 `-result.mp4` | PASS |
| `p01b` | 双线程并发取消（`concurrentCancel`） | 两个取消都返回、无成品、journal 非 done | `cancelNotes=[#1 ok, #2 ok, bothPosted=true]`、`state=cancelled`、无 result | PASS |
| `p01f` | 写文件中被杀进程（`killDuringWrite`） | 重启后 `interrupted`，partial 清理 | 在 `bytes=1,705,157 / 1,505 ms` 处被杀；`p01f.state=interrupted`，`p01f.partial` 已清理 | PASS |
| `p01rec` | 新进程恢复被中断任务（`recoverAfterOwnerExit`） | 识别为中断而不是误当成功 | `OK (1 test)` | PASS |

- 释放顺序未变：补丁在校验 `compositorOutputTextureReleases.get(textureId)` 存在并释放输出纹理之后，才删除输入 fence；异常仍走 `handleVideoFrameProcessingException`，与上游路径同一处错误处理。

## 9. 性能回归

### 9.1 合成 720P / 5 分钟 / 同夹具 3 轮

| 轮次 | 依赖 | 耗时 | 帧 | 成片字节 | 末帧 PTS |
| --- | --- | --- | --- | --- | --- |
| `p01base5m720r1` | base | 68,215 ms | 9,000 | 23,366,676 | 299,966,655 µs |
| `p01base5m720r2` | base | 67,664 ms | 9,000 | 23,366,676 | 299,966,655 µs |
| `p01base5m720r3` | base | 69,683 ms | 9,000 | 23,366,676 | 299,966,655 µs |
| `p01pat5m720r1` | patched | 67,050 ms | 9,000 | 23,366,676 | 299,966,655 µs |
| `p01pat5m720r2` | patched | 67,065 ms | 9,000 | 23,366,676 | 299,966,655 µs |
| `p01pat5m720r3` | patched | 66,817 ms | 9,000 | 23,366,676 | 299,966,655 µs |

- base 中位数 68,215 ms（均值 68,520.7），patched 中位数 67,065 ms（均值 66,977.3），差 **−1.7%**（补丁略快，方向与「多一次 `eglDestroySync` 会更慢」相反，说明该开销不可测）。
- 组内离散：patched 0.37 %，base 2.98 %（r3 为慢轮）。
- 冻结判据「720P/30FPS ≥1.5× 实时」：300 s 媒体 67.1 s 完成 = **4.47×**，远超阈值。
- 六轮成片字节与末帧 PTS 完全一致 → 输出码流未因补丁改变。

### 9.2 纯弹幕路径基准（T3）

`Media3DanmuBenchmarkTest`（`five` = 5 分钟、9,000 帧、纯弹幕、无视频合成）：

| 分辨率 | base | patched | 差异 | 原始值（base / patched） |
| --- | --- | --- | --- | --- |
| 720P | 66,549 ms | 59,785 ms | −10.2 % | `1280x720,five,66549,9000,36947586,1280x720,0` / `1280x720,five,59785,9000,36947586,1280x720,0` |
| 1080P | 129,915 ms | 115,540 ms | −11.1 % | `1920x1080,five,129915,9000,54751298,1920x1080,0` / `1920x1080,five,115540,9000,54751298,1920x1080,0` |

- 纯弹幕走 `ExternalTextureManager`，不经 `MultipleInputVideoGraph`，补丁对它无路径影响；两版成片字节完全相同（720P 36,947,586 / 1080P 54,751,298）。
- 观测到的「略快」只有各 1 轮、不做承诺；可确证的结论是**无性能回退**。

### 9.3 长片实时倍率

| 轮次 | 依赖 | 媒体时长 | 耗时 | 实时倍率 |
| --- | --- | --- | --- | --- |
| `base30m720` | base | 1,800 s | 376,304 ms | 4.78× |
| `p01_fix_30m720` | patched | 1,800 s | 371,661 ms | 4.84× |
| `p01_fix_30m1080` | patched | 1,800 s | 718,158 ms | 2.51× |
| `p01_fix_60m720` | patched | 3,600 s | 771,880 ms | 4.66× |
| `p01_fix_97m720` | patched | 5,817 s | 1,225,786 ms | 4.75× |

30 分钟同规格下 patched 比 base 快 1.2 %；60 / 97 分钟倍率保持在 4.66–4.75×，说明长片不存在「越跑越慢」的资源退化。

## 10. 回滚方案

| 层面 | 回滚动作 | 影响 |
| --- | --- | --- |
| 构建入口 | 加 `-Pmedia3EffectPatch=off`（默认已启用补丁，Phase 10.5.1 D3 决策） | 立即回到官方 `androidx.media3:media3-effect:1.11.1`，零源码改动；实测 APK 内 `deleteSyncObject` 由 8 处降为 7 处 |
| 依赖坐标 | 不变（补丁版仍是 1.11.1） | 不改其他 media3 模块版本，不存在混用 |
| 应用数据 | 无 schema / 草稿 / 任务格式变更 | 既有草稿、模板、历史作品可直接回退 |
| 已发布版本 | 重装上一版 APK | 回退期间长片导出重新暴露 P0-1（只能靠限制时长规避） |

- 已实测两种变体均可构建：默认（补丁）`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --rerun-tasks` → `BUILD SUCCESSFUL in 2m 54s`；`-Pmedia3EffectPatch=off :app:assembleDebug --rerun-tasks` → `BUILD SUCCESSFUL in 52s`；APK 内 `deleteSyncObject` 分别为 8 处 / 7 处。
- 补丁资产自包含在 `tools/media3-effect-patch/`：`0001` 释放补丁、`0002a/0002b` 诊断补丁、三模式构建脚本、三个变体目录（`repo`/`repo-diag`/`repo-count`，共约 1.26 MB）及各自 `BUILD-LEDGER.txt`、Apache 2.0 许可证。删除该目录与 `settings.gradle.kts` 的仓库块即可完全退出，不需要改 Gradle 缓存；`.work/` 中间产物已由 `.gitignore` 排除。
- 三个变体全部保留入库（D4 决策）：重打包的 `classes.jar` 带构建时间，重建无法复现同一 SHA-256，入库 AAR 是本报告与台账哈希的唯一可信来源；诊断变体也仅在显式传 `-Pmedia3EffectPatch=diag|count` 时参与依赖解析。

## 11. 修复验收结论与发布建议

按 10.5.1 任务书的 10 条验收：

| # | 验收项 | 状态 | 证据 |
| --- | --- | --- | --- |
| 1 | 根因定位到源码级（fence 创建、所有权、丢弃、释放顺序、异常/取消/结束路径），不以异常名判定物理内存不足 | 满足 | §2、`12-p0-1-upstream-audit-and-patch.md` |
| 2 | 修复取自官方稳定版或官方源码最小回移，固定版本与 commit，保留独立补丁、构建脚本与许可证，无重复依赖/版本混用 | 满足（路线 B） | §1、`BUILD-LEDGER.txt` |
| 3 | 泄漏消除：创建数 = 释放数、末态归零，native 峰值不随媒体时长增长 | 满足 | §2、§3 |
| 4 | 30 / 60 / 97 / 180 分钟连续合成 `done`，帧数与 PTS 网格一致 | 满足 | §4、§5、§6、§6.1 |
| 5 | 中段与尾段裁剪正确（同源参考源，偏移 ≤1 源帧） | 满足 | §7 |
| 6 | 10.4 冻结语义不变（30 fps 透明图时钟、多 sequence 与图层顺序、Crop、FrameCache(2)、PreviousFrameEffect、DanmuOverlay、AAC 直通、ExportClip 时间映射、纯弹幕路径） | 满足 | §8、§8.1、§9.2 |
| 7 | 无性能回退（720P/30FPS ≥1.5× 实时，与未修复基线同量级） | 满足 | §9 |
| 8 | 取消、失败、中断的清理与恢复不回退 | 满足 | §8.2 |
| 9 | 回滚路径可执行，两种变体均可构建 | 满足 | §10 |
| 10 | 未验证事项显式登记，不用未验证项充当通过 | 满足 | §12 |

**结论：P0-1 修复候选通过专项验收，建议正式接入**——补丁 AAR 已随仓库入库并默认参与依赖解析（`-Pmedia3EffectPatch=off` 可回退）。接入前须先处理 §12 的第 6、7 项：第 3 项（R8 装机门禁）已执行并**通过**（首轮暴露 `packageScope` 启动崩溃，收窄后复验通过，代价是体积 +10.29%），并已在同一签名包内跑通真实创作/导出链路（`08-release-validation.md` §5.6）；第 1 项（180 分钟真实回放，含全量资源采样）与第 4 项（CVE 审计）已关闭；第 7 项（大文件相册播放与剪映导入）已实测**通过**（97 分钟 2.69 GB 与 180 分钟 5.18 GB 成片在系统播放器播放、跨 2 GB/4 GB 偏移 seek、片尾结束均正常，剪映识别时长并成功导入时间轴）；第 6 项（升级/回滚）已完成数据备份/还原链路，仅剩跨签名真实升级因签名不同无法共存这一环境限制。变更摘要与待决策项见 `14-p0-1-integration-approval.md`。

## 12. 未验证事项与边界

| # | 事项 | 现状 | 影响与处置 |
| --- | --- | --- | --- |
| 1 | 180 分钟素材 | **已实测，通过，含全量资源采样**：从 `live_full.mp4` 无损裁出 `live180.mp4`（10,800.032633 s / 3,863,926,111 B / 540×960 / 20fps）。<br>①**回放轮** `gate104=fix180 height=720 startUs=0 durationMs=10800000` → instrument `Time: 2,465.743`（41.1 min，4.38× 实时），journal `done`，成片 5,185,990,702 B；`ffprobe` 得 h264 1280×720 / 30 fps / **324,000 帧**、视频 10,799.999578 s、音频 10,799.959410 s、末帧 PTS 10,799.966244 s（与 journal `pts=10,799,966,245` µs 一致）、首帧 0.000000 s，尾部 10 s `ffmpeg -f null` 解码零错误。<br>②**采样轮 `fix180s2`（2026-12-13，`sample105=yes`，logcat 环形缓冲扩至 64 MiB 后重跑）**：instrument `Time: 2,461.412`（41.0 min，**4.39×** 实时），`done`，成片 5,186,045,577 B；`ffprobe` 得 h264 High / 1280×720 / 30 fps / **324,000 包**、AAC 44.1 kHz 立体声 465,117 包、duration 10,799.999578 s、码率 3,841,515 bps、首帧 0.000000 s、末帧 10,799.966244 s（与 journal 差 1 µs 舍入）、尾部 15 s `ffmpeg -f null` 解码零错误、`GlException|ExportException` 0 次。<br>③采样 2,248 点：`pss_peak/end` 301,431 / 247,133 KB、`rss_peak/end` 393,256 / 334,632 KB、`java_peak` 120,608 KB、**`native_peak` 31,484 KB**、`graphics_peak` 86,352 KB、`swap_peak` 51,232 KB、`FD start/end/peak` 108 / 163 / 284、末态 `system:65, dev:34, sync_file:20, anon_inode:14, socket:13, file:5, dmabuf:4, other:3, pipe:2, mali:1, proc:1`、`threads start/end/peak` 21 / 44 / 61、`cpu_pct` 221.9、`thermal_end=1`、59 % / 33.0 °C。<br>④**无累积型增长**：FD 在 t=174 s 后进入 269–278 平台，末态回落 163（峰值 284 出现在 t=111 s 与 t=2,354 s 两点，非单调）；native 由 29,440 KB 单调降至 10,984 KB；与 97 分钟轮横向对比全部不升——`native_peak` 32,516 → **31,484 KB**、`graphics_peak` 99,652 → **86,352 KB**、`pss_peak` 306,246 → **301,431 KB**、`rss_peak` 403,876 → **393,256 KB**。 | 已关闭；**限制**：本轮为生产补丁版，反射读不到 fence 计数（`fence_created=-1`），fence「创建=释放」的定量结论仍由 `diag30m720` 提供；`thermal_end` 与电量取自轮内首末采样，非独立温控实验 |
| 2 | 16 KB page size（ELF 对齐） | 未验证：验证机为 API 31，未在 16 KB 设备/模拟器上装包 | 与 P0-1 无直接关系，但接入前须单独确认 media3 1.11.1 的 ELF/APK 打包对齐 |
| 3 | R8 发布构建 | **已实测，修复后通过**：首轮 `assembleRelease --rerun-tasks` 成功（3m 20s）但启动即 `IllegalAccessError: Class kotlin.sequences.d extended by class ic2 is inaccessible`（`packageScope` 含 `kotlin.**` 导致重打包跨包继承）；收窄为 `setOf("androidx.**")` 后重建（5m 33s）→ 临时签名 → 装机启动正常、首页渲染正常、无 `IllegalAccessError`，补丁仍内联在 dex（mapping 87:89/90:94/95:106） | 已关闭；体积代价 +3.39 MB（相对基线 +10.29%）需审批确认；release 包内真实创作/导出链路已在同一签名包上补跑通过，见 `08-release-validation.md` §5.6 |
| 4 | CVE 依赖审计 | **已执行**：对 `releaseRuntimeClasspath` 153 个最终解析组件做 OSV 批量查询，仅 `guava 33.3.1-android` 与 FFmpeg 6.1.4 命中，均判定不可达/低危，无阻断级漏洞（方法、条目与可达性分析见 `08-release-validation.md` §4.1） | 已关闭 |
| 5 | FFmpeg 许可证合规 | 本轮不适用：生产合成链路未引入 FFmpeg（主机侧 `ffmpeg`/`ffprobe` 仅用于验证） | 后续若引入须单独立项 |
| 6 | 升级 / 回滚覆盖安装 | 部分：默认（补丁）与 `off`（官方）两种变体均构建通过；「打补丁版 → 官方版」的实际装机升级与回滚未跑 | 接入前补一轮 `adb install -r` 覆盖安装验证 |
| 7 | 真实相册播放与剪映导入 | **已实测，通过**（NOH-AN00，`adb push` + `MEDIA_SCANNER_SCAN_FILE` 索引后播放）：<br>① 97 min 成片 `_id=115483`，`_size=2,693,331,766`，`duration=5,817,000 ms`，1280×720；华为视频打开正常，标题 `幕刻_97min_720p.mp4`，播放到 `00:00:22 / 01:36:57` 画面与弹幕渲染正常。<br>② 180 min 成片 `_id=116407`，`_size=5,185,990,702`，`duration=10,800,000`，1280×720；播放至 `00:00:14 / 03:00:00`，依次 seek 到 `01:30:12`（>2 GB 偏移）、`02:24:41`（≈4.32 GB 偏移）、`02:59:40` 每次画面内容变化且渲染正常，最终正常进入片尾菜单（重播/视频信息/剪辑），无黑屏。<br>③ 全程 `MediaCodec.*error|OMX.*error|ACodec.*error` 计数 0、`FATAL EXCEPTION` 0。<br>④ 20:30 合成成片（绿幕+人像+弹幕）系统播放 `00:39 / 20:30` → seek `02:04` → `05:30` → `05:52` 音画正常。<br>⑤ 剪映 `com.lemon.lv` 素材列表识别时长 `180:00`（5.18 GB）与 `96:57`（2.69 GB），20:30 与 97 min 成片均成功加入时间轴（`00:00 / 20:30`、`00:00 / 96:56`），缩略帧与绿幕合成层正常；花瓣剪辑亦可导入 20:30 成片且时长识别正确。 | 已关闭；**限制**：剪映内 97 分钟大文件点击播放按钮未在自动化条件下启动预览播放（时间轴停在 `00:00 / 96:56`），且未做剪映侧再导出，该两项不计为已验证 |
| 8 | 真实 ENOSPC | 未复现：本轮用「输出路径是目录」的等价故障（`EISDIR` → 7001 `MUXING_FAILED`） | 剩余空间耗尽的真实路径仍未覆盖 |
| 9 | 多设备复现 | 单一主设备：NOH-AN00（Kirin/Mali）。Adreno 侧只有 Phase 10.5 的失败历史数据，本轮 iQOO Neo10 未连接 | 设备无关性由源码级 fence 计数支撑，不是跨设备实测 |
| 10 | `fix97tail` 请求超出素材 | 已确认为夹具边界行为，生产 `ExportRange.resolve` 会拦截 | 不列为缺陷；若需夹具级钳制须另开任务 |
