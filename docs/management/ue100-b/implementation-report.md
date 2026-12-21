# UE100-B 实施报告：统一导出、多片段合并及旧项目兼容（#105 / #106 / #107）

- 分支：`feature/ue100-b-export-integration`
- 基线：`origin/main` `8d19b11`（PR #140 / UE-06 已合入）
- 范围：集中完成 UE-07 / #105、UE-08 / #106、UE-09 / #107，并补齐 UE-06 实际导出文件验收
- 约束遵循：未修改 applicationId / 签名配置；未修改 Backend、OSS 或生产服务；未调用真实付费 AI；未实现 #108 旧入口清理；未重构播放器、片段数据模型与统一工作台；未替换生产渲染引擎（继续使用 Media3 Transformer 1.11.1）

## 1. 实现摘要

### 1.1 UE-07 / #105 统一导出设置

- 工作台顶栏「导出」入口收口为统一导出设置面板（`ProjectExportSheet.kt`），不再直接跳过设置提交。
- 导出内容按实际能力显示：纯弹幕（需可用留言）、完整合成（需支持合成的可用原片）、原片剪辑（仅原片+原声，清空弹幕、关闭背景装饰并等比适应留黑边）。
- 导出范围：全片、指定区间（仅存在非全片区间时）、所选片段；片段选择直接读取 UE-06 的 `EditorUiState.clipExportContract()`，不维护第二套选择状态。
- 存在无效选中片段时禁用提交，逐条展示具体片段标题与原因；空选择、无效区间、帧率未授权等均给出可读原因。
- 输出规格通过既有 `OutputSpecOverlay` 调整并回写项目，不新增重复的分辨率/帧率/背景/布局/弹幕设置控件；声音、输出目录、文件命名摘要复用项目样式与默认输出设置。
- 单段导出（全片/区间/所选单片段）继续复用 `ExportRepository` / `ExportCoordinator` / `ExportService`；普通全片导出能力保持不变。
- 多个所选片段分别导出新增 `ProjectExportCoordinator` + `ProjectExportQueueStore`：
  - 批次以 `projectId` 持久化（`ProjectExportQueueCodec`），冻结样式、已偏移时间线、片段区间、命名、输出规格、素材 ID/指纹等独立参数快照；
  - 每项记录状态、进度、失败原因、可重试标记、任务 ID、已发布 URI；串行复用单编码器入口；
  - 部分失败不阻断后续片段；已成功项保持终态不重复写入；支持失败片段单独重试或仅重试全部失败项；
  - 取消标记未开始项并取消运行中项，覆盖「提交后 taskId 回写前取消」窗口；
  - 进程重启后先恢复 `ExportJournal` 再对账：已结束项映射真实终态，Running/Pending 项转为可重试失败，不自动重复导出；
  - 切换项目时按项目加载/隔离队列；手动片段不构造假账号或假 jobId。
- 批量面板在当前视口展示失败原因、单项重试、全部失败重试、取消、已保存文件打开与最终完成状态。

### 1.2 UE-08 / #106 多片段合并导出

- 在所选片段 ≥2 且有效时提供「合并为一个」交付选项；分别导出与合并导出共用同一 `ProjectExportPreviewItem` 顺序、区间、内容模式与参数快照。
- 合并确认页展示：片段数量、用户排列顺序、各片段起止与时长、合并总时长、合成方式、输出规格、输出文件名，确认后提交单个导出任务。
- 领域模型 `ConcatenatedPlan`：
  - 按用户列表顺序累计偏移，重叠片段按顺序重复保留，不去重、不合并；
  - 总帧数按 `ceil(sum(D) × fps / 1e6)` 一次计算，不逐段向上取整累加；
  - 提供全局输出 PTS → 片段索引/源项目时间映射。
- 渲染实现（`Media3ExportEngine.encodeConcatenated`）：
  - 复用 Media3 Composition，单次打开输出编码器与 muxer，不拼接压缩文件、不生成中间 MP4、不切换 FFmpeg；
  - 视频序列放置多个裁剪后的 `EditedMediaItem`，每项保留 `Crop`、`FrameCache(2)`、`PreviousFrameEffect` 预滚与首帧保持；
  - 音频序列按相同顺序放置裁剪项并关闭 `transmuxAudio` 统一重编码 AAC，合并边界不直接透传压缩包；
  - 弹幕层 `ConcatenatedDanmuOverlay` 按全局输出 PTS 映射到对应片段源时间，并为每段重建独立 `CommentRenderer` 与 keepContext 上下文；
  - 弹幕偏移只在构建项目时间线时应用一次，导出阶段不再重复施加。
- 关键修复（真机验收发现）：
  - `PreviousFrameEffect` 增加 `outputStartUs`，补偿 Media3 多 item 序列下输入 PTS 已带累计偏移、输出 PTS 必须回到全局时间轴；
  - 实现 `getDurationAfterEffectApplied(durationUs) = durationUs - preRollUs`，避免视频 item 展示时长把预滚算入序列偏移导致后续段整体后移与截断（单段路径同时保持既有首帧/偏移语义）。
- 异常恢复：合并失败/取消沿用 `ExportCoordinator` 产物验证与相册发布链路，未通过 `ExportArtifactVerifier` 的产物不发布；失败清理临时文件，已发布成功作品不回滚；合并失败不影响普通导出与分别导出。

### 1.3 UE-09 / #107 旧项目兼容与安全恢复

- 复用既有 v1/v2 草稿升级、`ProjectDraftRecordRules`、`ProjectDraftStore` 迁移日志（prepared → manifestCommitted → indexed）与 `repairIndex`：
  - 旧 v1 无 revision/clips、无 ID、同名不同来源、损坏清单隔离、未知高版本只读、tombstone 防复活、三阶段迁移中断重放与重复迁移幂等均有既有实现与测试覆盖；
  - 旧片段缺少 `origin / originalRange / sourceResultVersion` 时按 `recommendationRef` 推导来源并保留区间/选择/顺序；损坏可选字段安全忽略；
  - 旧 AI 独立任务按账号作用域恢复，不跨账号泄漏、不自动重新提交历史 AI 任务；审核与调整区间保留；
  - 旧素材按指纹/重新关联与复用逻辑保留，RELEASE-01 的 MP4 展示时长与指纹兼容（`fingerprintDurationUs`）已有实现与真机回归；
  - 未新增清空用户数据的逻辑。
- 本轮新增/复用验证：`ProjectDraftStoreRecoveryTest` 6/6、`ProjectDraftRecordRulesTest`、`ProjectDraftStoreCompatTest`、`AiWorkspaceViewModelTest.legacyIndependentTaskRestoresReviewedAdjustmentsOnlyForOwnerWithoutUploadsOrCreation`、`Mp4PresentationDurationDeviceTest` 6/6、`VideoAssetStoreTest` 10/10、`Ai02CacheAndAccountDeviceTest` 4/4 全量/定向通过。

### 1.4 UE-06 导出验收补齐

- 通过真实 `EditorViewModel` / `EditorWorkspaceScreen` / `ExportRepository` / Media3 引擎验证：
  - 手动片段、AI fixture 高光（含审核调整区间）真实导出；
  - 多片段分别导出与按顺序合并导出；
  - 保存重开后按原顺序与参数快照导出（单测 + App 重启对账测试）；
  - 无效选中片段阻止导出并指出具体片段；
  - 失败片段单独重试且已成功文件不重复提交；
  - 正/负弹幕偏移、非连续/重叠/重排、尾部片段、长视频中段与尾部片段均输出真实 MP4 并经 ffprobe/ffmpeg 复核。

## 2. 修改文件清单

### 生产代码

| 文件 | 改动 |
| --- | --- |
| `domain/model/ProjectExportModels.kt`（新增） | `ExportContent/ExportScope/Delivery`、导出预览/批次/项/快照模型、`ConcatenatedPlan`、命名规则 |
| `domain/usecase/ProjectExportPlanner.kt`（新增） | `ProjectExportRules` 纯规则 + 规划器（预览、可用模式、单段/批量/合并计划、快照重建与素材复核） |
| `domain/model/ExportPlan.kt` | 增加 `concatenation` 字段与 `concatenated` 判定 |
| `domain/usecase/PrepareExportUseCase.kt` | 增加可选 `explicitDurationUs` 以支持合并总时长校验，既有调用语义不变 |
| `data/export/ProjectExportQueueCodec.kt`（新增） | 批次队列与冻结快照 JSON 编解码 |
| `data/export/ProjectExportQueueStore.kt`（新增） | 文件/内存持久化实现 |
| `data/export/ProjectExportCoordinator.kt`（新增） | 批量分别导出队列执行器：串行、失败隔离、单项/全部重试、取消、重启对账 |
| `data/export/engine/Media3ExportEngine.kt` | 新增多片段合并编码路径（Composition 多 item 视频/音频序列 + 合并弹幕层） |
| `data/export/engine/PreviousFrameEffect.kt` | 支持序列输出起点偏移与扣除预滚后的实际展示时长 |
| `data/export/ExportCoordinator.kt` | 合并计划固定走 Media3 引擎 |
| `di/EditorModule.kt` | 提供队列存储、导出作用域与协调器 |
| `ui/editor/EditorUiState.kt` | 批量导出状态/错误字段与 UE-07 事件 |
| `ui/editor/EditorViewModel.kt` | 统一导出提交、权限快照复核、批量队列恢复/隔离/重试/取消 |
| `ui/editor/ClipAiImport.kt` | `EditorUiState.projectExportInput()` 统一输入投影 |
| `ui/editor/EditorWorkspaceScreen.kt` | 顶栏统一导出入口、导出设置/合并确认/批量进度底部面板宿主 |
| `ui/editor/ProjectExportSheet.kt`（新增） | 导出设置、合并确认、部分失败恢复 UI 与测试标签 |
| `ui/editor/EditorScreen.kt` | 顶栏导出回调、权限判定与单段/合并跳转渲染页；批量留在工作台显示恢复面板 |
| `res/values/editor_workspace_strings.xml` | 新增统一导出/合并/批量失败文案 |

### 测试

| 文件 | 覆盖 |
| --- | --- |
| `test/.../domain/usecase/ProjectExportPlannerTest.kt`（新增，11 项） | 可用内容/范围/交付方式、无效片段阻止与具体原因、原片剪辑映射、弹幕偏移单次应用、合并顺序/重叠/帧数累计、合并总时长与文件名、批量快照冻结/素材指纹复核、区间校验 |
| `test/.../data/export/ProjectExportCoordinatorTest.kt`（新增，4 项） | 顺序分别导出与部分失败隔离、仅失败重试、取消与提交窗口取消、重启对账幂等、队列编解码往返 |
| `test/.../ui/editor/EditorViewModelTest.kt` | 新增统一全片导出、多片段批量、多片段合并、无效所选阻止、权限快照失效重验 |
| `androidTest/.../ui/editor/ProjectExportUiTest.kt`（新增，8 项） | 入口与可用模式、能力裁剪、无效片段阻止、合并确认顺序/时长/文件名与提交、部分失败可见与重试、输出规格复用、360dp+大字体可达 |
| `androidTest/.../data/export/Ue07ProjectExportDeviceTest.kt`（新增，4 项） | 真实导出：合并 720p30（顺序/重叠/尾部/偏移/音频）、分别导出 manual+AI 混合（负偏移）、原片剪辑 1080p30 + 纯弹幕 720p30、30 分钟长视频中段+尾部合并 |
| `androidTest/.../ui/editor/Ue100bEvidenceTest.kt`（新增，4 项） | 导出设置、合并确认、部分失败、360dp 1.3 字体浅色压缩截图 |
| `androidTest/.../ui/editor/Ue06EndToEndFlowTest.kt`、`ProjectFrameRateViewModelPersistenceTest.kt`、`test/.../EditorCapabilityViewModelTest.kt` | 注入新增规划器/协调器依赖，保持既有测试路径 |

### 文档与证据（`docs/management/ue100-b/`）

- `implementation-report.md`、`acceptance-report.md`、`acceptance-matrix.md`
- `evidence/media/`：5 个真实导出 MP4 + 设备侧元数据文本 + `ffprobe-verification.txt`
- `evidence/screenshots/`：4 张统一导出/合并/部分失败/小屏浅色大字体截图 + 系统相册播放截图 + 剪映导入截图
- `evidence/test-results/summary.txt`

## 3. 关键技术决策

1. **单段沿用旧引擎与任务服务，批量新增独立持久化队列**：避免改动普通导出的既有行为与授权/相册链路；批量项冻结独立参数快照，重启后可恢复且不受后续编辑影响。
2. **合并使用 Media3 Composition 多 item 序列而非中间文件拼接**：满足「单次编码/不拼接压缩文件/不引入 FFmpeg；避免中间文件」要求；音频关闭直通统一重编码以处理非连续与重叠边界。
3. **预滚与序列时间轴补偿放在 `PreviousFrameEffect`**：Media3 多 item 输入 PTS 已带累计偏移且裁剪项时长包含预滚；通过 `outputStartUs` 与 `getDurationAfterEffectApplied` 同时保证多段偏移正确与单段既有行为。
4. **UI 预览与提交共用 `ProjectExportRules`**：面板展示的输出数量/时长/无效原因与 ViewModel 实际提交校验同源，避免两套逻辑漂移；片段选择仍唯一来自 `clipExportContract()`。
5. **输出规格不在导出面板重复实现**：直接复用既有 `OutputSpecOverlay` 与项目样式/默认设置，防止重新引入设置重复与状态冲突。

## 4. 构建与测试结果

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| 全量 JVM 单测 | `./gradlew :app:testDebugUnitTest` | **951 / 951 PASS**（原 931 + 新增 20；0 失败/错误/跳过） |
| Debug/AndroidTest 构建 | `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| Lint | `./gradlew :app:lintDebug` | BUILD SUCCESSFUL，0 errors（128 warnings + 1 hint，均为既有警告级检查：依赖版本、未使用资源等） |
| 新增真机 UI/证据 | `ProjectExportUiTest` 8/8、`Ue100bEvidenceTest` 4/4 | PASS |
| 新增真机真实导出 | `Ue07ProjectExportDeviceTest` 4/4 | PASS |
| 既有导出引擎回归 | `CompositionMediaRegressionTest` 2/2、`VideoRegionExportTest` 9/9、`CustomBackgroundExportTest` 2/2、`AiClipExportDeviceTest` 1/1 | PASS |
| 工作台/片段/重启回归 | `UnifiedWorkspaceTest` 7/7、`EditorWorkspaceScreenTest` 11/11、`ClipsPanelWorkflowTest` 17/17、`Ue06EndToEndFlowTest` 1/1 | PASS |
| 旧项目兼容/素材/账号回归 | `ProjectDraftStoreRecoveryTest` 6/6、`Mp4PresentationDurationDeviceTest` 6/6、`VideoAssetStoreTest` 10/10、`Ai02CacheAndAccountDeviceTest` 4/4 | PASS |
| 已知设备限制 | `Ux05OffsetClipExportTest` 在 OPPO PGFM10 Android 16 上 `MediaMetadataRetriever` 1.7s 取帧返回早期帧；宿主机 ffmpeg 全分辨率核对该产物 1.7s 红字像素 1000、1.0s 为 0，产物正确，判定为设备取帧器测试采样问题而非本次引擎回归（详见验收报告） | 记录限制 |

## 5. 已知风险与限制

- `PreviousFrameEffect.getDurationAfterEffectApplied` 扣除了预滚；单段导出已由现有合成/区域/自定义背景/偏移测试回归，但极端非零起点 + 稀疏关键帧素材仍需持续真机抽检。
- 合并导出沿用 Media3 Composition 多 item 序列；当前所有片段必须引用同一可用素材（`ProjectClipRules` 契约按当前项目原片校验），跨素材多片段合并不在本阶段范围。
- 合并音频采用统一重编码 AAC；48kHz/异采样率片段的统一重采样由 Media3 音频管线处理，尚未针对多素材异采样率逐一真机验收（当前项目片段共用同一原片）。
- 输出目录目前沿用项目默认导出设置，不在导出设置面板内新增目录编辑入口，避免与设置页重复。
- 长视频验收使用 30 分钟合成压力夹具（3.5MB 合成素材），非真实直播长回放；真实长回放中段/尾部裁剪沿用同一时间映射路径。
- 批量导出失败注入在 JVM/UI 层完成；真机未执行真实磁盘写满（ENOSPC）破坏性注入。

## 6. 未验证事项（NOT TESTED）

- 真实付费 AI 分析/真实服务链路（按约束未调用；AI 片段使用 fixture 与 Fake 状态）。
- 其他品牌真机（iQOO Neo 10、NOH-AN00 本轮未连接）；本轮真机为 OPPO PGFM10 / Android 16。
- TalkBack 人工语音走查与软键盘遮挡专项（已有大字体/小屏可达性自动化与截图）。
- 合并导出在多素材/异采样率原片上的行为（当前数据模型/契约限定同项目原片）。
- 剪映导入后的二次编辑与导出仅验证进入编辑页/时间线加载（见截图 06）；未做剪映内再次导出。
