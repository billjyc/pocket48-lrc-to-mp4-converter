# RELEASE-05 账号及隐私隔离验证

- 日期：2026-12-22
- 设备：OPPO PGFM10 / Android 16 / API 36（Debug + AndroidTest）
- 结论：**PASS**（设备真实后端隔离 + OPPO 脚本化账号切换回归 + Android JVM 账号/作用域矩阵 + 后端隔离矩阵）；真实账号云端数据隔离未连接生产服务。

## 1. 真实后端设备/跨进程实测

| 场景 | 实测结果 | 证据 |
| --- | --- | --- |
| 账号 A 登录 → 上传/创建/分析/结果 | A 拥有 1 个 Job；completed；结果可读 | `evidence/backend-e2e/backend-e2e-main.json`、`evidence/device-e2e/*` |
| 账号 A 退出（logout） | 204；旧 token 访问 job 返回 401 | 同上 |
| 账号 A 切换 B | B 可登录并获得自身 capabilities；访问 A 的 job/result 均 404；B 新建任务因一次性授权已消费 409 `one_job_limit_reached`；B 本地快照无 A 数据 | 同上 `account_isolation` |
| A→B→A 切换 | A 重新登录后可见原任务与结果（本地快照/服务端），不产生新创建/供应商调用 | CP-E2E main + 设备 E2E |
| 服务端地址切换 | `AiAccountScope(server, account)` 同时绑定服务地址与归一化账号；本地快照/操作日志/上传任务按 scope 分隔（Android JVM 全量通过） | `AiLocalStoresTest`、`AiWorkspaceViewModelTest`、`GatedAiMobileApiTest`、`AiAudioUploadCoordinatorTest.sameRequestForDifferentAccountCreatesIsolatedTaskAndIdempotencyKey` |
| 旧账号请求延迟返回 | JVM `accountSwitchClearsVisibleStateAndLateResponseCannotPolluteNewAccount`、`activeToActiveAccountSwitchDiscardsLateRestoreResponseAndKeepsAccountsIsolated`；MTX AI16 旧 token 401、无数据泄漏 | AND-JVM / MTX |
| 旧项目绑定恢复 | JVM `projectBindingRestoresProjectIdForSameAccountWithoutNewTaskAndNeverLeaksToOtherAccount`、`clearedSavedJobDoesNotFallbackRestoreOldAccountTaskAfterRecreation` | AND-JVM |
| 页面重建期间账号变化 | JVM `restoredReviewIsPreservedAcrossNewAiVersionAndAccountSwitchClearsIt`、`AiOperationRestartPersistenceTest` | AND-JVM |
| AI 确认弹窗期间账号变化 | JVM `verifyConfirmationInvalidAfterTaskSwitchAndDoubleConfirmOnlyRunsOnce`、`openingTaskFromCenterRejectsAnotherAccountScopeWithoutClearingCurrentState` | AND-JVM |
| 相同名称不同来源项目 | 项目绑定按稳定 projectId/来源身份隔离；JVM 项目绑定与 D3 任务中心隔离测试 | AND-JVM / 历史 D3-04 设备回归 |

## 2. OPPO 真机脚本化账号回归（本轮通过）

`Ai02CacheAndAccountDeviceTest` 4 项、`Ai02WorkspaceDeviceTest` 4 项、`AiWorkspaceScreenTest` 27 项、`AiPanelWorkflowTest` 15 项、`AiHomeIntegrationTest` 4 项、`D3AiRecoveryUiTest` 2 项、`Ai02PreviewDeviceTest` 7 项、`AiClipExportDeviceTest` 1 项、`AiClipBatchExportDeviceTest` 4 项、`AiServiceSettingsScreenTest` 2 项在本轮 70 项批次全部通过，覆盖：退出/切号清空旧结果、旧账号迟到响应不污染新账号、不同账号任务不可取消、重登恢复、账号失效/重登、切号后缓存隔离。

## 3. 数据范围核对

| 数据 | 隔离结果 | 依据 |
| --- | --- | --- |
| 项目绑定 | PASS | project binding 按账号 scope 存盘；JVM 不跨号恢复 |
| 上传记录/任务 | PASS | `AiUploadTaskStore` 按 `AiAccountScope` 存盘；切号即时清空可见状态；MTX AI15/16 |
| 任务列表/详情 | PASS | 服务端按 owner_id 过滤（B 读取 A → 404）；本地任务中心按账号作用域读取 |
| 分析摘要/转写/高光/审核 | PASS | 服务端结果归属 owner；本地快照/审核存储按 scope；设备 E2E 验证 B 无快照 |
| 文件地址/素材 | PASS | 上传对象 key 绑定 owner/upload；结果中不暴露签名 URL（假 OSS）；设备 E2E 仅测试素材 |
| 导出队列 | PASS | AI 片段导出队列按 `AiAccountScope` + jobId 持久化；JVM `AiClipStoresTest` |
| 本地快照/待确认操作 | PASS | `FileAiSnapshotStore`/`FileAiOperationJournal` 按 scope；未知结果与冻结请求按账号隔离 |

## 4. 未验证

- 真实生产账号（多账号）在云端服务的隔离与真实登录失效/限流行为（本轮仅隔离本地后端 + 测试账号）。
- 真实多设备同账号并发登录冲突（服务端会话表行为由后端 pytest 覆盖基本逻辑）。
