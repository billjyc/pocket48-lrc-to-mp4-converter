# 07 · 回归与验收

## 阶段 A 已验证

- 同一 Android 16 Pixel 9 Pro XL 模拟器运行 0274798 对应的幕刻 APK。捕获创作首页、历史、设置和导出结果，另用仓库 sample.lrc 进入生成任务后取消。 [首页](screenshots/baseline-home.jpg) · [历史](screenshots/baseline-history.jpg) · [设置](screenshots/baseline-settings.jpg) · [结果](screenshots/baseline-result.jpg) · [任务](screenshots/baseline-task.jpg)
- 相册实际短片由 ffprobe 核对为 H.264 单视频轨、1280×480、30 FPS、6.200 秒、186 帧。图片背景和绿幕的原型封面来自先前实际 App 输出，并在 Chrome 原型中播放同源短片。
- Chrome 驱动原型逐项检查 8 张评审板的 31 个状态与媒体文件加载。360 和 393 px 视口各检查了 1.3 倍字体下的设置页宽度，未出现横向溢出。
- 点击验证粘贴表单错误、加载取消、现有草稿替换确认、模板应用确认、任务跨 Tab 共享进度、取消二次确认、演示完成和 MP4 播放。另检查作品搜索、显示名、设置返回丢弃提示、保存与主题切换。
- Impeccable 对原型目录进行静态扫描，结果为 0 项发现。
- 阶段 A 未修改 Android 生产代码，因此未重跑 Gradle 构建、核心或设备回归套件。当前 iQOO 未连接，实拍为模拟器证据。

原型复查可从首页点击「粘贴链接」，输入无效链接确认错误提示。输入任意 HTTPS 示例地址读取后可取消。回到首页生成视频，在作品的「生成中」看同一进度。评审栏「演示任务完成」可打开结果并播放短片。设置中修改配色后按返回可看到保存作用域提示及丢弃确认。

## 阶段 B 验收矩阵

| 回归范围 | 重点通过条件 |
| --- | --- |
| JVM 与仓库 | 332 条样例、导入事务取消/写失败与进程重建竞态、草稿图片与模板/任务所有权、默认值新增字段的旧数据兼容、模板同步保留、相同秒文件名、重复提交、成功记录去重。 |
| Android UI | 360／393 dp、浅色、1.3／2 倍系统字、横屏、IME、TalkBack、系统返回、焦点和选中语义。Compose 用例以事件和语义节点覆盖导入、草稿、筛选、设置、结果及任务入口。 |
| 相册与播放 | 旧命名与新命名、别名独立、外部删除、隐私权限拒绝、移除记录保留文件、删除及系统授权、分享 URI、播放器释放。解析真实尺寸、帧率、时长、轨道、大小与路径。 |
| 模板与工作台 | 覆盖安装保留数据。模板快速应用、取消、选区／预览与成片一致。工作台面板、播放位置、全屏与样式持久化按 Phase 6 用例回归。 |
| 任务与恢复 | 切 Tab、按 Home、无通知权限、重复提交、失败、取消、相册发布恢复、进程终止后的中断、后台期间修改项目或删除模板。只允许一个任务占用编码器。 |
| 性能与设备 | iQOO 优先，再覆盖 Android 9 和近版 Android。使用同设备、同 LRC、同参数，分别比较编码与保存耗时、峰值 PSS、文件大小、帧数和平均处理速率。对比开作品列表并取封面时的后台生成情况，录入采样次数、编码器与热状态。检查绿、蓝、纯色和图片，按真实测试记录剪映播放与导入。 |

按仓库要求执行 `./gradlew :app:testDebugUnitTest :app:assembleDebug`、`./gradlew :app:lintDebug` 和可用设备的 `./gradlew :app:connectedDebugAndroidTest`。每个独立提交记录结果，旧设备或真机限制单独标注。

## 实际使用的 Skills

- UI/UX Pro Max 做了信息层级、Compose 导航、可达状态检索。Mobile Android Design 用于紧凑底栏、宽屏轨、安全区和触控。沿用既有品牌色，保留浅色模式。
- Impeccable 用于操作型页面规范、实际 Chrome 截图及静态扫描。其自动扫描未找到根目录 DESIGN.md，本轮使用仓库的 [Phase 3 Design System](../phase-3/DESIGN.md)、Phase 6／7 规范与可见实现。
- Compose Kotlin Agent Skills、Android Kotlin Compose、Android Kotlin Architecture 及 Android Architecture Review 用于检查现有路由、组件复用、单数据源、协程生命周期及草稿持久化边界。
- Android Kotlin Testing 与 Android Testing Quality 用于设计回归矩阵、真实设备优先项和测试范围。阶段 B 安装并使用独立的 Design System Skill，沿用仓库的品牌色、语义 Token 和组件边界。

## 阶段 B 实装和设备证据

在 Pixel 9 Pro XL 模拟器（Android 16、API 36）覆盖安装 Debug APK。iQOO Neo10 当前未连接，以下为模拟器实测。

| 路径 | 实测结果 |
| --- | --- |
| 创作与草稿 | 从系统文件选择器导入 5 条留言，强制停止应用再启动后恢复源文件名、条数和导出参数。点击继续编辑可回到工作台。 |
| 作品 | 同屏显示 Phase 7 旧作品和 Phase 8 新作品。缩略图取自真实画面。使用作品菜单修改显示名后立即反映在列表，实际相册文件名保留。 |
| 设置 | 设置首页按组组织入口。进入默认弹幕样式，没有修改时保存操作的语义状态为禁用。 |
| 小屏与大字 | 360 dp／1.3 倍字体及 393 dp／2 倍字体下，创作导入口、作品筛选、设置入口和二级设置的保存区可达。 |
| 导出结果 | 首页确认配置后生成，相册发布成功后显示 30 FPS。使用 ffprobe 核对相册文件为无音频 H.264、1280×480、30 FPS、6.200 秒、186 帧，共 355,531 字节，ffmpeg 完整解码通过。 |
| 后台任务 | 导入仓库 332 条留言的样例，开始生成后离开任务页。作品的「生成中」筛选显示同一任务。「继续创作」打开首页，从作品重新进入详情后按系统返回回到作品筛选，再进入任务并经确认取消。相册未新增已取消任务的文件。 |

[实装创作首页](screenshots/implemented-home.jpg) · [作品](screenshots/implemented-works.jpg) · [设置](screenshots/implemented-settings.jpg) · [默认样式](screenshots/implemented-settings-style.jpg) · [导出结果](screenshots/implemented-result.jpg) · [生成任务详情](screenshots/implemented-task.jpg) · [作品中的生成任务](screenshots/implemented-works-active.jpg)

设备 MP4 核对命令如下。文件从相册目录复制到本地后检查。

```sh
ffprobe -v error -show_entries stream=codec_name,codec_type,width,height,avg_frame_rate,nb_frames,duration -of csv=p=0 phase8-output.mp4
ffmpeg -v error -i phase8-output.mp4 -f null -
```

## 同设备短片性能对照

在同一 Android 16 模拟器顺序运行 Phase 7 基线 `0274798` 和 Phase 8 Debug APK，每档各重复 3 次。两边使用同一份 `CustomBackgroundExportTest`，输入相同的两条留言、640×480 图片、相同选区，分别生成 720p 和 1080p 的 0.8 秒视频。用例检验 H.264 轨道、尺寸、时长、选区和解码像素。

| 输出 | Phase 7 用例耗时中位数（范围） | Phase 8 用例耗时中位数（范围） | 峰值 PSS 中位数，Phase 7 → Phase 8 |
| --- | --- | --- | --- |
| 1280×720 | 0.979 秒（0.956–1.002） | 0.866 秒（0.835–1.033） | 72,956 → 73,416 KiB |
| 1920×1080 | 1.702 秒（1.520–2.195） | 1.310 秒（1.301–1.350） | 78,253 → 78,423 KiB |

在这组短片用例里，未观察到明显时间回退。耗时包含编码和测试内的解码断言。用 `dumpsys meminfo` 采集应用总 PSS，每次只有 3 至 4 个有效采样点，表中的峰值为已采样峰值。模拟器运行使用 SwiftShader，未控制设备热状态。这组结果只覆盖短片编码和解码，长任务及同时取作品封面的压力需单独测量。

复测时分别安装对应提交构建的主 APK 和测试 APK，在同一设备上各重复三次以下用例，并采样应用进程。

```sh
adb -s emulator-5586 shell am instrument -w \
  -e class 'com.pockt48.lrc_to_cc_video.data.export.CustomBackgroundExportTest#exports720pWithFitAndRegionClipping' \
  com.pockt48.lrc_to_cc_video.test/androidx.test.runner.AndroidJUnitRunner
adb -s emulator-5586 shell am instrument -w \
  -e class 'com.pockt48.lrc_to_cc_video.data.export.CustomBackgroundExportTest#exports1080pWithFitAndRegionClipping' \
  com.pockt48.lrc_to_cc_video.test/androidx.test.runner.AndroidJUnitRunner
```

## 构建和自动化结果

| 验证 | 结果 |
| --- | --- |
| `:app:testDebugUnitTest` | 40 项通过。覆盖样例解析、时间线、取消替换时保留草稿、模板快速应用和既有引擎规则。 |
| `:app:assembleDebug` | 构建成功。APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。 |
| `:app:lintDebug` | 通过，0 个错误，76 个警告。 |
| `:app:connectedDebugAndroidTest` | Android 16 模拟器 15 项通过。覆盖图片背景 720p／1080p 实际编码、H.264 对时、模板选区、编辑工作台、草稿和播放位置恢复、链接错误、任务页与品牌资源。 |

本机以 JDK 25 运行 Gradle。使用以下组合命令可复测，`ANDROID_SERIAL` 指向目标模拟器。

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home
export ANDROID_SERIAL=emulator-5586
./gradlew --no-daemon -Dorg.gradle.java.home="$JAVA_HOME" \
  -Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.paths="$JAVA_HOME" \
  :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:connectedDebugAndroidTest
```

首次设备运行暴露两个测试设置问题。草稿测试改用被测应用的独立临时目录，链接用例支持设备上有已恢复草稿的确认步骤，并等待实际校验错误。完整套件重跑后通过。

## 待验证

- iQOO Neo10、Android 9 及真机长任务。完整剪映导入、色度抠图和时间轴验证。
- TalkBack、横屏、通知权限拒绝后的后台限制，以及系统额外授权的相册场景。分享接收端和外部删除后刷新需要独立设备回归。
- 同时在作品页加载封面时的长片吞吐量、保存耗时、热状态和内存压力。
