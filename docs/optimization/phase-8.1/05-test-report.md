# 后续测试与性能验收

本阶段仅检查源码和浏览器原型。Phase 8 的既有设备、构建与性能结果见[基线验收报告](../phase-8/07-regression-and-acceptance.md)。

| 层级 | 验收方式 |
| --- | --- |
| 领域和 ViewModel | 颜色目标相互独立，预设只改两色，验证每目标 8 种格式及交叉组合。边界字号、恢复、取消、保存失败重试，默认操作只覆盖文字。 |
| 迁移与持久化 | 导入真实形态旧默认、模板和草稿，验证重启后读写、旧字体效果、迁移和存储写入竞争、格式中所有关闭与旧缺省的区分。 |
| Android UI | 默认页示例与两级滚动，项目固定监看和共用控件。360／393 dp，1.3／2 倍字体，小高度、横屏、键盘、主题、系统返回与 TalkBack。语义测试定位控件，真机检查可操作性。 |
| 渲染 | 同机同时间戳比较预览及解码 MP4 的换行、裁剪、基线和格式；英文、中文、混排、Emoji、长文本与像素容差。绿幕、蓝幕、纯色和图片选区都出真实成片。 |
| 性能 | 对比 Phase 8 `63b888c` 与 Phase 8.1。固定设备、样本、分辨率、帧率、图片、热状态及编码器。各档至少三轮，记录耗时、文件大小、帧数、峰值 PSS，另测改样式期间监看重组、缓存测量、资源和时间线。旧格式与新格式测试分别记录。 |
| 设备与回归 | 优先 iQOO Neo10，补 Android 9 和近期 Android 模拟器。验证模板、真实预览、草稿、时间同步、后台、取消、相册、分享与工作台布局。 |

批准后运行 `./gradlew :app:testDebugUnitTest :app:assembleDebug`、`./gradlew :app:lintDebug` 和可用设备的 `./gradlew :app:connectedDebugAndroidTest`。新增 Compose、MP4、性能、安装与真机结果需在实施后记录。

## 实施验证

| 命令 | 结果 |
| --- | --- |
| `:app:testDebugUnitTest` | 42 项通过。包括两类文字格式掩码、缺省和显式关闭、应用默认文字的作用域、任务提交后样式隔离。 |
| `:app:assembleDebug` | 通过。构建产物为 `app/build/outputs/apk/debug/app-debug.apk`。 |
| `:app:lintDebug` | 通过，0 个错误，81 个警告。 |
| `:app:connectedDebugAndroidTest` | Android 16 模拟器 17 项通过。包括真实预览与解码帧的格式匹配、草稿迁移、图片模板复制、独立文字目标、无效 HEX 和原工作台监看。 |

本机使用 JDK 25、Pixel 9 Pro XL AVD。旧引擎、模板选区、LRC 解析和相册生成回归由现有测试与实际成片覆盖。[集成证据](09-integration-test-report.md)

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home
export ANDROID_SERIAL=emulator-5586
./gradlew --no-daemon -Dorg.gradle.java.home="$JAVA_HOME" \
  -Porg.gradle.java.installations.auto-detect=false \
  -Porg.gradle.java.installations.paths="$JAVA_HOME" \
  :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:connectedDebugAndroidTest
```

## 720p／1080p 同设备短片对照

在同一 Android 16 Pixel 9 Pro XL AVD 上依次安装 Phase 8 基线 `63b888c` 和 Phase 8.1 `c074184`，各运行相同的 `CustomBackgroundExportTest`。每档运行 3 次，两个版本使用相同的两条留言、640×480 图片、区域、30 FPS 及 0.8 秒输出。同一用例检查了尺寸、视频轨、时长、区域和解码像素。

| 输出 | 基线中位数（区间） | Phase 8.1 中位数（区间） | 峰值 PSS 中位数 |
| --- | --- | --- | --- |
| 1280×720 | 0.701 秒（0.646–0.718） | 0.668 秒（0.643–0.697） | 73,134 → 73,322 KiB |
| 1920×1080 | 0.933 秒（0.895–0.951） | 0.842 秒（0.836–0.945） | 78,264 → 78,393 KiB |

这组短片未观察到明显耗时回退。计时包含仪器化用例内的编码和解码断言。PSS 使用 `dumpsys meminfo`，每轮采到 3 至 4 个有效点，峰值为已采样最大值。模拟器使用 SwiftShader，此次对照不代表真实设备长任务、温控或所有新格式组合的吞吐量。新格式的实际导出和解码分别见 [集成记录](09-integration-test-report.md)。

iQOO Neo10 真机、长片性能、TalkBack、Android 9 与剪映导入仍待验证。
