# UE100-D 开发总结与验收结论

## 范围与基线

- 任务：UE100-D 统一编辑器剩余问题修复与最终验收（P0-01～P0-03、P1-01～P1-04）。
- 独立 worktree：`pocket48-ue100-d`；分支 `trae/ue100-d`。
- 开发基线：`origin/codex/ue100-c`（PR #142）`b1ab950`；PR #142 尚未合并，未改动其他 worktree，未修改 `main`，未合并 PR，未关闭 Issue。
- 功能提交：
  - `8ad50ef` fix(editor): persist manual video choice and share replay results across entries（P0-01、P0-02）
  - `9ec46df` fix(clips): keep total duration on one line at large font sizes（P1-04 走查修复）
  - `74cf1d6` test(ue100-d): add R1 export matrix and UI evidence coverage
  - `453064a` fix(editor): skip redundant replay binding when project already owns asset（代码自查补充）
  - 文档与探针：本分支最后一次 `docs(ue100-d)` 提交（包含本目录、`UpgradeProbeD.kt`、`isolated.gradle` 与截图）。
- 真机：HUAWEI NOH-AN00，Android 12（API 31），Debug 构建；升级探针使用独立 applicationId 后缀 `.ue100d`。

## 实际完成的功能

### P0-01 手动视频选择的持久化保护（PASS）

根因：UE100-C 将“手动选择/移除”保护标记仅保存在 `SavedStateHandle`，强停或全新进程后丢失，迟到的回放下载会重新绑定底片。

实现：
- 新增项目级 `VideoSelection`（`Automatic / ManualPick / ManualReplace / Removed`），随项目清单持久化到 `ProjectDraft`，旧项目缺少来源标记或来源未知时，已有底片按 `ManualPick` 保留，空项目按 `Automatic` 恢复。新记录显式写入来源。
- `ProjectDraftStore.updateVideoBinding` 在同一把项目锁内原子写入 `video` 与 `videoSelection`，避免引用与保护标记分开落盘产生竞态；不引入全局状态或第二数据源。
- `EditorViewModel` 增加底片绑定代际 `videoBindingGeneration`：手动替换、主动移除、项目切换、自动绑定都会递增；`restoreVideo` 与回放完成后的异步校验在挂起恢复后复核项目、代际与素材归属，迟到结果不得覆盖最新选择。
- 手动选择/替换与主动移除跨强停保留；回放下载完成及切换回项目时都遵守保护；用户明确重新下载（`ConfirmReplayDownload` / `ResumeReplayDownload`）时解除保护恢复自动关联。
- 其他入口正常下载后关联当前项目（`Automatic`）的能力保持不变。

自动化覆盖：`EditorViewModelTest` 新增强停恢复、主动移除重启、明确重新下载、项目切换隔离、回放校验期间移除；`ProjectDraftStoreTest` 新增真实存储绑定读写/旧记录迁移；`ProjectDraftStoreCompatTest` 新增缺省/损坏字段兼容。

### P0-02 普通编辑与 AI 入口共享回放下载（PASS，受控测试服务；真实直播环境 NOT TESTED）

根因与补齐：
- 若另一场下载已替换共享状态，恢复空底片的自动关联项目时按直播来源查找本地素材，并在校验后复核项目和绑定代际。
- 生产 `ReplayDownloadCoordinator.submit` 原来只合并在途 `Working` 请求；若另一入口在第一个任务刚完成 `Saved` 后提交，会重新下载并重复登记。现补充：同一来源且已保存素材仍可读时直接合并，不启动新任务、不重复 `adopt`。
- 编辑器在项目 B 编辑期间收到项目 A 的 `Saved` 不会污染 B；但切回 A 时仅恢复任务 ID 而未补一次自动关联。新增 `maybeAdoptSavedReplay`，在恢复/加载/切回项目且下载已完成时补一次绑定（仍受手动/移除保护）。
- 提交被合并且状态流不重复发射时，编辑器主动同步共享状态与结果，保证两个入口进度/结果一致。

自动化覆盖：
- 新增真机 `SharedReplayDownloadDeviceTest`：用本地拦截的 HLS 播放列表/分片与可控 remux/素材仓储并发提交两个入口，断言只启动 1 个任务、完整链路只登记 1 次素材、完成后再次提交不重下、素材失效后允许重新下载并只登记 1 份新素材。
- `EditorViewModelTest` 新增“A 下载中切到 B → A 完成 → 返回 A 自动关联 → 强停重启恢复”；`AiWorkspaceViewModelTest` 新增编辑入口在途下载被 AI 入口合并的调用计数断言。
- 真实直播环境（数百 MB 回放、真实多入口连续走查）未执行，见 `remaining-issues.md`。

### P0-03 旧项目与旧 AI 任务完整迁移（PASS，合成数据与升级探针）

在 `UpgradeProbeD.kt` 上补齐 M1–M3：
- 旧版 APK 使用基线 `b1ab950`（versionCode 1），安装为隔离包 `com.pockt48.lrc_to_cc_video.ue100d`；新版（versionCode 2）覆盖安装，首次安装时间保持一致，证明保留同一应用数据。
- M1：seed 两个独立项目 A（自定义背景、60 FPS、+500 ms、0.5–2.5 s 区间、842 ms 位置、真实视频素材、2 条留言）与 B（本地视频、-200 ms、30 FPS、120 ms 位置、独立素材），并建 C/D 同名不同来源；新版 `verify` 校验 A/B 内容、A→B→A 切换独立、自定义背景文件存在、素材可读与按来源复用、模板、历史作品；`drafts.repairIndex()` 后最近项目无重复 ID；强停后第二轮 `verify` 再次通过一致。
- M2：添加旧无 ID v1 归档清单（派生稳定 ID 并成功打开）、同名不同来源 C/D、损坏 JSON（隔离保留且再次打开安全返回缺失）、未知高版本（抛只读异常且文件字节不变），其他项目均可打开；三阶段迁移中断与重试两次由真机 `ProjectDraftStoreRecoveryTest` 覆盖通过。
- M3：seed 账号 alice 的完成态 AI 快照（summary、chapters、2 条 highlights、resultVersion=2）与两条高光审核记录（h1 调整区间并 adopted，h2 rejected），验证升级后顺序、调整区间、状态完整；bob 账号读不到；alice 再次读取得到相同结果，读取前后快照/审核文件字节完全一致（无重写、无新任务）；上传/创建调用计数为 0 由 `AiWorkspaceViewModelTest.legacyIndependentTaskRestoresReviewedAdjustmentsOnlyForOwnerWithoutUploadsOrCreation` 覆盖。

日志：[upgrade-probe.txt](upgrade-probe.txt)。

### P1-01 普通用户完整导出链路（导出矩阵 PASS；真实直播 ID 连续链路 NOT TESTED）

- 使用真实媒体夹具 + 真实 `DebugExportEntryPoint → ExportRepository → ExportService → Media3 编码 → ExportArtifactVerifier → MediaStore 相册发布` 链路：
  - 1080p30 合成：自定义区间 [9.5,12.5) s、+500 ms 偏移、保留原声，90 帧/3.0 s，红闪 0.5 s、弹幕 1.0 s、音频脉冲 0.5 s 全部由宿主机 ffmpeg 验证同步。
  - 720p30 纯弹幕：负偏移 -500 ms、区间 [0.5,2.5) s，60 帧/2.0 s，绿幕无音轨，弹幕 0.5 s 出现。
  - 720p60 合成：NOH-AN00 编码器查询 `supports720p60=true`，真实导出 90 帧/1.5 s、r/avg 60/1，红闪首帧、音频脉冲与弹幕抽样通过。
  - 回归执行 `Ue07ProjectExportDeviceTest` 7 项（720p30 合并、分别导出、1080p30 原片、720p30 纯弹幕、长素材中尾段、非整帧合并 91 帧、取消清理、失败重试）。
- 宿主机对 13 个 MP4 全量 `ffprobe`、`ffmpeg -v error -xerror -f null` 解码与抽样同步校验全部通过；系统“华为视频”播放器打开导出的 1080p30 文件回放成功（截图见 screenshots）。
- 保存后重新打开项目：真实 `ProjectDraftStore` 恢复由 `Ue06EndToEndFlowTest`、`ProjectDraftStoreRecoveryTest` 覆盖通过。
- 未从真实直播 ID 完成“未登录→导入→获取回放→导出”的连续云端走查（见 remaining-issues）。

### P1-02 AI 分析完整链路（模拟/PASS；真实付费云端 NOT TESTED）

- 按约束仅使用 Debug Fake/脚本化仓储与本地文件存储，未发送真实上传、未调用任何收费 ASR/LLM。
- 真机 `Ai02WorkspaceDeviceTest`（离线缓存只读、上传中断恢复、Debug Fake 重试绑定素材并进入批量导出、缺失缓存显式失败）、`Ai02PreviewDeviceTest`（7 项真实播放器预览适配/旋转/定位）、`Ai03CloseoutDeviceTest`（审核调整、冷启动恢复、真实批量导出）、`Ai02CacheAndAccountDeviceTest`（离线缓存、版本不回退、断网恢复、账号隔离）全部通过。
- JVM `AiWorkspaceViewModelTest` 覆盖未登录/服务关闭/拒绝授权无上传、重复确认只建一个任务、部分失败重试、旧响应不覆盖新版本、重新分析不覆盖已调整片段、导出失败仅重试失败项、素材失效重新关联、后台/重启恢复等；`AiPanelWorkflowTest` 15 项、`AiWorkspaceScreenTest` 26 项、`ClipsPanelWorkflowTest` 17 项通过。
- 真实 AI 云端链路的独立验收未执行。

### P1-03 历史问题专项回归

逐项结果见 [issue-regression.md](issue-regression.md)：#92、#94、#95、#96、#97、#98、#99 全部 PASS（自动化/模拟范围；#94 真实 638 MB 下载未重复人工走查），并额外复核设置摘要与全屏缩放。

### P1-04 UI/UX 与无障碍最终走查

- 生成 360×740、390×844、844×390 横屏、字体 1.0/1.3/2.0、浅色/深色矩阵截图，覆盖五个面板、全屏预览、AI 授权与结果、剪辑列表与时间调整、导出设置、批量导出部分失败、历史项目首页。
- 自动化语义审计：统一工作台当前页面所有可点击节点均有可朗读文本；五个面板入口高度均 ≥48 dp；主要操作（返回、项目、规格、导出、预览、播控、时间轴、五入口）在矩阵中可达。
- 发现并修复 1 个真实问题：2.0 倍字体下剪辑面板“总时长 00:00:30.000”被右侧“全选/全不选”挤压，在数字中间换行。修复为大字体时总时长独占一行、批量选择按钮下一行右对齐；修复前后截图保留。
- 修复后复跑 `ClipsPanelWorkflowTest` 17、`UnifiedWorkspaceTest` 7、`ProjectExportUiTest` 8 与 `Ue100dUiEvidenceTest` 14 全部通过。
- TalkBack 真实语音朗读与焦点顺序人工走查、真实软键盘遮挡人工走查未执行；2.0 字体下剪辑编辑弹层的时间输入、保存/取消可达性已由 Compose 测试验证。

## 修改文件清单

生产代码：
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ProjectWorkspace.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/repository/ProjectDrafts.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftRecords.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftStore.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/replay/ReplayDownloadCoordinator.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModel.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/ClipsEditorSection.kt`

测试与探针：
- `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModelTest.kt`
- `app/src/test/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftStoreCompatTest.kt`
- `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/ai/AiWorkspaceViewModelTest.kt`
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftStoreTest.kt`
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/replay/SharedReplayDownloadDeviceTest.kt`（新增）
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/Ue100dR1ExportDeviceTest.kt`（新增）
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/Ue100dUiEvidenceTest.kt`（新增）
- `docs/management/ue100-d/UpgradeProbeD.kt`、`isolated.gradle`（新增；探针按需复制到旧/新临时工作树，不常驻测试源集）

文档：
- `docs/management/ue100-d/README.md`
- `docs/management/ue100-d/acceptance-report.md`
- `docs/management/ue100-d/issue-regression.md`
- `docs/management/ue100-d/test-results.md`
- `docs/management/ue100-d/media-verification.md`
- `docs/management/ue100-d/remaining-issues.md`
- `docs/management/ue100-d/screenshots/*`、`upgrade-probe.txt`、`media-verification-report.txt`

## 验收结论

- P0-01、P0-02（受控服务）、P0-03：**PASS**。
- P1-01 导出矩阵、P1-02 模拟链路、P1-03 历史回归、P1-04 自动化矩阵与修复：**PASS**。
- 真实直播 ID 完整连续链路、真实付费 AI 云链路、TalkBack/软键盘人工走查、其他机型：**NOT TESTED**，不计入 PASS。
- 具备合并条件：**是**（仅限本轮代码与模拟/真机媒体证据；不自动合并，不关闭 Issue）。
- #107：代码、设备测试与双版本覆盖升级探针证据充分，**建议审核后可关闭**。
- #108：仍缺真实直播/真实云端及 TalkBack、软键盘人工走查，**暂不具备关闭条件**。
