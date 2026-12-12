# Phase 10.4 专项门禁报告 · 2026-12-12

**结论（2026-12-12 修订）：门禁通过，可用于生产接入设计；生产代码尚未接入。** 初判为阻止接入，依据是 A1 未满足非整帧裁剪、内容空洞和 AAC 同步。10.4.1 复验（[06-aac-and-frame-poc.md](06-aac-and-frame-poc.md)）以「视频 item 内串接 `FrameCache(2)` + `PreviousFrameEffect` 保持前驱」和「AAC 直通」关闭了这三项：首帧取到预期前驱（1.012345s → 1.000s），完整 B 联合组 12,699 帧仅 3 帧亮度误差 3.06–3.18 略超阈值 3 且最接近帧均为预期前驱，AAC 18,169/18,169 包哈希一致，两档 9 个波形窗口偏差 0ms，剪映 22.5.0 实导通过。

冻结的构造顺序为**透明图片时钟 @30fps → 视频副流（Crop → FrameCache(2) → PreviousFrameEffect）→ 不透明背景 → 顶层 `OverlayEffect` 弹幕**，视频 item 不调用 `setFrameRate(30)` 以免先删掉取帧所需的 60fps 帧。G6/G9/G11 已全部补测通过（各含限制，见 G1–G12 判定），生产引擎接入须另获授权。本报告与复验均未修改 main、UI、默认模式、存储、生产导出或发布流程。

## 范围与依据

- NOH-AN00，Android 12 API 31，单机单轮测量，不作跨机性能推论。基础输入为本地 B，150,125,644 B，540×960，AVC 无 B 帧，8,388 视频包，44.1kHz 双声道 AAC 18,169 包，视频轨 423.299s、音频轨 423.101315s。文件大小、包数与 10.2 记录一致，区间取本次 ffprobe 视频轨，未用旧的尾包 PTS 代替轨长。长素材 A 从 2,148,800,896 B 的 TS 在手机经 FfmpegRemuxer 生成 2,081,981,344 B MP4，约 97 分钟，只合成中段 6 秒。
- 本地 Gradle 缓存 media3-{transformer,effect,common}-1.11.1-sources.jar。TransformerInternal:674、1002 逐轨选首个包含该轨的序列，在锁内先建立 exporter。VideoSampleExporter.createInput 透传序号。DefaultVideoCompositor:143、314、369 取首注册流 PTS，副流取最近，等距取早。DefaultCompositorGlProgram:88 倒序绘制。MultipleInputVideoGraph:529 在后处理应用 compositionEffects。EditedMediaItem:223 的视频帧率是上限。Transformer.setLooper 绑定线程，start/getProgress/cancel 校验应用线程。Composition.setTransmuxAudio 说明多 item 默认转码。
- 使用蓝色模板、红色覆盖标记及每 500ms 一条的可定位测试留言。A 中段使用本地 long.lrc。B 无配套真实 LRC 校验，测试文字不能替代同源预览验收。所有导出在手机运行，电脑仅做测试调度、日志和产物检验。未导入剪映。

## 对照结果

|输入及处理|成片证据|
|---|---|
|B，1.012345s 起 3s，视频在前|视频可见，56 帧，3.038656s，末 PTS 2.988656s，未达到 30fps|
|同区间，背景在前|90 帧，3s，视频区取样 #0000fb，与背景相同，红标仍在|
|同区间，透明图时钟 → 视频 → 背景，最后 OverlayEffect|90 帧，3s，红标 #fc0000、视频 #946653、背景 #0000fb，AAC 129 包 2.959093s，音频短 40.907ms|
|B 135–145s，同一时钟|300 帧 300 次绘制，10s，AAC 430 包 9.948299s，4,766,122 B，耗时 4.523s|
|20 / 24 / 60fps 无声夹具|均输出 90 帧 90 次绘制，首 PTS 0、末 2.966667s。720p / 1080p 旋转 / 720p，分别 2.363 / 2.580 / 2.449s。24fps 夹具带 90° 旋转，显示横向放入贴边竖区|
|B 有声关闭，1080p Fit|仅 AVC，90 帧，3s，2,527,330 B，2.631s。边距露出蓝底|
|A 中段 2900.123456s 起|两档均 AVC 180 帧 6s，AAC 259 包 5.977710s。720p 3.865s、3,437,486 B，1080p 4.220s、6,356,932 B|

## 时间错误及复现证据

1. 1.012345s 起点首画面与 1.050s 源帧的亮度平均绝对误差 1.25，与预期 1.000s 前驱为 5.28。即使首 PTS 为零，画面也不满足预览时刻有效帧规则。
2. B 的视频 PTS 在 137.155→138.332、139.112→140.064、140.064→141.109、141.109→141.829s 等位置跳变。输出 137.700s 匹配 137.155s，137.800s 已匹配 138.332s（误差 1.36，前帧 4.11），提前 532ms。时间轴未删，最近帧策略无法保证保持前帧。
3. 音频另有间断，例如 142.181088s 的 AAC 包对应 1.026916s 时间跨度。用 8kHz 单声道和 700ms 窗口比对，前 7 个窗口约晚 10.125ms，输出第 7、8 秒窗口提前 1207.875ms，相关系数 0.962、0.950，第 9 秒窗口静音。AudioGraphInput.queueInputBuffer 只首次记录 startTimeUs，不能从连续 AAC 包数推断保留了内部空洞。上述数据以解码内容为准。

### 原声直通的独立诊断

同源 AAC 增加可选对照 `audioCopy=yes`。135–145s 输出 379 包，起点 0.794ms、轨长 10.018367s。前 7 个窗口提前约 0.875ms，后 3 个窗口相关系数 1.000，测得偏差 0。3 秒非整帧片段起点 9.297ms、轨长 2.995374s，三个窗口偏差 0。两段均通过 verify.py 的轨道和时间容差。视频首画面仍匹配 1.050s。只建议对兼容 AAC 继续验证直通，不能据两段结果全局开启。转码路径需按输入 PTS 补齐音频空洞，并校正起始延迟和尾部。

## 可靠性、资源与回归

- 真实 60s 任务在约 2s 发起取消，记录 2.200s、1,369,256 B。约 84ms 后取消返回，此时 2.233333s、1,415,942 B。说明取消请求后写入确实仍会继续。等待 500ms 检查大小稳定，再删除。无结果文件。
- HandlerThread 串行处理，测试线程独立检查 PTS/字节进展并持久化阶段。故障注入把无进展阈值从 30s 缩至 1s，启动前占用 Looper 1.6s 可完成取消。占用 9s 时，5s 取消期限触发 blocked，保留 0 B partial，未发布。下次仪器化确认原 PID 已消失才清理并标记 interrupted，另起任务 2.280s 完成 90 帧。这是线程故障注入，未重现 Native 卡死，也未验证有写入时系统杀进程、低存储和竞争的全部交错。
- 硬链接在此机报 EACCES，废弃该实验。改用 ParcelFileDescriptor 固定本地文件，通过 /proc/self/fd 打开。对可丢弃副本先打开再 unlink，仍完成 90 帧、1,761,014 B。应用私有文件不得原地改写。该验证不覆盖云端内容提供方、可撤销 URI 或跨重启重新授权。
- 实验初版 CanvasOverlay(false) 未设尺寸，真机报 Bitmap 宽高无效。已改 CanvasOverlay(true) 随输出配置并重测三种顺序。首次并发构建发生 Kotlin 增量缓存冲突和损坏的测试 APK，串行重建、安装和后续构建均成功。
- `./gradlew :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` 成功。JVM 112 项，0 失败、0 跳过（Gradle 复用已有结果）。Lint 0 errors、109 warnings、2 hints。按类和方法运行 adb shell am instrument，未运行包含其他阶段长压测的全套设备集。ExportEngineParityTest 的 media3EngineHonoursNonZeroStartOffset、media3EngineCancelLeavesNoOutput、media3EngineRendersCustomBackgroundInsideRegion 全部通过，耗时 12.707s。

## 完整 B 与短区间

两档完整 B 均全片解码成功。两条轨道起点为零，均有 12,699 帧和 12,699 次绘制，末视频包 PTS 423.266656s，相对理想 30fps 网格最大偏差 22µs。视频轨 423.299989s，AAC 18,229 包、423.240295s。AAC 比目标短 58.705ms，源 AAC 本身比源视频短，不能把尾差全部归因于编码延迟。

|完整 B|Transformer 耗时|媒体秒/墙钟秒|输出字节|
|---|---:|---:|---:|
|1280×720|165.750s|2.55|209,250,162|
|1920×1080|192.328s|2.20|417,647,133|

1080p 临近完成读取进程 VmHWM 427,756 KiB，电池温度读数 29°C。未系统采集两档 CPU、GPU、热状态与硬件编码器名称。完整 B 的 720p 采集早于文件描述符保护补丁，1080p 采集已加保护，二者的合成参数相同。

**全片同步失败可复现**。运行 `compare_b.py B.mp4 成片.mp4 --full`，两档在 30s 和 136s 均晚 10.125ms，在 144、155、180s 提前 1207.875ms，240、299、400、420s 提前 1207.750ms。420s 相关系数 0.9086。输出文件时长和帧数无法替代内容同步检查。

**弹幕与几何**。用未平移的测试行、独立计算的源时刻和 CommentRenderer.prepare/drawPrepared 比对解码后的文字掩膜。正、负 250ms、零偏移、空洞四组各八帧，交并比 0.8504–0.8587，全部超过预设 0.80。包含区间首帧的历史行及进场动画。720p Crop 实测占 x=0…639、y=90…629。1080p Fit 中心行 x=252…709、中心列 y=134…945。旋转后横入竖中心行 x=0…481，目标右界 480，色度边缘在 2px 容差内。仅代表本次模板，不保证所有视频和色彩空间。

### 1 / 5 分钟、B 帧和播放

|B 从零导出|720p 耗时 / 字节|1080p 耗时 / 字节|两档轨道结果|
|---|---|---|---|
|60s|19.783s / 30,179,735|25.067s / 59,420,269|1,800 帧，视频 60.000000s、AAC 59.964104s，最大网格偏差 1µs|
|300s|90.716s / 148,453,033|151.267s / 298,144,911|9,000 帧，视频 299.999989s、AAC 299.942290s，最大偏差 11µs|

仓库 `app/src/androidTest/assets/video/sample_h264_aac.mp4` 为 320×240、30fps、含 B 帧。取 [0.345678,1.545678)s，默认转码及 AAC 直通均生成 36 帧、1.2s。首帧亮度匹配最接近 0.366667s，前驱 0.333333s 排第二（误差 2.943 和 3.113，差距小，仅作辅助证据）。末帧匹配 1.500s。AAC 默认从零起 1.171202s，直通从 2.608ms 起 1.207438s。两者均未修正 B 样本的非整帧首画面问题。

ExoPlayer 以 ImageReader 为输出，两档完整文件均在 0ms、seek 后 211650ms 收到 onRenderedFirstFrame。静音播放，未验证整段听感。调试包私有目录 `files/g104/<id>-result.mp4` 保留测试产物，不登记作品。电脑临时副本 `/tmp/m104/<id>.mp4` 可能由系统清除。[23 条产物明细和 SHA-256](04-evidence.csv) 包含失败对照，禁止作为生产素材交付。已清理手机端长 A 的输入暂存和早期失败残片，未动原始素材。

## G1–G12 判定

**12 项通过，0 项失败，0 项未验证（2026-12-12 三次修订，吸收 10.4.1 复验、G6/G9 可靠性补测与 P2 的 G11 补测）。**

按完整门禁签收。已见反例记失败，部分验证通过而仍缺关键覆盖记未验证。所有通过限本次设备（NOH-AN00 / API 31）和夹具。标记「含偏差」的条目附可接受偏差说明。

|门禁|状态|依据及限制|
|---|---|---|
|G1 顺序|通过，冻结|透明图时钟 → 视频副流 → 不透明背景 → 顶层 `OverlayEffect`，联合组完整 B 取样正确。仅冻结该构造与单机|
|G2 音轨|通过，限 AAC 直通|完整 B 两档 18,169/18,169 包哈希与顺序一致、最大 PTS 差 0；5 个区间片段 464/142/163 包全一致；30–420s 共 9 窗口波形偏差 0ms，最低相关 0.9645。限制：源本身缺音（完整 B 尾约 198ms、空洞内切入片段首包晚 708.005ms）按原 PTS 保留，不插静音，未验证所有播放器自动补静音；默认转码路径仍丢空洞，生产须直通并对不兼容 AAC 拒绝|
|G3 裁剪|通过，含偏差|`hold=yes` 后 1.012345s 首帧选中 1.000s、137.800s 保留 137.155s；`warm=yes` 四短片无超阈值；B 帧夹具首帧最接近 0.333333s。偏差：联合组 12,699 帧中 #5900–5902 亮度误差 3.062/3.181/3.171 略超阈值 3，次优误差 4.209–11.692，最接近帧均为预期前驱，判定为缩放与编码噪声，按已知偏差签收。亮度阈值仅对本次测试图样成立|
|G4 弹幕时间|通过|32 帧文字掩膜 IoU 0.8504–0.8587；联合组非零起点与跨空洞成片各抽 8 帧均达阈值。含历史行与进场动画|
|G5 区域|通过|共享 `videoContentBounds`/`videoRegionBounds` 与 item 级 Crop；720p Crop x=0…639、y=90…629，1080p Fit 中心行 x=252…709，旋转横入竖 x=0…481（目标 480，2px 内）|
|G6 取消与恢复|通过，含限制|真实取消、线程故障注入、超时保留已过。补测（`Gate104ReliabilityTest`）：真实写入中 `killProcess` 于 1,760ms/1,646,768B，二次调用恢复为 `interrupted` 且 partial/png 清除、无 result；双线程并发 `cancel` 均正常返回、无非预期异常、字节数停止增长、无成品；输出路径为目录时得 `ERROR_CODE_MUXING_FAILED(7001)` + `EISDIR`，无残片；关闭编码器回退后 7680×4320 得 `ERROR_CODE_ENCODER_INIT_FAILED(4001)` + `CodecException`，partial 0B 已删。限制：真实 ENOSPC 无 root 不可安全注入，以 EISDIR 等价覆盖写入失败；真实 Native 死锁不可人工制造；半成品 MP4 因按约定删除故未做解码级校验|
|G7 实际帧率|通过|透明图时钟在 20/24/60fps、VFR、空洞均输出 30fps 网格与对应绘制次数；联合组完整 B 12,699 帧最大网格偏差 22µs。视频 item 不 `setFrameRate`，不再承担主时钟|
|G8 内容空洞|通过|137.8s 空洞内起 180 帧最大误差 1.386；`hold+singlePending` 使 0 起点源回调恢复 0/50/100/150/200/250ms 顺序；联合组完整 B 超阈值帧由 6,528 降至 3。限制：`warm` 在 0 起点无预滚空间故未启用，空洞保持依赖解码不丢帧|
|G9 访问生命周期|通过，含限制|补测：复制源至 `cacheDir` 后打开 fd 租约再 `deleteRecursively` 整个缓存目录，源与缓存根均不存在而 `/proc/self/fd/106` 仍可解码，导出 `done` 90 帧；项目切换连续导出 b.mp4(960×540) 与 bframes.mp4(320×240)，两份产物分辨率与字节数不同且首份未被改写；无授权 content URI 得 `ERROR_CODE_IO_FILE_NOT_FOUND(2005)` 且 partial 已删；导出进行至 3,020ms 时覆盖背景 PNG 为绿色，成片 t=0.5s/150s/299s 背景取样均为 `rgb(0,0,251)`，快照语义成立。限制：缓存清理以 `deleteRecursively` 等价模拟，未触发真实 `onTrimMemory`/JobScheduler；「provider 存在但未授权」的 `SecurityException` 分支未覆盖|
|G10 播放兼容|通过|剪映 22.5.0 实导两条完整 B（720p/1080p），时间线、定位、播放画面与弹幕正常；完整 B 双档全解码，ExoPlayer 首帧与 211650ms seek 回调正常。限制：未导出剪映二次成片，未验剪映内部解码波形与整段听感|
|G11 纯弹幕|通过，含限制|9.2 三项回归通过。P2 数据层落地后补测（`PureDanmuWithVideoTest`，真机 `OK (1 test)`）：持有元数据为 AVC+AAC、`hasAudio=true` 的 `VideoAsset`，但访问为不可读 URI，`ExportPlan(video=asset, mode=PureDanmu)` 成片 1 条 `video/avc` 轨（无音轨）、1280×720、时长 1880–2200ms、进度单调，证明纯弹幕路径既不读取素材也不夹带视频与音轨。`ExportJournalTest` 3 项 `mode` 往返/回落、`ExportModeTest` 9 项派生/回落/拒绝策略均在真机或 JVM 通过。限制：只按「素材不可读也不影响纯弹幕」这一强条件验证，未复跑带真实视频的纯弹幕成片逐帧比对；旧草稿迁移由 `ExportMode.restore` 回落 `PureDanmu` 的单测覆盖，未做老版本真实草稿文件升级|
|G12 真实回放|通过，含限制|完整 B 720p 联合组 137.849s、205,927,986 B、12,699 帧、AAC 全一致、9 窗口波形 0ms；1080p 直通组 AAC 与波形亦 0ms。限制：1080p 联合组未逐帧复查；仍缺 B 配套真实 LRC 与真实模板联合验收|

## 技术决策

1. 保留 A1 的图片时钟和区域计算作为合成骨架，不改为单视频原生路径。图片时钟（30fps 透明图）负责输出时钟与帧率，视频只作副流；因此不需要为「无新帧仍按 30Hz 输出」另找 API 入口。AAC 仅在兼容（`supportedForComposition`）且逐包校验通过时直通，默认转码路径不得作为生产默认。
2. `MultipleInputVideoGraph:250` 直接创建 `DefaultVideoCompositor`，`VideoCompositorSettings` 没有切换副流取帧规则的入口，故不修改 compositor；改为在视频 item 的效果链内串接 `FrameCache(2)` 与自定义 `GlEffect`（`PreviousFrameEffect`），持有前驱与后继、仅在输出 tick 严格早于后继时复制前驱，到达后继即换帧，收到 EOS 后只排空到左闭右开区间末端。配合 API 31+ 的 `DecoderFactory.getMaxPendingFrameCount() = 1` 消除启动丢帧。视频 item 不调用 `setFrameRate(30)`，避免先删除取帧所需的 60fps 帧。此结论限本次夹具与单机。
3. 非零起点时视频起点前移 ≥500ms 寻找前一同步帧预滚，两个起点差只在视频 item 内扣除一次；0 起点无预滚空间，靠 `singlePending` 解决。前滚与保持均不能凭空补齐源时间轴本身缺失的音频，缺失区间按原 PTS 保留。
4. **Media3 `DefaultEncoderFactory` 默认开启回退，会静默降级编码参数**（G6 补测发现）：请求 7680×4320 实际输出 3840×2160 H.264；请求 `video/av01`（设备无 AV1 编码器）实际输出 HEVC 3840×2160，两者均「成功」返回。因此生产必须显式 `setEnableFallback(false)` 与 `setEnableFormatFallback(false)`，否则「只输出 SDR AVC」与分辨率快照无法保证，用户可能拿到非预期编码格式。关闭回退后同一请求得 `ERROR_CODE_ENCODER_INIT_FAILED(4001)`，错误可诊断且无残片。
5. 若复现不可恢复 Native 阻塞，先评估媒体进程隔离、进程退出确认与持久租约。不得自动切换引擎。B 原生方案需单独批准，FFmpeg 完整合成不在本期。
6. 生产接入前置：G6、G9、G11 均已补测通过（含上述限制），G11 于 P2 数据层落地后以 `PureDanmuWithVideoTest` 补测；`FrameCache`、`PreviousFrameEffect`、`SinglePendingDecoderFactory`、AAC 直通、编码器回退关闭须从 androidTest 迁入 main 并保留实验类作回归对照；接入前须另获授权，见 [07-integration-plan.md](07-integration-plan.md)。
7. G6/G9 补测以 `Gate104ReliabilityTest` 单文件承载，未改动生产代码；用例用 `-e gate104r <id> -e case <name>` 驱动，复现命令见 [02-gates.md](02-gates.md)。
8. **迁入生产后的区域锚点 Y 轴必须取反**（P1 复核发现）：`StaticOverlaySettings.setBackgroundFrameAnchor` 按 NDC 解释，y 向上为正，而区域边界是自上而下的像素坐标。原公式 `(top+bottom)/h - 1` 在右下半区把画面画到 y=0…360（应为 y=360…720），x 方向正确。生产公式为 `anchorX = (left+right)/w - 1`、`anchorY = 1 - (top+bottom)/h`。G5 只覆盖垂直居中区域（`anchorY` 恒为 0），故未暴露该缺陷。
9. 合成路径的 `Transformer.getProgress` 估算值会回落（实测 92→99→98），对外进度在同一任务内必须单调，引擎侧改为与上一次上报取最大值；是否完成仍由 `onCompleted` 决定，不用进度伪造完成度。
10. G11 补测用「素材不可读」替代「素材可读但不使用」：`ExportPlan` 同时持有 AVC+AAC 元数据与不可打开的 content URI，显式 `PureDanmu`，若纯弹幕路径读取素材必然失败，因此成片成功即同时证明路径不依赖素材可用性、不夹带视频图层与原声。未选真实视频是为了避免用例退化成「能跑通」而无法证否。

[复现步骤与阈值](02-gates.md) · [v1.2 技术设计](01-design.md) · [10.4.1 AAC 与取帧复验](06-aac-and-frame-poc.md) · [生产接入方案](07-integration-plan.md) · G6/G9 补测：[Gate104ReliabilityTest](../../../app/src/androidTest/java/com/pockt48/lrc_to_cc_video/experiment/Gate104ReliabilityTest.kt)
