# UE-101 缺陷与回归

[合并前终审、1 项 P1 和 4 项 P2 修复、最终隔离包复验](MERGE-REVIEW.md) · 以下为此前记录。

[四项 P1 修复、二次评审与新隔离包复验](REVIEW-REGRESSION.md) · 本页保留上一轮验收口径。

2026-12-24 · [设备证据](DEVICE-ACCEPTANCE.md) · [逐项结果](evidence/device-tests.tsv) · [放行评审](FINAL-REVIEW.md)

优先级按影响评估。P0 涉及已有项目数据损失，P1 涉及错误导出、核心流程或审核隔离，P2 影响操作、可读性或恢复，P3 为提示和文档。修复均在交接提交之后的本地工作树，真机首轮失败仍按原结果记录。

## 尚未解决

|编号|级别|复现、证据与后续处理|
|---|---|---|
|OBS-02|P1 待定范围|API 28 arm64 模拟器的软件 AVC 编码器在颜色转换时退出。修复版三个边界和交接版 06 均失败，未形成可解码成片。仅确认该模拟器受影响，旧系统真机待查。[诊断对照](ISSUE-01.md#开发对照和未通过项)|
|OBS-01|P3|双倍字号剪辑页长标题和毫秒区间需横滑或打开编辑页才能读全。保留精确时间，建议补测读屏提示及系统分屏时首尾可达性|

## 已修复或补正

|编号|级别|失败场景与改动|回归依据|
|---|---|---|---|
|[ISSUE-01](ISSUE-01.md)|P1|源音轨编辑偏移导致 20 秒脉冲所在的 AAC 包在裁切时被排除，输出编码器另有延迟和排空差异。合并原声改为扩展解码、按采样点裁切，对所测 Android AAC 编码器补齐末包与延迟|真机三轮 06、07、08 分别保留 15ms、100ms 和 0ms 末脉冲，API 36 同样通过。正常和忽略编辑列表两路解码均检查，保留原容差|
|D01|P0|旧草稿换背景、替换 LRC 时，清单发布后索引失败会误删已被引用的文件。准备日志或清单写入成功后保留引用，未发布的副本才回收|ProjectDraftStoreRecoveryTest 的 v1、visualCommit 系列，修前曾报草稿背景丢失|
|D02|P0|旧 prepared 日志重放把修订 2 回退到 1，或写错活跃项目。恢复时按 ID 查清单与归档，对已提交的 v2 只补索引，保留更新的项目和位置|两项 stalePreparedMigration，修前修订号和项目 ID 断言均失败|
|D03|P2|反复替换后删除项目仍残留旧备份 LRC。清理前合并候选，在当前清单、归档、备份和待恢复日志中排除共享文件，读取失败时保留|laterReplacements、deletingV1Backup，覆盖独占释放与共享保护|
|D04|P1|模板冲突后取消并立即编辑、提交或重试可带入旧样式和旧时间线。保存外部修订，下一步刷新并拒绝过期整份样式与导出确认，重算期间不提交。只有受理才进入进度页|EditorViewModelTest 的冲突重选、过期样式、直接导出、权限及批次重试，三条导出新测修前全部失败|
|D05|P1|异步默认文字晚到可覆盖新编辑、试用基准或已确认模板。撤销过期读取并检查项目与导入修订|lateDefaultText、defaultTextReturningDuringTrial|
|D06|P1|从摘要、授权页返回或在保存绑定时切换，重复查询、审核卡住或过早允许导入。按项目和素材保留查询状态，在合并完成前阻止导入，返回后恢复读取|AiWorkspaceViewModelTest 的 openingConsentAfterMissingHistory、两项 returningFromSummary，以及账号隔离和 Fake 请求次数断言|
|D07|P1|横画布内竖素材 Fit 模式留白可以起拖，极限位置视频可完全移出。选框、吸附、缩放与平移改用可见视频范围，保留 Crop 所需原布局|CanvasRegionOverlayTest 修前 4 条失败，最小可抓边应为 102.4px、实为 −117.5px。修后 Fit 4 项与 Crop 对照通过|
|D08|P1|API 28 缺少硬件身份标志，16∶9 试用找不到可用尺寸。只对画布试用按 AVC Surface 尺寸、对齐与帧率声明判断，导出硬件诊断不变|VisualTrialCapabilityTest 在 API 28 从目标为 null 到 1280×720，仍保留诊断 QueryFailed|
|D09|P2|自定义 1708×960 的精确比例是 427∶240，缩放时误落到 854×480。只采用比例精确一致的候选|OutputSpecPresentationTest 的自定义比例回归|
|D10|P1|真机与 API 36 均出现键盘盖住自定义宽度字段。仅输出规格浮层增加 IME 内边距|EditorImeLayoutTest.customResolutionFieldRemainsVisibleWhileTyping，修复后在新真机包的 phux 和 phime 均通过|
|D11|P2|长错误提示越出预览，窄时间轴刻度文字遮挡起点。提示改为预览内单行可横滑，时间轴保留刻度和窗口语义，省略重叠文字|Ue101WorkspaceGeometryTest、UnifiedPlaybackTimelineTest，原先起点被覆盖 113 像素|
|D12|P2|导出范围预览状态未触发重组，长片段列表定位时缩放时间轴未跟随。让预览锚点可观察，定位同时显示对应时间|ExportRangeControlsTest、ClipsPanelWorkflowTest，修前定位 19s 后揭示位置仍是 0|
|D13|P2|拖满 [9s, 10s) 会显示区间外首帧。时间轴保留逻辑 10s，视频按最后包含帧 9.966666s 定位，暂停重绑也使用同一策略|EditorPlaybackTest 与 Ue101OrientationTest。先校准 10s 红帧，再拖至末端等待蓝帧和播放器时间。修前超时，修后通过|
|D14|P2|新片段保存期间界面重建，保存键重新启用。UI 恢复请求 ID，仅等待当前项目仍在途的请求，丢失请求时可重试|ClipsPanelWorkflowTest 两项 restoringNewClip，修前重建后按钮禁用断言失败|
|D15|P1|上次导出成功、本次被拒时可能显示旧成片。成功页判断同时检查项目导出错误，新请求受理后同时清除两类旧错误|ExportPresentationTest.rejectedProjectExportCannotShowThePreviousSavedFile，修前返回旧 URI。补测 legacyExportAndPermissionRequestsWaitForTheConflictRefresh，修前重试残留「时间线正在更新」|
|D16|P3|深色取证仍查秒级时间，画面测试插槽缺失，README 仍写五个工具及默认 Fake|更新预期为完整毫秒文本，保留单行与裁切断言，补齐插槽，修正构建说明。新真机包 phux 中深色双倍字号通过|

## 测试环境差异

API 36 的 finalAI 中，loginFormEmitsInputEventsAndCanContinueNormalCreation 记录到三个输入变化，未收到 StartLogin。该页已有 IME 内边距与滚动容器，原测试直接点击。测试现在先滚动到按钮，显式断言可见且可用，点击后在空闲时校验全部原有事件与单次登录。只使用模拟事件，不进行账号认证。两次单测及全类 31 项复跑均通过。原失败能确认事件缺失，无法仅凭该次日志区分键盘遮挡和异步点击时序。

## 测量注意事项

初版在 Android OnPreDraw 读取 Compose 语义坐标。API 36 的两次运行分别出现顶部 213→0px、213→426px，稳定布局未漂移。Compose 仍可能在 dispatchDraw 内完成布局。现按 OnDraw 逐帧登记，绘制结束后在下一条主线程消息前读取同一节点，要求测量次数等于实际绘制次数且非零，逐帧与基准矩形严格相等。保留每步稳定态预览、时间轴与工具区断言。这里验证的是布局坐标，仍缺独立物理屏幕逐帧录像。
