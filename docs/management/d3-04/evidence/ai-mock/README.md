# AI 幂等验证证据说明（零真实付费）

- 执行方式：JVM 单元测试（`./gradlew :app:testDebugUnitTest --rerun-tasks`，全量结果见 `../test-logs/jvm-unit-test-summary.txt` 与 `/tmp/d3-04-final-jvm.log` 归档）。
- 使用组件：`FakeAiRepository`、`FakeAiAudioUploads`、`ScriptedAiMobileApi`、`FakeAiOssClient`、`InMemoryAiUploadTaskStore`、`InMemoryAiSnapshotStore`、`InMemoryAiOperationJournal`。
- 关键计数断言类：
  - `AiAudioUploadCoordinatorTest`（35 项，含本轮新增 `repeatedVerificationTimeoutsKeepUnknownOutcomeFrozenKeyAndOriginalRequest`）
  - `AiWorkspaceViewModelTest`（含未知创建确认、已知 jobId 只读打开、迟到响应、确认令牌失效）
  - `DefaultAiRepositoryTest`、`AiAudioUploadHttpChainTest`、`AiRemoteIsolationTest`、`AiProjectBindingStoreTest`、`AiLocalStoresTest`
- 真实调用次数：ASR 0、LLM 0、生产 OSS 0、生产数据库 0、真实用户音频上传 0。
- 证据边界：Mock/Fake 计数只能证明客户端在打开/恢复/核验/切换账号/重建等路径没有发起额外创建/上传并复用原幂等键与冻结参数，**不能等同于真实供应商计费流水**；真实计费核验 BLOCKED（按范围禁止）。
- 未创建真实账单或费用记录；未连接真实 API 服务地址。
