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

## 决策索引

优先使用用户明确批准的现行契约，不复制一份可漂移的决策表。

1. [Rev.2.2 Final Patch 3](../optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md)：R2.1.1 冲突条款的最终冻结补丁。
2. [Registry 序列化批准规范](../optimization/ux-03-03-b-01-closeout/02-registry-serialization-final-proposal.md)：仅补足 §4.7.3，状态 DECIDED（2026-12-15），其余待决保留。
3. [R2.1.1 实施方案](../optimization/ux-03-03-b/02-implementation-design-r2.1.1.md)：未被补丁覆盖的实现与依赖；旧伪码不得覆盖 Final Patch。
4. R2.1.1 决策日志 D-001–D-042/PD-1–PD-6（同目录 04-decision-log-r2.1.1.md）；路径由现行契约引用，未在本轮独立全文复核。

关键索引：Unsupported 前置→环境→防御性匹配→24/25→通用矩阵；PendingDecision 不可执行；五态 CapabilityState 不等同最终权限；两层缓存键隔离；Bootstrap 不自动更新正式 Registry；兼容路径不认定 VERIFIED。

发现冲突时引用条款、记录事实和影响，ChatGPT 提出最小修订，用户批准涉及已冻结规则的改变。管理文档不能自行覆盖契约。
