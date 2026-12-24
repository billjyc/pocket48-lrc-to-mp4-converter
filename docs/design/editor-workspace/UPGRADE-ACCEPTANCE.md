# UE-101 升级与有声媒体专项验收

2026-12-24 · [总记录](ACCEPTANCE.md) · [需求第 7 节](../../superpowers/specs/2026-12-24-editor-workspace-design.md#7-验收清单)

## 环境与范围

两台全新 Android 12 API 31、arm64-v8a、1080×2220、420 dpi 模拟器，分别做原地升级和旧版导出对照。ADB 未列出物理手机。未使用个人应用目录、账号、历史素材或真实 AI 服务。应用取自 Android 仓库的独立构建副本，测试数据由旧版真实存储实现写入。三个测试目录独立，未验证真实账号的全库关联、系统相册升级或入口自动恢复。

|对象|构建来源|包版本|
|---|---|---|
|升级前及独立对照|Android `b4947df`|100，1.0.100-ue101|
|升级后|同一基线叠加 UE-101 工作树|101，1.0.101-ue101|

仅临时构建副本的 Debug 后缀换为 `.ue101`。生产源码、签名配置和现有手机应用保持原状。两个版本均为 `com.pockt48.lrc_to_cc_video.ue101`，AI_USE_FAKE 为 true，AI_PRODUCTION_ENABLED 为 false。用 aapt 检查包名和版本，用 apksigner 比对两个主包与测试包的签名证书摘要。首次安装时间 19:03:45、UID 10146 升级前后均一致，更新时间变为 19:05:12。以上均为测试包信息。

## REG-01 同包同签升级

|执行阶段|实际结果|关键证据|
|---|---|---|
|100 写入 seed|3/3 通过|旧版分别保存项目与图片模板、AI 数据、视频及回放和导出记录|
|101 升级后 verify|3/3 通过|旧数据回读、另一个合成账号不可读、新增纯色模板|
|101 新进程 reopen|1/1 通过|旧图片模板和新纯色模板共存，原草稿、片段及独立背景仍可读|

- **项目与模板**　旧文件来源、两条弹幕、手动与推荐片段、选中状态、25 fps、预览位置、导出范围和项目背景 ID 保留。旧项目保留 6 行和 68px 行高，新模板默认 4 行和 34px。旧图试用副本与库图、项目图分离，丢弃试用后旧记录仍可读。旧模板的时间与声音字段验证的是兼容解码，应用时的字段白名单另有单测。
- **AI**　核对 V2 本地快照、任务与直播索引、已采纳高光、调整时间、审核版本、待同步请求和弹幕偏移。切换合成账号后快照、绑定及审核均不可读取。未验证生产 API 授权。
- **素材与历史**　核对视频 ID、指纹、时长、字节、回放来源、下载完成状态、按来源复用、最新普通导出与按 ID 查找的历史批量导出。素材使用随包的 sample_no_audio.mp4。

### 复验要求

1. 在一次性源码副本中，旧版加入新版的 `Ue101UpgradeContext.kt`、`ui/editor/EditorReleaseAcceptanceTest.kt`、`ui/ai/Ue101AiUpgradeFixture.kt`、`data/Ue101MediaUpgradeFixture.kt` 四个 androidTest 文件。两版都使用隔离包后缀。下方命令的 N 分别取 100、101。
2. 只在已确认空白的临时模拟器上安装 100 及其测试包。单独调用 AndroidJUnitRunner，传入 `-e ue101Phase seed`，用 `-e class` 指定上述三个测试类各自的 `#seed` 方法。必须有三个成功状态，忽略或假设未满足均不计通过。
3. 只在同一临时模拟器升级刚创建的测试应用和测试包，保留全部数据。用 verify 阶段调用三项 `#verify`，再独立启动一次 runner，以 reopen 阶段只运行 `EditorReleaseAcceptanceTest#reopen`。不指定阶段时跳过升级夹具。不要在个人设备执行此升级流程。

```sh
./gradlew --offline --max-workers=2 -PaiDebugProduction=false \
  -PmukeVersionCode="$N" -PmukeVersionName="1.0.$N-ue101" \
  :app:assembleDebug :app:assembleDebugAndroidTest
```

## FULL-01 与 UI-01/02

升级后，Ue101OrientationTest 两项、FullscreenPreviewZoomTest 三项、Ue101WorkspaceGeometryTest 五项共 10/10 通过。几何测试复核 320×568dp、360×640dp 及 800×480dp，字号组合沿用总记录。

新增用例接入 ExoVideoPlayer、RunVideoAsset、VideoSurfaceLayer 和 EditorOrientation，使用含 AAC 音轨的 drift_30s.mp4。在 2.5s 定位后读取 TextureView 的解码像素，开始播放并连续横竖往返两次。每次核对画面实际呈蓝色、播放时间前进及同一会话。Activity 退到 CREATED 后播放器暂停，回到 RESUMED 仍显示暂停帧，播放位置和编辑时间差不超过 100ms。测试宿主直接驱动方向状态。模拟器关闭音频输出，未验证实体扬声器、重音或可听延迟。

## CLIP-01 导出对照

两版均运行 Ue07ProjectExportDeviceTest 的合并、分别导出和非整帧累计三项，分别 3/3 通过。新版另重跑非整帧用例 1/1 通过。与升级和布局合计执行 24 次，包含同一方法重跑及版本对照，不和前轮 96 项相加。最后一次测试代码编译 `./gradlew --offline --max-workers=2 :app:compileDebugAndroidTestKotlin` 成功。

从各自专用测试包的 ue100-b-export-evidence 目录读取合成样片产物，用 [probe_markers.py](probe_markers.py) 和 ffmpeg、ffprobe 复核。[原始测量值](marker-measurements.json) 覆盖源片和两版各四份成片。以下时间按视频零点计，音频脉冲取首次越过阈值的 1ms 窗，已加音轨起始偏移。脉冲为工程已有同步信号。表中各项新旧版一致，未比较压缩文件字节或要求两版弹幕视觉完全相同。

|成片|视频时长与帧数|红闪起点 ms|音频脉冲起点 ms|
|---|---|---|---|
|手动与推荐四段合并|9.500s，285|1000、4000、9000|1034、4041、9037|
|单独手动片段|1.500s，45|500|523.807|
|单独推荐片段|1.500s，45|500|523.204|
|非整帧三段合并|3.033333s，91|1033.333、3000|1041，末尾未检出|

四份成片均为 H.264 1280×720、30fps、AAC，完整解码成功，视频展示时间戳递增，相邻差 33333 或 33334μs。正常四段合并的音频标记比红闪晚 34–41ms，超过一帧的 33.33ms。分别导出的两份样片差约 23–24ms。没有据此判定全部音画同步通过。

### 未关闭的边界问题

非整帧用例依次取源片 [2.010, 3.015)、[9.990, 11.000)、[19.010, 20.015) 秒。源片 20.000s 有红闪与脉冲，第三段仅应保留前 15ms 的声音，对应输出 [3.005, 3.020) 秒。末帧 3.000s 有红闪。ffprobe 报告音轨从 0 到 2.982290s，比视频短 51.043ms，早于预期脉冲位置结束。解码后也未检出该脉冲。新版两次、独立旧版一次均复现。

Android MediaExtractor 对同一文件报音轨 3.018594s，与视频差 14.739ms。现有仪器测试按 150ms 轨道时长容差判定，未断言尾部信号存在。两种工具的轨道时长口径不同。保留两组测量值，不能由容器测试通过推断最后 15ms 的声音完整。

本次未改导出引擎。基线与工作树的 Media3ExportEngine、源样片与上述导出用例一致。建议在独立测试手机上复测相同区间，并对照较长尾音、设备播放器及解码 PCM，区分音频裁切、编码延迟和容器时间轴的影响，再决定修复范围。未验证真实用户视频或可听影响。

```sh
python3 docs/design/editor-workspace/probe_markers.py app/src/androidTest/assets/video/drift_30s.mp4 "$EVIDENCE"/*.mp4
```

EVIDENCE 仅指本次四份导出样片所在目录。脚本输出测量值，未为未知素材设置通用通过阈值。

## 放行判断

隔离包升级及模拟器播放、布局专项通过。音轨尾部问题在基线已存在，真机体验、预览与成片全部交界帧对照、独立 HTTP 验证及远端 CI 仍未完成。未授权原设备覆盖安装、清除数据或卸载。没有真实 AI 调用或费用。
