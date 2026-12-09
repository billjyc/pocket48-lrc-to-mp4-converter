# Phase 7 · 幕刻实施与验证

用户确认采用「A · 刻线 M」。正式品牌源文件及图标位于 [品牌视觉规范](../../../design/brand/brand-guidelines.md)。当前 Debug APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

## Android 实施

- Launcher 与系统任务列表使用「幕刻」。普通及圆形入口使用 108 dp Adaptive Icon，独立白色剪影提供 Android 13 及以上主题图标，五档密度同时保留新图形的 Legacy WebP。Adaptive 背景为满版石墨黑，外部形状由 Launcher 遮罩。
- Android 12 及以上使用系统 Splash Screen，Android 9–11 使用启动窗口图层。两者共用石墨底色及 M 的矢量轮廓。Activity 在布局前恢复常规主题。
- 首页标题复用应用名并补充 Danmu Studio。设置「关于」展示同一标识、系统读取的版本、宣传语和产品简介。通知复用原频道 ID 和任务流程，品牌名称与图标由资源生成。
- 调整范围为品牌展示。Gradle 配置、应用包名、签名、持久化标识、LRC 解析与编码实现沿用当前工程。

## 构建与兼容记录

- 从仓库根目录运行 `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleDebugAndroidTest`。Debug 构建、38 项 JVM 测试和 Lint 通过。Lint 为 0 个错误、54 条警告，数量与 Phase 6 相同。
- Android 9 模拟器运行两项品牌资源用例，验证桌面名、彩色 Adaptive Icon 和启动窗口回退。 [Android 9 实际启动](evidence/android-9-launch.jpg)
- `ANDROID_SERIAL=emulator-5586 ./gradlew :app:connectedDebugAndroidTest` 在 Android 16 通过全部 14 项仪器化测试，包括两项新增品牌资源用例及在用的导入、工作台、模板和编码回归。品牌用例读取 Launcher 实际图标资源，分别核对彩色前景、透明留白和单色前景的像素。
- Android 16 模拟器先使用旧版导入 LRC、保存图片模板并生成视频，再以 `adb install -r` 覆盖。勾稽设置、模板索引、模板图片与最近导出记录，SHA-256 均一致。应用启动后仍可看见已保存的模板。应用临时草稿和系统安装配置文件不属于此一致性断言。
- 在 Android 16 打开旧版历史，确认记录仍指向相册成片。新版导出时，系统通知标题为「幕刻 · 正在生成弹幕视频」。用 `ffprobe` 检查新版成片，共 186 帧，H.264 单视频轨、1280×480、30 FPS、6.200 秒。FFmpeg 完整解码通过。
- 同一 Android 16 模拟器各做三次冷启动，`am start -W` 的 TotalTime 中位数为旧版 2634 ms、幕刻 1779 ms。样本量小且含宿主负载和进程初始化差异，此结果仅用于检查启动流程。
- 已比较 iQOO 原 APK 与幕刻 APK 的签名证书 SHA-256，证书一致。iQOO 在执行覆盖安装前断开 USB。OriginOS 桌面图标实际遮罩、同机覆盖安装与系统动画待真机重新连接后复验。

## Android 16 实际画面

- [Pixel Launcher 应用列表图标与名称](evidence/android-16-launcher.jpg)
- [Pixel Launcher 开启主题图标后的壁纸着色](evidence/android-16-themed-icon.jpg)
- [从 Launcher 冷启动时的系统画面](evidence/android-16-launch.jpg)
- [首页品牌栏](evidence/android-16-home.jpg)
- [设置中的关于区和实际版本](evidence/android-16-about.jpg)
