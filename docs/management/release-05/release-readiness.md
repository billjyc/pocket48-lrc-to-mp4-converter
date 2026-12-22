# RELEASE-05 AI 门禁评估与下一阶段建议

- 日期：2026-12-22
- 评估范围：Android 客户端 AI 全链路 + pocket48-summarizer 移动 AI 后端（隔离环境，Zero-paid Phase A）。服务端发布/运维由 RELEASE-03 独立负责；本轮未修改生产配置。

## 1. AI 门禁矩阵

| 门禁 | 验收重点 | 本轮结论 | 依据 |
| --- | --- | --- | --- |
| Android 与后端真实跨进程联调 | 契约、HTTPS、adb reverse、隔离 API/Worker/DB | **PASS** | OPPO 真机 `Release05BackendE2eDeviceTest` + CP-E2E 5 组场景；真实 API/Worker 进程 + 临时 SQLite + TLS 代理 + Fake 供应商/假 OSS |
| 音频提取与上传 | 提取、无音轨提示、摘要、授权、直传、complete、生命周期 | **PASS WITH NOTES** | 真机真实链路提取/上传/核验通过；生命周期/异常由 BE-PY/AND-JVM；真实阿里云 OSS NOT TESTED |
| AI 摘要/高光/审核/导出 | 结果解析、证据、审核调整、单片段/批量导出、不重复付费 | **PASS WITH NOTES** | CP-E2E 真实结果 + 71 项 OPPO 真机 AI 测试；真实模型质量人工评阅 NOT TESTED |
| 幂等/防重复计费/异常恢复（D01–D30） | 30 项矩阵 | **PASS（零费用层）** | 跨进程 E2E + AI 矩阵 21 行 + 后端 pytest + Android JVM/真机；无重复 Job/重复付费；OS 级强杀本轮部分覆盖 |
| 账号与隐私隔离 | 账号/服务地址/项目/快照/迟到响应 | **PASS** | CP-E2E A→B→A、404/401/409；OPPO 设备脚本化账号用例；JVM 作用域矩阵 |
| 预算账本与一次性授权 | 5 CNY 硬上限、预留/结算/unknown、门禁 | **PASS（隔离账本）** | 5 组场景账本核对；MTX AI19/20；BE-PY budget/preflight/paid-call safety |
| 真实付费 AI（Phase B） | 真实 Job、真实上传、真实 ASR/LLM、真实账单 | **BLOCKED** | 未授权：`REAL_PAID_TEST_AUTHORIZED=false`；真实调用 0、真实费用 0 元 |
| 后端生产运维 | 部署/监控/回滚 | **OUT OF SCOPE** | RELEASE-03 独立门禁 |

## 2. 最终判定

- **零费用阶段 A：通过（PASS WITH NOTES）**。真实跨进程协议与业务数据链路、音频提取/上传/分析/结果、幂等与预算安全、账号隔离、Worker/API 重启恢复均获得本轮实际证据；统计与证据见 `test-results.md` 与 `evidence/`。
- **正式发布 AI 门禁：有条件通过（CONDITIONAL / 真实付费 BLOCKED）**。客户端/后端代码与零费用安全机制未发现阻塞缺陷；但真实供应商正例、真实 OSS、真实计费流水核对尚未执行，不能将 Fake 结果作为真实计费结论。**不将真实付费门禁标记为 PASS**。
- **Issue 建议**（不自动关闭）：
  - #108：统一工作台 AI 面板/审核/导出与旧入口回归在本轮 OPPO 真机自动化 + 真实后端数据层 E2E 通过；真实付费 AI 与人工 30 步 UI 未完成，建议保持 open 并记录剩余：真实服务授权结果、人工 UI 逐项记录、多品牌设备。
  - #152：防重复计费 D01–D30 零费用矩阵与跨进程 E2E、账号隔离、任务中心/导出跨页回归证据补齐；真实服务端任务数/扣费证据仍缺（Phase B），建议保持 open，待真实授权后补充请求标识/任务数/账单证据。
  - #100：统一工作台共享素材/时间轴/导出与 AI 结果闭环在隔离真实后端与真机自动化通过；仍缺真实登录态/真实模型质量与多设备人工证据，建议保持 open。
  - #37：任务中心与 AI 任务/导出记录联动及恢复在既有 D3 证据 + 本轮 CP-E2E/Android JVM 验证中保持；真实服务端任务状态与防重复计费真实账单未核对，建议保持 open，完整历史策略（#153）另行评审。
  - #5：本轮补充 Android↔本地隔离后端跨进程真实链路、30 项幂等矩阵与设备侧 AI 证据；外部真实付费 AI/真实 OSS/多品牌设备等仍为缺口，建议保持 open。

## 3. 进入下一阶段条件

- 进入 **RELEASE-05 Phase B（真实付费验收）**：需所有者按 `billing-verification.md` §3 明确授权并提供受控音频/测试账号/环境；执行前必须通过既有 preflight 与费用估算审批。未满足前保持 BLOCKED。
- 进入 **RELEASE-06 正式签名验收**：仍需 #116 正式签名资料（独立门禁，本轮未处理）。
- 真实生产服务器/运维变更：由 RELEASE-03 独立推进，本轮未部署、未修改生产环境。
