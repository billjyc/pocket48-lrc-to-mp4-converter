# P1-01 回放下载服务启动失败恢复

## 问题复核

复核 `58529cd` 的 `ReplayDownloadCoordinator.submitInternal()`：在互斥区写入 Journal `ACTIVE`、设置 `activeId` 与 `Working` 后，直接在主线程调用 `startService(started)`。由于 `ContextCompat.startForegroundService` / 系统前台服务限制、权限或 OEM 行为可能抛出：
- `ForegroundServiceStartNotAllowedException`（Android 12+ 前台启动限制，继承 `IllegalStateException`）
- `IllegalStateException`
- `SecurityException`
- 其他可预期 `Exception`

原实现未捕获异常做回滚，导致：
- 状态永久停留 `Working`，`activeId` 不清除，Journal 长期 `ACTIVE`；
- 同任务提交被误合并，不同任务被阻塞，取消无法落地；
- 本地已下载有效分片/可信 manifest 被滞留但任务不可用；
- 重试同一 `liveId` 时 taskId 相同，缺少运行身份无法区分启动批次。

结论：**P1 成立，已在原分支修复。**

## 实现方案

### 1. 运行身份（attempt / generation）

- 协调器新增 `activeAttempt` 与单调递增 `attemptCounter`；每次真正开启新运行生成 `Started(id, attempt)`。
- `hasWork(id, attempt)`、`activeAttemptFor(id)` 供服务 Intent / 取消 Intent 携带并核验本次运行身份。
- `finish(id, state, save, expectedAttempt)` 与 `complete(id, state, attempt)` 只对匹配的运行身份生效，旧服务的迟到终态不会覆盖新任务或已保存/已取消终态。

### 2. 启动失败回滚

`submitInternal()` 在启动服务时捕获异常：
- `ForegroundServiceStartNotAllowedException` → 明确失败文案“系统限制在后台启动下载服务，请将应用切回前台后重试”（使用类名比较，避免 minSdk 28 直接引用 API 31 类型导致 Lint NewApi）。
- `IllegalStateException` → “下载服务暂时无法启动，请重试”。
- `SecurityException` → “缺少启动下载服务的权限，请检查系统设置后重试”。
- 其他 `Exception` → “无法启动下载服务，请重试”。
- `CancellationException` 不被吞掉：先回滚本次尝试（若已标记取消则落 `Cancelled`），再继续抛出取消。

`failStartedTask(started, message)` 在 `Mutex` 内复核：
- `activeAttempt == started.attempt` 且当前仍为对应 `Working` 才回滚；
- 清除 `activeId`；
- 仅 `files.deleteDerived(id)` 删除拼接/封装中间产物；
- **保留 `segments/*.ts` 与 Journal 中的可信 manifest / 分片计数 / 已下载字节**；
- 落明确终态 `Failed`（若用户已并发 `markCancelling` 则 `Cancelled`），持久化 Journal `FAILED`/`CANCELLED` 与错误信息；
- 允许再次提交同一任务与不同任务，不自动重试，不产生重复服务/执行器。

### 3. 服务侧与并发

- `ReplayDownloadsImpl` 启动/取消 Intent 写入当前 `attempt`。
- `ReplayDownloadService`：
  - `onStartCommand` 使用 `coordinator.hasWork(id, attempt)` 判定当前任务，旧 Intent 不会误取消/误启动新任务；
  - `pendingCancellation` 携带 attempt；
  - 通知取消 PendingIntent 携带 attempt；
  - `onCreate` 通知通道创建异常捕获后由 `startForeground` 失败分支统一落失败态；
  - `startForeground`/启动执行器异常与任务协程 `finally` 都通过 `coordinator.complete(id, terminal, attempt)` 回执终态，不再覆盖新运行；
  - `Running` 记录 attempt，`onTimeout` 取消对应运行。

### 4. 可测试边界

- 新增内部端口 `ReplayDownloadRecordStore` / `ReplayDownloadWorkspace`（`ReplayDownloadPorts.kt`），生产实现分别为 `ReplayDownloadJournal` / `ReplayDownloadFiles`，由 `ReplayModule` 绑定；协调器状态机可在 JVM 用真实协调器 + 临时目录/内存 Journal 测试，无需 Android Context。
- 未改变服务 Intent 外部行为；未无条件重置 Idle、清空 Journal 或删除全部缓存。

## 回归测试（15 项，真实 `ReplayDownloadCoordinator`）

测试类：`app/src/test/java/com/pockt48/lrc_to_cc_video/data/replay/ReplayDownloadCoordinatorStartFailureTest.kt`

| 编号 | 用例 | 断言要点 | 结果 |
| --- | --- | --- | --- |
| P1-01-T01 | `t01_submitStartFailureRollsBackToTerminalState` | 普通 submit 抛异常 → `Failed`、`activeId`/attempt 释放、Journal FAILED、抛 `ReplayDownloadException` | PASS |
| P1-01-T02 | `t02_redownloadStartFailureRollsBackToTerminalState` | redownload 启动失败同样回滚 | PASS |
| P1-01-T03 | `t03_foregroundServiceStartNotAllowedIsMappedToExplicitFailure` | `ForegroundServiceStartNotAllowedException` → `Failed` 含“前台”提示 | PASS |
| P1-01-T04 | `t04_securityExceptionIsMappedToExplicitFailure` | `SecurityException` → `Failed` 含“权限”提示 | PASS |
| P1-01-T05 | `t05_startFailureNeverStaysWorking` | 不残留 Working/Interrupted，Journal 非 ACTIVE | PASS |
| P1-01-T06 | `t06_resubmitSameTaskAfterStartFailureSucceeds` | 失败后同任务可重新提交并再次启动服务 | PASS |
| P1-01-T07 | `t07_submitDifferentTaskAfterStartFailureSucceeds` | 失败后可提交不同任务 | PASS |
| P1-01-T08 | `t08_processRecreationRestoresExplicitFailureNotDownloading` | 新协调器 restore → 明确 `Failed`，不恢复为下载中，分片保留 | PASS |
| P1-01-T09 | `t09_validSegmentsAndManifestSurviveStartFailure` | 有效分片/长度、manifest、计数、字节保留；派生大文件清理；不删素材 | PASS |
| P1-01-T10 | `t10_startFailureConcurrentWithUserCancelEndsCancelledAndResubmittable` | 启动失败 + 并发取消 → `Cancelled`，可重提 | PASS |
| P1-01-T11 | `t11_staleStartFailureCannotPolluteNewAttempt` | 旧启动异常迟到不覆盖新运行 attempt/状态/Journal | PASS |
| P1-01-T12 | `t12_sameLiveIdConsecutiveRetriesKeepIndependentAttempts` | 同一 liveId 连续两次失败 → 独立 attempt，第三次成功 | PASS |
| P1-01-T13 | `t13_completedTaskCannotBeOverwrittenByLateStartFailure` | 已完成 `Saved` 不被迟到启动异常改写 | PASS |
| P1-01-T14 | `t14_serviceSideStartForegroundFailureEndsFailedWithoutStuckWorking` | 服务侧 `startForeground` 失败通过 `complete` 回执 → `Failed` 不卡 Working，可重提 | PASS |
| P1-01-T15 | `t15_normalStartAndDuplicateSubmitMergeRegression` | 正常启动、在途重复提交合并不重复启动、另一任务被拒绝、完成后复用有效素材 | PASS |

### 修复前后证据

- 修复前（临时还原 `startService` 未捕获回滚逻辑）：`15 tests completed, 11 failed`，见 `evidence/review-fix-01/service-start/p1-01-prefix-fail.log`。
- 修复后（含 EXTRA-01 新增用例）：`docs/management/d3-04/evidence/review-fix-01/service-start/p1-01-and-extra-01-postfix-pass.log` 通过；JVM 全量 `1139 passed / 0 failed / 0 errors / 0 skipped`。
- 既有设备回归 `ReplayNetworkMatrixDeviceTest`、`ReplayResumeDeviceTest`、`ReplayAssetReuseTest` 全部通过。

## 边界说明

- `Service.onCreate` 抛未捕获致命异常时进程崩溃属系统级行为；进程重启后由 Journal `FAILED`/`ACTIVE` 恢复为明确终态或 Interrupted，不会永久显示下载中。
- `ContextCompat.startForegroundService` 返回后“请求未被系统接受”无法同步获知；系统 Observable 的异常（FGS 限制/权限）走启动回滚，服务已收到请求但 `startForeground` 失败由服务 `complete(Failed)` 回执；启动回执/不匹配的旧 Intent 被 `hasWork(id, attempt)` 丢弃并 `stopSelf`。
- 设计未使用固定延时掩盖竞态；所有回滚与终态写入在互斥区内按 attempt 校验。
