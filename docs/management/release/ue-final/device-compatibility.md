# 设备兼容性与异常恢复最终矩阵

- 基线：Android `main` @ `4b43a863b6de6403b632e083d8b341cc6fb6ece5`。
- 原则：优先复用已有真实设备证据；不把自动化/JVM 结果当作必须人工真机完成的项目；未验证项如实标注。
- 状态口径：`PASS` / `FAIL` / `NOT TESTED` / `BLOCKED`（需要说明的附注写在备注列）。

## 1. 设备范围与证据等级

| 设备 | 系统 | 本次连接/可用 | 当前 main 证据 | 历史证据 | 结论 |
| --- | --- | --- | --- | --- | --- |
| HUAWEI NOH-AN00 | Android 12 / API 31 / HarmonyOS 4.2.0.196 | 已连接 | D3-04 真机 187 项 + Review Fix 01 新增 21 项 + 既有回归 63 项（与 PR #158/main 同源码）；JVM 1139 | Phase 10.5、RELEASE-01/02、AI-CLOSEOUT | **PASS**（当前主验收设备） |
| OPPO PGFM10 | Android 16 / API 36 | 未连接 | 无 | UE-05/UE-06/UE100-B 真机（旧构建）；当前 main 未重测 | **NOT TESTED（当前 main）** |
| iQOO Neo 10 | 版本未采集 | 未连接 | 无 | 早期 B-05/UX-03-05 历史 iQOO 证据（旧构建/旧阶段） | **NOT TESTED（当前 main）** |
| Pixel API 36 模拟器 | 期望 API 36 | 不可用（仅有 API 31 AVD `ue04`；无 API 36 系统镜像；历史 API 36 启动 HVF denied） | 无 | Phase 10.5 记录 API 36 模拟器 HVF 失败 | **BLOCKED / NOT TESTED**（不将 API 31 冒充 API 36） |
| Android API 28 | 最低支持版本 | 无设备 | 无 | 仅代码/Lint 校验 | **NOT TESTED** |

> 设备矩阵门禁结论：**FAIL（未通过）**——不是功能失败，而是要求的 OPPO/iQOO/Pixel API 36 等设备范围未完成当前 release 构建验证。

## 2. 设备兼容性

| 验收项 | 状态 | 证据与说明 |
| --- | --- | --- |
| Android 版本兼容 | PASS（API 31 当前 / API 36 历史）；API 28 NOT TESTED | 当前 API 31 真机 D3-04；OPPO API 36 历史 UE 阶段；minSdk 28 未真机验证 |
| 不同厂商 ROM | PASS（HUAWEI 当前 / OPPO 历史）；iQOO NOT TESTED | HUAWEI HarmonyOS 4.2.0.196 当前 main；OPPO ColorOS/Android 16 历史证据；其他厂商后台策略仅代码/单测提示（RELEASE-02） |
| 竖屏、横屏及旋转 | PASS | D3-04 Review Fix 01 `D3OrientationDeviceTest` 真机 MainActivity 旋转/重建/返回；`D3LandscapeFixturesReviewTest` 844×390 横屏 1.0/2.0 字体；历史 `TaskCenterNavigationStateTest`/DeviceTest 重建恢复 |
| 360dp 小屏 | PASS（Compose 夹具）；物理 360dp 设备 NOT TESTED | D3-04 `D3ReviewFix390DpUiTest` 390×844×3 字体×深浅色 11 项；`D3RecoveryUiTest` 360dp+2.0 字体；`TaskCenterScreenTest` 360dp/1.5/2.0；NOH 物理宽度约 384dp |
| 大字体 | PASS | 1.0/1.5/2.0 字体矩阵：D3ReviewFix390DpUiTest、D3LandscapeFixturesReviewTest、D3RecoveryUiTest、TaskCenterScreenTest；0 截断/操作可达 |
| 深色及浅色模式 | PASS | 390dp 矩阵全部覆盖浅色/深色；RELEASE-01 B08 真机主题切换；UE100-E 深浅色截图 |
| 相册权限 | PASS（受控撤销/恢复）；系统级权限弹窗 NOT TESTED | `D3PermissionAccessReviewTest` 3 项：受控 Debug Provider 真实抛 `SecurityException`/`FileNotFoundException` + 真实 MediaStore 删除，前台 RESUMED 自动复核与点击前复核，恢复授权后按钮恢复；未修改系统权限；系统权限弹窗点击/回调 NOT TESTED |
| 存储权限 | PASS（API 31 自有 MediaStore）；API 28 存储权限 NOT TESTED | Manifest `WRITE_EXTERNAL_STORAGE maxSdkVersion=28`；API 31 相册发布与清理通过；真实 ENOSPC 未注入（见异常恢复） |
| 后台与锁屏行为 | PASS（前台导出/冻结恢复）；后台熄屏长导出 BLOCKED（系统限制） | 前台导出稳定；#129 收敛为 180s 无进展安全超时+可重试+OEM 提示；真机 `run_stop_freeze_recovery.sh 200` 200s 冻结→Failed(Timeout)→无残留/无发布→重试成功（D3-04 C4）；HarmonyOS 无可视前台时系统冻结进程无法用公开 API 根治 |
| 前台服务限制 | PASS（JVM 覆盖）；真实系统 FGS 限制注入 NOT TESTED | P1-01 `ReplayDownloadCoordinatorStartFailureTest` T01–T15 覆盖 `ForegroundServiceStartNotAllowedException`/`SecurityException`/`IllegalStateException` 回滚；真实设备通过系统限制触发 FGS 启动失败未注入 |

补充：真实 TalkBack 人工听审、人工语音听审 NOT TESTED（设备 `accessibility_enabled=0` 且未安装 TalkBack；Compose 语义 5 项通过，见 [ui-accessibility-review-fix.md](../../d3-04/ui-accessibility-review-fix.md)）；完整导出运行中主动切换分屏/锁屏/旋转组合 NOT TESTED（提供人工步骤）。

## 3. 异常恢复

| 场景 | 状态 | 证据与说明 |
| --- | --- | --- |
| 网络中断 | PASS | D3-04 A02/A03 30%/70% 真实 HTTP 断流；H02/H03 真实可解码 HLS 30%/70% 中断恢复；A14 读取超时真实注入；连接超时黑洞单独注入 NOT TESTED |
| 下载取消 | PASS | A22 取消双击去重；A23 完成与取消竞争；H11 真实取消后保留已确认 3 片、重提复用；`EditorViewModelTest.cancelReplayDownloadDoubleClickIsDeduplicatedPerTask` |
| 进程被杀 | PASS（下载/导出/AI 有设备/历史证据） | H10 真实 `adb am force-stop` 下载两阶段强杀恢复（只请求剩余分片）；RELEASE-01/RELEASE-02 导出强杀 phase1/phase2 恢复 Interrupted；AI 片段强杀恢复 `AiClipRecoveryDeviceTest`（历史 2026-12-22 11:50 批次）；当前 main 未重复导出/AI 强杀全量复跑 |
| 前台服务启动失败 | PASS（JVM）；设备级注入 NOT TESTED | 见上 P1-01 T01–T15；服务侧 `startForeground` 失败通过 `complete(Failed)` 回执；启动失败不残留 Working/ACTIVE、保留有效分片 |
| 低内存 | NOT TESTED | 未做真实 LMK/内存压力注入；仅有连续导出 3 轮 FD/线程/PSS 有界回归（RELEASE-01 D05） |
| 存储不足 | 下载 PASS；导出真实 ENOSPC NOT TESTED | A27 真机注入可用空间 0：网络前失败并提示；导出 ENOSPC 仅 JVM 分类/等价异常验证（RELEASE-01 D04 注明真实未注入） |
| 权限撤销 | PASS（受控真实异常）；系统权限弹窗 NOT TESTED | `D3PermissionAccessReviewTest` 真实 `SecurityException`/MediaStore 删除 + 恢复后重新可读；未撤销系统相册权限 |
| 重复提交 | PASS | D15/D16 双击/并发 5 次仅 1 任务；T15 正常启动与重复提交合并；`ProjectExportCoordinatorTest`/`ExportCoordinatorGateTest` 重复提交防重 |
| 重复导出 | PASS | D24 AI 片段重试不新建分析；`AiClipBatchExportDeviceTest` 已成功片段不重导、唯一命名；ExportJournal/Scene B 部分重试无重复发布 |
| 导出过程中退出页面 | PASS | C2 前台生命周期：返回/取消确认、取消双击、旋转/重建、临时失焦、后台/锁屏规则；`ProjectExportUiTest`、`RenderTaskScreenTest`、`ExportForegroundSessionTest`；真机冻结恢复 200s |
| 项目切换 | PASS | A28 下载中快速切换项目；X6 项目批次隔离/取消/重试；D3-04 EXTRA-01 切换项目不串台；`EditorViewModelTest`/`ProjectExportCoordinatorTest` |
| 账号切换 | PASS | `account-isolation.md` 全组件核对；D08/D09/D21；`TaskCenterNavigationStateTest.rapidAccountSwitchWithLateCallbacksNeverShowsForeignTasks...`、`logoutAndExpiry...`；真实登录态/服务端数据隔离未连接真实服务（客户端与隔离模型验证） |
| 任务状态未知 | PASS（客户端/隔离后端） | D11–D14/AI05–AI07/AI19；`unknownCreateOutcome...`、`repeatedVerificationTimeoutsKeepUnknownOutcomeFrozenKeyAndOriginalRequest`；后端隔离 AI19 模拟供应商未知 1 次 ASR、账本 `unknown_micros`、无自动重放；真实供应商 UNKNOWN 未验证（付费关闭） |
| 服务重启 | PASS（隔离/进程恢复）；生产真实服务重启 NOT TESTED | 后端隔离 AI11（API 重启同键复用）与 AI12（Worker 重启不自动重放）；Android 下载/导出进程重建恢复（A04/H10、AI 强杀恢复历史）；生产 Worker 状态无 SSH 未直接核验 |
| 失败重试 | PASS | H04/H05/H06/H11 恢复与重试；Scene B 部分失败仅重试失败片段；`ProjectExportCoordinatorTest` 失败后重试图标/无重复发布；`ExportJournalTest` 重试对账 |

## 4. 设备与恢复门禁结论

- **设备验收门禁：FAIL（未通过）**：要求的 OPPO PGFM10 / iQOO Neo 10 当前 release 构建未测、Pixel API 36 模拟器不可用、API 28 未测、人工 TalkBack 听审与系统级权限弹窗未验证；HUAWEI NOH-AN00 当前 main 覆盖充分，但不能替代完整设备矩阵。
- **异常恢复：PASS WITH NOTES**：核心恢复路径（断网/断点/取消/强杀/服务启动失败/重复提交/退出页面/项目与账号切换/未知状态/失败重试）通过；低内存、真实 ENOSPC、系统 FGS 限制注入与生产服务重启未验证。
- 不将上述任何 NOT TESTED / BLOCKED 项改写为 PASS；证据索引见 [d3-04/acceptance-matrix.md](../../d3-04/acceptance-matrix.md)、[d3-04/test-results.md](../../d3-04/test-results.md)、[d3-04/ui-accessibility-review-fix.md](../../d3-04/ui-accessibility-review-fix.md)。
