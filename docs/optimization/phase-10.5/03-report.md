# Phase 10.5 验收报告（合成性能、兼容性与发布验收）

- 设计基线：[01-design.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/01-design.md) v1.1
- 执行台账：[02-test-matrix.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/02-test-matrix.md)
- 主设备：iQOO Neo10（V2463A / Android 17 / API 37 / SM8750 / Adreno / arm64-v8a）
- 生产版本：`media3 1.11.1`，`applicationId=com.pockt48.lrc_to_cc_video`（未改），签名配置（未改）
- 本阶段**未修改任何生产媒体引擎行为**；`app/src/main` 仅沿用 10.5 V2 已有的阶段日志改动

## 1. 结论

**不满足发布条件**：A 类存在 1 项发布阻断（P0-1 长视频合成约 7～8 分钟后必然 GL 同步对象耗尽失败），使 L1/L3 全部长时长项无法产出成片。B 类主设备短时长性能全部通过且余量充足；C 类除「未签名 APK 不可装机 / CVE 未联网审计」外通过。

> **10.5.1 更新（2026-12-12）**：P0-1 已在独立专项中定位到源码级根因并产出最小依赖补丁候选，专项验收 10 条全部满足（30/60/97 分钟、裁剪、T6、失败矩阵、性能回归均实测通过），**建议正式接入**。阻断原因由「无修复方案」变为「修复尚未进入正式依赖」，本报告 §2.2 的失败结论仍是对当前 `main` 依赖（`media3 1.11.1` 原版）的事实记录，不因专项通过而改写。完整证据见 [13-p0-1-validation.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/13-p0-1-validation.md)。

| 类别 | 判定 | 依据 |
| --- | --- | --- |
| A 媒体正确性与稳定性 | **不通过（1 项阻断）** | 短时长正确性/同步/音频/失败恢复全部通过；≥8 分钟连续合成稳定失败 |
| B 主设备性能与设备适配 | **通过（T3 部分）** | T1 15.22×（阈值 1.5×）、T2 10.63×（阈值 1.0×）；T3 缺历史数值对照 |
| C 发布工程与依赖合规 | **部分通过** | Native 完整、16KB 对齐；R8 装机修复后通过（体积 +10.29%）且 release 包内跑通真实创作/导出链路；CVE 审计已执行、无阻断级漏洞 |

## 2. A 类：媒体正确性与稳定性

### 2.1 通过项

| 项 | 实测 | 判据 | 出处 |
| --- | --- | --- | --- |
| 帧数与时长 | 9000 帧 / 299.999989 s（请求 300 s） | 与量化规则一致、≤1 帧 | `06` §2 |
| 输出 PTS 网格 | 与 `floor(n×1e6/30)` 零误差 | 首帧对齐起点、间隔 33333 µs | `06` §2 |
| 非关键帧起点裁剪 | `startUs` 落非关键帧后边界误差 ≤1 输出帧 | ≤1 帧 | `06` §4 |
| 音画同步 T5 | Mid −37.4 ms / Tail −48.4 ms（源 20 fps） | 目标 ≤50 ms / 最大 100 ms | `06` §4、P3 |
| 音频直通内容 | 成片首尾音频在源中定位误差 0.01–0.07 ms（PCM 波形，非 AAC PTS） | 内容一致 | `06` §4 |
| 源内容缺口 | 源 0.363 s 缺口未传递到成片，无时间戳缺口、无异常噪声 | 空洞不产生噪声 | `06` §4 |
| 几何 | 540×960 源 → 1080p 输出等比缩放 + 垂直中心裁剪，非拉伸 | 不拉伸 | `06` §3 |
| 不兼容音频格式 | `audio/mpeg` 导入不拦、`supportedForComposition=false`、双闸门明确拒绝且消息可定位 | 明确拒绝、不出错误成片 | 本轮 `VideoFormatCompatibilityTest` |
| 失败与恢复 11 项 | 全部通过（含 2 项等价覆盖） | 见冻结阈值 T8/T9 | [07-failure-recovery-report.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/07-failure-recovery-report.md) |

### 2.2 阻断项

**P0-1 长视频合成约 7～8 分钟后必然失败**（详见 `09-known-issues.md` P0-1）

- 现象：`ExportException: Video frame processing error`，根因 `GlUtil$GlException: glError: out of memory`；失败点在 `TexIdTextureManager.onInputFrameProcessed` → `GlUtil.createGlSyncFence()`。
- 边界：`hold=yes` 时 7 分钟 `done` / 8 分钟 `failed`；`hold=no` 时 10 分钟 `done` / 30 分钟 `failed`。与素材、分辨率、前台可见性无关。
- 影响：L1（真实长回放 30/60/97/180 分钟）与 L3（30 分钟夹具）**全部失败**，未产出成片；失败轮 `partial` 已清理、未发布错误作品（T9 相关「数据损坏 / 错误作品发布」= 0 次）。
- 已排除：`OverlayEffect`、`FrameCache`、`PreviousFrameEffect`、`media3 1.12.0-rc01`（上游未修）。收敛到 Media3 多输入合成管线的 GL 同步对象管理。
- 处置：**发布阻断**；修复方案独立提交审批，本阶段不动 `main` 生产构造。
- **10.5.1 结论**：根因确认为 `MultipleInputVideoGraph.onCompositionVideoFrameProcessorInputFrameProcessed` 丢弃 `TexIdTextureManager` 每帧创建的 `GLsync`；最小补丁（补一次 `GlUtil.deleteSyncObject`）在 NOH-AN00 上实测 `fence_live` 恒为 0，8/10/30/60/97 分钟与中段/尾段裁剪全部 `done`。详见 [13-p0-1-validation.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/13-p0-1-validation.md)。

### 2.3 未验证项（不宣称通过）

| 项 | 原因 |
| --- | --- |
| T6 弹幕首见时间 ≤1 帧 | 依赖带弹幕标记的成片做像素定位，长夹具无成片；短夹具方案本轮未执行 |
| 闪光帧误差 ≤1 帧 | 依赖 L3 成片，被 P0-1 阻断 |
| T7 累计漂移 ≤2 帧 | L2 段内未见漂移（0.38 / 1.39 ms），但小时级漂移需 L1 成片 |
| 真实 `ENOSPC` 写入失败 | 无 root，仅 `EISDIR` 等价覆盖 |
| 相册发布失败直接注入 | 无 seam，仅 `IS_PENDING` 残留清理等价覆盖 |

> **10.5.1 更新**：T6 已用 30 秒带弹幕夹具四轮重跑通过（late 112.68–129.35 ms、`early_frames` −3.38～−3.88）；闪光帧与 T7 已获得 8/10/30/60/97 分钟成片证据（L2/L3 12 markers 帧误差 ≤0.067 ms、累计漂移 −0.002 帧）；180 分钟真实回放已补测通过（41.1 min，324,000 帧，末帧 PTS 10,799.966 s）；真实 `ENOSPC` 与相册发布失败注入仍未验证。逐项结论与证据见 [13-p0-1-validation.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/13-p0-1-validation.md) §8、§12。

## 3. B 类：主设备性能与设备适配

### 3.1 T1/T2（只取无采样轮）

| 组 | 请求 | 3 轮耗时（ms） | 实时倍率中位 | 阈值 | 判定 |
| --- | --- | --- | --- | --- | --- |
| `neo720_1m` | 720p / 1 min | 4,556 / 4,588 / 4,608 | 13.08× | ≥1.5× | 通过 |
| `neo720_5m` | 720p / 5 min | 19,423 / 19,711 / 20,178 | 15.22× | ≥1.5× | 通过 |
| `neo1080_1m` | 1080p / 1 min | 6,828 / 6,927 / 7,226 | 8.66× | ≥1.0× | 通过 |
| `neo1080_5m` | 1080p / 5 min | 28,123 / 28,213 / 28,546（3 有效 + 3 `no_log` 已复跑） | 10.63× | ≥1.0× | 通过 |
| `neoSampleB_720` | 720p / 423 s | 25,560 / 25,987 / 26,414（2 轮） | 16.29× | ≥1.5× | 通过 |
| `neoSampleB_1080` | 1080p / 423 s | 39,515 / 39,928 / 40,341（2 轮） | 10.60× | ≥1.0× | 通过 |

波动分析：`neo1080_5m` 组内 1.5%、`neoSampleB_*` 组内 3.3%/2.1%，均 <5%，无需额外解释；`neoMid_720` 原组 41.9% 已按合规复跑（3.5%）并将两组同时保留（`09` P2）。采样开销 +7.5% 与噪声不可分，故基准只取无采样轮（`09` T4）。

### 3.2 T3 纯弹幕回退

**部分**。历史数值未留存（10.4 前版本未留 APK/数值），无法计算回退比例；已做代码差异审计：纯弹幕分支相对基线 `c5530a5` 只有 `run(...)` 签名重构与 `composition` 早退分支/阶段日志，渲染、编码参数、`EditedMediaItem` 构造无差异。结构上无回退来源，但**不宣称实测 ≤5%**。

### 3.3 资源与热行为

- 单次导出峰值与 9 采样点见 `05-resource-samples.csv`；连续 3 轮热态 FD 212→210、线程 49→50、Graphics 21,592 KB 持平、PSS +7.9% → 通过（口径见 `07` §11）。
- 首轮冷启动 12 s 内 FD 未回落（126→144→198）作为事实保留，不参与阈值判断。
- 温度/电量按轮记录，未观察热降频导致的倍率台阶。

## 4. C 类：发布工程与依赖合规

| 项 | 实测 | 判定 |
| --- | --- | --- |
| Release 构建 | `app-release-unsigned.apk` 构建成功 | 通过 |
| 体积 | 42,229,790 B，对比 10.2 基线 38,290,601 B（+10.29%，源自 R8 `packageScope` 收窄） | 通过（需审批确认体积代价） |
| Native 完整性 | arm64-v8a / armeabi-v7a 各 11 个 `.so`，avcodec/avdevice/avfilter/avformat/avutil/ffmpegkit/ffmpegkit_abidetect/swresample/swscale 齐全 | 通过 |
| 16KB 页对齐 | 4 ABI 的 `PT_LOAD` 最小 `p_align` 均 16384 | 通过 |
| FFmpeg 许可 | AAR `res/raw/license.txt` = LGPL-3.0 全文；二进制未见 x264/x265/fdk/nonfree 字符串 | 部分（未逐编解码器枚举） |
| R8 | 首轮启动 `IllegalAccessError`（`packageScope` 含 `kotlin.**`）；收窄为 `androidx.**` 后启动/渲染正常，补丁仍在 dex | **通过**（体积 42,229,790 B，相对基线 +10.29%，详见 `08-release-validation.md` §5） |
| 依赖 CVE | 153 个最终解析组件 OSV 批量查询；仅 `guava 33.3.1-android`、FFmpeg 6.1.4 命中且判定不可达 | 已执行，无阻断级（详见 `08-release-validation.md` §4.1） |
| release 内真实链路 | 同一签名包内「HTTP 导入 → 纯弹幕导出 → 相册」「导入视频 → 合成导出 → 相册」两轮全通过，`ffprobe` + MediaStore 双向校验 | 通过（详见 `08-release-validation.md` §5.6） |
| 升级/回滚 | 备份 → 卸载 → `adb install -t` 重装 → `tar -xf` 还原数据全链路成功 | 部分（跨签名升级未测） |

## 5. 冻结阈值对照

| 阈值 | 要求 | 实测 | 判定 |
| --- | --- | --- | --- |
| T1 | 720P/30FPS ≥1.5× | 13.08×（1 min）/ 15.22×（5 min）/ 16.29×（423 s） | 通过 |
| T2 | 1080P/30FPS ≥1.0× | 8.66× / 10.63× / 10.60× | 通过 |
| T3 | 纯弹幕回退 ≤5% / 5–10% / >10% | 无历史对照值 | 部分 |
| T4 | 裁剪边界误差 ≤1 输出帧 | ≤1 帧 | 通过 |
| T5 | 音画同步 ≤50 ms，最大 100 ms | −37.4 / −48.4 ms（源 20 fps） | 通过（条件见 P3） |
| T6 | 弹幕同步 ≤1 帧，最大 2 帧 | 未取证 | 未验证 |
| T7 | 累计漂移 ≤2 帧 | L2 段内 0.38 / 1.39 ms；小时级无成片 | 未验证 |
| T8 | 正常取消 ≤3 s | 401 ms | 通过 |
| T9 | 阻塞/ANR/数据损坏/错误作品发布 = 0 | 0 次（失败轮均已清理） | 通过 |
| P0-1 | 长时长合成可用 | ≥8 分钟稳定失败 | **不通过（阻断）** |

> 上表为 Phase 10.5 复核时**未打补丁依赖**的结论。10.5.1 专项用同一阈值表在补丁候选上复测：T4/T5/T6/T8/T9 通过，T7 由「未验证」转为「通过（12 markers，−0.002 帧）」，T1/T2 未回退（长片倍率 2.51–4.84×，5 分钟 720P −1.7%），T3 由「部分」转为「通过（−10.2% / −11.1%）」。见 [13-p0-1-validation.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/13-p0-1-validation.md) §8、§9。

## 6. 与 10.4 的回归对照

| 10.4 门禁 | 10.5 复跑结果 |
| --- | --- |
| `g62a outputUnwritable` | `g105a`：`failed code=7001`，无回归 |
| `g63a killDuringWrite` | `g105f`：kill@1,685,726 B，恢复后 `interrupted` 且清理，无回归 |
| `g64a concurrentCancel` | `g105b`：双取消幂等、`cancelled`、无成品，无回归 |
| `g86a stallMs=1600` | `g105s`：1606 ms 后 `cancelled`，无回归 |
| `g93a uriWithoutGrant` | `g105c`：`failed code=2005`，无回归 |

## 7. 交付物

| 文件 | 内容 |
| --- | --- |
| `01-design.md` | 设计 v1.1（阈值、方法、批次 V1–V5） |
| `02-test-matrix.md` | 测试矩阵与全部执行状态 |
| `03-report.md` | 本报告（A/B/C 分离） |
| `04-performance-results.csv` | 性能原始记录（含失败轮、`no_log` 轮、编码器组件名） |
| `05-resource-samples.csv` | 资源采样原始记录 |
| `06-sync-and-drift-report.md` | 同步、裁剪、音频、漂移分析 |
| `07-failure-recovery-report.md` | 失败与恢复 11 项证据 |
| `08-release-validation.md` | C 类发布工程明细 |
| `09-known-issues.md` | 阻断项、环境限制 E1–E8、工具缺口 T1–T6、观察 P1–P4 |
| `10-release-recommendation.md` | 发布建议与理由 |
| `assets.csv` / `fixtures/` / `make_*.py` / `run_matrix.py` / `verify_*.py` | 夹具清单与可复现工具 |

大文件（长夹具、成片、原始 logcat）不入 Git，SHA-256 记录在 `assets.csv` 与 CSV 台账中。

## 8. 后续建议（不在本阶段实施）

1. **P0-1 修复方案**：单独提交审批（候选方向：控制 GL 同步对象生命周期/主动 `glClientWaitSync`+`glDeleteSync`、限制同时 in-flight 输入数、或改用单输入合成 + 自绘）。修复后必须重跑 L3 → L2 → L1 顺序验证，并复测 T6/T7。
   - **10.5.1 已执行**：采用「依赖最小补丁」（回移一次 `GlUtil.deleteSyncObject`，不加 `glFinish`/`glClientWaitSync`），按 L3（30 min）→ L2（中段/尾段）→ L1（60/97/180 min）顺序验证并补齐 T6/T7，10 条验收全部满足；等待正式接入审批。R8 装机、CVE 审计、180 分钟回放、release 内真实导出链路均已补齐，仅升级/回滚的跨签名场景仍受签名不同无法共存的环境限制。
2. **T3 基线**：在 `c5530a5` 构建同参数测量包，建立纯弹幕基线数值，再对当前版本做 ≤5% 对照。
3. **T6**：用短夹具（30 s 含弹幕标记）建立像素定位脚本，先闭环 T6 再上长夹具。
4. **资源泄漏定论**：8–10 轮长循环 + heap dump，关注线程 +1/轮。
5. **CVE 与 R8 装机**：联网审计依赖坐标；临时签名包做 R8 运行时验证。
