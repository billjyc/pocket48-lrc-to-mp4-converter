# G4 执行进度（当前状态）

更新时间：2026-12-18（CST）。本文件为当前交接入口；历史执行快照不得当作当前运行状态。

## 1. 当前阶段状态

| 阶段 | 状态 | 说明 |
|---|---|---|
| G4-A | **PASS WITH NOTES** | Backend 费用账本与隔离准备已完成；保留主账号凭据安全例外、事前人工标注豁免 |
| G4-B 所有者授权 | **PASS** | 最多一个新 job/一次完整分析；新增累计预算 CNY 5.00 |
| G4-B 零付费预检 | **部分 PASS** | 隔离库/migration 043/初始预算/preflight/样本哈希核验通过；API/Worker 运行态尚未验证 |
| G4-B 自动付费重试门禁 | **FAIL — P1** | Backend c72c00f 高光 429 safe-to-repeat + worker requeue；高光 scan cycle 对格式失败块可再次 dispatch |
| G4-B 供应商计费上界 | **NOT VERIFIED — P1** | 65536 为应用配置，不是供应商可核验硬上限 |
| G4-B 真实分析 | **NOT TESTED / BLOCKED** | 真实 ASR/LLM 0 次；新 job 0；新增费用 ¥0 |
| G4-C | **NOT STARTED** | 不在当前授权内 |

## 2. 本次执行事实（TRAE CN 报告）

- Android：`feature/ai-int-g0-prep` @ `8a537bf615935dcdb7e91f240af0445203580b94`。
- Backend：`chore/ai-int-g0-prep` @ `c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0`。
- 设备：HUAWEI NOH-AN00 / Android 12 / API 31。
- 样本 SHA-256 与所有者授权值一致。
- 隔离目录 `/tmp/p48-g4b-precheck`，权限 0700；env 0600；未复制所有者秘密。
- migration 043 已应用；预算账本 limit=5,000,000 micros，spent/reserved/unknown=0，guard_state=ok；调用/job/upload/stage 均为 0。
- preflight exit 0；无活动任务、租约、calling/unknown。
- 无服务进程或端口监听；API/Worker 未启动。
- 未执行上传、CreateJob、OSS 操作、真实 ASR/LLM 调用；新增费用 ¥0。
- 生产 Web 数据库未连接/修改。

以上设备、SQLite 和本地环境事实来自 TRAE CN 执行报告；ChatGPT 未独立访问该设备或本机数据库。

## 3. ChatGPT 源码复核

ChatGPT 通过 GitHub 只读获取 Backend commit `c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0` 的相关文件，确认：

1. `mobile/highlights/scan.py` 的 HTTP 429 分支可返回 `retryable=True, safe_to_repeat=True`。
2. `mobile/worker.py` 会对 safe-to-repeat 失败重新排队付费阶段。
3. `mobile/highlights/scan.py` 存在多轮 scan cycle，失败块可能重新 dispatch。
4. 通用 `clients/llm.py` 有 retry/truncation 机制，但移动 summary/highlight 配置 `external_retry_attempts=1`；不应把通用代码单独当作移动路径已重试的证据。
5. summary、job resume、lease recovery、App 恢复和 worker restart 等其他入口仍须在修复批次中完整审计。

## 4. 后续唯一推进任务

GitHub Issue：[#56 — Remove mobile paid retries before G4-B execution](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/56)。

独立 remediation 批次要求：

- 每个移动端付费逻辑 call key 最多一次真实供应商请求。
- 429、malformed JSON、schema/语义校验失败、截断均终态，不得自动再次 dispatch。
- timeout、transport、5xx、usage 缺失/歧义、取消/响应丢失保持 unknown/frozen，永不重投。
- 移除移动高光 paid retry cycles 与 Worker 对付费阶段的 safe-to-repeat requeue。
- 审计 summary 和全部移动付费路径；覆盖 worker restart、lease expiry、App recovery、job resume 和人工重触发。
- 保留成功结果缓存、并行请求 drain 和幂等性。
- 非移动/Web 重试行为不变，除非单独批准。
- mock-only 测试；不得调用真实供应商。
- 取得 Qwen3.7-plus 供应商可核验的单次最大计费输出 Token 与 reasoning token 计费规则；否则继续阻断。
- 修复后提交 Backend 源码、测试、Git Diff、执行日志和更新后的门禁报告。

## 5. 重新进入 G4-B 的条件

必须全部满足：

1. P1 自动付费重试缺陷修复并通过源码审查。
2. mock 测试证明 429/schema/truncation/unknown/restart/recovery 均不会产生第二次付费请求。
3. 供应商计费上界得到权威证据，或存在可验证的供应商侧硬限制。
4. API/Worker 版本、隔离 HTTPS 入口和单 Worker 运行方式验证通过。
5. 新隔离库账本初始状态正确，preflight 通过。
6. 设备、APK 构建属性和样本 hash 再次核验。
7. 原有所有者授权仍适用：最多一个新 job、一次完整分析、累计新增 CNY 5.00；未知不重试。

任何条件未通过，继续 BLOCKED，不得付费调用。

## 6. 历史与安全说明

- 不复用旧 `/tmp/p48-g3`、旧数据库、旧进程、旧端口或旧 guard。
- 不清空账本、不释放 unknown、不手工核销。
- 不创建第二个 job，不扩大 CNY 5.00 上限。
- 不修改生产 Web 数据库，不部署、不合并 main、不发布。
- G4-B 真实执行仍为 NOT TESTED；不得标记 VERIFIED。
