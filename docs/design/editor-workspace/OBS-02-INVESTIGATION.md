# OBS-02 · 编码器输入窗口尺寸异常

2026-12-25 · [Issue #186](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/186) · 基线 [main 5ff37c3](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/commit/5ff37c38d30fbadf806064c5b647db1f39ffedcc) · [此前主线对照](OBS-02.md)

**保留 P1，建议先做首帧前检查。** Android 9 默认 arm64 模拟器上的编码器报告期望尺寸，实际输入窗口却为 1×1。独立的 Android MediaCodec 样例也能触发媒体服务退出。显式改尺寸可能生成全黑成片，不能上线。旧系统真机受影响比例未知。本轮仅做调查和隔离实验，生产代码没有变更。

## 哪些环境有异常

[逐项读数](evidence/obs-02/egl.tsv)覆盖 1280×480、1280×720、1920×1080，均请求 H.264、30 fps、4 Mbps。通过 `MediaCodec.createEncoderByType` 自然选码，仅创建输入窗口、启动编码器和查询 EGL，不绘制、不交换缓冲、不提交帧。每个环境三种规格的输出格式均符合请求，检查前后媒体服务进程保持不变。

|环境，均为 arm64|实际编码器|三次 EGL 读数|实测边界|
|---|---|---|---|
|API 28 default r01|c2.android.avc.encoder|均为 1×1|最小样例复现同一断言。历史主线和验收版各 5 项失败|
|API 28 Google APIs r02|c2.android.avc.encoder|均为 1×1|同样出现 0×0 错误。未提交未修正的异常窗口|
|API 29 Google APIs r13|c2.android.avc.encoder|均为 1×1|同样出现 0×0 错误。未验证导出失败形式|
|API 30 Google APIs r16|c2.android.avc.encoder|全部匹配|见下文的导出对照|
|API 31 华为 NOH-AN00 真机|OMX.hisi.video.encoder.avc|全部匹配|本轮仅测输入窗口。此前[真机回归](MERGE-REVIEW.md)另计|
|API 35 Google APIs r09|c2.android.avc.encoder|全部匹配|本轮两种输入均还原色块。此前应用 7 项通过|

API 28 Google APIs 的 SDK 归档为 `arm64-v8a-28_r02.zip`，内部 source.properties 写 r01。两款 API 28 镜像的产品名分别是 sdk_phone_arm64、sdk_gphone_arm64，构建号同为 PSR1.210301.009.B6，不能当作两个独立系统版本。API 29 和 30 的差异只界定了这些镜像的表现。不能据此宣布 Android 11 是所有设备的修复分界。旧系统真机、其他 ABI、厂商补丁及编码器组合未覆盖。

## 从 1280×720 到 1×1

1. 在 API 28 default 上，独立探针用合成纯色和 Surface 输入，未使用幕刻、Media3、音轨或合并逻辑。编码器配置正确，系统报告 `Unable to set BQ default buffer size to 0x0: -22`，首个 Canvas 为 1×1。提交后没有编码帧，arm64 的 `media.codec` 在 RGB 转 YUV 时触发 `Codec2BufferUtils.cpp:214` 宽度断言并收到 SIGABRT。另一次无帧探针独立测得 1×1。公开的[系统录屏案例](https://stackoverflow.com/questions/72444537/mac-m1-android-emulator-screen-record-using-adb-error)有相同错误和调用栈。
2. Android 9 参考实现中，[GraphicBufferSource](https://android.googlesource.com/platform/frameworks/av/+/android-9.0.0_r11/media/libstagefright/bqhelper/GraphicBufferSource.cpp#1099) 设置尺寸失败即返回，后续 usage 和数据空间设置也被跳过。[CCodec](https://android.googlesource.com/platform/hardware/google/av/+/android-9.0.0_r11/media/sfplugin/CCodec.cpp#191) 未处理该次配置的返回值。[BufferQueueConsumer](https://android.googlesource.com/platform/frameworks/native/+/android-9.0.0_r11/libs/gui/BufferQueueConsumer.cpp#559) 拒绝零尺寸，保留 [1×1 默认值](https://android.googlesource.com/platform/frameworks/native/+/android-9.0.0_r11/libs/gui/BufferQueueCore.cpp#77)。
3. [C2SoftAvcEnc](https://android.googlesource.com/platform/hardware/google/av/+/android-9.0.0_r11/media/codecs/avc/C2SoftAvcEnc.cpp#1149) 先查目标规格，随后把输入视图交给[颜色转换函数](https://android.googlesource.com/platform/hardware/google/av/+/android-9.0.0_r11/media/sfplugin/utils/Codec2BufferUtils.cpp#214)。后者要求输入视图宽高为偶数。1×1 能解释为何三种偶数目标都会遇到问题。未在系统进程内直接读取崩溃那一帧的 src.width()。

### 0×0 的上游解释

最符合证据的是 64 位 OMX 服务与 C2 端读取同一结构时字段位置不同。用 NDK 28.2.13676358 的 aarch64-linux-android28-clang 对 [Android 9 r11 的 OMX 头文件](https://android.googlesource.com/platform/frameworks/native/+/android-9.0.0_r11/headers/media_plugin/media/openmax/OMX_Types.h#215) 编译两次，以 sizeof 和 offsetof 测量 OMX_PARAM_PORTDEFINITIONTYPE 及 format.video 内的宽高字段。

|arm64 编译条件|结构字节数|宽度偏移|高度偏移|
|---|---:|---:|---:|
|定义 OMX_ANDROID_COMPILE_AS_32BIT_ON_64BIT_PLATFORMS|96|48|52|
|原生布局|112|56|60|

[C2OMXNode](https://android.googlesource.com/platform/hardware/google/av/+/android-9.0.0_r11/media/sfplugin/C2OMXNode.cpp#17) 定义该宏并写入宽高。[服务端](https://android.googlesource.com/platform/frameworks/av/+/android-9.0.0_r11/media/libstagefright/omx/1.0/WGraphicBufferSource.cpp#164) 初始化结构，按字节传参再读取尺寸。若两端采用表中不同布局，服务读到的是尚未写入的零值。[上游变更 9917d4a](https://android.googlesource.com/platform/frameworks/av/+/9917d4ab1b26c8770f3d0474849b43a26c0a1535%5E%21/) 在服务侧也加了该兼容宏。此次未核实镜像编译选项、IPC 载荷或创建窗口瞬间的输出格式。上述机制是高可信推断，未证实为唯一成因。部分[后续实现](https://android.googlesource.com/platform/hardware/google/av/+/6317fad7616b41af78f13940bf5561379530490f%5E%21/)会先拒绝过小输入，尺寸错误也可能表现为普通失败。

## 兼容方案的实验结果

[逐文件解码统计](evidence/obs-02/decoded.tsv)记录原始视频轨时长和帧数。用 FFmpeg 逐帧缩到 1×1 统计整帧平均颜色，三个通道均小于 5 计为近黑。合成色块每 10 帧切换红、绿、蓝。Canvas 用系统时钟送帧，只对颜色和帧数作结论。

|方案|证据|决策|
|---|---|---|
|切换 Legacy、降至 1280×480、改持久输入 Surface|此前 Legacy 同栈失败。持久输入仍报 0×0，原生窗口 1×1|无可靠回退|
|向编码器直接写 YUV420Flexible|API 28 default 的 Image 和 ByteBuffer 两种写法、Google APIs 的 Image 都编码 30 帧，但解码全部近黑。API 35 优化后的 Image 探针复核三色正确|两种实测写法均不可用。不能据此排除其他转换实现|
|[NDK 显式设置窗口尺寸](https://developer.android.com/ndk/reference/group/a-native-window#anativewindow_setbuffersgeometry)|两款 API 28 镜像上调用返回 0，立即查询仍为 1×1，实际 lockCanvas 得到 1280×720，解码三色正确|Canvas 样例不能证明 EGL 路径可用|
|同一 NDK 方案接入项目临时副本|API 28 default 的纯弹幕容器校验通过，90 帧、3 秒，绿幕像素断言失败，FFmpeg 复核全片近黑。单段合成时媒体服务在同一转换函数发生 SIGSEGV，视频仅 16 帧|已停止试验。不发布该改动，不将残片计入成功。未继续验证此方案的 Legacy、合并或真机|
|首帧前查询 EGL 窗口|本轮 18 组查询，9 组异常、9 组匹配，无需送帧|适合作为提前拒绝异常输入的依据。不能靠它保证颜色、音轨或成片正确|

**关键风险是静默黑片。** 只改缓冲区宽高没有恢复初始化失败后跳过的其他设置。临时副本有 gralloc 使用标志不匹配日志，尚未单独证明它就是黑片或第二次系统退出的原因。两次退出的信号不同，不能合并统计。API 35 的首版逐像素写入 YUV 探针超时，改为按行写入后重测通过。未更改项目测试断言。

### API 30 正常路径对照

核对[验收 APK 散列](evidence/merge-regression/builds.tsv)后，在新建的 API 30 模拟器安装此前的离线隔离包 `.ue101accept`。验收提交 7526f99 的 app 目录与 5ff37c3 相同。按 [7 个方法](evidence/obs-02/avd30.tsv)逐项执行，均通过，日志选中 c2.android.avc.encoder。包括纯弹幕、单段合成、非整帧合并、1080p 原片及 720p 纯弹幕、Legacy、长尾与提前截止。

宿主机复核 UX05 的两份 H.264 视频，均 1280×720、30 fps、3 秒、90 帧。1.5 秒时，在左上角视频图层中心取 16×16 区域，纯弹幕 RGB 为 0/254/0，合成为 0/0/250。外部测试目录拒绝 ADB 读取，06–08 的尾音依据设备内正常解码与忽略编辑列表两种断言。未在宿主机复算这三项。

## 产品影响与实施顺序

- **可能受影响的入口**　[导出分流](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportCoordinator.kt#L605)将合成和合并交给 Media3，原片区间也可走视频重编码。纯弹幕、视频合成及非整帧合并已有失败证据。分开导出、AI 片段等共用该路径的风险来自代码审查，未调用真实 AI。预览、回放转封装和仅提取 AAC 不直接创建此 AVC 编码器。共享媒体进程退出对并行播放的影响未测。
- **先阻止异常帧进入编码器**　在 API 28/29、实际选择该 C2 编码器的 Surface 导出上优先试点。以实际窗口尺寸为判据，保留正常的同名编码器。Legacy 可在 [EncoderSurface 创建窗口后](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/EncoderSurface.kt#L136)查询。Media3 可在[编码器工厂](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/EncoderCaptureFactory.kt#L54)调用委托前对指定候选做同名、同规格的串行预检，完全释放预检资源后再创建正式编码器并核对名称，避免并发占用或争用正式 Surface。方案仍需验证时延、取消、资源释放、实际选码一致性和两次创建读数差异。查询异常需单独归类，不等于证实 1×1。
- **有独立候选才回退**　只允许完整匹配尺寸、帧率、Surface 和 AVC 的候选。API 29 以上按 [canonicalName](https://developer.android.com/reference/android/media/MediaCodecInfo#getCanonicalName()) 排除别名。保持显式指定编码器的限制，不在模板或预览能力查询里全局删除候选。回退尚未实测，API 28 的两款镜像只枚举到一个 AVC 编码器。
- **无可用候选时明确失败**　建议提示“设备的视频编码窗口尺寸异常，无法按当前规格导出。请更新系统或更换设备。”为这种失败单独分类，在项目和 AI 批次中停止重复提交同一故障组合，继续保留其他普通失败的现有处理。保留已发布项，清理当前临时文件，不自动降低规格，不发布黑片。此方案只防止错误扩大，无法恢复单编码器设备的导出能力。
- **验收再决定是否扩大适用范围**　补测 Android 9、10 真机，先自然选码及无帧检查。遇到 1×1 即停止，禁止在用户设备强制选用故障编码器。正常设备再验收纯弹幕、单段、合并、取消、失败后清理、已发布项保护和多候选实测。需检查画面内容、音轨和尾音，不能只检查 MP4 容器。

## 如何复核

[无帧探针源码](evidence/obs-02/probe/Probe.java)与[构建脚本](evidence/obs-02/probe/build.sh)独立于应用，未加入 Android 构建或 CI。JDK 17、SDK Platform 35、Build Tools 35.0.0、OpenSSL，在仓库根运行 `bash docs/design/editor-workspace/evidence/obs-02/probe/build.sh`。设置 JAVA_HOME 和 ANDROID_HOME。脚本只构建临时签名 APK，无应用权限，不自动安装。与本轮实测包的 classes.dex SHA-256 均为 `5e625ed81e112b4749a5f58ff656587d5f6f7f56eea3e5bf1075c799128489ca`。

使用授权的空白 AVD，核对设备、包名、签名和自指向的 instrumentation。只在 `pm list packages -u com.pockt48.lrc_to_cc_video.obs186guard` 无返回时，以 `adb -s "$SERIAL" install -R -t "$APK"` 拒绝覆盖。运行 `adb -s "$SERIAL" shell am instrument -w com.pockt48.lrc_to_cc_video.obs186guard/.Probe`，比较 output 和 EGL。返回码 -1 仅表示查询完成。代码没有向编码器送帧的入口。

项目临时实验从 5ff37c3 导出到仓库外，包名后缀 `.obs186poc`，仅在临时副本添加窗口尺寸试验代码。以 `./gradlew --offline -PaiDebugProduction=false :app:assembleDebug :app:assembleDebugAndroidTest` 构建。两套幕刻 APK 均核对包名、签名、目标包、Fake 开启与生产服务关闭。真机只安装本轮全新的无帧探针，按 APK 哈希确认后清理。未操作已有应用、真实账号、私人媒体或付费服务。未提交原始日志、设备标识、APK、签名或媒体。
