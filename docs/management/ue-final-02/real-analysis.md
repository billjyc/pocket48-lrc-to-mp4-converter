# 真实 AI 分析任务（任务 D-04 / 任务 E）

- 执行日期：2026-12-23
- 结论：**BLOCKED（服务端一次性授权门禁拒绝：HTTP 409 `one_job_limit_reached`）**，未创建真实分析任务，未发生模型费用。

## 1. 本轮真实尝试

| 步骤 | 实际结果 |
| --- | --- |
| 真实登录 / capabilities | PASS（见 `backend-capabilities.md`、`real-login.md`） |
| 真实回放下载 + 弹幕读取 | PASS（16:04、346 条弹幕、本地播放正常） |
| 本地音频提取 | PASS（6,891,211 bytes / 963,932 ms / AAC 44100 2ch / offset 40ms） |
| OSS 上传 + 服务端核验 | PASS（`verified=true`，1 次授权 + 1 次直传 + 1 次核验） |
| 创建分析任务 | **BLOCKED**：HTTP 409 `one_job_limit_reached`（“本次授权仅允许一个分析任务”） |
| 幂等核验重放 | 使用同一幂等键与原冻结请求再次请求，仍 409；未新建任务、未重复上传 |
| 任务监控 / Worker 消费 | 未执行（无任务可监控） |
| 历史真实结果只读查询 | PASS（账户可读取 2026-12-20 历史任务 `<历史真实任务，匿名提及>`：completed / result_version=2 / 4 章节总结 / highlights=[]；只读，无费用） |

## 2. 生产服务端阻塞分析

- `/healthz`：`status=ok`、`release=bb274f4d...`、`worker_enabled=false`（API 进程预期）、`missing_configuration=[]`。
- `/capabilities`：`upload_enabled=true`、`analysis_enabled=true`、`highlights_enabled=true`，`features=[inline_danmaku, highlights]`（不含重新推荐）。
- `POST /analysis-jobs` 返回 409 `one_job_limit_reached`；项目所有者在生产主机执行授权补发命令返回 `authorization_gate_unavailable: 授权迁移未完成`。
- 对应后端（只读审计，未修改）：
  - `mobile/repository.py`：`MobileRepository.create` 根据 `MOBILE_AUTHORIZATION_POLICY` 选择 legacy 单行门禁（`mobile_g4b_authorization`）或多批次授权（`mobile_authorization_grants`）。
  - legacy 门禁已 `consumed` 时返回 409 `one_job_limit_reached`；多批次发放需要 `MOBILE_AUTHORIZATION_POLICY=g4b-multi-grant-v2` 且迁移 `046_mobile_authorization_grants.sql` 已应用（`authorization._schema_ready` 失败时报“授权迁移未完成”）。
  - 因此当前生产要么仍处于 legacy 策略，要么发放命令连接到了未迁移 046 的数据库/错误 Release 环境。
- 最小解除条件（由项目所有者在生产主机执行，本轮不执行）：
  1. 使用当前运行 Release 的虚拟环境与 `--env-file /etc/pocket48-mobile/app.env` 运行 `scripts/mobile_authorize.py status`，确认 `migration_applied=true` 与当前策略；
  2. 确认 `/etc/pocket48-mobile/app.env` 中 `MOBILE_AUTHORIZATION_POLICY=g4b-multi-grant-v2`、`MOBILE_ANALYSIS_ENABLED=true`、`MOBILE_HIGHLIGHTS_ENABLED=true`、`MOBILE_SINGLE_JOB_GATE_ENABLED=true`、`MOBILE_BUDGET_CNY=5`，并重启 API/Worker；
  3. 通过 `mobile_authorize.py issue --scope analysis,highlights --max-budget-cny 5 ... --confirm` 发放一个新的 available 批次；
  4. 在 Android 客户端对当前待核验任务点击“核验原请求”复用原幂等键与已上传音频完成唯一真实任务。

## 3. 未验证事项

- 真实任务状态迁移、Worker 实际消费、ASR/LLM 结果、计费账本与 BSS 对账（均因无法创建任务而 BLOCKED）。
- 本轮不将历史 2026-12-20 结果计为本轮新执行结果。
