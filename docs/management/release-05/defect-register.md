# RELEASE-05 缺陷与观测登记表

- 日期：2026-12-22
- 结论：本轮**未发现需修改生产代码的客户端或后端缺陷**；全部为阶段 A 零费用测试与隔离工具新增。记录以下测试/环境观测（不冒充产品缺陷，也不影响本轮通过结论）。

| 编号 | 级别 | 类型 | 现象与复现 | 根因 | 处理 | 状态 |
| --- | --- | --- | --- | --- | --- | --- |
| OBS-R05-01 | P3 | 测试顺序隔离 | OPPO：同一 instrumentation 进程先运行 `Ai02EvidenceTest`/`Ai02HomeEvidenceTest`（Compose 截图夹具）再运行 `Ai03CloseoutDeviceTest` 时，后者在“批量导出队列应启动”等待 30s 超时；单独运行 `Ai03CloseoutDeviceTest` 通过（8.921s）。 | 前序 Compose 夹具测试遗留页面/前台宿主状态影响导出前台门禁准入；与历史 `ExportCoordinatorEngineTest` 同类测试进程状态污染，不是导出逻辑缺陷。 | 证据中 `Ai03CloseoutDeviceTest` 采用独立进程运行；未修改生产/前台门禁规则。 | 观测（已规避） |
| OBS-R05-02 | P3 | 外部 Pytest 解释器 | 直接以绝对路径 venv python 运行全量 pytest 且不把 venv `bin` 放入 PATH 时，`test_mobile_preflight_wal.py` 10 项失败（子进程 `mobile-preflight.sh` 调用系统 python 报 `database unreadable or corrupt`）。 | 测试脚本通过子进程调用 `python`，需要 venv 在 PATH（或用 `MOBILE_PREFLIGHT_PYTHON`）；属于测试执行环境问题。 | 使用 `PATH=/tmp/pocket48-release-05-python/bin:$PATH ... pytest -q tests` 复跑，16/16 通过并纳入全量结果。 | 观测（环境） |
| OBS-R05-03 | P3 | 配置约束 | 高光最小候选时长 3s、标准审阅预算为时长 20%；用 10s 音频验证高光时预算仅 2s，真实规则输出 `no_candidates`/`review_budget_too_small`。 | 产品既有高光审阅预算/跨度规则，非缺陷。 | 使用 30s 受控音频（预算 6s，事件 4s/5s）完成真实高光链路验证；未修改产品阈值。 | 非缺陷 |
| OBS-R05-04 | P3 | 上传声明重放语义 | 已核验后同 `Idempotency-Key` 再次声明上传返回 409 `already_verified`（不返回原 Grant，不新增 upload）。 | 产品既有安全语义：已验证上传不得重复声明（避免覆盖/重复上传）；Android 以失败态正确映射。 | 设备 E2E 按该语义断言并记录；未改后端行为。 | 非缺陷 |
| LIM-R05-01 | P0 门禁 | 真实付费 | 未获授权：真实供应商正例、真实账单核对、真实 Job 数量 0。 | 授权状态 `REAL_PAID_TEST_AUTHORIZED=false`。 | Phase B 保持 BLOCKED；提供申请模板（见 `billing-verification.md`）。 | BLOCKED |
| LIM-R05-02 | P2 | 真实外部服务 | 真实阿里云 OSS/签名 URL 生命周期、真实 DashScope/LLM 网络与限流未验证。 | 本轮零费用约束，使用磁盘假 OSS 与 MockTransport。 | 待隔离桶/Phase B 授权后验证。 | NOT TESTED |
| LIM-R05-03 | P2 | 人工 UI | 真实后端下的 30 步手动 UI 操作、真实供应商结果人工质量评阅未执行。 | 本轮以真机真实协议 E2E + 真机脚本化 UI 回归 + Compose 截图夹具组合覆盖。 | 见 `ai-e2e-acceptance.md` 缺口，可后续人工补验。 | NOT TESTED |
