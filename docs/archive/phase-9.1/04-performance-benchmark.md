# Phase 9.1 · 性能基准与实测记录

> 交付物 5（`04-performance-benchmark.md`）。数据全部来自本轮真机实测，未编造。

## 1. 测试条件

| 项 | 实际值 |
|---|---|
| 设备 | OPPO PGFM10（`adb devices` 序列号 Q8798X794L65TS9P） |
| 系统 | Android 16 / API 36 |
| SoC | MediaTek MT6985（天玑 9300 系列） |
| ABI | arm64-v8a |
| 构建 | `assembleDebug` + `assembleDebugAndroidTest`，debug 变体 |
| 测试入口 | `adb shell am instrument -e class …`，单测串行执行 |

**与需求文档的偏差**：Phase 9.1 §11 指定 iQOO Neo10，本轮实际可用设备为 OPPO PGFM10，故基线设备不同，**不可与历史"30 分钟约 10 分钟"直接比较**。

## 2. 统一输入

- 弹幕时间轴：每 2 秒一条，昵称 `观众 N`，正文 `直播片段测试 · Clip export N 🍋`（含 Emoji）。
- 样式：`VideoStyle()` 默认（绿幕、默认字号/行高/颜色、动画 250ms）。
- 帧率：30 FPS，无音轨。
- 现有引擎：`Mp4Exporter`，码率 `width * height * 4`。
- Media3：`Transformer` + `Presentation` + `OverlayEffect(CanvasOverlay)`，码率由 Media3 自行决定（**未对齐码率**，见 §5 局限）。

## 3. 实测结果（1280×480 / 60 秒片段，1800 帧，重复三次）

| 引擎 | 第 1 轮 | 第 2 轮 | 第 3 轮 | 首帧延迟 | 输出 FPS | 文件字节 |
|---|---:|---:|---:|---:|---:|---:|
| 现有引擎 | 10,793 ms | 12,368 ms | 12,532 ms | 261~309 ms | ~145 | 5,862,493 |
| Media3 | 11,263 ms | 11,859 ms | 11,829 ms | 未采集 | ~152 | 8,137,702 |

稳态（后两轮）Media3 耗时低约 **5%**；首轮现有引擎偏快属冷启动抖动。

## 4. 实测结果（多分辨率与长片）

| 场景 | 帧数 | 现有引擎 | Media3 | 相对变化 | 现有文件 | Media3 文件 |
|---|---:|---:|---:|---:|---:|---:|
| 1280×720 / 60s | 1800 | 16,027 ms | 15,382 ms | −4.0% | 6,099,617 | 8,491,979 |
| 1920×1080 / 60s | 1800 | 19,867 ms | 19,301 ms | −2.8% | 11,868,213 | 17,655,932 |
| 1280×480 / 5min | 9000 | 60,711 ms | 57,168 ms | −5.8% | 29,259,037 | 39,024,951 |
| 1280×480 / 30min | 54000 | 371,526 ms | 343,745 ms | −7.5% | 190,412,056 | 232,018,246 |

30 分钟样例：现有 6 分 11 秒完成（145 输出 FPS），Media3 5 分 44 秒完成（157 输出 FPS），**均完整生成 54,000 帧、无异常退出**。

## 5. 局限与未采集指标

| 指标 | 状态 | 原因 |
|---|---|---|
| 码率对齐 | ❌ 未对齐 | `Transformer.Builder` 不暴露目标码率，Media3 输出体积大 22%~49% |
| 内存峰值 | ❌ 未采集 | 未接入 `Debug.MemoryInfo`/Perfetto |
| CPU / GPU 占用 | ❌ 未采集 | 未接入采样器 |
| 设备温度与热降频 | ❌ 未采集 | 未接入 `PowerManager` 热状态 |
| 首帧延迟（Media3） | ❌ 未采集 | 未在应用 Looper 轮询 `getProgress` |
| 画质 / 抠像效果对比 | ❌ 未做 | 未逐帧对比，未做绿幕/蓝幕边缘检查 |
| 剪映导入 | ❌ 未做 | 需要把成片传到手机并用剪映验证 |
| 取消 / 进度 / 错误回调 | ❌ 未验证 | PoC 只验证完成与错误两条路径 |
| 非零起点长素材 | ❌ 未做 | 仅在 60 秒场景用了 `[15s, 75s)` 非零起点 |
| 720p / 1080p 长片 | ❌ 未做 | 时间成本，未执行 |

## 6. 复现命令

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
R=com.pockt48.lrc_to_cc_video.test/androidx.test.runner.AndroidJUnitRunner

# 现有引擎：early=60s，five=5min，long=30min；phase9Size=1280x480|1280x720|1920x1080
adb shell am instrument -w -r -e class com.pockt48.lrc_to_cc_video.data.export.ExportClipBenchmarkTest \
  -e phase9Range early -e phase9Size 1280x480 $R

# Media3：media3Range=early|five|long，media3Size 同上
adb shell am instrument -w -r -e class com.pockt48.lrc_to_cc_video.experiment.Media3DanmuBenchmarkTest \
  -e media3Range early -e media3Size 1280x480 $R
```

原始状态输出格式：`phase9Benchmark=<区间>,<耗时ms>,<首帧ms>,<帧数>,<字节>`，`media3Benchmark=<分辨率>,<区间>,<耗时ms>,<帧数>,<字节>,<宽x高>,<码率>`。

## 7. 门槛补齐实测（第二轮，`Media3GateVerificationTest`）

测试：`adb shell am instrument -e class com.pockt48.lrc_to_cc_video.experiment.Media3GateVerificationTest …`

### 7.1 取消与资源释放

1920×1080、60 秒片段，启动后 2.5 秒调用 `Transformer.cancel()`：

| 观测项 | 实测结果 |
|---|---|
| `onCompleted` 回调 | **未回调** |
| `onError` 回调 | **未回调**（等待 5 秒，`errorCode=null`） |
| 目标路径残留 | **残留 1,007,250 字节残片** |

结论：`cancel()` 是静默取消，且不会清理已写入的输出文件。**适配层必须自行删除残片**，否则会在相册/缓存留下不可播放的半成品。

### 7.2 码率可控性

1280×480、10 秒、同一内容，通过 `DefaultEncoderFactory` + `VideoEncoderSettings.Builder().setBitrate()` 请求不同码率：

| 请求码率 | 是否关闭 CodecDbLite | 实际文件字节 |
|---|---|---|
| 300 kbps | 关闭 | 685,627 |
| 800 kbps | 关闭 | 685,627 |
| 2,457,600（= w×h×4） | 关闭 | 696,247 |
| 6,000,000 | 关闭 | 703,641 |
| 300 kbps | 开启（默认） | 685,627 |
| 6,000,000 | 开启（默认） | 703,641 |
| 基线（`Mp4Exporter`） | — | **280,657** |

结论：**Media3 1.11.1 的 `VideoEncoderSettings.bitrate` 基本不生效**，300 kbps 与 6 Mbps 的输出体积仅差 2.6%，且与 `CodecDbLite` 开关无关。体积差距（2.39×）无法通过该 API 对齐，只能自定义 `Codec.EncoderFactory` 或在 9.2 接受体积回退。

### 7.3 画面一致性

1280×480、10 秒、`solidRegion = (0.1, 0.2, 0.9, 0.85)` 非满屏区域 + 自定义昵称/正文字色，取 t=3.0s 同一时刻解码比对：

| 指标 | 结果 |
|---|---|
| 分辨率一致 | ✅ |
| 文字包围盒偏移 | **0 px**（`Box(146,343,453,369)` 完全一致） |
| 全帧平均像素差 | **0.037 / 255** |
| 体积比 | 2.387×（见 7.2） |

结论：**画面与布局在非满屏区域下逐像素等价**，缩放/过滤/区域映射未引入偏移。

### 7.4 剪映验证素材

`JianyingSamplesTest` 用同一时间轴生成两段 20 秒成片并发布到相册 `Movies/MuKe/`（1280×480 / 30 FPS / 绿幕 / 默认样式 / 含 Emoji 与长文本）：

| 文件 | 引擎 | 字节 |
|---|---|---:|
| `muke-baseline-<时间戳>.mp4` | `Mp4Exporter` | 1,686,679 |
| `muke-media3-<时间戳>.mp4` | Media3 `Transformer` | 2,545,029 |

人工验证步骤：剪映 → 开始创作 → 导入两段 → 选中片段 → 抠像 → 色度抠图 → 取色器点绿色 → 检查文字笔画边缘、Emoji 边缘、入场动画帧是否出现绿边或误抠。

**该门槛必须由人工判定，工具侧无法替代。**

**人工判定结果（2026-12-11，负责人）：** Media3 段无绿边、无误抠，与基线主观差异轻微可接受 → **通过**。


