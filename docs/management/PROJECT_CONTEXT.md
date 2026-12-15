# 项目背景与边界

## 产品
幕刻 · Danmu Studio，Android 本地直播留言视频工具。核心是将带时间戳的留言渲染成 MP4，供剪映使用；支持纯弹幕和与直播视频合成方向。以已批准需求及实际工程为准，不主动扩展成通用剪辑软件。已提出的 AI 高光方向（手机下载/提取音频，服务端 ASR 与 LLM，手机后续剪辑）仅规划，未核实实现；不在 UX-03 当前任务。

## 已核对的工程事实
- 仓库 billjyc/pocket48-lrc-to-mp4-converter，main 基线 0d86fdab5857a720a0c465ce0671aaa171571a25。
- app/build.gradle.kts：namespace com.pockt48.lrc_to_cc_video；minSdk 28，compile/target SDK 37；versionName 1.0/versionCode 1 是构建配置，不是发布证明。
- gradle/libs.versions.toml：Kotlin 2.3.20，AGP 9.4.0，Hilt 2.59.2，Media3 1.11.1；Compose；FFmpegKit min 16KB 6.1.4 依赖用于已有 remux 路径。README 记载 JDK 25/SDK37，实际构建环境以本地证据为准。
- README 的早期默认值、工作台标签与当前 UX 可能不一致，列入 #5 待源码核对，不直接以 README 推导当前行为。

## 原则
保护现有导出、草稿、模板、下载、预览、同步功能；仅当前任务授权范围内由 TRAE 实施。产品关键决策须用户确认。管理文件不覆盖历史设计或验收记录。不得将样例当真实 VERIFIED。
