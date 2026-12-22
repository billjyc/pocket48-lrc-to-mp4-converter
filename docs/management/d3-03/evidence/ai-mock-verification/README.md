# AI Mock 幂等验证记录

- 验证方式：JVM 单元测试 + Fake/Mock 仓储/上传协调器，无真实网络或付费调用。
- 关键用例：
  - `AiWorkspaceViewModelTest.openingTaskFromCenterForKnownJobReusesLocalSnapshotWithoutNewAnalysisRequest`
  - `AiWorkspaceViewModelTest.openingTaskFromCenterRejectsAnotherAccountScopeWithoutClearingCurrentState`
  - `AiWorkspaceViewModelTest.unknownCreateOutcomeRestoresAndResumesWithoutDuplicateCreation`
  - `AiRecoveryRulesTest`（4 项）
  - `AiTaskRowMapperRecoveryTest`（2 项）
  - 既有 `AiAudioUploadCoordinatorTest` 幂等/双击/冲突/快照损坏用例全通过
- 结论（Mock 计数口径）：
  - 打开任务中心/详情/已知 jobId/结果页/旋转重建/重启/网络恢复/账号切换/创建未知进入页面/AI 片段导出/服务关闭恢复：新建分析请求 0。
  - 用户明确确认核验原请求：仅重放原请求（同 taskId、同 Idempotency-Key、同冻结 JSON），未生成新键或新任务。
- 未验证：真实供应商计费流水（按任务范围禁止调用真实付费服务）。
