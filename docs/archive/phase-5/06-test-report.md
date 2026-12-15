# Phase 5 测试计划与基线

## 实现前基线

- 基线提交 `71f8621`，日期 2026-12-09。
- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` 通过，32 项 JVM 测试通过。
- `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest` 在 Android 9 模拟器运行 7 项，3 项通过。四项已有引擎测试失败：密集留言测试在生成输入时触及 48 MiB 堆上限，两个横屏编码测试提交 EGL 帧时报 `0x300d`，竖屏测试无法启动对应 H.264 编码器。
- `ANDROID_SERIAL=emulator-5584 ./gradlew :app:connectedDebugAndroidTest` 在 Android 14 模拟器运行 7 项，6 项通过。竖屏纯色回归能生成 MP4 并读取 540×960 帧，中心像素取样返回黑色，未达到测试的纯色断言；成因待真机复测。

## 新功能验收矩阵

| 边界 | 覆盖项与判定 |
| --- | --- |
| JVM · 坐标 | 16:9、9:16、4:3、非标准比例；不同容器尺寸；Fit 留白拒绝起笔；缩放／平移反变换往返；创建四个方向；移动触边、八个控制点、最小尺寸、防坐标反转；百分比和输出像素双向换算，Fit 黑边及裁剪整数化。 |
| JVM · 编辑器与计划 | 使用假仓库和可控调度器验证导入成功、取消、读取失败、草稿和已保存模板应用；精确调整和拖动共同写入同一区域；草稿切换尺寸且归一化选区稳定；有效模板的独立快照、无背景拦截、切回旧模式、旧样式兼容、输出帧数及裁剪时长。 |
| Android · 图片与存储 | 实际测试 Content URI、系统选择与取消、损坏图片、超限、JPEG 方向（旋转及镜像）、PNG/WebP 及透明图的黑底；模板新建、保存、加载、重命名、编辑、复制、删除和最近使用时间；重启恢复；原相册图移除后仍可预览和输出。覆盖图片丢失、失败回滚和任务进行中删除模板。 |
| Android · Compose | 从画面页打开选区编辑；验证标签、区域拖拽、八向手柄、缩放／浏览、精确面板、保存／返回确认、模板空态与删除确认、播放暂停及时间轴。覆盖窄屏、宽屏、放大字体和 TalkBack 路径。 |
| Android · 帧与成片 | 使用带方向标记、美术中性的测试背景和透明 PNG。720P、1080P 横版及设备支持的竖版，检查背景方向、Fit 黑边、区域内外像素、长昵称、中英混排、长正文、组合 Emoji、密集留言、小区域、末条与时间同步。以渲染前像素断言精确裁剪，已编码样本在边界外留容差区抽样。检查无音频 H.264、分辨率、30 FPS、帧数、PTS、实际时长和可播放性。 |
| Android · 后台与故障 | 编码和复制时退到后台、回前台重新订阅、取消、重复提交、强制结束后恢复、编码器拒绝、发布异常、磁盘不足、释放资源后重试。检查临时背景／MP4 和未完成相册记录清理，已发布文件可继续读取。 |
| 回归 | 核对旧绿幕、蓝幕、自定义纯色、分辨率、样式恢复、LRC 规则与 332 条样例、动画、历史、分享和相册保存。用手机剪映导入自定义成片并检查音轨、画面及与直播对齐。 |
| 性能 | 按[性能基准计划](05-performance-benchmark.md)记录 720P／1080P 全长测试，注明未能拿到的设备或指标。 |

## 实施后待交付

- 运行 `./gradlew :app:testDebugUnitTest :app:assembleDebug`、`./gradlew :app:lintDebug`、`./gradlew :app:connectedDebugAndroidTest`，报告所用设备与实际结果。
- 提供模板编辑器、矩形调整、实时合成预览的实际运行截图，以及短片 MP4 和媒体探测结果。完整时长及真机性能结果记录在 [05-performance-benchmark.md](05-performance-benchmark.md)。

## 实现验证

- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` 通过，36 项 JVM 测试全通过。使用本机完整的 JDK 25 执行，Gradle 自动发现的编辑器运行时缺少 `jlink`。
- `ANDROID_SERIAL=emulator-5586 ./gradlew :app:connectedDebugAndroidTest` 在 Android 16 模拟器运行 11 项，全通过。
- Android 16 模拟器（Pixel 9 Pro XL，`c2.android.avc.encoder`）走通本地 LRC 导入、系统 Photo Picker 的选择和取消、创建并调整区域、效果预览、保存模板、选择输出尺寸与相册发布。720p 任务切到桌面后完成，返回时显示已保存状态。另提交 90 秒的 1080p 任务并取消，任务进入已取消状态，相册仍只有两份已发布成片。检查应用缓存和私有目录，临时 MP4 与任务专属图片均已清理。移除测试相册原图并重启 App 后，从「我的模板」仍能载入已保存背景。
- Android 16 专项测试通过 720p、1080p 的 Fit 留边、裁剪与 H.264 封装，以及坏图拒绝、EXIF 旋转和镜像、模板更新和删除原照片后模板可继续使用。Android 14 测试使用另一套模拟器配置，曾出现编码画面条纹。用主应用导出的 MP4 在宿主机解码复现该现象。Android 14 基线纯色竖屏测试也有颜色异常，实际设备覆盖待补。
- 宿主机 `ffprobe` 和 FFmpeg 检查了两份相册成片。均为无音频的 H.264 MP4，30 FPS、186 帧、6.200 秒。首末帧 PTS 分别为 0 和 6.166667 秒，每帧时间戳与 30 FPS 计划一致。首帧仅有背景。4.4 秒处检测到的高亮文字像素落在选区内，截图可见中英混排、Emoji 和末条留言。

| 证据 | 文件 |
| --- | --- |
| 模板编辑器 | [实际运行截图](evidence/01-template-editor.jpg) |
| 拖动控制点后的选区 | [实际运行截图](evidence/02-adjusted-region.jpg) |
| 拖动时间轴后的合成画面 | [实际运行截图](evidence/03-composite-preview.jpg) |
| 1280×720 相册成片 | [720p MP4](evidence/phase5-720p.mp4) |
| 1920×1080 相册成片 | [1080p MP4](evidence/phase5-1080p.mp4) |

指定 iQOO Neo10 的完整时长、内存与热状态，以及手机剪映导入待真机验证。
