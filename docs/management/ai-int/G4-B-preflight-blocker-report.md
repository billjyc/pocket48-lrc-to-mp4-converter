# AI-INT G4-B 付费前置门禁阻断报告

日期：2026-12-18（CST）  
关联：#46 #50 #51 #52 #53 #54 #56  
执行提示词：`G4-B-execution-prompt.md`（来自分支 `docs/ai-int-g4b-authorized-gate` @ `94c8aea`）

## 1. 结论

**FAIL（付费前置门禁未通过）；G4-B 真实分析 NOT TESTED。**

| 项目 | 本轮结果 |
|---|---:|
| 真实 ASR/LLM 调用 | 0 |
| 新增 job | 0 |
| 上传 / CreateJob / OSS 操作 | 0 |
| 本次新增费用 | CNY 0.00 |
| 生产数据库修改 | 0 |
| G4-B 真实结果 | NOT TESTED |

停止符合所有者授权与执行提示词。不得将本轮记为真实分析成功或 G4-B VERIFIED。

## 2. 基线与环境（实施报告记录）

- Android：`feature/ai-int-g0-prep` @ `8a537bf615935dcdb7e91f240af0445203580b94`，工作区干净。
- Backend：`chore/ai-int-g0-prep` @ `c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0`，本地/远端一致。
- 设备：HUAWEI NOH-AN00 / Android 12 / API 31。
- 样本：`12min.mp4`，261,476,002 bytes，732.405 s，SHA-256 与授权值一致：`e4d8939f402772275cdc7adfd0d12e2e15a8486ae919ac30797d06c1e6381812`。
- 新隔离目录：`/tmp/p48-g4b-precheck`；目录 0700，env 0600；API/Worker 未启动。
- 隔离库：migration 043 已应用；预算 CNY 5.00，spent/reserved/unknown 均为 0，guard_state=ok；调用/job/upload/stage 记录为 0。
- preflight exit 0，无活动、租约、calling 或 unknown。
- 生产 Web 数据库未连接/未修改；所有者凭据未读取、复制或输出。

以上为 TRAE CN 执行报告所述事实；ChatGPT 本轮独立复核了 Backend 指定 commit 的相关源码，但未访问其本地设备、数据库或运行环境。

## 3. 阻断原因

### P1-A：移动高光存在自动付费重试

ChatGPT 对 Backend commit `c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0` 的 GitHub 源码进行只读核查，确认：

1. `src/pocket48_summarizer/mobile/highlights/scan.py`：HTTP 429 分支返回 `StageFailure(retryable=True, safe_to_repeat=True)`，attempt < 2 时允许重试。
2. `src/pocket48_summarizer/mobile/worker.py`：`retryable && safe_to_repeat` 会把模块重新置为 pending、job 重新排队。
3. `scan.py`：付费 scan 存在最多三轮的 cycle；格式/语义校验失败后，下一轮可能重新准备失败块并再次 dispatch。
4. `src/pocket48_summarizer/clients/llm.py` 存在通用 retry/truncation 机制；移动 summary/highlight 将 `external_retry_attempts=1`，因此不能单凭通用客户端循环断言移动路径必然发生第二次调用。该点仍需在全路径审计中保留。
5. `src/pocket48_summarizer/mobile/summary.py` 的调用失败/缓存恢复语义也应一并纳入审计，避免只修高光而遗漏其他移动付费路径。

结论：高光业务层自动重试证据成立，违反本次 G4-B 明确的“无付费自动 retry / schema retry / 429 retry”要求。

### P1-B：供应商单次计费上界未获证明

`MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS=65536` 是应用侧配置，不等于供应商可核验的硬性计费上限。历史 G3 completion usage 超过请求 max_tokens 设置，故不能仅凭请求参数证明实际计费封顶。

需要取得适用于 `qwen3.7-plus` 的供应商权威计费规则/确认，明确 reasoning tokens 是否计入 completion、计费字段定义、最大可计费输出 Token 及任何模型侧硬限制；或改用可被供应商强制执行且可审计的限制。未取得前不得真实付费。

### 非本轮主阻塞的执行环境待验证项

- aiInt 安装包与本地 APK 字节一致性、构建属性和 `AI_ALLOWED_HOST` 尚未验证。
- 标准 API 入口需要 HTTPS 终止代理/等效方案，并验证 `X-Forwarded-Proto` 与移动端 HTTPS 校验。
- 标准 Worker 入口可能同时启动 Web DurableWorker；需证明旧 Web 功能关闭、隔离环境下仅一个 Worker 实例。
- API/Worker 尚未启动，因此版本一致性和实际 HTTPS 服务主机未验证。

## 4. 费用与账本

隔离库初始账本：

```text
currency=CNY
limit_micros=5000000
spent_micros=0
reserved_micros=0
unknown_micros=0
guard_state=ok
pricing_version=cn-2026-12
mobile_budget_calls=0
mobile_jobs=0
mobile_uploads=0
mobile_stages=0
preflight=PASS (exit 0)
```

本次没有真实调用，新增费用 CNY 0.00；不存在本次 pending 账单。历史账单不得混入本次费用。

## 5. 当前阶段门禁

| 门禁 | 状态 |
|---|---|
| G4-A | PASS WITH NOTES |
| G4-B 所有者授权 | PASS |
| G4-B 环境/账本准备 | PASS（以实施报告证据为准；API/Worker 运行态未验证） |
| G4-B 无自动付费重试 | **FAIL** |
| G4-B 供应商计费硬上界 | **NOT VERIFIED** |
| G4-B 真实分析 | **NOT TESTED** |
| G4-B 真机结果验收 | NOT TESTED |
| G4-C | NOT STARTED |

## 6. 后续处理

已建立 GitHub Issue #56：`[AI-INT][P1] Remove mobile paid retries before G4-B execution`。

修复必须作为独立后端 remediation 批次进行，不得在原 G4-B 执行过程中临时改代码。范围：

- 移动端付费 summary/highlight 每个逻辑 call key 最多一次供应商请求。
- 429、JSON/schema/语义校验失败、截断均终态，不再 dispatch。
- timeout、transport、5xx、缺失/歧义 usage、取消或响应丢失继续冻结 unknown，永不自动重投。
- 删除移动高光的付费 retry cycle 和 Worker 对付费阶段的 safe-to-repeat 自动 requeue。
- 覆盖 worker 重启、lease 过期、App 恢复、任务恢复、人工重新触发等全部入口。
- 保留成功调用缓存和已完成并行请求的安全 drain。
- 非移动/Web 重试行为保持不变，除非另获批准。
- 使用 mock 测试，不进行任何真实供应商调用。
- 同步解决供应商硬计费上界证明。

修复完成后须进行源码审查、测试审查和新的零付费 preflight。只有所有门禁通过，才可重新进入已授权的单次 G4-B 执行。原授权的 CNY 5.00 总上限和最多一个 job 约束不变；不得将本轮 0 job 解释为可绕过约束或扩大调用次数。

## 7. 证据边界

- TRAE CN 的执行报告由项目所有者提供；设备、SQLite、ADB、账单和本机文件未由 ChatGPT 独立访问。
- ChatGPT 已通过 GitHub 只读读取 Backend commit `c72c00f` 的相关源码，确认高光自动重试逻辑。
- 本轮没有真实模型调用、没有费用、没有真机业务流程验证。
- 不得标记 G4-B VERIFIED。
