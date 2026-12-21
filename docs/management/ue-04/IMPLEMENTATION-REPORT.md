# UE-04 / Issue #102 实施报告：统一播放器、项目时间轴与高光定位

- Epic：#100；Issue：[#102](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/102)
- 分支：`codex/ue-04-unified-timeline`（独立 worktree `/Users/xli62/AndroidStudioProjects/Lrctoccvideo-ue04`，基于 `origin/main` `ce5cb57`，未改动主工作区）
- 依据：Issue #102、`docs/design/ue100/TECH.md §3`、`ACCEPTANCE.md` T1–T3、`README.md`、`design/brand/brand-guidelines.md`、UE-03 实施/验收报告
- 范围：统一播放器生命周期与共享播放状态、统一项目时间基准与时间轴交互、AI 高光/章节与手动片段定位、跨项目隔离、自动化测试与真机验收。未实施 #103（AI 面板完整内嵌授权/进度/结果）、#104（片段 CRUD）与 #105/#106 导出队列/合并。

## 1. 实现摘要

1. **统一时间基准与时长口径**
   - 新增 `domain/model/ProjectTimeline.kt`：
     - `ProjectDurationPolicy` 统一输出时长与可浏览/可定位时长。自动输出时长：有视频时长元数据时以原片时长为基准，否则沿用留言末条 + 3 秒尾段；显式时长只约束输出；可访问时长取输出时长、原片时长、留言有效时长最大值，允许访问原片尾部。
     - `PrepareExportUseCase` 改用同一 `ProjectDurationPolicy`，消除编辑器、预检与导出计划在原片长于留言时的时长不一致；偏移仍只在 `VideoStyle.timeline` 应用一次。
     - `TimelineViewport` 统一时间↔像素换算、逆变换 clamp、固定焦点缩放、单指平移、定位自动揭示与刻度计算。
     - `ProjectLocator` 统一高光/章节毫秒→微秒换算（半开区间 `[start,end)`）、溢出/越界/原片/素材指纹校验与手动片段校验。
   - `EditorUiState.durationUs` 保持输出口径不变，新增 `playbackDurationUs` 供播放、时间轴、定位与可访问范围使用；`EditorViewModel` 的时间轴密度按可访问时长计算并在视频到达/移除/替换后刷新。

2. **统一播放器与生命周期**
   - `EditorPlayback` 保留单一共享播放状态，并新增临时定位预览协议：
     - 首次定位记录锚点（位置、播放意图、选区、标签、项目/素材归属）；连续点击高光/章节/片段仅更新目标；
     - 播放到区间末尾自动停止；`exitPreview()` 恢复首次锚点；用户主动拖动/点击时间轴会取消临时预览但不恢复旧锚点；
     - 定位预览期间编辑导出区间不会覆盖当前定位目标；`savedPositionUs()` 在预览期间持久化首次锚点，避免进程重建恢复到片段内部；
     - 项目或可用素材上下文变化时自动丢弃旧项目定位预览并恢复锚点位置、暂停播放，防止旧项目高光/播放器状态污染当前项目。
   - `ExoVideoPlayer`：
     - 同一素材重复 `load` 幂等，不再因工作台↔全屏交接重载归零；不同素材切换先暂停并重置状态；失败态允许重试；
     - `currentPositionUs()` 始终返回解码器真实位置；
     - `attachSurface`/`detachSurface(owner)` 带输出面所有权，旧页面销毁回调不会清掉新页面刚绑定的画面；显式释放包装 `Surface`；
     - 启用 ExoPlayer 媒体音频焦点与 becoming-noisy 处理；`play/pause` 同步更新播放意图；
     - `MainActivity.onDestroy()` 释放单例播放器资源（重建后可重新 load）。
   - `RunVideoPlayback`：
     - load 后等待 Ready 再 seek/play，丢弃未就绪期间的旧位置；
     - 播放开始时设置 seek settle 屏障（含超时回退），避免解码器未落点前旧位置回写时间轴；
     - 离开前台暂停并同步暂停时间轴，回到前台默认保持暂停；音频焦点丢失/耳机拔出同步暂停；
     - 媒体播完按项目末尾收敛并暂停；播放失败通过预览横幅提示，不崩溃；
     - `RunEditorPlayback` 帧时钟在后台暂停、恢复后重新以当前帧时间为基准，不把后台时长计入进度。
   - 提取 `RunVideoAsset` 供工作台与全屏共用素材加载/暂停/静音逻辑；`AiPreviewScreen`、`AiReviewScreen` 增加后台暂停与按所有权解绑输出面。
   - `EditorScreen` 进入/退出全屏前先 detachSurface；离开工作台/全屏页面暂停播放；时间轴与全屏共享同一 `EditorPlayback`。

3. **统一项目时间轴**
   - `WorkspaceTimeline` 升级为可缩放/平移项目时间轴：
     - 点击精确跳转；拖动播放头按帧合并 seek、松手精确落点；非播放头区域单指平移；双指以固定焦点缩放；定位跳转自动揭示目标；
     - 导出区间按输出时长口径绘制，可访问时长超出输出范围的部分保持遮罩；
     - 留言密度按项目时间映射并随可见窗口缩放；刻度文字布局按标签缓存，字体随系统放大但限制 1.4 倍视觉上限；播放头在 Canvas 绘制阶段读取 `playback.timeUs()`，不触发整页重组；
     - 语义保留并新增可见窗口描述与 ±1 秒/逐帧无障碍动作。
   - 全屏预览加入同一 `WorkspaceTimeline` 与预览横幅；播控时间文本/滑块拆分为独立小组件，避免逐帧重组整条播控栏。

4. **AI 高光/章节与手动片段定位**
   - `AiPanel` 在当前项目/账号/素材绑定一致且存在结果时展示「高光与章节定位」只读列表；点击通过 `EditorUiState.resolveAiLocate` 校验后定位共享主播放器；素材不可用时禁用并提示，不触发网络、登录、上传或付费。
   - 剪辑面板片段行新增定位按钮，经 `resolveClipLocate` 校验片段区间与素材引用后预览；素材失效/区间越界显示就地错误且不改变编辑位置。
   - 预览横幅显示当前目标与「退出预览」，预览错误就地展示；工作台返回键优先退出临时预览（遵循 README 返回顺序）。

5. **跨项目/异步隔离**
   - `EditorViewModel`：
     - 时间线计算引入 generation + 项目/草稿归属复核，旧计算不得写入新项目；
     - 视频导入/重新关联捕获项目归属，切换项目取消任务且迟到结果不写回新项目；进度回调同样校验归属；
     - 草稿播放位置保存改为携带 projectId 并在落盘前复核，旧项目位置不得写入新项目；
     - 删除项目/切换草稿时清理视频任务与加载状态。

## 2. 修改文件清单

### 生产代码

| 文件 | 职责与改动 |
| --- | --- |
| `domain/model/ProjectTimeline.kt`（新增） | `ProjectDurationPolicy`、`TimelineViewport`、`LocateKind/Target/Resolution`、`ProjectLocator` |
| `domain/usecase/PrepareExportUseCase.kt` | 使用统一 `ProjectDurationPolicy` 计算导出时长 |
| `ui/editor/EditorUiState.kt` | `durationMs` 改走统一策略；新增 `playbackDurationUs` |
| `ui/editor/EditorPlayback.kt` | 预览锚点/连续点击更新/退出恢复、定位保持、保存锚点、跨项目上下文清理、帧时钟后台暂停与恢复基准修正 |
| `ui/editor/RunVideoPlayback.kt` | 等待 Ready、seek settle 屏障、后台/焦点暂停、结束收敛、失败提示、`RunVideoAsset` 共用绑定 |
| `ui/editor/VideoPlayer.kt` | 状态新增 `playWhenReady`；`detachSurface(owner)`；`PauseVideoOnBackground` |
| `data/video/ExoVideoPlayer.kt` | 幂等加载、真实位置、输出面所有权、Surface 释放、音频焦点/becoming-noisy、同步播放意图、失败可重试 |
| `data/video/VideoSurfaceLayer.kt` | 按所属 TextureView 解绑，避免跨页面误清理 |
| `ui/editor/EditorScreen.kt` | 播放时长口径、会话暂停、页面切换位置保存锚点、全屏先 detachSurface |
| `ui/editor/FullscreenEditorPreview.kt` | 共用 `RunVideoAsset`、加入统一时间轴与预览横幅、播放时长口径 |
| `ui/editor/EditorWorkspaceScreen.kt` | 接入片段/AI 定位回调、预览横幅、播放时长口径、区域编辑恢复播放口径、上下文清理 |
| `ui/editor/EditorWorkspacePanels.kt` | 片段行定位按钮 |
| `ui/editor/AiPanel.kt` | 新回调与高光/章节定位只读区域（无副作用） |
| `ui/editor/EditorTimelineLocate.kt`（新增） | AI/片段定位解析与 `EditorPlayback.applyLocate` |
| `ui/editor/WorkspaceTimeline.kt` | 视口缩放/平移/拖头按帧 seek/点击定位/揭示；刻度缓存与字体上限；预览横幅 |
| `ui/ai/AiPreviewScreen.kt`、`ui/ai/AiClipExportScreens.kt` | 后台暂停、按所有权解绑输出面、共用幂等加载 |
| `MainActivity.kt` | 宿主销毁时 release 播放器 |
| `res/values/editor_workspace_strings.xml` | 时间轴窗口、退出预览、定位标签与错误文案 |

### 测试

| 文件 | 覆盖 |
| --- | --- |
| `app/src/test/.../domain/model/ProjectTimelineTest.kt`（新增） | 视口换算/缩放/平移/揭示/刻度；时长策略；长原片尾段；±500ms 偏移只应用一次且预览导出一致；定位半开区间/溢出/越界/素材校验 |
| `app/src/test/.../ui/editor/EditorPlaybackTest.kt`（新增） | 锚点记录/连续点击/末尾停止/退出恢复播放意图；用户 seek 取消预览；`updateClip(null)`；定位不被导出区间覆盖；预览中保存位置取锚点；跨项目上下文清理 |
| `app/src/test/.../ui/editor/EditorUiStateDurationTest.kt` | 长原片尾部、显式短时长只约束输出、留言长于原片可浏览 |
| `app/src/test/.../ui/editor/EditorViewModelTest.kt` | 长原片+偏移预览/导出同口径；短输出时长下时间轴密度按可访问时长；切换项目时视频导入不写新项目；旧项目保存位置忽略 |
| `app/src/androidTest/.../ui/editor/UnifiedPlaybackTimelineTest.kt`（新增） | 时间轴点击/拖头/无障碍动作；双指缩放/平移/缩放后点击映射；AI 高光/章节定位与退出恢复、跨项目隔离、素材不可用禁用；片段定位/失效素材错误；全屏共享时间轴与播放状态 |
| `app/src/androidTest/.../ui/editor/PlaybackLifecycleTest.kt`（新增） | 前后台切换暂停视频与帧时钟、恢复前台不自动播放、位置不跳变 |
| `app/src/androidTest/.../ui/editor/Ue04EvidenceTest.kt`（新增） | 证据截图采集（AI 定位、片段定位、全屏时间轴、缩放时间轴、30:10 尾部） |
| `app/src/androidTest/.../data/video/ExoVideoPlayerTest.kt` | 同素材重复加载不重置；快速连续 seek 与 Ready 前 seek 真实落点；旧输出面解绑不影响新输出面 |

### 文档与证据（`docs/management/ue-04/`）

- `IMPLEMENTATION-REPORT.md`、`ACCEPTANCE-REPORT.md`、`REVIEW-REPORT.md`
- `evidence/screenshots-device/`：真机 PGFM10 UI 截图（7 张）
- `evidence/screenshots/`：模拟器交叉验证截图（6 张）
- `evidence/test-results/`：JVM/Lint/构建汇总、真机与模拟器原始仪器化输出、设备信息、基线对照日志

## 3. 关键技术决策

1. **输出时长与可访问时长分离**：保留既有 `durationMs/durationUs` 作为导出/区间校验口径，新增 `playbackDurationUs` 作为浏览/定位口径；显式短时长不再限制浏览原片尾部，导出一致性由统一 `ProjectDurationPolicy` 保证。
2. **真实位置与 seek 平滑分离**：`VideoPlayer.currentPositionUs()` 只返回解码器真实位置，使 VFR/连续 seek 精度测试保持有效；`RunVideoPlayback` 自己维护 seek settle 屏障（90 帧超时回退），在解码器落点前保持时间轴目标。
3. **临时定位预览与导出区间预览统一锚点模型**：同一 `EditorPlayback` 承载两种预览，区分 owner 标记；定位预览独立于导出区间编辑，退出时恢复位置、播放意图与选区。
4. **跨项目隔离三层防护**：`resolveAiLocate`/`resolveClipLocate` 归属校验、`EditorPlayback.onProjectContextChanged` 清理旧目标并恢复锚点、`EditorViewModel` 异步任务 generation/owner 复核。
5. **表面输出面所有权**：`detachSurface(owner)` 仅解绑自身绑定；配合进入/退出全屏前主动 detach，解决新旧页面销毁顺序竞争导致的黑屏/误清理。
6. **不扩大范围**：AI 面板仅增加只读定位区域，不嵌入授权/上传/进度（#103）；片段仅支持已有只读列表的定位预览，不新增增删改排（#104）。

## 4. 构建与自动化测试结果

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| JVM 单元测试 | `./gradlew :app:testDebugUnitTest` | 124 类 / 887 用例全部通过，0 失败/错误/跳过 |
| Debug APK | `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| Debug AndroidTest APK | `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| Lint | `./gradlew :app:lintDebug` | 0 errors，121 warnings，1 hint（既有类型，无新增功能性告警） |

真机（OPPO PGFM10，Android 16，脱敏信息见证据）仪器化测试：

- 核心 UE-04/工作台 6 类 **29/29 PASS**（含 `UnifiedPlaybackTimelineTest` 6、`PlaybackLifecycleTest` 1、`UnifiedWorkspaceTest` 7、`EditorWorkspaceScreenTest` 11、`ExportRangeControlsTest` 2、`FullscreenPreviewZoomTest` 2）
- `ExoVideoPlayerTest` **11/11 PASS**
- 证据采集 `Ue04EvidenceTest` **5/5 PASS**
- 既有回归 10 类 **79/79 PASS**
- 导出常规回归 `PureDanmuWithVideoTest` + `Mp4PresentationDurationDeviceTest` **7/7 PASS**
- 主应用冷启动冒烟 PASS（COLD 493ms，无崩溃日志）

交叉验证（Android 12/API31 模拟器，不计入真机验收）：

- 核心 29/29、Exo 11/11、回归 79/79、证据 5/5、`Ux05OffsetClipExportTest` 2/2 全部通过。

已知非本轮问题：`Ux05OffsetClipExportTest` 在 PGFM10 Android 16 上 2 项失败（1.7s 帧红像素 0、末帧 1002）；已在同设备用 `main` 基线 APK（SHA-256 `a30990bc…`）复现完全相同失败，同用例在 API31 模拟器 2/2 通过。判断为既有设备/系统取帧时点差异，非 UE-04 引入；详见 `ACCEPTANCE-REPORT.md`。

## 5. 已知风险与限制

- `ExoVideoPlayer` 仍为进程单例；本轮在 `MainActivity.onDestroy()` 释放资源，进程存活期间跨页面保留实例（便于全屏交接同一音轨/位置）；若未来多 Activity 并存需改为引用计数或页面作用域。
- 播放器进入 Failed 后不自动重载，仅显示错误横幅；用户需重新选择/重新关联原片（或重建页面）恢复。
- 时间轴视口缩放/平移会重组 `WorkspaceTimeline` 以更新无障碍窗口描述；刻度测量已缓存、播放头留在绘制层，但未在低端机做帧率基准。
- `Ux05OffsetClipExportTest` 在 PGFM10 Android 16 的既有失败未在本轮修复（属于导出取帧/系统差异，超出 UE-04 范围），已留存基线与模拟器对照证据。
- AI 面板只展示已绑定结果的高光/章节定位，完整授权、后台进度、结果内嵌仍属 #103；片段增删排序/编辑仍属 #104。

## 6. 未验证事项

- 真实在线 AI 服务（登录/上传/ASR/LLM/付费）：按规则不触发，标记 **NOT TESTED / 不适用**；AI 定位使用本地夹具状态验证。
- 真机系统文件选择器/真实直播回放入口的完整手工链路：本轮未重复执行（沿用 UE-03 既有回归），标记 **NOT TESTED**。
- 真机实际扬声器听感双音频验证：未录音采集；通过真实 ExoPlayer 单例、输出面所有权、生命周期暂停与 `PlaybackLifecycleTest`/`ExoVideoPlayerTest` 验证，听感人工验证标记 **NOT TESTED**。
- 真机物理旋转与 TalkBack 语音走查：本轮未执行（沿用 UE-03 记录与 Compose 宽布局/语义测试），标记 **NOT TESTED**。
- 完整 UI 导出流程（相册发布/长片编码）本轮未重跑；执行了真实导出引擎 `PureDanmuWithVideoTest` 与既有导出测试回归，UI 全流程沿用 UE-03 证据。

## 7. 为 UE-05 / UE-06 提供的接入点

- **UE-05（#103）**：`EditorUiState.resolveAiLocate(ai, startMs, endMs, title, kind)` + `EditorPlayback.applyLocate` 可直接供内嵌 AI 结果列表复用；定位只要求项目/账号/素材绑定一致，不触发任何网络/付费；临时预览横幅与退出锚点已就绪。
- **UE-06（#104）**：`ProjectLocator.clipRange`、`resolveClipLocate`、`EditorPlayback.previewLocate` 可复用于可编辑片段列表的预览；`EditorPlayback` 的锚点/播放意图/选区保存语义可直接承接 PreviewRange/SaveClip/CancelEdit；`savedPositionUs()`/`onProjectContextChanged()` 已处理项目切换与重建。
- 新增片段/高光定位请继续通过 `ProjectLocator` 与 `EditorPlayback`，不要直接操作播放器或写回 `EditorUiState` 的高频位置。
