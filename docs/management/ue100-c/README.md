# UE100-C 真机验收记录

基线为 1e010df → 3c09b34 → 本分支。设备为华为 NOH-AN00，Android 12。使用独立 Debug 包后缀 `.ue100c`，沿用同一签名，通过覆盖安装保留私有数据。版本号 1 和 2 仅用于本次试验。

## 复现升级

准备两个干净的 worktree，旧版目录名必须是 `ue100c-old`，新版使用其他名称。将本目录的绝对路径赋给 C。仅在专用测试设备运行，先确认没有同名测试包。依次在旧、新目录执行下面的命令，旧版使用 seed，新版将 METHOD 改成 verify。两次之间保留安装和数据。

```sh
METHOD=seed
cp "$C/UpgradeProbe.kt" app/src/androidTest/java/UpgradeProbe.kt
./gradlew -I "$C/isolated.gradle" :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
PKG=com.pockt48.lrc_to_cc_video
adb shell dumpsys package "$PKG.ue100c" | grep -E 'versionCode=|firstInstallTime=|lastUpdateTime='
adb shell am instrument -w -e class "$PKG.UpgradeProbe#$METHOD" "$PKG.ue100c.test/androidx.test.runner.AndroidJUnitRunner"
```

只将探针复制到临时工作树。旧版通过应用存储层写入合成数据，并发布一份符合旧版命名规则的视频。新进程核对原项目 ID、留言数、60 FPS、+500 ms、0.5–2.5 秒区间、视频可读性与按来源复用、模板名、账号隔离、待同步任务及已调整区间、历史 URI。任务没有云端结果正文。旧版样例使用单个项目，双项目与中断迁移另由 ProjectDraftStoreRecoveryTest 覆盖。

## 导航与测试覆盖

| 入口或风险 | 处理 | 验证范围 |
|---|---|---|
| 普通编辑 → 全屏 → 返回 | 删除 PreviewScreen 和恒真的来源标志，保留 FullscreenEditorPreview，退出时由 back 解绑一次 | UnifiedWorkspaceTest、UnifiedPlaybackTimelineTest 检查面板切换、输入和播放位置 |
| 输出参数和区间 | 删除无调用的 OutputTool，保留 OutputSpecOverlay、画面比例和剪辑区间控件 | ProjectExportUiTest 检查预检、部分失败、窄屏和参数返回 |
| 首页 AI、登录、旧任务及深链 | 保留 AiWorkspaceScreen、AiPreviewScreen 和 OpenTarget 路由 | 单测覆盖打开请求去重、目标丢失与项目隔离。未从系统外部逐个唤起旧链接 |
| 共享回放 | 按项目保存手动选择标记，收到下载通知及校验完成时均检查归属。再次主动下载时解除保护 | EditorViewModelTest 覆盖其他入口正常关联、手动替换早于下载完成或发生于校验期间、已下载素材零重复提交。ReplayAssetReuseTest 检查有效文件复用和删除失效 |
| AI → 剪辑 | 保留推荐去重、手动调整、重排与重开 | AiPanelWorkflowTest、ClipsPanelWorkflowTest 和 Ue06EndToEndFlowTest 使用模拟数据 |
| 旧项目 | 不修改存储格式 | 旧版 seed 与新版 verify 均通过，首次安装时间均为 2026-12-21 20:55:18，覆盖时间为 20:55:26，移除旧页面后 20:57:24 再次通过 |

## 输出文件

Ue07ProjectExportDeviceTest 使用合成素材执行三项测试。另从 Ai03CloseoutDeviceTest 取得两份审核后的片段。对七个 MP4 用 ffprobe 检查轨道，并用 ffmpeg -v error -xerror 全量解码，均成功。详见 [轨道数据](media.txt)。

| 文件 | 视频 | 时长与帧数 | 音频 |
|---|---|---|---|
| 合并 | 720p30 | 9.5 秒，285 帧 | AAC |
| 手动、AI 分别导出 | 720p30 | 各 1.5 秒，45 帧 | 各有 AAC |
| 仅原片 | 1080p30 | 2 秒，60 帧 | AAC |
| 纯弹幕 | 720p30 | 2 秒，60 帧 | 无 |
| AI 审核后分别导出 | 540p30 | 4 秒和 3.8 秒，120 和 114 帧 | 各有 AAC |

## 截图与边界

[授权](01-ai-consent.png) · [部分失败](04-ai-partial.png) · [结果定位](05-ai-result-locators.png) · [深色剪辑](05-clips-compact-large-font.png) · [浅色剪辑](06-clips-compact-large-font-light.png)

截图来自 Compose 真机测试。预览绘制器为空，黑色画布不用于判断视频画质。剪辑截图限制宽度为 360dp，字体缩放 1.3。针对手动片段结束时间被省略的问题，移除时间行单行限制，缩减水平留白并改用小圆角避免裁切首字。

## 验收结论

[覆盖安装日志](upgrade.txt) · [真机测试统计](instrumentation.txt)

真机回归 111 项、导出 3 项全部通过。调整按钮圆角后重跑剪辑与截图 23 项，全部通过，未重复计入。升级探针与本地单测另计。

- 标准构建 assembleDebug、assembleDebugAndroidTest 成功。testDebugUnitTest 共 971 项通过，无跳过。lintDebug 为 0 错误、129 警告、1 条提示。最终版于 21:12:39 再次覆盖，升级探针通过。
- R1 分段验证了免登录导入逻辑、已有回放复用、原片和纯弹幕文件。未在外部直播服务从真实 ID 连续走到相册。
- R2 模拟授权连续确认只触发一次回调。旧工作区冷启动读取离线结果，创建、重试高光、重新推荐调用各为零。另用本地样例审核三段，调整前两段到 3.5–7.5 秒和 9.8–13.6 秒，拒绝第三段，重新创建工作区后导出两段。真实云端上传及计费均未执行。
- R3 已验证本地素材复用、迟到结果保护和项目切换。手动选择标记使用 SavedStateHandle，不能保证强行停止并全新启动后仍保留。尚缺真实同场双入口并发下载计数、强停后外部深链重入的连续走查。
- #92、#98 复测手势与适配控件，#95 复测 Debug Fake 重试后绑定素材，#97 复测项目与回放复用。#94 设置摘要与全屏缩放、#96 旧结果页错误提示、#99 模板百分号及帧率展示尚未逐项人工复验。未进行 TalkBack、软键盘遮挡与 2.0 字体全页面走查。保留 #107 和 #108 待验收。
