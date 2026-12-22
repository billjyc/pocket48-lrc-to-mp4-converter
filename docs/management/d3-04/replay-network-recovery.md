# #150 回放下载真实网络与恢复验收

- 对应 Issue：#150 [D3-06] 回放下载与导出异常处理（遗留验收）
- 测试层级严格区分：
  - **JVM + 本地真实 HTTP**：`replay.hls.ReplayNetworkRecoveryTest`（13+1 项，JDK 本地 `ServerSocket` HTTP/1.1 服务，真实 socket 传输，非 OkHttp 拦截应答）。
  - **真机 + 本地真实 HTTP**：`data.replay.ReplayNetworkMatrixDeviceTest`（11 项，HUAWEI NOH-AN00 本地回环 HTTP 服务 + 真实 `ReplayDownloadJournal` / `ReplayDownloadFiles` / `ReplayDownloadCoordinator`）。
  - **JVM 规则/状态**：`ReplayResumeRulesTest`、`ReplaySegmentSourceIdentityTest`、`HlsMediaPlaylistTest`、`EditorViewModelTest`。
  - **真机历史回归**：`ReplayResumeDeviceTest`（3 项）、`SharedReplayDownloadDeviceTest`（2 项）、`ReplayAssetReuseTest`（1 项）。
- 所有测试仅使用本地测试服务与虚拟回放 ID；未访问真实回放供应商、未修改生产配置、未上传真实用户素材。
- 分片 URL 保持生产白名单 `https://idol-vod.48.cn/...` 通过生产 host/HTTPS 校验，再仅由测试 OkHttpClient 拦截器改写到 `127.0.0.1:<port>` 的真实本地 socket，因此生产安全门禁未被绕过或放宽。
- 真实供应商回放源链路：**BLOCKED**（无授权真实回放素材、无外网访问），已完整执行可控 HTTP 网络链路验收。

## A01–A28 异常矩阵

| 编号 | 场景 | 测试位置（本轮） | 层级 | 结果 | 关键断言/记录 |
| --- | --- | --- | --- | --- | --- |
| A01 | 正常下载全部分片 | `ReplayNetworkRecoveryTest.normalDownloadRequestsEachSegmentOnceAndStoresValidProofs`；`ReplayNetworkMatrixDeviceTest.normalDownloadCompletesWithRealHttpAndRemovesTaskDirectory` | JVM HTTP / 真机 HTTP | PASS | 每分片请求 1 次；字节数一致；TS 内容一致；SHA/来源证明有效；成功清理工作目录 |
| A02 | 下载约 30% 后网络断开 | `ReplayNetworkRecoveryTest.networkDropAtThirtyAndSeventyPercentResumesOnlyFailedSegment`（10 分片第 3 片断流）；`ReplayNetworkMatrixDeviceTest.failedDownloadKeepsValidSegmentsAcrossRestartAndReusesThemOnRetry` | JVM HTTP / 真机 HTTP | PASS | 断流分片重试上限 3 次后失败；已完成分片保留；恢复仅重下失败分片 |
| A03 | 下载约 70% 后网络断开 | `ReplayNetworkRecoveryTest.networkDropAtThirtyAndSeventyPercentResumesOnlyFailedSegment`（10 分片第 7 片断流） | JVM HTTP | PASS | 同上，70% 断流只重下第 7 片 |
| A04 | 下载进程被终止后重新进入 | `ReplayNetworkMatrixDeviceTest.interruptedActiveTaskWithMissingSegmentResumesAndRedownloadsOnlyMissing`（journal ACTIVE + 新协调器实例）；`ReplayResumeDeviceTest` | 真机（真实 journal/分片目录，新协调器模拟重启） | PASS | 重启恢复为 `Interrupted`；`checkResumable=Available`；仅重下缺失分片 |
| A05 | 有效分片完整续传 | `ReplayNetworkRecoveryTest.midSegmentNetworkDropFailsAndResumeOnlyRedownloadsFailedSegment`、`partialWithMatchingIdentityResumesWithRangeAndForeignPartialIsRemoved`；`ReplayNetworkMatrixDeviceTest.failedDownloadKeepsValidSegmentsAcrossRestartAndReusesThemOnRetry` | JVM HTTP / 真机 HTTP | PASS | 已证明分片零网络请求复用；Range 续传从 `bytes=100-` 续写同身份残片；异身份残片清理 |
| A06 | 单个分片丢失 | `ReplayNetworkRecoveryTest.missingTruncatedAndCorruptSegmentsAreRedownloadedNotReused`；`ReplayNetworkMatrixDeviceTest.interruptedActiveTaskWithMissingSegmentResumesAndRedownloadsOnlyMissing` | JVM HTTP / 真机 HTTP | PASS | 仅请求缺失分片，其余复用 |
| A07 | 单个分片内容损坏 | JVM 同上（第二 TS 包同步字节破坏）；`ReplayNetworkMatrixDeviceTest.interruptedTaskWithCorruptSegmentRequiresExplicitRedownloadAndReusesOthers` | JVM HTTP / 真机 HTTP | PASS | 结构校验失败 → 不复用 → 仅重下损坏分片；严格提交拒绝，显式重新下载成功 |
| A08 | 分片文件被截断 | `ReplayNetworkRecoveryTest.missingTruncatedAndCorruptSegmentsAreRedownloadedNotReused`；`ReplayResumeDeviceTest.resumeRequiresValidStructureIndexesAndAuthoritativeIntegrityEvidence` | JVM HTTP / 真机 | PASS | 非整包/整包边界截断被长度+TS 结构+SHA-256 识别并重下 |
| A09 | manifest 缺失或损坏 | `ReplayNetworkMatrixDeviceTest.legacyManifestWithoutSourceIdentityRedownloadsAllViaExplicitPath`（缺失来源身份）；`ReplaySegmentSourceIdentityTest.legacyManifest...`；`ReplayResumeDeviceTest`（空 manifest） | 真机 HTTP / JVM | PASS | `integrity_unconfirmed`，不复用；显式重新下载重下全部分片 |
| A10 | 播放列表 HTTP 403 | `ReplayNetworkMatrixDeviceTest.playlistHttp403FailsWithoutDownloadingAnySegment` | 真机 HTTP | PASS | 任务失败且消息含 `HTTP 403`；零分片请求 |
| A11 | 分片 HTTP 403 | `ReplayNetworkRecoveryTest.forbiddenNotFoundAndGoneFailWithoutLeavingTargetOrPartial`（403）；`ReplayNetworkMatrixDeviceTest.segmentHttp403FailsTaskAndKeepsCompletedSegments` | JVM HTTP / 真机 HTTP | PASS | 重试 3 次后失败；无 `.ts`/`.part` 残留；已完成分片保留 |
| A12 | HTTP 404 / 410 | `ReplayNetworkRecoveryTest.forbiddenNotFoundAndGoneFailWithoutLeavingTargetOrPartial` | JVM HTTP | PASS | 各自 3 次请求后失败无残留 |
| A13 | HTTP 429 / 5xx | `ReplayNetworkRecoveryTest.rateLimitAndServerErrorsRetryThenSucceed`；`ReplayNetworkMatrixDeviceTest.failedDownloadKeepsValidSegmentsAcrossRestartAndReusesThemOnRetry`（503） | JVM HTTP / 真机 HTTP | PASS | 429→503→200 第 3 次成功；验证重试与退避 |
| A14 | 连接超时、读取超时 | `ReplayNetworkRecoveryTest.readTimeoutFailsAfterBoundedRetriesWithoutResidue` | JVM HTTP | PASS（读取超时真实注入） | 服务延迟 600ms、客户端读超时 150ms：3 次受限重试后失败，无残留；连接超时与读取超时共用同一 OkHttp 超时配置（连接被拒路径由 `retryOnConnectionFailure(false)` 直接失败），未单独注入黑洞连接 |
| A15 | 下载地址过期后重新解析 | `ReplayNetworkMatrixDeviceTest.refreshedPlaylistWithNewTokensRedownloadsSegments`；`EditorViewModelTest.redownloadReplayFromNeedsReparseUsesExplicitRedownloadPath` | 真机 HTTP / JVM | PASS | 新播放列表地址与签名参数生效；旧来源身份分片不复用，全部按新地址重下；UI 走重新解析+确认 |
| A16 | 同一索引对应不同分片 URL | `ReplayNetworkRecoveryTest.queryParameterChangeRedownloadsOnlyChangedSegment`；`ReplaySegmentSourceIdentityTest.sameIndexDifferentUrlIsRejectedEvenWhenSha256StillMatches` | JVM HTTP / JVM | PASS | 相同 index、内容 SHA-256 相同也拒绝复用；仅重下身份变化分片 |
| A17 | Media Sequence 发生变化 | `ReplayNetworkRecoveryTest.mediaSequenceChangeInvalidatesAllReuse`；`HlsMediaPlaylistTest` | JVM HTTP / JVM | PASS | 全部复用失效并重下；`#EXT-X-MEDIA-SEQUENCE` 解析/缺省 0/非法拒绝 |
| A18 | 播放列表分片数量变化 | `ReplayNetworkRecoveryTest.playlistSegmentCountChangeReusesUnchangedAndDropsStaleSegments`；`ReplayNetworkMatrixDeviceTest.playlistShrinkDropsStaleSegmentAndReusesRemainingOnResume` | JVM HTTP / 真机 HTTP | PASS | 过期 `.ts` 清理；剩余有效分片零请求复用；协调器按当前索引过滤证明 |
| A19 | URL 查询参数发生变化 | `ReplayNetworkRecoveryTest.queryParameterChangeRedownloadsOnlyChangedSegment`；`ReplaySegmentSourceIdentityTest.urlQueryChanges...` | JVM HTTP / JVM | PASS | 查询参数参与 URL 指纹；不在 manifest 中落原始签名参数 |
| A20 | 历史记录缺少来源身份 | `ReplayNetworkRecoveryTest.legacyManifestWithoutSourceIdentityIsRejectedAndRedownloads`；`ReplayNetworkMatrixDeviceTest.legacyManifestWithoutSourceIdentityRedownloadsAllViaExplicitPath` | JVM HTTP / 真机 HTTP | PASS | 解码丢弃历史条目；全部重下 |
| A21 | 多分片并发完成 | `ReplayNetworkRecoveryTest.concurrentSegmentCompletionsMergeAllProofs`；`ReplayNetworkMatrixDeviceTest` 全链路含并发分片；`ReplayResumeDeviceTest.concurrentSegmentProofsAreMergedWithoutLosingOtherProofs` | JVM HTTP / 真机 HTTP | PASS | 串行合并证明，4 个分片证明不丢失 |
| A22 | 下载取消双击 | `EditorViewModelTest.cancelReplayDownloadDoubleClickIsDeduplicatedPerTask`；`ReplayNetworkMatrixDeviceTest.cancelAndTargetReplacementDoNotCorruptNewTask` | JVM / 真机 | PASS | 同任务重复取消只下发 1 次；`markCancelling` 幂等 |
| A23 | 下载完成与取消同时发生 | `ReplayNetworkMatrixDeviceTest.cancelAndTargetReplacementDoNotCorruptNewTask` | 真机 | PASS | 完成先到后取消标记不改写已保存结果；服务 `finish` 以真实终态为准 |
| A24 | 下载目标被另一任务替换 | `ReplayNetworkMatrixDeviceTest.cancelAndTargetReplacementDoNotCorruptNewTask` | 真机 | PASS | 运行中拒绝另一任务；旧任务取消不命中当前新任务 |
| A25 | 同一素材被多个项目引用 | `SharedReplayDownloadDeviceTest.concurrentSubmitsFromTwoEntriesStartOneTaskRegisterOnceAndRecoverAfterAssetRemoval`；`ReplayAssetReuseTest` | 真机历史回归 + 本轮重跑 | PASS | 两入口合并为一个任务/登记一次；复用有效素材；失效后才重新下载 |
| A26 | 已下载文件被外部删除 | `ReplayNetworkMatrixDeviceTest.interruptedActiveTaskWithMissingSegmentResumesAndRedownloadsOnlyMissing`（分片外部删除）；`ReplayAssetReuseTest`（素材移除） | 真机 HTTP / 真机 | PASS | 外部删除后不复用，仅补下缺失部分/重新下载 |
| A27 | 可用存储空间不足 | `ReplayNetworkMatrixDeviceTest.insufficientStorageFailsBeforeAnyNetworkRequest` | 真机（`ReplayDownloadFiles` 注入可用空间 0） | PASS | 起链前失败并提示“存储空间不足”，零网络请求 |
| A28 | 下载过程中快速切换项目 | `EditorViewModelTest.rapidReplayProjectSwitchKeepsDownloadCardBoundToCurrentProject`；`EditorViewModelTest.replayDownloadIsIsolatedToTheCurrentProject` | JVM | PASS | 进度只绑定当前项目；切换 A→B→A 不串台 |

## 附加验收要求核对

| 要求 | 结果 | 证据 |
| --- | --- | --- |
| 有效分片按规则安全复用 | PASS | A05/A06–A08/A21；`ReplaySegmentReuse.canReuse` |
| 损坏、截断、来源不匹配分片不得复用 | PASS | A07/A08/A16/A17/A19/A20 |
| 缺少可信完整性证明禁止盲目续传 | PASS | `ReplayResumeRules` + `ReplaySegmentInspector` + A09/A20 |
| 链接失效后提供重新解析及确认路径 | PASS | `EditorViewModel.startReplayRedownload`/`ResolveReplayVideo`/`ReplayDownloadConfirmDialog(redownload)`；A15；`D3RecoveryUiTest` |
| 无法继续时不得误显示“继续下载” | PASS | `D3RecoveryUiTest.interruptedDownloadShowsCheckingThenResumeOrRedownload`；`D3RecoveryUiTest.replayRecoveryActionsRemainReachableAtNarrowWidthAndFontScale2` |
| 重新下载不得静默覆盖用户有效素材 | PASS | 新素材经 `VideoAssets.adopt` 登记；确认弹窗文案明确不覆盖已有成片；`ReplayAssetReuseTest` |
| 查看任务详情不自动更换底片 | PASS | `EditorScreen` 仅当前项目来源匹配且 `replayDownloadable` 才进入视频面板；否则提示“原回放项目不是当前项目” |
| 不产生重复下载任务 | PASS | `SharedReplayDownloadDeviceTest`；协调器 Working 互斥；A24 |
| 返回原编辑页面保持播放头、暂停及编辑状态 | PASS | 打开详情不改动 `EditorViewModel`；`EditorPlaybackTest`、`PlaybackReviewRegressionTest` |
| 下载恢复不永久停留在进行中 | PASS | 失败/取消/成功后 `finish` 写入终态；A02/A11/A22/A23；`ReplayDownloadService` finally 终态 |

## 本轮缺陷与修复

- **D3-04-D01（P1）**：中断任务分片校验失败时，显式“重新下载”被协调器严格续传前置校验拒绝，用户停留在错误提示无法重下。
  - 根因：`ReplayDownloadCoordinator.submit` 对普通提交与显式重新下载共用同一个硬门禁；UI 已明确区分 `NeedsReparse` 与 `RedownloadReplay`，但提交层未区分。
  - 修复：`ReplayDownloads.redownload()` → `ReplayDownloadCoordinator.redownload()` → `submitInternal(allowUnverifiedRedownload = true)`；普通 `submit` 保持严格校验。重新下载仍由下载器逐片执行 `ReplaySegmentReuse.canReuse`，仅重下缺失/损坏/身份变化分片。
  - 回归：`EditorViewModelTest.redownloadReplayFromNeedsReparseUsesExplicitRedownloadPath`、`ReplayNetworkMatrixDeviceTest.interruptedTaskWithCorruptSegmentRequiresExplicitRedownloadAndReusesOthers`、`legacyManifestWithoutSourceIdentityRedownloadsAllViaExplicitPath`。
- **D3-04-D02（P2）**：进程重启恢复失败/取消任务时无条件清理任务分片目录，与“失败/取消保留分片以便重试”不一致。
  - 修复：`ReplayDownloadCoordinator.restore` 对 `FAILED/CANCELLED` 记录保留对应任务目录，并仅清理派生大文件；成功任务与孤儿目录继续回收。
  - 回归：`ReplayNetworkMatrixDeviceTest.failedDownloadKeepsValidSegmentsAcrossRestartAndReusesThemOnRetry`。
- **D3-04-D03（P2，证据缺口）**：缺少可控真实 HTTP HLS 测试服务，A01–A28 无法真实注入断流/超时/错误/Range；存储不足缺少可控失败分支。
  - 修复：新增 `TestHlsHttpServer`（JVM）与 `DeviceHlsHttpServer`（androidTest）真实 socket HTTP 服务、请求计数与错误注入；为 `ReplayDownloadFiles` 增加内部可用空间注入构造，仅测试使用。
  - 回归：`ReplayNetworkRecoveryTest` 14 项、`ReplayNetworkMatrixDeviceTest` 11 项。

## 未执行 / 阻塞

| 项 | 状态 | 说明 |
| --- | --- | --- |
| 真实回放供应商外网下载与真实播放列表切换 | BLOCKED | 无授权真实回放源且环境无法访问外网；使用本地真实 HTTP 链路完整替代验证 |
| 真实 OS 杀进程后回放恢复 | NOT TESTED（本专项以新协调器实例 + 真实 journal/分片模拟重启） | 等价验证 `restore()` 状态恢复与文件复用；真实强杀进程此前在导出/AI 片段专项已有独立设备证据 |
| 连接超时黑洞注入 | NOT TESTED（单独） | 读取超时已真实注入；连接超时与读取超时共用同一 OkHttp 客户端超时配置 |

## Review Fix 01 补充（PR #158 独立审核整改）

### P1-01 下载服务启动失败恢复

- 复核成立并修复：`ReplayDownloadCoordinator.submitInternal()` 启动前台服务异常未回滚、无运行身份。新增 attempt 运行身份、异常分类、互斥回滚（保留有效分片/manifest、清理派生大文件、落 Failed/Cancelled 并持久化）、服务 Intent/回执携带 attempt、服务 `onCreate` 通道异常保护与 `onStartCommand` 失败回执。
- 回滚与并发规则详见 [service-start-failure-recovery.md](service-start-failure-recovery.md)；回归 `ReplayDownloadCoordinatorStartFailureTest` T01–T15：修复前 11/15 失败，修复后 15/15 通过；JVM 全量 1139 通过；既有设备回归 `ReplayNetworkMatrixDeviceTest`/`ReplayResumeDeviceTest`/`ReplayAssetReuseTest` 通过。
- EXTRA-01 素材绑定修复与回归见 [REVIEW-FIX-01.md](REVIEW-FIX-01.md)（原确认文案承诺与实际行为不一致的 P1 缺陷 D3-04-D05 已修复）。

### P2-01 真实可解码 HLS 媒体链路（独立于模拟 TS 结构测试）

- 使用 FFmpeg 生成真实 H.264/AAC m3u8 + MPEG-TS 夹具（30s 720p30 10 段、60s 1080p30 15 段、variant 对照），真机本地真实 HTTP → 生产解析/分片下载/`FfmpegRemuxer`/`VideoAssetStore.adopt`/`ExoVideoPlayer`/真实 Media3 导出。
- H01–H09、H11–H14 共 13 项 `RealHlsMediaDeviceTest` PASS；H10 真实 `adb am force-stop` 两阶段进程强杀恢复 PASS；14 个真实 MP4 主机 `ffprobe`/`ffmpeg -f null -` 全量校验 PASS；无重复素材登记、无意外替换。
- **H09 边界**：同索引同 URL 仅远端字节变化且无 ETag/版本/签名清单证明时**不可检测**（复用了已完成分片）；可检测的是 URL/查询参数、mediaSequence、分片数量变化。不得声称能识别所有远端内容变更。
- 详细矩阵、网络计数与字节统计见 [real-hls-media-verification.md](real-hls-media-verification.md) 与 `evidence/review-fix-01/real-hls/`。
