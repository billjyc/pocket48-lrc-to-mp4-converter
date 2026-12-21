# UE-04 独立代码审查报告

- 审查方式：独立审查子 Agent 对 `codex/ue-04-unified-timeline` 未提交改动进行只读审查；随后由实施者按发现逐项修复并补充测试，再进行复审。
- 审查范围：Issue #102 / TECH.md §3 / ACCEPTANCE T1–T3 相关全部生产代码、测试与证据。
- 结论：**无 P0/P1 阻塞问题；首轮 P1×2、P2×5 已全部修复并回归；P3 可改进项已处理主要部分，剩余为测试覆盖/环境说明。**

## 1. 首轮审查发现与处理

| 级别 | 位置 | 问题 | 处理 | 状态 |
| --- | --- | --- | --- | --- |
| P1 | `ExoVideoPlayer.kt` 原 `pendingSeekUs` / `currentPositionUs()` | 用请求目标遮蔽真实位置，使 `ExoVideoPlayerTest` 的 seek 精度断言可能假通过；若 seek 不触发 discontinuity 且偏离 >150ms 时间轴可能长期停在目标 | 移除播放器位置遮蔽，`currentPositionUs()` 始终返回真实位置；将 seek 平滑移入 `RunVideoPlayback` 的 settle 屏障（目标容差 20ms，90 帧超时回退）。`ExoVideoPlayerTest` 恢复真实落点断言并在模拟器/真机复跑 11/11 通过 | **已修复** |
| P1 | `ExoVideoPlayer.kt` / 宿主 | `@Singleton` 播放器从不 `release`，离开编辑器后解码器/音频焦点长期驻留 | `MainActivity.onDestroy()` 调用 `videoPlayer.release()`；单例支持释放后重新 `load`（已有 `releaseAllowsThePlayerToBeRecreatedOnTheNextLoad` 验证） | **已修复** |
| P2 | `EditorPlayback.kt` `updateClip` | 定位预览期间编辑导出区间会被 `state.clip` 覆盖，横幅仍显示高光但目标是导出区间 | `previewOwner != null` 时忽略 `updateClip` 导出区间更新；新增 `EditorPlaybackTest.locatePreviewIsNotOverwrittenByExportRangeUpdates` | **已修复** |
| P2 | `EditorWorkspaceScreen.kt` 区域编辑恢复 | 工作台用 `state.durationUs` 恢复播放，显式短时长且播放头在原片尾部时会被重置回 0，与全屏口径不一致 | 改为 `state.playbackDurationUs` | **已修复** |
| P2 | `WorkspaceTimeline.kt` | 平移/缩放每个指针事件触发刻度文字重测；播放头绘制阶段仍可能重复测量 | 新增 `TimelineTickCache` 按刻度集合/标签缓存 `TextLayoutResult`，测量移入绘制阶段缓存复用；播放推进期间刻度不变不重复测量 | **已修复** |
| P2 | `WorkspaceTimeline.kt` | 2.0 字体下 10sp 刻度放大到约 24dp 压到密度柱/选区 | 刻度视觉字号限制为系统字体最多 1.4 倍（`MAX_TICK_FONT_SCALE`） | **已修复** |
| P2 | `EditorScreen.kt` 保存位置 | 定位预览中退后台/杀进程会保存片段内位置，重开无法恢复首次锚点 | `EditorPlayback.savedPositionUs()` 预览时返回锚点位置，保存/防抖/ON_STOP 全部使用；新增 `savedPositionUsesAnchorWhileTemporaryPreviewIsActive` | **已修复** |
| P3 | `EditorPlayback.kt` `previewOwner = owner ?: previewOwner` | 手动片段/区间预览（owner=null）不会清除上次定位 owner | 改为 `previewOwner = owner` | **已修复** |
| P3 | `EditorScreen.kt` / `EditorWorkspaceScreen.kt` | 重复注册 `onProjectContextChanged` 效果 | 移除 `EditorScreen` 重复效果，仅保留工作台（全屏无法切换项目；页面离开已暂停） | **已修复** |
| P3 | `EditorWorkspaceScreen.kt` / `FullscreenEditorPreview.kt` | 素材加载/暂停/静音逻辑重复 | 抽取 `RunVideoAsset` 共用 | **已修复** |
| P3 | `ProjectTimeline.kt` 注释 | 注释称“可用原片”，但素材失联时保留元数据口径 | 修正注释为“带有效时长元数据的视频素材（失联时保留已保存元数据口径）” | **已修复** |
| P3 | 测试有效性 | 重复加载测试依赖 `Thread.sleep`；VM 密度测试未验证桶分布；未覆盖 TextureView 交接音频 | `ExoVideoPlayerTest` 恢复真实位置断言并新增旧输出面解绑测试；`EditorViewModelTest.timelineDensityUsesAccessibleDurationWhenExplicitOutputIsShort` 验证尾部留言进入最后桶；`UnifiedPlaybackTimelineTest` 覆盖共享播放/时间轴；输出面所有权由真机 `ExoVideoPlayerTest.staleSurfaceDetachDoesNotClearTheNewlyAttachedSurface` 验证 | **部分覆盖**（真实音频听感采集仍为 NOT TESTED，见验收报告） |
| P3 | `EditorViewModelTest` 跨项目视频导入 | 项目切换会取消 `videoWork`，测试主要覆盖取消路径 | 保留取消 + `isOwner()` 归属复核双层防护；取消路径测试 + 现有 VM 项目隔离/时间线生成断言通过 | **已修复（取消路径 + 代码防线）** |

## 2. 复审重点关注点

- `RunVideoPlayback` settle 屏障：正常落点后在 20ms 容差内清除；媒体 Ended/Failed、音轨焦点丢失、超时 90 帧均退出屏障，不会卡死时间轴；`ExoVideoPlayerTest` 真机/模拟器 11/11 通过验证真实落点。
- `EditorPlayback` 状态机：预览锚点、owner、保存位置、跨项目清理、导出区间更新隔离均有 JVM 单测；真机 UI 测试验证连续点击与退出恢复。
- 时间轴缩放/平移/拖头：真机/模拟器 `UnifiedPlaybackTimelineTest` 通过；刻度缓存与字体上限已复测。
- 跨项目隔离：`EditorViewModel` 时间线 generation、视频导入归属、位置保存 projectId 复核 + `onProjectContextChanged` 清理均通过单测与真机 UI 测试。
- 回归：真机 79 项既有 UI/视频区域/AI 工作台回归 + 29 项核心 + 11 项 Exo + 7 项导出常规通过；`Ux05OffsetClipExportTest` 在 PGFM10 上已用 `main` 基线复现相同失败、API31 模拟器 2/2 通过，确认非本轮引入。

## 3. 复审结果（第二轮独立审查）

复审确认首轮 P0/P1/P2 均已有效修复、未见回归；并提出以下补充项，均已处理：

| 级别 | 位置 | 复审发现 | 处理 | 状态 |
| --- | --- | --- | --- | --- |
| P2 | `RunVideoPlayback.kt` seek settle | 只判断 ±20ms，若首帧已越过目标 >20ms 会等待超时后跳变 | 改为“允许合理前进（≤500ms）且不得停在目标之前”；向后 seek 必须落回目标区间；超时改按墙钟 1 秒；结算后取 `max(actual,pending)` 保证单调 | **已修复** |
| P2 | `MainActivity.kt` onDestroy | 配置变更重建也释放单例，可能清掉新页面已绑定播放器 | 仅在 `!isChangingConfigurations` 时 release | **已修复** |
| P3 | `WorkspaceTimeline.kt` | 刻度标签缓存无上限 | 限制 64 条后清理 | **已修复** |
| P3 | `EditorViewModel.kt` deleteCurrentProject | 取消视频任务后未复位 `videoLoading` | 补 `videoLoading = false` | **已修复** |
| P3 | `ExoVideoPlayerTest.kt` | 重复加载断言依赖 `Thread.sleep` | 改为带超时的状态/真实位置等待 | **已修复** |
| P3 | `Ue04EvidenceTest` | 仅截图无断言 | 明确标注为证据采集测试，功能校验由其他测试覆盖 | **说明保留** |
| P3 | `EditorPlayback` 锚点清理未显式 onSeek | 依赖 clip key 变更重启播放器效果 | 播放效果以 `playing/run/clip` 为 key，当前路径已验证；保留实现并记录 | **接受（低风险）** |

复审后再次执行：JVM 全量测试（124 类 / 887 用例）、`:app:assembleDebug`、`:app:assembleDebugAndroidTest`、`:app:lintDebug` 全部通过；真机 PGFM10 复跑核心 29/29、Exo 11/11、证据 5/5、回归 79/79 全部通过。

## 4. 剩余风险

- 无已知 P0/P1/P2 未修复项。
- 真实扬声器听感、完整在线 AI 历史任务手工链路、系统选择器/物理旋转/TalkBack 手工走查未执行，已在验收报告标记 NOT TESTED。
- `ExoVideoPlayer` 失败态不自动重建，需用户重新选择素材或重新进入页面恢复，已作为已知限制记录。
