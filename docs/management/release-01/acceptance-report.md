# RELEASE-01 统一发布质量验收报告

执行日期：2026-12-20 ~ 2026-12-21（CST）
任务编号：RELEASE-01
Android 仓库：`billjyc/pocket48-lrc-to-mp4-converter`（分支 `release/release-01-quality-gate`，基于 `origin/main` @ `f5e303c`）
Backend 仓库：`billjyc/pocket48-summarizer`（`main` @ `c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6`，本轮未改代码）

## 1. 执行摘要

**最终结论：CONDITIONAL GO**

- **具备内部测试条件：是。** 当前分支在 HUAWEI NOH-AN00 真机上完成 UX06 全主要页面走查、核心媒体导出/兼容性/强杀恢复/性能矩阵、AI 非付费完整回归、相册与剪映实测；最终源码 JVM/Lint/Release 构建与 CI 均通过（见下）。
- **具备正式对外发布条件：否（尚需完成明确条件）。** 正式 Release 签名资料缺失（既有 P0 #116，BLOCKED）；当前仅能产出未签名 Release APK。其余正式发布条件：补齐 iQOO Neo 10 / OPPO PGFM10 / Pixel 模拟器设备矩阵；真实云端 AI 高光正例未验证（正式付费能力保持关闭，不阻塞非付费范围）；真实 ENOSPC 等破坏性注入未做；HarmonyOS 后台/熄屏导出受限需在发布说明披露（#129）。详见 §14 与 [known-issues.md](known-issues.md)。
- **最主要的剩余风险**：(1) 正式签名 RC 未产出，签名包上的安装/升级/R8 运行时/核心流程无法验证；(2) 仅 NOH-AN00 一台真机可用，主性能设备 iQOO Neo 10 与 OPPO/Pixel 矩阵缺失；(3) 真实云端高光正例与 ASR/LLM 质量未在本次验证（无付费调用、正式付费能力关闭）；(4) 含 edit list 的旧素材记录在打开校验/导出取租约时按展示时长惰性纠正（保留素材 ID/原指纹/草稿数据），旧草稿越界区间会提示并拒绝导出，不会自动改写用户区间；(5) HarmonyOS 熄屏/后台可能冻结导出进程（#129），前台导出通过、后台/熄屏受限；(6) 30 分钟纯弹幕基准产物未留存，其完整解码与标记同步未验证，纳入后续主设备验收。
- **本轮没有新增未解决的 P0/P1 产品缺陷。** 新发现 P2 1 项（#124 已修复并回归）、P3 2 项（#125/#126 已修复）；新登记 P2 兼容性/体验限制 #129（HarmonyOS 熄屏/后台导出受限，前台通过并给出绕行）；既有 Backend P2 #121/#122 已核验关闭；既有 #111（P2）未修但不阻塞。
- **PR #127 审核修正（REQUEST CHANGES）已处理**：测试状态隔离、无障碍比例精确断言、#124 兼容性补齐、长视频验收证据口径修正、HarmonyOS 熄屏导出限制建单与文档统一五项均已落实，见 §3.2、§4.3、§5 与 [known-issues.md](known-issues.md)。

## 2. Git 基线与执行范围

| 项 | 值 |
|---|---|
| Android `origin/main` 基线 | `f5e303ca7bdd9a1a23165c2bf95dc64afe821367`（PR #123 合并；main CI `50629504934` success） |
| Android 验收分支 | `release/release-01-quality-gate`（本报告与修复提交见交付 PR） |
| Backend 基线 | `c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6`（PR #7 `codex/ai-closeout-audio-lifecycle` 已合并；CI run `50630699837` success） |
| 可用设备 | HUAWEI NOH-AN00 / Android 12 / API 31 / HarmonyOS `NOH-AN00 4.2.0.196(C00E182R6P6)` / Kirin 9000 / arm64-v8a / 8GB RAM / 167GB 可用存储 / 1344×2772 560dpi / 剪映 22.6.0 |
| 不可用设备 | iQOO Neo 10（未连接）、OPPO PGFM10（未连接）、Pixel API36 模拟器（历史启动受 HVF 限制，本轮未启动）→ 对应矩阵 BLOCKED |
| 正式环境 | 未修改正式服务器/数据库/OSS/配置；未重新开放付费 AI；未调用真实付费 ASR/LLM（0 次、0 新增费用）；未重置预算账本/单任务授权；未执行正式发布或自动合并 |
| 费用边界 | AI 回归均在 Debug Fake 仓库/离线夹具下执行，未发送真实网络请求 |

## 3. UX06：全 App 视觉与交互走查

方式：在实际运行的 Debug 应用上通过真机 UI 操作走查并结合设备截图；自动化由现有 Compose/UI 测试增强验证。截图索引见 [evidence/screenshots/index.html](evidence/screenshots/index.html)（42 张代表性截图，含修复前后对照）。

### 3.1 覆盖页面

首页（深色/浅色）、新建项目 Bottom Sheet、本地视频导入、编辑器四工具栏（样式/视频/画面/时间）、输出规格浮层、项目操作菜单、全屏预览、导出确认、生成进度、导出完成、作品历史（已完成/失效分组）、历史作品详情播放、设置首页、默认弹幕样式、默认画面、默认导出设置、存储管理、AI 服务地址与账号、AI 登录、AI 素材确认、AI 上传授权、AI 进度（部分失败）、AI 结果（总结/章节/高光不可用/弹幕）、使用教程、关于幕刻、主题模式、我的模板与自定义模板编辑器、冷启动恢复、剪映分享导入。

### 3.2 结论：PASS WITH NOTES

- 主要页面信息层级、字号/对比度、卡片/圆角/间距、按钮主次、顶部栏/底部导航、深浅主题、空态/加载/失败/禁用状态、长名称截断与可点击区域均未见阻塞性视觉缺陷；真机 360dp/1.3 字体浅色组合由 `Ux06SettingsTest.narrowScreenLightThemeKeepsSummaryAndActionsReachable` 覆盖通过。
- 修复缺陷：
  - **#125（P3，已修复）**：本地视频项目无弹幕时只有「完整合成」，但输出规格浮层/输出面板提示「导入可用视频后才能切换到完整合成」。新增 `exportModeHelpOf()` 与文案「当前项目没有弹幕，仅支持完整合成。」，浮层与输出面板共用，并补 JVM 单测。
  - **#126（P3，已修复，审核修正）**：`OutputSettingsTest` 原先在结束时固定写回 16:9/1920×1080 与默认文件夹，会覆盖用户非默认自定义设置，且断言失败时跳过恢复；`ImportScreenAccessibilityTest` 的比例断言 `\d+:\d+` 无法证明朗读比例与真实项目一致。修正为：`WorkspacePreferencesSnapshotRule` 保存测试前完整偏好快照并在 `finally` 全量恢复，新增非默认配置成功与测试失败两条恢复验证用例；无障碍用例从真实活跃项目草稿读取预期比例，精确断言朗读内容以「· 预期比例」结尾，保留项目名与编辑时间断言，不依赖全局默认设置。定向真机 3+3 项通过（见 `logs/instr-review-fix.log`）。
- 观察项（非阻塞）：使用教程首次进入未选中背景模式（显示选择提示）；导出结果页显示 MediaStore 毫秒摘要时长（如 5.039s，实际视频轨 5.000s）；Debug Fake 环境下 AI 素材确认副本出现嵌套括号说明（仅调试环境）；Debug Fake 登录态不跨进程保留（Fake 仓库为内存凭据，Release 不走 Fake）。
- UX06 未重新设计 App，未实现 UE100，未新增需求外页面。

## 4. Phase 10.5：视频性能、兼容性与弹幕渲染

### 4.1 性能矩阵（NOH-AN00，Debug 构建）

主测设备 iQOO Neo 10 **未连接**，主要性能矩阵在辅助设备 HUAWEI NOH-AN00 上执行；结果不能等同于 iQOO 主设备数据。测量素材：`docs/optimization/phase-10.5/fixtures/long_30m.mp4`（540×960 / 30fps / AAC / 30 分钟合成压力夹具）。实时倍率 = 视频时长 / 实际导出耗时。

#### 视频合成（Media3 1.11.1 + CanvasOverlay 弹幕 + AAC 直通）

配置与原始记录：[evidence/performance/matrix-config.json](evidence/performance/matrix-config.json)、[composition-performance-matrix.csv](evidence/performance/composition-performance-matrix.csv)、[composition-run.log](evidence/performance/composition-run.log)。

| 场景 | 轮次耗时（ms） | 中位（ms） | 中位实时倍率 | 阈值 | 帧数/时长 | 输出大小 | 判定 |
|---|---|---:|---:|---|---|---|---|
| 720P / 30FPS / 1 分钟 | 15,490 / 16,765 / 17,368 | **16,765** | **3.579×** | ≥1.5× | 1,800 / 60,000ms | 4,647,043 B | PASS |
| 720P / 30FPS / 5 分钟 | 103,534 / 69,707 / 98,340 | **98,340** | **3.051×** | ≥1.5× | 9,000 / 300,000ms | 22,986,970 B | PASS WITH NOTES（波动较大） |
| 1080P / 30FPS / 1 分钟 | 25,557 / 25,372 / 25,220 | **25,372** | **2.365×** | ≥1.0× | 1,800 / 60,000ms | 4,519,230 B | PASS |
| 1080P / 30FPS / 5 分钟 | 144,140 / 133,275 / 135,473 | **135,473** | **2.214×** | ≥1.0× | 9,000 / 300,000ms | 22,764,690 B | PASS |
| 720P / 30FPS / 30 分钟 | 462,148（1 轮） | 462,148 | **3.895×** | ≥1.5× | 54,000 / 1,799,999.9ms | 65,925,052 B | PASS WITH NOTES（单轮） |
| 1080P / 30FPS / 30 分钟 | 740,132（1 轮） | 740,132 | **2.432×** | ≥1.0× | 54,000 / 1,799,999.9ms | 66,810,262 B | PASS WITH NOTES（单轮） |

- 14/14 轮 `state=done`，失败 0；无 ANR/OOM/卡死；每轮输出帧数严格等于 `round(durationMs/1000×30)`，时长误差 <1ms。
- 实际编码器/解码器（日志保留的轮次）：`OMX.hisi.video.encoder.avc` / `OMX.hisi.video.decoder.avc`（硬件编解码）；个别长轮次 logcat 缓冲区未保留编码器行，不据此声称不同编码器。
- 温度/电池：全程 AC 供电、电量 100%，电池温度 28–30°C，thermal status 0；**真实电池耗电 NOT MEASURED**（充电状态无法测耗电）。
- 资源采样：本轮矩阵配置未启用 `sample105`，1m/5m/30m 轮次无实时 PSS/CPU 采样行；同设备同日（2026-12-20）Phase 10.5 证据中 30m 720P 峰值约 PSS 250MB / native 33MB / graphics 90MB / FD 217–219 / 线程 61，1m/5m 峰值 PSS 224–242MB、CPU 约 2.0–2.4 核；历史数值仅作参考，不替代本轮采样。后续已补采样轮（见 §4.2）。
- 与历史基线对比：本轮 720P/1080P 1 分钟中位与 Phase 10.5（iQOO 主设备 / NOH 辅助）同量级；NOH 历史 5m 720P 中位 74,476ms（Δ约 +32%，本轮组内波动 69.7–103.5s，存在设备负载/温控波动，仍 >2.8× 阈值）；30m 720P 历史中位 398,064ms，本轮 462,148ms（+16.1%，单轮、仍 3.9×）；1080P 30m 属本轮新增实测（历史 NOT TESTED）。**未发现与媒体引擎改动相关的性能回退**（本分支未改 Media3 合成/编码链路）。
- 阈值口径沿用 Phase 10.5：720P ≥1.5×、1080P ≥1.0×；本轮全部达标。

#### 纯弹幕视频（Media3DanmuBenchmarkTest，Debug 最终分支 APK）

`Media3DanmuBenchmarkTest`（`1280x720`/`1920x1080`，early=60s、five=300s、long=1800s，无视频合成，Solid 背景 + CanvasOverlay 弹幕；结果通过 instrumentation status 读取）。原始记录：[evidence/performance/puredanmu-performance-matrix.csv](evidence/performance/puredanmu-performance-matrix.csv)。

| 场景 | 轮次耗时（ms） | 中位（ms） | 中位实时倍率 | 帧数/时长 | 输出大小 | 判定 |
|---|---|---:|---:|---|---|---|
| 720P / 30FPS / 1 分钟（early） | 12,924 / 12,070 / 12,213 | **12,213** | **4.913×** | 1,800 / 60,000ms | 7,717,045 B | PASS |
| 720P / 30FPS / 5 分钟（five） | 59,097 / 59,354 / 59,114 | **59,114** | **5.075×** | 9,000 / 300,000ms | 36,991,213 B | PASS |
| 720P / 30FPS / 30 分钟（long，1 轮） | 379,892 | 379,892 | **4.738×** | 54,000 / 1,800,000ms | 219,357,696 B | PASS WITH NOTES（单轮） |
| 1080P / 30FPS / 1 分钟（early） | 25,715 / 23,503 / 23,511 | **23,511** | **2.552×** | 1,800 / 60,000ms | 11,270,947 B | PASS |
| 1080P / 30FPS / 5 分钟（five） | 115,585 / 131,287 / 150,694 | **131,287** | **2.285×** | 9,000 / 300,000ms | 54,807,232 B | PASS（组内波动大） |
| 1080P / 30FPS / 30 分钟（long，1 轮） | 715,426 | 715,426 | **2.516×** | 54,000 / 1,800,000ms | 326,486,866 B | PASS WITH NOTES（单轮） |

- 纯弹幕矩阵 14/14 轮 `OK (1 test)`（最后一轮含 12 个 early/five 轮次 + 2 个 long 轮次），失败 0；全部为 30FPS CFR 无音轨；成片字节在同规格各轮一致，无异常。
- 历史参考：同日 Phase 10.5.1 记录纯弹幕 720P five 59,785ms、1080P five 115,540ms（单轮）；本轮 720P 中位 59,114ms（−1.1%），1080P 中位 131,287ms（较历史单轮 +13.6%，但本轮三轮 115.6–150.7s 差异较大，仍满足阈值；不宣称回退或提升）。30 分钟纯弹幕 720P/1080P 为本轮新增实测（720P 历史参考 371,661ms，本轮 379,892ms，+2.2%）。
- 温度/电量：AC 供电、电量 100%，电池温度约 28–30°C，thermalservice Thermal Status 0；**真实电池耗电 NOT MEASURED**。
- 限制：30 分钟纯弹幕为单轮而非三轮中位；输出码率/大小为该 Benchmark 合成画面与夹具特性，不作为吞吐对比指标；`Media3DanmuBenchmarkTest` 为 debug/androidTest 基准，不进入生产包。

- 说明：纯弹幕输出为 30FPS CFR、无音轨；码率较高来自 CanvasOverlay 文字边缘与测试素材差异，非性能回退指标。1m/5m 各 3 轮；30m 为单轮（时间约束），中位数对 3 轮计算；30m 为单轮值不作为多轮中位承诺。

### 4.2 资源采样补充（当前分支）

已补采 720P 1 分钟与 1080P 5 分钟各 1 轮（`sample105=yes`，原始记录 [evidence/performance/sampled-resources.csv](evidence/performance/sampled-resources.csv)）：

| 采样轮 | 耗时 ms | 实时倍率 | PSS 峰值 KB | Native 峰值 KB | Graphics 峰值 KB | RSS 峰值 KB | FD 起→止（峰值） | 线程 起→止 | CPU%（单核归一） | 温度 °C | fence_live |
|---|---:|---:|---:|---:|---:|---:|---|---|---:|---:|---:|
| sampled_720_1m（sample105=yes） | 15523 | 3.865× | 227457 | 34228 | 77208 | 359400 | 108→170（228） | 22→47 | 237.1 | 29.0 | -1 |
| sampled_1080_5m（sample105=yes） | 123706 | 2.425× | 319961 | 47116 | 147740 | 449364 | 174→171（229） | 48→44 | 189.0 | 29.0 | -1 |

- 720P 1m 采样轮耗时 15,523ms（3.865×）与无采样中位 16,765ms 同量级；1080P 5m 采样轮 123,706ms（2.425×）处于无采样三轮 133–144s 区间下沿。
- 30 分钟轮次未开启采样；沿用同设备同日 Phase 10.5 历史采样参考：30m 720P 峰值 PSS 247–250MB / native 32–33MB / graphics 85–90MB / FD 217–219 / 线程 61。该历史数值不作为本轮实时测量值。
- `fence_live=-1` 表示诊断变体未启用/未采集 GL fence 计数（生产构建无诊断计数）；GL 同步对象补丁仍在依赖中且 Release mapping 仍含 `deleteSyncObject`。
- 电池耗电仍 **NOT MEASURED**（AC 供电、电量 100%）；温度 28–30°C、thermal 0。

### 4.3 输出质量与兼容性矩阵

- 产物校验（按短视频与长视频两类口径）：
  - **短视频**：本轮 3 个新导出（5s 合成、edit-list 尾部 4s 合成、25s 纯弹幕）经 ffprobe 解析并完整解码通过（`ffmpeg -nostdin -v error -xerror -i <file> -f null -`），无损坏/花屏/异常旋转；详见 [evidence/media/ffprobe-verification.txt](evidence/media/ffprobe-verification.txt)、[evidence/media/sha256sums.txt](evidence/media/sha256sums.txt)。
  - **30 分钟长视频（补证）**：复用本轮已生成的 `r01_720_30mr1-result.mp4` 与 `r01_1080_30mr1-result.mp4`（大小与 SHA-256 与性能 CSV 一致）。ffprobe：H.264 1280×720 / 1920×1080、30fps、54000 帧、视频轨 1799.999933s；AAC 44.1kHz 2ch、音频轨 1799.987710s；MP4 容器时长 1799.999933s。FFmpeg 完整解码 `-xerror` 均 exit=0（12s / 37s），无错误输出。音画同步与累计漂移使用 `long_30m.mp4` 夹具内置的 12 个标记（每 150s、末标记 1795s：3 帧全画面红闪 + 100ms Hann 窗正弦脉冲）直接测量：12/12 标记全部定位，视频红闪最大误差 0.067ms（0.002 帧），音频脉冲最大误差 0.043ms，音画最大偏差 0.078ms，1795s 内累计变化 <0.1ms（<0.01 帧），未发现随时间累积的漂移；详见 [evidence/media/long-video-verification.txt](evidence/media/long-video-verification.txt)。说明：该验证基于合成压力夹具与各分辨率单轮产物，只证明 720P/1080P 30 分钟连续合成路径的容器、完整解码与标记同步，不等同真实直播回放内容质量、弹幕逐帧同步或 iQOO 主设备性能；视频轨与音频轨时长并不相等（相差 12.223ms），未以轨道时长一致替代音画同步结论。
  - **未验证项**：1m/5m 性能矩阵轮次保留性能 CSV、输出帧数/时长与编码器日志，本轮未额外做完整解码复验（原报告“矩阵 1m/5m/30m 均完整解码”的表述已修正）；30 分钟纯弹幕基准产物在测试结束即删除、未留存，其 FFmpeg 完整解码与标记同步标记为 **NOT VERIFIED**，纳入后续主设备验收并保留产物。详见 [acceptance-matrix.md](acceptance-matrix.md) C10/C13/C14/C20。
- 兼容性矩阵（自动化 + 真机）：
  - 9:16 竖屏、16:9 横屏、旋转元数据、VFR、H.264/AAC、无音轨、MP3 音轨导入允许但合成拒绝：`VideoFormatCompatibilityTest` 2/2、`VideoRegionExportTest` 9/9、`VideoEngineTest` 5/5、`CompositionMediaRegressionTest` 2/2、`Phase105MediaSpecsDeviceTest` 1/1、`Ux05OffsetClipExportTest` 2/2、`CustomBackgroundExportTest` 2/2、`PureDanmuWithVideoTest` 1/1 等均通过。
  - 长视频 / 30 分钟合成 / 长源中段截取：本轮 30 分钟 720P/1080P 成片通过（§4.1）；非零起点/预滚与中段边界由 `ExportEngineParityTest#media3EngineHonoursNonZeroStartOffset`、`VideoRegionExportTest`、`ExportRangeTest` 等覆盖通过。
  - HDR：当前产品定义仅支持 SDR，源校验对 HDR/HLG 明确拒绝；无 HDR 夹具，真机 HDR 输入 NOT TESTED（按策略 N/A，不作为通过宣称）。
  - MediaStore 时长与 presentation duration 差异（G3/G4 回归）：**已修复 #124，并补齐兼容性**。`muke_real_4min.mp4`（展示时长 240.004s，媒体时长 241.604s）修复前界面显示 `00:04:01.604`；修复后新导入显示 `00:04:00.004`，滑块/区间上限同步；尝试输入 `00:04:01.600` 被校验拒绝；导出 236.000–240.004s 得 121 帧 4.033s + AAC 3.994s（完整解码 PASS），不再出现尾部 1.6s 补帧。兼容性处理：旧版素材记录缺少 `fingerprintDurationUs` 且可能保存 mdhd 时长，`VideoAssetStore.verify/lease` 在可读时按容器 mvhd 惰性纠正 `durationUs` 并回写，保留素材 ID、原指纹、`fingerprintDurationUs`、version、access 与草稿数据；旧草稿越界区间由 `videoRangeConflict` 提示并被 `ExportRange.resolve` 拒绝，不自动改写用户区间；非 MP4、截断容器头或缺少有效 mvhd 时保持原有回退。新增真机 6 项兼容性测试覆盖旧记录纠正与回写、旧草稿加载与边界拒绝、旧指纹重新关联、重复导入指纹稳定、新旧元数据往返、非 MP4/截断/无 mvhd/文件缺失回退、按来源复用与租约路径纠正，以及正常设备 `fingerprintDurationUs >= durationUs`（相等合法，含等值旧记录不被误改写）；结果见 `logs/instr-review-mp4.log`。
- 弹幕渲染回归：以仓库真实样例 `sample.lrc`（332 条）经 Debug 本地夹具入口导入并导出 1080P 纯弹幕 25s，抽帧确认中文/emoji/时间顺序正确；背景模式/自定义背景/模板/文字格式/offset/区间/草稿/模板快照由 `CommentRendererAuditTest`、`CustomBackgroundExportTest`、`Ux05OffsetClipExportTest`、`ExportArtifactVerifierTest`、`ProjectDraftStore*`、`CustomTemplateStore*` 与全量 JVM 覆盖。限制：未取得新的真实直播 LRC 样本；未做连续逐帧人工审阅全部样式组合。
- 性能修复原则：本分支未替换 Media3、未改变编码参数或质量；未发现重复解码/渲染、资源泄漏或进度长期不更新的新问题。重复导出资源有界（3 轮）与取消/失败释放由 `ExportCoordinatorEngineTest`、`ExportEngineParityTest` 通过。

## 5. 异常恢复及稳定性（NOH-AN00）

| 场景 | 结果 | 证据 / 说明 |
|---|---|---|
| 导出取消 | PASS | `ExportCoordinatorEngineTest#cancelsRunningExportAndLeavesNoResidue`、`#cancelReachesTerminalStateWithinBudget`、`ExportEngineParityTest#media3EngineCancelLeavesNoOutput` |
| 导出中杀进程/恢复 | PASS | 真实 `Process.killProcess`：phase1 `Process crashed.`；phase2 `OK (1 test)`，恢复为 Interrupted 且可继续导出（[kill-phase1.log](evidence/logs/kill-phase1.log)、[kill-phase2.log](evidence/logs/kill-phase2.log)） |
| 导出中前台/切后台/熄屏 | PASS WITH NOTES（前台 PASS；后台/熄屏受限） | 前台可见导出通过；`exportKeepsProgressingWhileScreenOff` 单独运行 `OK (1 test)`，耗时 195.861s（设备 suspend 拉长、需外部唤醒），无可见前台的批量运行被 HarmonyOS 冻结导致失败/挂起。已核对产品文案：导出页提示「生成期间屏幕将保持常亮。请留在此页，避免切到后台或锁屏。」（`RenderTaskScreen` 设置 `keepScreenOn`），AI 批量提示「后台运行受系统条件限制，重新打开后显示实际状态。」。用户影响与绕行已建 Issue [#129](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/129)：保持前台与屏幕常亮，异常后回前台等待恢复或重试；后台/熄屏导出不承诺全部可用，本次不重构 WakeLock/前台服务/调度架构 |
| 存储空间不足 | PASS WITH NOTES | JVM 失败分类/不发布逻辑覆盖；真实 ENOSPC 破坏性注入 NOT TESTED（设备剩余 167GB） |
| 内存压力/重复导出 | PASS | `#repeatedExportsKeepResourcesBounded` 通过；Phase10.5 10 轮历史复验无线性 FD/线程/PSS 泄漏 |
| 文件权限失效/源文件删除 | PASS WITH NOTES | 既有 JVM/等价覆盖与 `RelinkSheetTest`/权限恢复用例通过；未做真机撤销权限/中途删除注入 |
| 源文件损坏/产物验证失败 | PASS | `ExportArtifactVerifierTest` 9/9（短/长/错帧率/损坏容器/流损坏/超时/取消均 fail-closed，不发布坏产物） |
| 重复点击导出/失败重试/批量部分失败 | PASS | `#duplicateSubmitKeepsSingleTaskThenAcceptsNewTask`、`ExportCoordinatorGateTest` 11/11、`AiClipBatchExportDeviceTest` 4/4（部分失败仅重试失败片段） |
| App 冷启动/重启恢复 | PASS | 真机冷启动恢复最近项目与 0–5s 草稿区间；`ProjectDraftStoreRecoveryTest` 5/5、`AiClipRecoveryDeviceTest` 通过 |
| 网络超时/登录失效/账号切换 | PASS WITH NOTES | `AiWorkspaceScreenTest`、`Ai02CacheAndAccountDeviceTest`、`Ai02RecoveryDeviceTest` 覆盖超时/取消/过期/账号隔离；未触发真实网络故障 |
| 回放下载中断网/断点续传 | PASS WITH NOTES | 全量 JVM 覆盖下载状态机/续传；真机 `ReplayDownloadSmokeTest` 依赖真实外网回放（15 分钟超时）未跑完，不计为通过 |

## 6. AI 功能完整回归

- **#120 服务能力门禁**：`AiServiceSettingsScreenTest` 2/2（关闭重新推荐显示「上传、分析、高光可用（重新推荐未开放）」，全开放显示「上传、分析、高光与重新推荐可用」）；`AiCapabilityGateTest`、`AiServiceSettingsSummaryTest` 全量 JVM 通过；门禁收紧为 `canReanalyzeHighlights/canChooseReviewBudget` 同时要求 `canRequestHighlights`。
- **AI-01 上传/音频提取**：`MediaExtractorAudioExtractorTest`、`VideoAssetStoreTest` 等通过；上传授权/取消/失败恢复由 `Ai02*DeviceTest` 与 `AiWorkspaceScreenTest` 覆盖。未向正式环境上传真实用户音频。
- **AI-02 分析任务**：Mock/Fake 任务创建、进度、部分失败、重试、缓存/恢复、账号隔离、服务关闭状态由 `AiWorkspaceScreenTest` 26 项、`Ai02CacheAndAccountDeviceTest` 4 项、`Ai02RecoveryDeviceTest`、真机 Fake 流程手工走查覆盖通过。
- **AI-03 高光剪辑工作台**：`Ai03CloseoutDeviceTest`、`AiClipBatchExportDeviceTest` 4 场景、`Ai02PreviewDeviceTest` 7 项通过；覆盖正例夹具列表、审核/采纳/拒绝、起止时间编辑与非法区间、预览/Seek、D2 模板时间保护、弹幕偏移、独立快照、草稿冷启动、单段/批量导出、部分失败/取消/强杀恢复、音画同步、相册播放与剪映导入（复用 AI-CLOSEOUT 证据；本轮 AI 真机批次重新通过）。
- **真实付费/云端限制**：正式环境付费分析/高光/重新分析关闭、单任务授权 consumed、预算账本未重置；本轮 0 次真实 ASR/LLM。唯一真实任务返回 0 高光，**真实云端正例仍未验证**；不以夹具或 Mock 代替真实分析质量结论。
- **Backend 回归（未改 Backend 代码）**：`c3fc00c` 本地隔离 pytest 全量 **778 passed / 0 failed / 2 warnings**；定向 cleanup 11 passed（含 #121/#122 回归用例）；Backend CI run `50630699837` success。Issue #121/#122 已核验关闭。
- **AI-CLOSEOUT 归档**：已更新 [AI-CLOSEOUT-acceptance-report.md](../ai-int/AI-CLOSEOUT-acceptance-report.md) §12，归档 PR 合并/CI、Backend 版本与迁移 045、API/Worker 正常、预算/授权、OSS 审计、部署 `umask 077` 权限问题与修复、迟到 PUT 观察项；结论保持 **PASS WITH NOTES**。

## 7. 相册及剪映兼容性

| 产物 | ffprobe / 完整解码 | MediaStore 保存 | 系统/应用播放 | 剪映导入 |
|---|---|---|---|---|
| 视频合成 1080P 5s 横屏带音轨 (`export-composition-5s.mp4`) | H.264 1920×1080 30fps 150 帧 5.000s + AAC 44.1kHz 2ch 5.016s；PASS | PASS（`_display_name`/duration 5039ms/1920×1080/video/mp4） | PASS（应用内播放/结果页预览） | PASS（AI-CLOSEOUT 同日实测同路径；本轮剪映导入 4s 同规格尾部成片通过） |
| 视频合成 1080P edit-list 尾部 4.004s 带音轨 (`export-editlist-tail.mp4`) | H.264 1920×1080 30fps 121 帧 4.033s + AAC 3.994s；PASS | PASS（id 64, duration 4033ms） | PASS（作品详情播放页，截图 52） | PASS（剪映显示 1080P/00:04、画面缩略图与源尾部一致、原声可用，截图 53） |
| 纯弹幕 1080P 25s 无音轨 (`export-puredanmu-sample.mp4`) | H.264 1920×1080 30fps 750 帧 25.000s，无音轨；PASS | PASS（id 65, duration 25000ms） | PASS（剪映内播放至 00:14 显示样片弹幕） | PASS（剪映显示 1080P/00:25、无原声音轨条、播放画面含中文与 emoji，截图 50/51） |
| 竖屏 720P / 横屏 720P / AI 高光导出 | PASS（Phase 10.5 / AI-CLOSEOUT 同日真机产物） | PASS（历史证据） | PASS（历史证据） | PASS（AI-CLOSEOUT 4s 高光导出剪映实测；竖屏/720P 剪映未在 RELEASE-01 重复手工点击） |

- 严格区分：FFmpeg 完整解码通过（本轮 3 个新产物）、Android/应用内播放与 MediaStore 登记通过（本轮）、剪映实际导入与时间轴/预览通过（本轮纯弹幕与尾部合成；高光成片沿用同日 AI-CLOSEOUT 证据）。未执行剪映内二次导出；系统相册 App 的独立手工浏览沿用 AI-CLOSEOUT 证据，本轮通过 MediaStore 查询与作品页/剪映验证。
- 首次尝试分享纯弹幕时从“全部应用”误触旧草稿（显示 4s 旧测试片段），修正坐标后准确导入本次 25s 文件并验证时长/画面；不视为产品缺陷。

## 8. Release 构建、门禁与安全

- 最终分支源码执行：`./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --no-configuration-cache`
  → **BUILD SUCCESSFUL in 14m 49s**；JVM **850 passed / 0 failed / 0 errors / 0 skipped**；Lint **0 errors / 124 warnings / 1 hint**；`assembleRelease` 成功（未签名 APK SHA-256 `6924f5787bc5d3e8ae2d20241e43990a2065d75f383c4d0aff2739dda781b543`）。
- 审核修正（PR #127）本地门禁（2026-12-21 最终代码）：`./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --no-configuration-cache` → **BUILD SUCCESSFUL in 4m 3s**；JVM **850 passed / 0 failed / 0 errors / 0 skipped**（119 个测试类）；Lint **0 errors / 124 warnings / 1 hint**；Debug 与 AndroidTest APK 构建成功。定向真机（最终代码/APK）：`OutputSettingsTest` + `ImportScreenAccessibilityTest` 共 6 项通过；`Mp4PresentationDurationDeviceTest` 6 项通过；`VideoAssetStoreTest` + `VideoFormatCompatibilityTest` + `ReplayAssetReuseTest` 共 13 项通过。证据：[review-gate.log](evidence/logs/review-gate.log)、[instr-review-fix.log](evidence/logs/instr-review-fix.log)、[instr-review-mp4.log](evidence/logs/instr-review-mp4.log)。
- 基线构建（main 合并树）：`testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug` → BUILD SUCCESSFUL in 13m 5s；JVM 843 passed / 0 failed / 0 skipped；Lint 0 errors / 124 warnings / 1 hint。
- Release 配置审计（`app-release-unsigned.apk`，SHA-256 `6924f5787bc5d3e8ae2d20241e43990a2065d75f383c4d0aff2739dda781b543`）：
  - `applicationId=com.pockt48.lrc_to_cc_video`（未改）；`versionCode=1`、`versionName=1.0`；`minSdk=28`、`targetSdk=37`、`compileSdk=37`；ABI `arm64-v8a`、`armeabi-v7a`（各 11 个 `.so`）。
  - 权限：INTERNET、FOREGROUND_SERVICE、FOREGROUND_SERVICE_DATA_SYNC、FOREGROUND_SERVICE_MEDIA_PROCESSING、POST_NOTIFICATIONS、WRITE_EXTERNAL_STORAGE(maxSdk=28) 及依赖合并权限（ACCESS_NETWORK_STATE、WAKE_LOCK、DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION、READ_EXTERNAL_STORAGE maxSdk=28）；服务声明 `foregroundServiceType=dataSync|mediaProcessing` 与 `dataSync`，均 `exported=false`。
  - Manifest：`usesCleartextTraffic=false`、`allowBackup=false`、`networkSecurityConfig` 仅禁止明文（debug 覆盖仅存在于 `src/debug`）；backup/data_extraction 规则排除全部本机数据。
  - R8/优化启用（`optimization.enable=true`, `packageScope=androidx.**`），mapping 约 44MB；`GlUtil.deleteSyncObject` 补丁仍在 dex。
  - Debug 隔离：Release dex 中未发现 `DebugExportEngineReceiver`/`BootstrapRunner`/`B05PublishGate` 类；`AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED=false`（默认关闭）。观察：`FakeAiRepository` 等类仍被 R8 保留在 dex，但 `BuildConfig.AI_USE_FAKE=false` 使其不可达，未见 Debug 入口/横幅暴露。
  - **签名：`apksigner verify` → DOES NOT VERIFY（Missing META-INF/MANIFEST.MF），未签名 APK 无法安装；#116 BLOCKED**，未创建替代正式密钥、未修改签名配置。
- 安全与隐私：
  - 代码/资源扫描未发现硬编码 Token、API Key、OSS AccessKey、签名 URL、真实账号密码；`FakeAiRepository` 仅含测试占位账号 `demo/example`（Debug Fake 专用）；`AiCredentialFileStore` 使用 Android Keystore 加密存储且位于 noBackupFilesDir；OS 长期密钥不入客户端。
  - 本分支未新增敏感信息；未重写 Git 历史。历史 AI-CLOSEOUT 文档中已披露的测试占位值/账号标识/生产域名沿用原报告，不在本报告复述敏感内容。
  - Debug 网络安全配置仅 `src/debug`，Release 禁止明文；Debug 本地测试注入仅限 127.0.0.1/localhost 且 `BuildConfig.DEBUG` 门禁。

## 9. AI-CLOSEOUT 归档结论

已在 [AI-CLOSEOUT-acceptance-report.md](../ai-int/AI-CLOSEOUT-acceptance-report.md) §12 归档：Android PR #123 / Backend PR #7 合并与 CI、正式 Backend `c3fc00c`、数据库迁移 045、API/Worker 正常、预算 5 CNY / 已结算 0.069455 CNY / 单任务授权 consumed、付费功能保持关闭、OSS 审计 5 deleted/0 objects、正式部署 `umask 077` 导致 `.venv`/`bin` 权限异常（systemd 203/EXEC、HTTP 502）及以 `pocket48` 服务账号修复验证、迟到 PUT 复查非阻塞观察项。**最终结论保持 PASS WITH NOTES**，不得改写为真实 AI 高光质量全面通过。

## 10. 缺陷与遗留

完整清单见 [known-issues.md](known-issues.md)。本轮：
- 新发现 P0/P1：0；
- 新发现 P2：1（#124，已修复并真机回归）；
- 新发现 P3：2（#125、#126，已修复并经审核修正）；
- 新登记 P2 兼容性/体验限制：1（#129，HarmonyOS 熄屏/后台冻结导出；前台通过、后台/熄屏受限，已给绕行与后续建议）；
- 核验关闭既有 P2：2（#121、#122）；
- 未修既有：#111（P2，非阻塞）、#5（P2，多设备等证据缺口，部分收口）、#116（P0 正式签名 BLOCKED，外部条件）；#129 为兼容性/体验限制，纳入后续改进与主设备验收。

## 11. 未执行项目及原因

1. **正式签名 RC 构建/安装/升级/数据保留验收**：无正式 keystore（#116），未创建替代密钥；仅完成未签名 Release 静态构建审计。
2. **iQOO Neo 10 / OPPO PGFM10 / Pixel API36 模拟器矩阵**：设备未连接、模拟器未启动；主性能矩阵改在 NOH-AN00 辅助设备执行，并明确标注非主设备。
3. **真实付费 ASR/LLM 与云端高光正例**：正式环境付费关闭、授权 consumed、禁止付费调用；仅复用唯一真实任务结果与本地夹具闭环。
4. **真实 ENOSPC、相册写入拒绝/权限撤销直接注入、导出中删除源文件**：避免破坏性测试，仅 JVM/等价覆盖；未做真机注入。
5. **HDR 输入真机**：无 HDR 夹具且合成仅支持 SDR（产品策略明确拒绝）；NOT TESTED。
6. **真实外网回放下载冒烟 `ReplayDownloadSmokeTest`**：测试设计下载真实回放且超时 15 分钟，本轮主动中断；断点续传由全量 JVM 覆盖。
7. **连续逐帧人工审阅全部弹幕样式/模板组合**：以自动化 + 样片抽帧 + 代表截图替代。
8. **剪映内二次导出/大文件预览**：本轮仅验证导入、时间线、预览、时长为目标；未在剪映内再导出。
9. **正式服务器/OSS/数据库核验**：禁止修改正式环境且无只读凭据；沿用负责人基线归档，本轮未触碰。
10. **30 分钟纯弹幕产物完整解码/同步**：基准测试结束时删除 cache 产物，未留存输出；仅保留性能耗时/帧数/字节指标与日志，质量检查标记为 NOT VERIFIED，纳入后续 iQOO 主设备验收并留存产物。30 分钟合成产物已完成完整解码与夹具标记同步验证（见 §4.3 / C20），但属于合成压力夹具单轮结果，不等于真实直播回放或弹幕逐帧同步。
11. **HarmonyOS 后台/熄屏导出承诺**：当前为受限能力（#129）；不执行 WakeLock/前台服务/导出调度重构，前台导出通过、后台/熄屏导出受限已统一文档口径并给出用户绕行。

## 12. 发布门禁

| 门禁 | 状态 | 依据 |
|---|---|---|
| 无未解决 P0 产品缺陷 | PASS | 本轮 0；#116 为外部签名阻塞 |
| 无阻塞发布的 P1 | PASS | 本轮 0 |
| 核心用户流程（导入/编辑/预览/导出/历史/草稿） | PASS | 真机走查 + 自动化 |
| 核心视频导出与兼容性 | PASS | 合成/纯弹幕多规格 + 时长修复（含旧记录惰性纠正与越界拒绝）+ 短视频完整解码 + 30 分钟合成产物解码与夹具标记同步校验 |
| 异常恢复关键路径 | PASS WITH NOTES | 取消/强杀/重试/批量通过；ENOSPC/权限注入为等价覆盖；后台/熄屏导出受限（#129，前台通过） |
| AI 能力门禁与非付费回归 | PASS | #120 修复验证 + AI 非付费闭环；真实云端正例限制披露 |
| Release 构建与静态审计 | PASS WITH NOTES | 未签名 Release 可构建、配置/R8/隔离检查通过 |
| 正式签名与签名 RC 真机验证 | **BLOCKED** | #116（缺少正式 keystore） |
| 多设备兼容矩阵 | **BLOCKED** | 仅 NOH-AN00 可用；iQOO/OPPO/Pixel 不可用 |
| 安全与隐私检查 | PASS WITH NOTES | 无新增密钥/隐私泄露；历史 AI-CLOSEOUT 文档既有标识披露沿用 |
| 自动化/CI | PASS（本地门禁见 §8 与 `logs/review-gate.log`；PR #127 审核修正提交的 Android CI 结果见该 PR 最新 checks；审核前基线 run `50652017759` / `50649546152` / `50649525369` 均 success） | 见 §8 与 PR #127 checks |

## 13. 最终发布建议

**CONDITIONAL GO（可有条件进入内部测试，不可直接正式对外发布）**

剩余条件与责任：
1. **项目负责人提供正式签名 keystore 资料**（不入库、不在对话/报告披露）→ 构建签名 RC → `apksigner verify` → NOH-AN00 安装/升级数据保留与核心导出/相册/剪映复验，关闭 #116。**这是正式对外发布的硬条件。**
2. 设备可用后补跑 **iQOO Neo 10（主性能）、OPPO PGFM10、Pixel API36** 设备矩阵；同时留存 30 分钟纯弹幕产物补做 FFmpeg 完整解码与标记同步（当前 **NOT VERIFIED**）；如正式发布要求多设备通过，则在此之前仅允许内部测试。
3. 如未来要重新开放**正式付费 AI 分析/高光**：须另授权真实云端正例（多高光候选闭环）、确认正式开关/预算/单任务门禁与清理状态；当前非付费范围不受此限制。
4. 可选改进：旧素材记录已在 verify/lease 惰性纠正展示时长并保留草稿/指纹，无需大规模草稿迁移；#111 取消竞态修复、ENOSPC 真机注入纳入后续迭代；#129 的后台/熄屏导出保活策略单独评估；#5 补齐多设备/剪映大文件/30 分钟纯弹幕留存产物解码与同步等证据。

## 14. 证据索引

- [known-issues.md](known-issues.md) · [acceptance-matrix.md](acceptance-matrix.md)
- [evidence/device-info.txt](evidence/device-info.txt)
- [evidence/device-test-summary.txt](evidence/device-test-summary.txt)
- [evidence/screenshots/index.html](evidence/screenshots/index.html)（42 张真机截图）
- [evidence/performance/composition-performance-matrix.csv](evidence/performance/composition-performance-matrix.csv)、[puredanmu-performance-matrix.csv](evidence/performance/puredanmu-performance-matrix.csv)、[composition-run.log](evidence/performance/composition-run.log)
- [evidence/media/ffprobe-verification.txt](evidence/media/ffprobe-verification.txt)、[sha256sums.txt](evidence/media/sha256sums.txt)、[long-video-verification.txt](evidence/media/long-video-verification.txt) 及 3 个代表产物/2 张纯弹幕抽帧
- [evidence/logs/](evidence/logs/)：构建/单测/真机批次/强杀/剪映与会话原始日志
- 历史对照：[AI-CLOSEOUT-acceptance-report.md](../ai-int/AI-CLOSEOUT-acceptance-report.md)、[RELEASE-ACCEPTANCE-REPORT.md](../release/RELEASE-ACCEPTANCE-REPORT.md)、[PHASE10-5-MEDIA-RELEASE-ACCEPTANCE.md](../release/PHASE10-5-MEDIA-RELEASE-ACCEPTANCE.md)
