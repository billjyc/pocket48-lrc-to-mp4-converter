# Gate 07：AI 真实联调及计费安全

- 审计基线：Android `main` `3247cb4`；Backend `main` `f6ba90f`（生产 `c3fc00c`）
- 证据：[release-05/release-readiness.md](../release-05/release-readiness.md)、[release-05/billing-verification.md](../release-05/billing-verification.md)、[release-05/idempotency-matrix.md](../release-05/idempotency-matrix.md)、[release-05/account-isolation.md](../release-05/account-isolation.md)、[release-05/test-results.md](../release-05/test-results.md)、[d3-04/ai-idempotency-and-billing.md](../d3-04/ai-idempotency-and-billing.md)、[release/ue-final/ai-acceptance.md](../release/ue-final/ai-acceptance.md)、[ai-int/AI-CLOSEOUT-acceptance-report.md](../ai-int/AI-CLOSEOUT-acceptance-report.md) §12
- 本轮未发起任何真实付费 ASR/LLM/OSS 调用；未修改生产开关、预算账本或单任务授权。

## 1. 接口与数据契约

| 项 | 结论 | 证据 |
| --- | --- | --- |
| Android ↔ 后端接口一致 | PASS | `HttpAiMobileApi` 与 Backend `mobile/api.py`：`Idempotency-Key`、上传 sign/complete/abandon、创建任务、只读状态/结果、重试/取消/高光重分析、账号 scope；D3-04 静态核对 + RELEASE-05 跨进程 E2E（Android 真机 ↔ 本地隔离 FastAPI/Worker/TLS/Fake 供应商/假 OSS） |
| API 与 Worker 一致契约/数据库 | PASS（隔离） | 隔离后端真实进程 + 临时 SQLite + 迁移；Worker 只读/写入预算账本与任务状态；pytest 775 passed（含移动幂等/预算/恢复用例） |
| 音频上传授权与 OSS 直传 | PASS WITH NOTES | 真机提取 m4a、上传授权、直传、complete 核验、重复声明 409；**真实阿里云 OSS NOT TESTED**（隔离用假 OSS/本地 TLS）；真实 OSS RAM 最小权限未核验 |
| 分析任务创建与幂等 | PASS | D01–D25、隔离后端 AI01–AI08：同键/并发/响应丢失/API 重启均仅 1 Job；同键不同参数 409 `idempotency_conflict` |
| 账号隔离 | PASS（客户端/隔离） | A↔B、A→B→A、401/404、迟到响应丢弃、项目/快照/导航作用域；真机 + 隔离后端 AI14–AI16；生产真实账号数据隔离未独立核验 |
| 原始请求参数冻结 | PASS | 未知提交冻结幂等键与原始请求，`forceNew` 不能绕过；需显式核验（D11–D14/D19/AI05–AI07/AI19） |
| 模型调用计数 | PASS（隔离） | 跨进程宿主摘要：`jobs_count=1`、`uploads=1`、`actions create=1 grant=1`、`provider_calls asr_submit=1 asr_task=1 asr_result=1 llm_summary=1 llm_highlight=1`；Kill/重启恢复测试 |
| 音频计费时长/Token/预算账本 | PASS（隔离账本） | 迁移 043/044；预留保守上限、结算、`unknown_micros` 冻结；5 CNY 上限、单任务授权；隔离场景账本核对 `spent=3520 micros`；**真实供应商账单/扣费流水 BLOCKED** |
| 供应商结果未知处理 | PASS（隔离） | AI19：ASR 仅 1 次、不自动重放、`remote_outcome_unknown` 不可重试、unknown 冻结；真实供应商 UNKNOWN 未验证（付费关闭） |
| 已知 Job 只读查询 | PASS | 未知/重启后先查询已有 Job/结果，不盲目重放；只读状态/结果接口无副作用；任务中心只读聚合 |
| Worker 重启恢复 | PASS（隔离） | API/Worker 重启、Kill 恢复场景：任务不重复创建、账本不重复扣费、未知不释放；生产 Worker 实时状态未核验 |
| 同请求不重复收费 | PASS（零费用层） | 跨进程 E2E 首次创建 + 幂等重放 `proxy_mobile_creates=2` 仅产生 1 Job/1 次供应商调用；预算不足 0 供应商调用；一次性授权消费后 409 |
| 结果恢复与安全清理 | PASS（隔离/代码） | 重建 Repository 恢复会话/结果；上传清理复查（迁移 045）、迟到 PUT 复查、normalizing 失败清理；生产 OSS 实际清理仅历史归档（AI-CLOSEOUT §12：deleted 5、对象 0、unknown 0），本轮未直接访问 OSS |

## 2. 证据一致性核对

| 证据 | 结论 |
| --- | --- |
| Android 请求记录 vs 后端 Job 数量 | 一致：设备证据 `jobs_count=1`、`create=1`、`grant=1`（RELEASE-05 `host-summary.json`，仅本地隔离环境） |
| Worker 调用记录 vs 供应商实际调用 | 隔离 Fake 供应商调用计数一致；**真实供应商调用明细缺失（无真实付费调用）** |
| 预算账本 vs 真实账单 | 隔离账本自洽；**真实账单核对 BLOCKED**；历史生产账单归档：预算上限 5 CNY、已结算 0.069455 CNY、授权 consumed、付费能力关闭（AI-CLOSEOUT §12/RELEASE-01，负责人归档，非本轮独立读取） |
| 分析结果可用性 | 隔离 Fake 供应商返回 2 章摘要 + 1 条高光，客户端审核/导出通过；真实生产历史唯一任务返回摘要 4 章 + 高光 0 条（真实多高光正例 NOT VERIFIED）；本地夹具 3 条高光审核/批量导出通过（明确为夹具） |
| 真实设备 ↔ 生产 API | 历史 G3/G4（2026-12-20）真机 aiInt 连 `api.snh48stats.top` 完成 1 个真实任务；当前 `aiInt`/Release 默认关闭生产 AI；本轮未发起真实付费任务 |

## 3. 生产 AI 开关与产品决策

- Release 配置（`app/build.gradle.kts`）：`AI_USE_FAKE=false` 固定，`AI_PRODUCTION_ENABLED` 默认 `false`（仅 `-PaiProductionEnabled=true` 才允许），`AI_ALLOWED_HOST=""`。
- Release 实际入口（RELEASE-06 临时测试签名模拟器）：AI 面板显示“正式 AI 服务尚未启用…已停用”。
- 风险：仓库文档记录了“付费能力保持关闭/授权 consumed”，但**未找到所有者明确写明“首版正式发布不开放生产 AI”的独立产品决策记录**；需在 [owner-decisions.md](owner-decisions.md) 中补充确认。审计未自行关闭或开启任何生产 AI 功能。

## 4. 未验证/阻塞项

1. 真实付费 Phase B：`REAL_PAID_TEST_AUTHORIZED=false`，真实 Job 数 0、真实费用 0；真实 ASR/LLM 多高光正例、真实 OSS、真实供应商账单/调用明细未验证/BLOCKED。
2. 真实模型结果质量（摘要/高光召准/转写准确度）人工评阅 NOT TESTED。
3. 真实后端下 30 步手动 UI 全流程人工点按 NOT TESTED（脚本化 UI + 跨进程数据层 E2E 已过）。
4. 生产实时开关/预算账本/数据库隔离未独立读取（无生产只读凭据）。
5. 真实系统级 App 强杀恢复本轮未重跑（依赖 Repository/文件恢复与历史 OS 强杀证据）。

## 5. 判定

**Gate 07：PASS WITH NOTES（仅“生产 AI 停用/零费用”范围）**。接口契约、幂等、账号隔离、预算/单任务门禁与 Worker 恢复在隔离环境与真机跨进程 E2E 层通过，未发现重复收费或跨账号泄露路径；**真实付费计费安全未验证（BLOCKED）**。若首版启用付费 AI，则本门禁为 BLOCKED，需所有者另行授权并按 RELEASE-05 `billing-verification.md` 完成真实正例与账单对账；首版保持停用需所有者书面确认。
