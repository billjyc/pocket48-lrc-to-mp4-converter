# 第二轮 UI/UX 验收

**验收环境**。OPPO PGFM10，Android 16。七个页面逐页在约 354 dp 和 620 dp 的窗口下运行并截图。真机额外检查了 320 dp 搭配 130% 字体缩放、411 dp 预览及约 844 dp 设置页。Android 12 模拟器用于仪器化测试和相册写入失败验证。验收后恢复了真机的原始分辨率、显示密度、系统主题和字体缩放。

## 页面结果

| 页面 | 验收结果 | 真机截图 |
| --- | --- | --- |
| 首页 | 本地导入展示文件名、332 条留言与末条时间。测试 HTTP 导入、无效链接错误、保留已导入素材、最近记录和返回路径。下载进度使用响应字节数，未知长度时显示不确定进度。 | [紧凑](evidence/after-01-home.jpg) · [宽屏](evidence/after-01-home-wide.jpg) |
| 弹幕设置 | 画面、文字、滚动和时间分组。测试选择昵称颜色、恢复默认值、进入预览。320 dp 且字体缩放为 130% 时，分辨率选项换行，底部操作可达。 | [紧凑](evidence/after-02-style.jpg) · [宽屏](evidence/after-02-style-wide.jpg) · [大字](evidence/after-02-style-320-large-font.jpg) |
| 实时预览 | 输出画布使用实际 8∶3 构图，沿用导出绘制逻辑。测试播放、暂停、播放中从头重播、返回编辑并保留播放位置。 | [紧凑](evidence/after-03-preview.jpg) · [宽屏](evidence/after-03-preview-wide.jpg) · [411 dp](evidence/after-03-preview-411.jpg) |
| 视频生成 | 使用已有的首个编码样本、实际封装进度、结束封装和相册写入信号。四小时素材测试了后台继续、重新进入任务、取消以及清理缓存。另一轮测试改变主题后任务仍运行，强制停止应用后重开标记为中断。 | [渲染](evidence/after-04-render.jpg) · [宽屏](evidence/after-04-render-wide.jpg) · [取消](evidence/after-04-render-cancelled.jpg) · [中断](evidence/after-04-render-interrupted.jpg) |
| 导出完成 | 校验相册 URI 后展示实际文件名、时长、大小、分辨率及路径。已测试内嵌预览、OPPO 系统播放器、系统分享面板、剪映操作说明，以及文件删除后的状态。模拟器上阻断相册目标路径后触发保存失败，显示中文错误原因。恢复目标路径后可以重新生成并保存。另附 [模拟器截图](evidence/after-05-result-save-failed-emulator.jpg)。 | [结果](evidence/after-05-result.jpg) · [宽屏](evidence/after-05-result-wide.jpg) · [内嵌播放](evidence/after-05-result-playback.jpg) · [分享](evidence/after-05-result-share.jpg) · [缺失](evidence/after-05-result-missing.jpg) |
| 历史记录 | 使用 MediaStore 查询本应用发布的成片。验收了实际缩略图、日期和规格、播放、空列表、取消确认、删除测试视频及仅移出历史。重启后被移出的条目仍隐藏，相册中的对应视频仍可访问。 | [列表](evidence/after-06-history.jpg) · [宽屏](evidence/after-06-history-wide.jpg) · [确认](evidence/after-06-history-confirm.jpg) · [空列表](evidence/after-06-history-empty.jpg) |
| 设置 | 浅色、深色、跟随系统可切换，重启后主题保留。保存新项目默认值后，下一份素材应用新的分辨率和背景，先前草稿保留其参数。输出区显示实际帧率、保存目录和安装包版本。 | [浅色](evidence/after-07-settings.jpg) · [深色](evidence/after-07-settings-dark.jpg) · [宽屏](evidence/after-07-settings-wide.jpg) · [约 844 dp](evidence/after-07-settings-840.jpg) |

## 视觉与交互检查

- 七页共用 Material 3 主题、字号、间距与形状。窄屏采用底部导航，宽屏采用侧边导航轨。项目步骤页保留独立的顶部返回和底部主操作。
- 文本描述加载、失败、取消和成功，进度同时显示百分比。预览画布、位置控制和返回图标提供无障碍名称。320 dp 大字检查覆盖样式与预览的控件换行和底部操作。
- 主流程通过真机点击、语义树和截图检查。系统分享面板显示单个真实 MP4，外部打开由 OPPO 视频播放器处理。
- 实测成片为 5.000 秒、182,570 字节，单视频轨 H.264、1280×480、30 fps。真机保留了这段可播放成片，便于复测。
- 仍需其他机型、横屏、三键导航、完整 TalkBack 操作和外部剪映导入的覆盖。四小时测试覆盖任务管理和恢复，未等待整段视频编码完成。

## 构建与测试

- `./gradlew --offline :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleDebugAndroidTest` 通过。28 项 JVM 单元测试通过。
- `connectedDebugAndroidTest` 的离线 Gradle 路径需要未缓存的 UTP `gradle-work-action:32.4.0`。在 Android 12 模拟器直接安装构建产出的 APK，由 AndroidJUnitRunner 执行，4 项仪器化测试通过，包含新增的首页剪贴板表单用例。
- OPPO 真机安装了应用 APK。该设备对独立仪器化测试 APK 弹出额外安装确认，仪器化测试在模拟器完成，真机交互由 ADB 和界面操作检查。

## 能力与实现范围

- 绿幕和蓝幕沿用现有 H.264 输出。透明视频、字体家族、正文色、独立行距、弹幕位置、可变帧率和自定义保存路径仍需独立的引擎或存储能力。模拟抠图可继续用于预览。
- 相册写入失败会按当前草稿重新编码并保存。当前任务的临时文件会在任务结束时清理。
- 预计剩余时间和预计文件大小目前缺少可靠依据，进度页展示实际百分比、已用时间和输出规格。
- 历史用实时 MediaStore 查询校验实际成片，仅移出历史的 URI 单独持久化。这样已发布的可见旧文件可以入列，外部移除后列表随相册更新。
