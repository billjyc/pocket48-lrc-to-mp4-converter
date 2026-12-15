# Phase 9 · 实装与验收

## 交付范围

- 工作台「时间」增加区间手柄、真实留言密度、毫秒输入、取当前播放位置和上下文选项。普通与片段预览共用原监看，片段以输出时间播放，边界以项目时间编辑。原偏移和项目时长设置仍可操作。
- 草稿根级存储区间和上下文。旧草稿缺失字段时恢复完整区间，旧毫秒播放位置可读取。同一来源重载保留区间，新来源恢复完整区间。项目变短时提示修复并禁止使用失效区间导出。
- 生成时冻结区间和项目快照。绘制使用项目时间，MP4 时间戳从零开始，按选中帧数报告进度。保留原编码配置和封装、相册发布、背景资源、后台任务、取消和失败清理。

## 模拟器实装证据

Android 16 Pixel 9 Pro XL AVD，导入四条文字的本地 LRC，选择 `00:00:01.750–00:00:02.751`。从工作台预览并导出一次，强制停止后重进可见同样的起止值。关闭上下文后通过同一入口再次生成。

| 对照项 | 保留上下文 | 关闭上下文 |
| --- | --- | --- |
| 结果 | [相册结果](evidence/result-context-on.jpg) · [MP4](evidence/context-on.mp4) | [相册结果](evidence/result-context-off.jpg) · [MP4](evidence/context-off.mp4) |
| 首帧 | [起点前两条留言仍可见](evidence/first-context-on.png) | [首帧仅绿幕](evidence/first-context-off.png) |
| 媒体探测 | 1280×480，30 FPS，31 帧，1.033333 秒 | 1280×480，30 FPS，31 帧，1.033333 秒 |

两份成片均为 H.264 单视频轨，无音频，首帧 PTS 为 0，末帧 PTS 为 1.000000 秒，均用 FFmpeg 完整解码。请求的 1.001 秒区间可容纳 31 个帧起点，封装时长按帧边界向上对齐。仪器化断言覆盖 MP4 轨道时间基的微小取整。

[时间面板](evidence/implemented-range.jpg) · [毫秒输入](evidence/implemented-precise.jpg) · [片段预览](evidence/implemented-preview.jpg) · [导出确认](evidence/confirm-context-on.jpg) · [LRC 样例](evidence/phase9-sample.lrc)

另用长片段发起导出，返回 Android 桌面后重新进入应用，再从任务页确认取消。界面显示「已取消生成」，相册文件清单与任务启动前一致。[后台取消](evidence/cancel-background.jpg)

360 dp 宽度下，1.3 倍字体的起止值并排且各占一行，2 倍字体下卡片纵向排列。[1.3 倍字体](evidence/compact-range-130.jpg) · [2 倍字体](evidence/compact-range-200.jpg)

```sh
ffprobe -v error -show_entries stream=codec_name,codec_type,width,height,r_frame_rate,nb_frames,duration,start_time -of csv=p=0 context-on.mp4
ffprobe -v error -select_streams v:0 -show_entries packet=pts_time -of csv=p=0 context-on.mp4
ffmpeg -v error -i context-on.mp4 -f null -
```

## 自动化回归

从仓库根目录使用包含 `jlink` 的 Homebrew OpenJDK 25 运行 Gradle Wrapper。JVM 47 项、Android 16 模拟器仪器化 20 项通过，Debug APK 构建成功，Lint 0 错误、81 项警告。单独运行带区间参数的性能用例。

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
./gradlew :app:lintDebug
ANDROID_SERIAL=emulator-5586 ./gradlew \
  -Pandroid.testInstrumentationRunnerArguments.notAnnotation=androidx.test.filters.LargeTest \
  :app:connectedDebugAndroidTest
```

## 编码性能对照

同一份六分钟时间轴含 180 条留言，使用相同的 960×360、30 FPS、样式、绿幕及上下文设置。耗时从调用编码到 MP4 封装完成，首帧指收到首次编码进度回调。PSS 为测试进程轮询到的峰值。编码 FPS 以实际帧数除以耗时；成片播放帧率均为 30 FPS。

### Android 16 模拟器

每组执行一次。结果用于核对帧数、区间工作量和晚起点首帧。宿主负载会影响编码吞吐，完整区间本次的平均吞吐较高。

| 项目时间范围 | 成片时长 | 帧数 | 编码耗时（秒） | 首帧回调（毫秒） | 编码 FPS | 峰值 PSS（MiB） |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 00:15–01:15 | 1:00 | 1,800 | 15.02 | 256 | 119.8 | 71.4 |
| 04:45–05:45 | 1:00 | 1,800 | 10.46 | 366 | 172.1 | 71.3 |
| 00:45–05:45 | 5:00 | 9,000 | 56.03 | 477 | 160.6 | 73.5 |
| 00:00–06:00 | 6:00 | 10,800 | 42.16 | 208 | 256.2 | 72.0 |

两段 1 分钟区间相差 4 分 30 秒，两次均编码 1,800 帧。进入晚起点后在 366 毫秒内收到首帧进度。

### iQOO Neo10 Pro+

Android 17，硬件编码器 `c2.qti.avc.encoder`。应用保持前台，每组完成三次。耗时和首帧回调用中位数，括号内为三次耗时的范围。PSS 取各次采样中的最大值，包含进程的前台界面内存。晚起点 1 分钟的第三次未采到 PSS，其余两次有记录。每次运行前后系统热状态均为 0。

| 项目时间范围 | 成片时长 | 帧数 | 编码耗时（秒） | 首帧回调（毫秒） | 编码 FPS | 峰值 PSS（MiB） |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 00:15–01:15 | 1:00 | 1,800 | 3.63（3.54–3.91） | 205 | 495.9 | 140.5 |
| 04:45–05:45 | 1:00 | 1,800 | 3.80（3.71–3.80） | 192 | 473.4 | 139.4 |
| 00:45–05:45 | 5:00 | 9,000 | 19.24（18.36–19.24） | 183 | 467.7 | 140.8 |
| 00:00–06:00 | 6:00 | 10,800 | 22.54（22.41–22.98） | 177 | 479.2 | 153.4 |

两段 1 分钟片段在三轮均编码 1,800 帧，晚起点的首帧回调中位数为 192 毫秒。真机同时通过了片段首帧与原画布对照、上下文开关、H.264 视频轨和时间戳断言。

切入前台之前，一次仅运行测试进程的 5 分钟编码出现「编码器长时间未输出视频帧」。保持前台后同一案例连续通过三次。性能用例在应用缓存中封装文件，耗时未计入相册发布。Android 28 实机及 TalkBack 操作本轮未验证。

最终 Debug APK 已覆盖安装，在设备端校验 SHA-256 与本地构建一致，并重跑片段首帧测试。相册索引识别样片为 1,033 毫秒，剪映的分享导入入口打开后可预览绿幕弹幕。该入口把样片追加到设备上已打开的剪映草稿，验证后执行「撤销：添加视频」并确认测试片段已从时间线移除。
