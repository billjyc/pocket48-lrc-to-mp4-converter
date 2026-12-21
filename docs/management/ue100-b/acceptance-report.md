# UE100-B 验收报告（#105 / #106 / #107）

- 验收对象：Epic #100 集中阶段 UE100-B（统一导出设置 #105、多片段合并导出 #106、旧项目兼容与安全恢复 #107）及 UE-06 实际导出补充验收
- 分支：`feature/ue100-b-export-integration`；基线 `8d19b11`（PR #140 已合入）
- 真机：OPPO PGFM10，Android 16（API 36），Debug 构建；剪映 `com.lemon.lv` 已安装
- 数据与费用：全部 AI 相关使用 Fake/fixture；未登录真实服务、未调用真实付费 ASR/LLM；仅本地真实视频解码/编码与相册/系统播放器/剪映入口验证
- 总体结论：
  - **#105（统一导出设置）通过**：统一入口、内容/范围/交付方式、片段契约、输出规格复用、批量分别导出持久化/部分失败重试/取消/重启恢复全部实现并通过 JVM、Compose 真机、真实导出真机验证。
  - **#106（多片段合并导出，P2 独立记录）通过**：按顺序单次编码合并、重叠保留、非零起点、尾部、弹幕映射、音频统一重编码、异常恢复沿用既有发布/验证链路；JVM 与真机真实合并产物 + ffprobe/ffmpeg 复核通过。
  - **#107（旧项目兼容与安全恢复）通过**：复用既有 v1→v2 幂等迁移、索引修复、损坏/高版本隔离、账号隔离、素材指纹/重新关联与 MP4 展示时长修复；既有相关 JVM 与真机回归全部通过。
  - **UE-06 导出补齐通过**：手动/AI 混合片段、分别/合并、保存重开参数顺序、无效阻止、失败重试均以真实 MP4 与自动化验证。
  - 剩余明确项：真实付费 AI/真实服务链路、iQOO/NOH 其他设备、真实 ENOSPC 强杀合并、真实直播长回放、剪映二次导出、TalkBack 人工走查标记为未验证/阻塞（见 §7）。

## 1. 需求与结论对照

- 逐条验收矩阵（含 #105 E1–E3、#106 J1–J2、#107 11 项与 UE-06 导出项）见 [acceptance-matrix.md](acceptance-matrix.md)。
- 实现与关键决策见 [implementation-report.md](implementation-report.md)。

## 2. 自动化、构建与 Lint

| 层级 | 命令/范围 | 结果 |
| --- | --- | --- |
| 全量 JVM | `./gradlew :app:testDebugUnitTest` | **130 类 / 951 用例 PASS**（0 失败/错误/跳过；基线 931 + 本轮 20） |
| Debug 构建 | `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| AndroidTest 构建 | `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| Lint | `./gradlew :app:lintDebug` | BUILD SUCCESSFUL，**0 errors**；警告为既有基线级检查（仅资源未使用/依赖版本等），本轮无新增功能性错误 |
| 真机新增 UI | `ProjectExportUiTest` | **8 / 8 PASS** |
| 真机证据截图 | `Ue100bEvidenceTest` | **4 / 4 PASS** |
| 真机真实媒体导出 | `Ue07ProjectExportDeviceTest` | **4 / 4 PASS** |
| 真机导出引擎回归 | `CompositionMediaRegressionTest` 2/2、`VideoRegionExportTest` 9/9、`CustomBackgroundExportTest` 2/2、`AiClipExportDeviceTest` 1/1 | **14 / 14 PASS** |
| 真机工作台/片段/端到端 | `UnifiedWorkspaceTest` 7/7、`EditorWorkspaceScreenTest` 11/11、`Ue06EndToEndFlowTest` 1/1、`ClipsPanelWorkflowTest`（若本轮复跑见命令摘要） | 见 `evidence/test-results/summary.txt` |
| 真机旧项目兼容/素材/账号 | `ProjectDraftStoreRecoveryTest` 6/6、`Mp4PresentationDurationDeviceTest` 6/6、`VideoAssetStoreTest` 10/10、`Ai02CacheAndAccountDeviceTest` 4/4 | **26 / 26 PASS** |

### 2.1 已知设备测试限制（非本次功能回归）

`Ux05OffsetClipExportTest`（既有 UX-05 偏移回归）在 OPPO PGFM10 / Android 16 上 `MediaMetadataRetriever.getFrameAtTime(1.7s, OPTION_CLOSEST)` 返回了较早帧，报告纯弹幕红字像素 0；同一产物由宿主机 ffmpeg 全分辨率解码核对：1.0s 红字像素 0、1.7s 红字像素 1000、2.966s 红字像素 1002，内容正确。该现象与我们在合并导出测试中观察到的同设备 `MediaMetadataRetriever` 在 B 帧/CFR 文件上的取帧偏差一致；纯弹幕编码路径本轮未改动，RELEASE-01 已在 NOH-AN00 通过该用例。判定为 OPPO 设备取帧器测试采样限制，未修改该既有测试断言。

## 3. UE-06 实际导出补充验收

| 项 | 结果 | 真实证据 |
| --- | --- | --- |
| 手动片段真实导出 | PASS | `02-separate-1-m1.mp4`（手动尾部片段，720p30，H.264/AAC，1.5s/45 帧，源 20s 红闪映射到输出 0.5s） |
| AI fixture 高光加入剪辑、调整后真实导出 | PASS | `02-separate-2-a1.mp4`（AI 来源+原推荐/调整区间，负偏移弹幕 0.3s 出现，720p30，1.5s/45 帧） |
| 多片段分别导出 | PASS | `02-separate-batch.txt`：批次 2 项均成功、独立唯一文件名、未覆盖 |
| 多片段按指定顺序合并导出 | PASS | `01-concat-composition-720p30.mp4`：顺序 [19,22)→[9,12)→[11,13) 重叠→[28.5,30) 尾部，9.5s/285 帧 |
| 保存重开后按原顺序和参数导出 | PASS | `ProjectExportCoordinatorTest` 队列编解码/重启对账；`Ue06EndToEndFlowTest` 1/1 |
| 无效片段阻止导出 | PASS | `ProjectExportUiTest.selectedInvalidClipBlocksStartAndNamesClipAndReason`；VM/JVM 测试明确输出片段名与原因 |
| 失败片段单独重试 | PASS | `ProjectExportCoordinatorTest`（仅第 2 段重试、成功项不重复写入）；UI 部分失败单项/全部失败重试 |

## 4. 真机真实媒体质量验收

- 设备：OPPO PGFM10（Android 16）；导出链路：真实 `ProjectExportPlanner → ExportRepository → ExportCoordinator → ExportService → Media3ExportEngine` → `ExportArtifactVerifier` → MediaStore 相册发布。
- 证据：`evidence/media/*.mp4`（5 个真实输出）与 `evidence/media/ffprobe-verification.txt`（宿主机 ffprobe 8.1.2 + ffmpeg 全量分析）。

| 文件 | 说明 | 关键核验 |
| --- | --- | --- |
| `01-concat-composition-720p30.mp4` | 4 段合并：非连续/重叠/重排/尾部 + 手动与 AI 混合 + +500ms 偏移 | 1280×720@30、H.264 High + AAC LC 44.1kHz 2ch、285 帧/9.500s、PTS 单调 33.333–33.334ms、完整解码 rc=0、0 黑帧；红闪 1.0/4.0/9.0s 与音频脉冲 RMS 峰值 1.0/4.0/9.0s 对齐；各段弹幕在映射时间出现；边界蓝底正常 |
| `02-separate-1-m1.mp4`、`02-separate-2-a1.mp4` | 分别导出手动尾部片段 + AI 调整片段，-500ms 偏移 | 各 1280×720@30、H.264+AAC、45 帧/1.500s、PTS 单调、完整解码；源 20s/10s 红闪映射到输出 0.5s，音频脉冲同步；a1 弹幕 0s 无/0.6s 出现 |
| `03-source-only-1080p30.mp4` | 原片剪辑 1080p30 [10,12) | 1920×1080@30、H.264+AAC、60 帧/2.000s、完整解码；首帧源 10s 红闪，0.5/1.0s 无弹幕文字；音频脉冲保留 |
| `04-pure-danmu-720p30.mp4` | 纯弹幕 720p30 [0,2) | 1280×720@30、仅 H.264 无音频轨、60 帧/2.000s、完整解码；绿幕背景；0.3s 无文字、0.7s 出现弹幕 |
| `05-long-video-mid-tail-concat-720p30.mp4` | 30 分钟夹具中段 [15:00,15:02) + 尾部 [29:58,30:00) 合并 | 1280×720@30、H.264+AAC、120 帧/4.000s、完整解码、0 黑帧、PTS 单调 |

- 系统相册播放：将 `01` 推送到 `/sdcard/Movies` 并经 MediaStore `ACTION_VIEW` 打开，前台为 OPPO 系统视频播放器 `com.heytap.yoli/SysVideoPlayActivity`，显示 `00:02 / 00:10` 与弹幕画面（截图 `evidence/screenshots/05-gallery-playback.png`）。
- 剪映导入：经 `ACTION_SEND video/mp4` 导入剪映，进入 `com.lemon.lv/...EditActivity`，显示 720P、时间线片段与时长（截图 `evidence/screenshots/06-jianying-import.png`）；未在剪映内继续编辑或二次导出。
- 音量/响度与帧间重复：夹具为静态色块+周期红闪/音频脉冲标记素材，相邻静态帧相同属源特性；以帧数、PTS、边界颜色与标记同步判定，无异常丢帧/多帧/黑帧。未重新跑 RELEASE-01 全量性能矩阵。

## 5. 视觉与交互检查

证据截图：`evidence/screenshots/01`–`04`（脱敏夹具）。

- 导出入口清晰：顶栏导出按钮打开统一设置面板。
- 模式/范围/交付不混淆：内容、范围、合并/分别分层展示，仅展示可执行选项；无片段时不显示所选片段，无弹幕不显示纯弹幕。
- 片段数量/顺序/总时长/文件数清晰：摘要行与合并确认列表（序号、标题、起止、时长、合并时长、合成方式、规格、文件名）完整。
- 不重复设置控件：规格调整复用既有 `OutputSpecOverlay`，面板内无第二套分辨率/帧率/背景/布局/弹幕编辑。
- 错误与重试可见：无效片段在设置面板展示具体片段与原因并禁用开始；批量部分失败在当前面板展示失败原因、单项重试与全部失败重试。
- 小屏/大字体/浅色：360dp、1.3 字体、浅色主题截图（`04-export-settings-compact-light.png`）显示内容、摘要与主操作可达；`ProjectExportUiTest.narrowLargeFontSheetAndStartActionRemainReachable` 验证 1.6 字体下开始/关闭可达。
- 系统 Insets/软键盘：面板使用 `imePadding()` + `navigationBarsPadding()` 与内部滚动；未在真机做人工软键盘遮挡走查（已有可达性自动测试）。

## 6. 旧项目兼容与安全恢复结果

- 既有 `ProjectDraftStoreRecoveryTest` 6/6 真机通过：旧 v1 多项目独立切换与重启恢复、同名不同来源、无 ID 绑定、损坏隔离、高版本只读、三阶段迁移中断重试、tombstone 防复活、片段提交/重排/选择/AI 元数据重启恢复。
- 既有 JVM 全量通过：`ProjectDraftRecordRulesTest`、`ProjectDraftStoreCompatTest`、`CustomTemplateStoreCompatTest`、`ProjectClipRulesTest`、`AiWorkspaceViewModelTest.legacyIndependentTaskRestoresReviewedAdjustmentsOnlyForOwnerWithoutUploadsOrCreation` 等。
- 真机素材/指纹/账号：`Mp4PresentationDurationDeviceTest` 6/6、`VideoAssetStoreTest` 10/10、`Ai02CacheAndAccountDeviceTest` 4/4。
- 未引入清空用户数据逻辑；迁移失败保留可重试日志与备份。

## 7. 未验证事项与阻塞

- **NOT TESTED**：真实付费 AI 分析/真实云端服务（按约束零真实请求）；真实直播长视频素材（使用 30 分钟合成夹具）；剪映内二次编辑/导出；TalkBack 人工语音与软键盘人工遮挡走查；真实 ENOSPC/发布前强杀合并任务。
- **BLOCKED**：iQOO Neo 10、HUAWEI NOH-AN00 等设备本轮未连接，仅 OPPO PGFM10 真机。
- **已知限制**：OPPO API36 `MediaMetadataRetriever` 在既有 `Ux05OffsetClipExportTest` 上的取帧偏差（产物经宿主机 ffmpeg 核验正确，见 §2.1）。
