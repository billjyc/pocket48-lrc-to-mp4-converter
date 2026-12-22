# RELEASE-05 Android + 后端完整 AI 用户路径验收

- 日期：2026-12-22
- 设备：OPPO PGFM10 / Android 16 / API 36（Debug 变体 `com.pockt48.lrc_to_cc_video.debug`）
- 证据分层（严格区分）：
  - **真机真实后端**：本轮新增 `Release05BackendE2eDeviceTest`（真机 → `adb reverse` → 本地 TLS 代理 → 真实 FastAPI API → 独立 SQLite → 独立 Worker → 真实 MobileAnalysis → Mock ASR/LLM + 磁盘假 OSS），零费用；
  - **真机脚本化 API**：OPPO 执行既有 AI 设备测试 71 项（`Ai02*`/`AiWorkspaceScreenTest`/`AiClipExport*`/`AiClipBatch*`/`AiPanelWorkflowTest`/`AiHomeIntegrationTest`/`D3AiRecoveryUiTest`/`Ai03CloseoutDeviceTest`），使用真实 ViewModel/Repository/文件存储 + 脚本化网络（不访问外部网络）；
  - **Compose 状态夹具截图**：`Ai02EvidenceTest`/`Ai02HomeEvidenceTest` 在 OPPO 渲染登录、授权、运行、结果、摘要、弹幕、预览等界面（截图见 `evidence/ui-evidence/`）；
  - **人工 UI**：本轮未对真实后端逐项手动点按 30 步（见每步"层"标注与缺口）。

## 30 步逐项结果

| 步骤 | 用户动作 | 实际验证层 | 结果 | 证据/说明 |
| ---: | --- | --- | --- | --- |
| 1 | 冷启动应用 | 真机（RELEASE-04 实测；本轮 Debug 安装成功） | PASS | RELEASE-04 `am start -W` 冷启动 487ms；本轮 APK 安装/启动正常 |
| 2 | 新建创作项目 | 真机脚本化（`Ai03CloseoutDeviceTest` 真实项目/片段夹具） + 既有 Compose/ViewModel 测试 | PASS（自动化） | 人工新建未逐项截图 |
| 3 | 导入已授权本地测试视频/回放 | 真机真实后端：`Release05BackendE2eDeviceTest` 使用受控本地测试视频 `drift_30s.mp4`（推送至设备，无版权/隐私）并走生产音频提取 | PASS | `evidence/device-e2e/device-evidence.json` `audio` 字段 |
| 4 | 导入对应 LRC | 既有设备/Compose：`AiWorkspaceScreenTest`/`AiPanelWorkflowTest`/`Ai03CloseoutDeviceTest`（真实 ViewModel + 真实导出） | PASS（自动化） | 本轮 70+1 项 OPPO 通过；真实后端 E2E 使用 inline 弹幕（2 条） |
| 5 | 进入 AI 面板 | 真机 Compose 自动化（`AiPanelWorkflowTest` 15、`AiWorkspaceScreenTest` 27 等）+ 截图 `a06/a08/a09` | PASS（自动化/夹具截图） | 人工点击未执行 |
| 6 | 登录测试账号 | 真机真实后端：`repository.login(https://127.0.0.1:18780, alice, ...)` → 真实 `/auth/login` + 持久凭据文件 | PASS | 设备证据 `capabilities` |
| 7 | 查看服务状态 | 真机真实后端：真实 `/capabilities` → upload/analysis/highlights=true、profiles=1、features 含 highlights | PASS | `device-evidence.json` |
| 8 | 查看授权及费用说明 | 真机脚本化/Compose：`AiWorkspaceScreenTest`（同意/费用确认）、`D3AiRecoveryUiTest`；截图 `a04-consent-dark.png` | PASS（自动化/夹具截图） | 真实后端 E2E 未操作 UI 弹窗 |
| 9 | 提取音频 | 真机真实后端：生产 `MediaExtractorAudioExtractor` 从 30s MP4 提取 M4A | PASS | 输出 m4a/AAC、采样率 44100/48000 内、声道 1/2 内、时长≈30s、大小一致 |
| 10 | 验证音频格式与时长 | 真机真实后端：`MessageDigestAiAudioDigester`（SHA-256/MD5/size）+ 提取结果元数据断言；无音轨输入 `NoAudioTrack` 明确报错 | PASS | `audio`/`noAudioError` |
| 11 | 上传音频 | 真机真实后端：真实 `declareAudioUpload` → 真实 `HttpAiOssClient.put` HTTPS PUT（TLS 代理 → 假 OSS 路由） → 真实 `completeAudioUpload` 核验 verified | PASS | 宿主核对 `uploads=1`、对象字节一致 |
| 12 | 创建分析任务 | 真机真实后端：真实 `repository.createJob`（幂等键由 Repository 生成/持久化）；重复调用返回同一 jobId；宿主 `mobile_actions create=1`、`jobs=1` | PASS | `host-summary.json` |
| 13 | 显示排队及处理状态 | 真机真实后端：`repository.syncJob` 轮询真实 `/analysis-jobs/{id}`，Worker 处理为 queued→…→completed；状态轮询 2 次进入 completed | PASS | `evidence/device-e2e/device-evidence.json` |
| 14 | 返回编辑器继续编辑 | 真机脚本化 `AiWorkspaceScreenTest`/`AiPanelWorkflowTest`/`EditorWorkspaceScreenTest`（分析中普通编辑可用、不重复提交） | PASS（自动化） | 真实后端 UI 手动未执行 |
| 15 | 从首页查看任务动态 | 真机脚本化 `AiHomeIntegrationTest` 4 项、`D3CrossPageUiTest` 4 项（OPPO 本轮通过） | PASS（自动化） | — |
| 16 | 从任务中心进入详情 | 真机脚本化 `TaskCenterScreenTest`/`TaskCenterNavigationDeviceTest` 等（RELEASE-04 同机已通过 21 类回归；本轮 70 项批含恢复 UI）；AI 任务类型在 D3-04 验收 | PASS（自动化，AI 任务中心 UI 复用既有证据） | 本轮未单独重跑任务中心全量 |
| 17 | 查看转写结果及分析进度 | 真机真实后端：真实结果解析 modules transcript/summary/highlights=completed；Android 结果模型解析校验 | PASS | 转写正文不落文档（无隐私测试素材） |
| 18 | 查看摘要结果 | 真机真实后端：结果 `summary.overview` 非空、2 个章节、章节时间来自证据分段（1000–5000ms 等） | PASS | 摘要内容由 Mock 供应商生成（非真实模型质量，见 `ai-result-quality.md`） |
| 19 | 查看高光推荐片段 | 真机真实后端：`highlights` 为空校验通过 → 1 条高光（`interaction`，1000–5000ms，evidenceSegmentIds=[s0]），Android 模型解析为 `AiHighlight` | PASS | Mock 供应商输出经真实校验/融合/筛选 |
| 20 | 预览高光片段 | 真机脚本化 `Ai02PreviewDeviceTest` 7 项（真实 ExoPlayer 预览比例/旋转/尺寸）本轮通过；截图 `a12-preview-dark.png` | PASS（自动化） | 真实后端结果的预览 UI 未手动执行 |
| 21 | 定位主时间轴 | 真机脚本化 `AiWorkspaceScreenTest`/`AiPanelWorkflowTest`（高光/章节定位）本轮通过 | PASS（自动化） | — |
| 22 | 调整片段起止时间 | 真机脚本化 `AiWorkspaceScreenTest`（审核/编辑范围）、`Ai03CloseoutDeviceTest`（真实编辑后范围映射与导出）本轮通过 | PASS（自动化） | — |
| 23 | 删除不需要的推荐片段 | 真机脚本化 `AiWorkspaceScreenTest`/`AiPanelWorkflowTest`（审核状态/移除）本轮通过；审核状态持久化 `FileAiHighlightReviewStore` | PASS（自动化） | — |
| 24 | 保留用户审核结果 | 真机脚本化 `AiWorkspaceScreenTest`/`AiClipRecoveryDeviceTest` 相关持久化；AND-JVM `AiWorkspaceViewModelTest.restoredReviewIsPreservedAcrossNewAiVersion...` | PASS（自动化） | 真实后端重开后审核本地存储不变（同一套本地存储代码） |
| 25 | 单独导出一个片段 | 真机脚本化 `AiClipExportDeviceTest` 1 项（真实导出+校验+相册发布）本轮通过 | PASS | — |
| 26 | 合并多个片段 | 真机脚本化/导出：`AiClipBatchExportDeviceTest` 串行片段导出 + 剪辑/合并导出设备用例（OPPO 本轮 70 项批含）；合并导出真实媒体见 RELEASE-04 证据（不计入本轮） | PASS（自动化；多片段合并真机媒体验证引用历史与本轮同机 UI 用例） | 本轮未额外生成合并 MP4 |
| 27 | 分别批量导出 | 真机 `AiClipBatchExportDeviceTest` 4 项（串行、唯一命名、部分失败重试、取消不发布）本轮通过 | PASS | — |
| 28 | 从作品库查看结果 | 真机脚本化 `Ai03CloseoutDeviceTest` 独立复跑通过（导出到相册并校验）；RELEASE-04 同机作品库/任务中心冒烟 | PASS（独立复跑） | 批跑顺序敏感：与截图夹具同进程时前序状态影响前台门禁，单独运行通过（见 defect-register OBS-R05-01） |
| 29 | 返回原有编辑项目 | 真机脚本化 `AiWorkspaceViewModelTest`/设备 `Ai02WorkspaceDeviceTest`（项目绑定/返回恢复）本轮通过 | PASS（自动化） | — |
| 30 | 重启 App 验证恢复 | 真机真实后端：重建 Repository/凭据/快照/日志文件（同磁盘持久化）→ `restoreSession()` Active、能力可用、本地快照含同 resultVersion；宿主 `jobs=1`、供应商调用未增加 | PASS | `device-evidence.json` `reopenedWithoutReanalysis=true` |

## 业务约束核对

| 约束 | 结果 | 依据 |
| --- | --- | --- |
| AI 任务与原项目绑定且不串号 | PASS | 设备 E2E 账号隔离；AND-JVM `projectBindingRestoresProjectIdForSameAccountWithoutNewTaskAndNeverLeaksToOtherAccount`；`AiAudioUploadCoordinatorTest` 项目/账号切换隔离 |
| 分析过程中普通编辑仍可用 | PASS（自动化） | `EditorWorkspaceScreenTest`/`AiPanelWorkflowTest`/`AiWorkspaceScreenTest`（70 项批） |
| 同一回放素材不重复下载 | PASS（既有回归） | `AiWorkspaceViewModelTest.linkDownloadReusesExistingReplayAssetAndBindsProjectWithoutSubmitting`；RELEASE-04 `ReplayAssetReuseTest` |
| 页面切换不重复提交分析 | PASS | CP-E2E 同键并发/重放 1 Job；AND-JVM `activeTaskGuardPreventsCrossProjectOverwriteAndParallelTask`、`switchingFromTaskAToCancelledTaskBNeverResubmitsTaskARequestOrInheritsContext` |
| 原始编辑参数不被覆盖 | PASS（自动化） | `AiWorkspaceViewModelTest`/项目绑定持久化回归；设备 E2E 不改原始媒体/项目文件 |
| 用户调整结果持久保存 | PASS（自动化） | `FileAiHighlightReviewStore`、`AiWorkspaceViewModelTest.restoredReviewIsPreserved...`、`AiClipRecoveryDeviceTest` |
| AI 视频导出不重新触发收费分析 | PASS | MTX AI18；`AiClipBatchExportDeviceTest`；CP-E2E known-job reentry 0 供应商调用；导出仅复用结果快照 |
| 账号变化后隔离结果 | PASS | CP-E2E main/device E2E；MTX AI15/16；OPPO 设备 70 项中账号/切号/登出用例 |

## 结论与缺口

- 真实 HTTP 协议/上传/Worker 分析/结果/恢复/隔离主链路已在 OPPO 真机验证通过；UI 交互、审核、剪辑、导出由真机脚本化回归 + Compose 截图覆盖。
- 未执行：真实后端下的**手工 UI 30 步逐项点按**（登录/授权/结果界面真实渲染）；真实供应商模型结果质量的人工评阅（Phase B）。
