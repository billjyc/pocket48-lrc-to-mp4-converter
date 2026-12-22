# AI 功能验收

- 基线：Android `main` @ `4b43a86`；Backend `main` @ `c3fc00c`（与生产 `/healthz` 返回版本一致）。
- 复用证据：AI-CLOSEOUT、AI-03、AI-INT G0–G4、D3-03/D3-04（含 Review Fix 01 隔离后端验证）。
- **本轮未发起任何真实付费 ASR/LLM/OSS 调用**；未修改生产开关、预算账本或单任务授权。

## 1. 验收层级区分（禁止混同）

| 层级 | 内容 | 状态 | 可否表述为真实供应商验收 |
| --- | --- | --- | --- |
| A. Android 客户端 Fake/Mock | JVM 幂等 D01–D25、账号隔离、未知状态恢复、手动素材保护、UI 门禁；真机本地夹具 AI-03 闭环与批量导出 | PASS | **不能**；只证明客户端状态机/协议/UI 不重复创建与不泄露 |
| B. 隔离后端（真实 FastAPI/Repository/Worker/SQLite 迁移 + Fake ASR/LLM/Mock OSS） | 后端全量 pytest + AI01–AI20 矩阵 | PASS | **不能**；真实后端契约与账本/门禁逻辑通过，但供应商为模拟，不等价真实计费流水 |
| C. 真实供应商/生产 | G3/G4 唯一真实任务（上传→ASR→总结→高光），真实设备 aiInt 与生产 API 联调 | **PASS WITH NOTES / 未覆盖正例** | 真实上传、ASR、总结、高光链路已走过 1 个任务；但高光返回 0 条，真实付费能力随后保持关闭，真实计费 BSS 流水未独立核对 |

## 2. 逐项验收结果

| 验收项 | 状态 | 证据与说明 |
| --- | --- | --- |
| 音频上传及状态核验 | PASS | G3/G4 真机真实链路：本地提取 4 分钟样本 m4a（1,724,997 B / 240,001 ms，偏移 1ms），上传授权/直传私有 OSS/服务端核验/创建任务全流程；客户端记录仅 1 次 UploadGrant + 1 次 CreateJob；D04/AI13 覆盖核验/重复 complete 幂等；真实账号凭据未写入证据 |
| ASR 任务状态 | PASS | G3/G4 真实任务 `completed`，`modules.transcript=completed`，`provenance.asr_model=paraformer-v2`；App 结果页显示“已完成 · 结果版本 2”；隔离后端 AI09–AI20 覆盖排队/运行/失败/未知/恢复映射；真实任务无重试 |
| LLM 摘要和高光结果 | PASS WITH NOTES | 真实任务 `summary=completed`，返回内容概览 + 4 个章节，章节区间均在原片时长内；`highlights=[]`（`no_candidates`/`below_threshold`）——**真实云端正例多高光候选 NOT VERIFIED**；本地夹具 3 条高光候选的审核/预览/批量导出闭环在真机通过（明确标注为夹具，非云端结果） |
| 高光时间戳 | PASS（夹具/隔离）+ 真实任务 0 候选 | 夹具高光区间 `3000–7000/10000–15000/20000–24000ms`，微调后实际导出 4.000s/3.800s，源 10.0s 红闪映射到输出 233ms 帧，弹幕 +500ms 偏移只应用一次；edit-list 时长差异分析未发现 1.6s 偏移（AI-CLOSEOUT §4）；真实任务章节 4 段最大 end 239,321ms；真实高光候选为 0，无法验证真实高光质量 |
| AI 高光与剪辑工作台联动 | PASS（本地夹具/真机）+ 真实云端正例 NOT TESTED | AI-03 真机 `Ai03CloseoutDeviceTest`：结果→审核（采用/拒绝）→时间微调→预览→批量导出 2 片段成功，相册/剪映人工验证；`AiClipBatchExportDeviceTest` 4 场景（串行、唯一命名、部分失败重试、取消不发布）；`Ai02PreviewDeviceTest` 真实 ExoPlayer 预览；真实云端正例如上 NOT VERIFIED |
| 重复请求幂等 | PASS | Android D01–D25（`AiWorkspaceViewModelTest`/`AiAudioUploadCoordinatorTest` 等）：同键重放、并发 5 次仅 1 任务、响应丢失恢复同 jobId、重复核验超时冻结原请求；隔离后端 AI01–AI08：同键/并发/响应丢失/API 重启均 1 Job，同键不同参数 409 `idempotency_conflict` |
| 未知状态恢复 | PASS | D11–D14/D19/AI05–AI07/AI19：未知提交不自动重放、冻结原始幂等键/请求参数、forceNew 不能绕过、需要显式确认核验；隔离后端 AI19 模拟供应商结果未知：ASR 仅 1 次、不自动重放、`remote_outcome_unknown` 不可重试、账本 `unknown_micros` 冻结；真实供应商 UNKNOWN 未验证（付费关闭） |
| 账号隔离 | PASS（客户端/隔离后端） | [account-isolation.md](../../d3-04/account-isolation.md)：A↔B、A→B→A、退出/登录失效、不同服务端、迟到响应、页面重建、确认框期间切号均按 scope+代次隔离；真机 `TaskCenterNavigationStateTest`；隔离后端 AI14–AI16：B 读 A 任务 404、A 重新登录可见、旧 token 401、无数据泄露；真实登录态/生产账号数据隔离未独立核验 |
| 重复计费保护 | PASS（代码/隔离/归档基线） | 迁移 043 预算账本（预留保守上限、unknown 冻结）、044 一次性授权门禁；隔离后端 AI19/AI20：未知冻结、预算不足 0 供应商调用、一次性授权消费后 409 `one_job_limit_reached`；AI-CLOSEOUT/RELEASE-01 归档：生产预算上限 5 CNY、已结算 0.069455 CNY、授权 consumed、付费能力关闭；**真实供应商计费流水 BLOCKED，生产实时账本本轮未独立读取** |
| 手动素材保护 | PASS | D3-04 Review Fix 01 EXTRA-01（P1 缺陷修复）：显式重新下载不清除手动保护、可复用素材不静默替换、取消确认框不改绑定、提交失败不改绑定、解析/下载期间更换素材不被覆盖；`EditorViewModelTest` 新增 6 项 JVM 回归通过 |
| AI 结果与本地视频素材对应关系 | PASS | `AiProjectBindingStoreTest`（scope+taskId+projectId 持久化/账号隔离）、`AiWorkspaceViewModelTest` 项目绑定恢复不泄露其他账号、缺绑定不猜测；素材指纹/relink/缺失处理；AI-03 夹具绑定真实 `drift_30s.mp4` 素材身份与真实弹幕时间；真实 G3/G4 任务绑定本地 `muke_real_4min.mp4`，另完成真实剪辑导出 15.023s 1080p MP4 |

## 3. 明确未验证/阻塞项

| 项 | 状态 | 说明 |
| --- | --- | --- |
| 真实云端正例（多高光候选→审核→微调→批量导出） | NOT VERIFIED | 唯一真实任务返回 0 条高光；单任务门禁已消费且付费能力关闭，不得擅自新建付费任务 |
| 真实供应商计费流水/BSS 对账 | BLOCKED | 未调用真实付费、无生产账本只读权限；0 元新增费用；不将模拟账本表述为真实扣费 |
| 生产实时配置与开关独立核验 | NOT TESTED | 无生产 SSH/只读凭据；沿用 AI-CLOSEOUT/RELEASE-01 负责人归档（付费关闭、授权 consumed、预算 5 CNY） |
| 物理 Android ↔ 本地隔离 API 跨进程联调 | NOT TESTED | 隔离矩阵为 Python 客户端→正式 FastAPI/Worker/SQLite；Android 侧由 JVM + 真机 Mock/aiInt 真实联调覆盖，未搭建 adb reverse 跨进程脚本 |
| 真实 ASR/LLM 分析质量（长样本/多样本） | NOT VERIFIED | 仅 1 个真实任务（4 分钟片段，0 高光）；不作为通用质量认证 |
| 真实账号服务端隔离与生产数据 | NOT TESTED | 代码/隔离测试通过；无生产数据库/账号访问 |

## 4. 结论

**PASS WITH NOTES（非付费发布范围）**：客户端幂等/账号隔离/手动素材保护/未知恢复，以及后端隔离测试与 AI01–AI20 矩阵全部通过；真实生产链路已完成 1 次上传/ASR/摘要验证，但**真实云端高光正例与真实计费流水未验证**。正式 Release 默认 `AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED=false`，不开启真实付费 AI；若未来开放付费 AI，本报告不得作为其发布依据，需另行授权完成真实正例与费用对账验收。
