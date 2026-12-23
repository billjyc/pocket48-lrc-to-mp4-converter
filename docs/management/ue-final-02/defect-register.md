# 缺陷与观察项登记

- 日期：2026-12-23
- 基线：`origin/main` @ `79c9475`（分支 `test/ue-final-02-real-ai-acceptance`）

## P0（无）

- 未发现重复扣费、用户数据丢失、账号数据串用、敏感凭据泄露或未授权创建 AI 任务。

## P1（无 Android 产品缺陷；外部阻塞单列）

| 编号 | 严重度 | 分类 | 描述 | 状态/处置 |
| --- | --- | --- | --- | --- |
| BLOCK-01 | P1（阻塞验收） | 后端/生产授权配置 | 生产 `/capabilities` 已启用 analysis/highlights，但 `POST /analysis-jobs` 返回 409 `one_job_limit_reached`；所有者补发授权返回 `authorization_gate_unavailable: 授权迁移未完成`（`MOBILE_AUTHORIZATION_POLICY`/迁移 046 未按升级手册就绪） | **未修复**（禁止本轮修改生产配置/数据库）。需所有者在生产主机按 `real-analysis.md` §2 补齐并发放一个 ≤5 元批次；客户端已保留原幂等键与已上传音频待复用 |

## P2（1 项已修复）

| 编号 | 分类 | 描述 | 处置 |
| --- | --- | --- | --- |
| DEF-01 | Android/状态提示 | 服务端明确返回 409 `one_job_limit_reached`（授权门禁拒绝、未插入任务）时，客户端首次创建将其按“结果未知、可能已受理”处理，界面展示“进度未知”，并弹出可能产生费用的核验确认，掩盖真实拒绝原因“本次授权仅允许一个分析任务” | **已修复**：`AiAudioUploadCoordinator.isCreateOutcomeAmbiguous` 仅对 409 的确定性门禁码（`one_job_limit_reached`、`authorization_expired`、`authorization_revoked`）判为非未知；其余 409（如 `idempotency_conflict`）及网络/5xx/401 等仍按未知保护。新增 2 项 JVM 测试，全量 1141 单测与设备回归通过 |

## P3 / 观察项

| 编号 | 分类 | 描述 | 处置 |
| --- | --- | --- | --- |
| OBS-01 | 测试环境 | `EditorImeLayoutTest#fullscreenRoundTripPreservesInputState` 首次运行偶发 IME 未弹出；单测重跑与完整类/批次重跑通过 | 环境偶发，非产品缺陷；记录于 `regression-report.md` §3 |
| OBS-02 | 测试夹具 | 并发启动宿主 MainActivity 运行 `AiClipBatchExportDeviceTest` 导致失败/冻结；纯 instrumentation 运行 4/4 通过 | 运行方式干扰，非产品缺陷；记录于 `regression-report.md` §3 |
| OBS-03 | 后端（历史） | 历史真实任务（2026-12-20）高光候选 0 条 | 历史结果；本轮未能新建真实任务，真实高光正例仍待验证 |
| OBS-04 | 后端能力 | `features` 不含 `highlight_reanalysis`/`highlight_review_budget` | 与生产配置 `MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false` 一致；Android 设置页文案已准确显示“重新推荐未开放”，无需修复 |

## 安全扫描

- 本轮新增证据/文档未包含密码、Token、AccessKey、API Key、签名 URL、真实设备序列号、完整账号资料或真实用户媒体文件（详见 `README.md` §安全与脱敏）。
