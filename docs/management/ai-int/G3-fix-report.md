# AI-INT G3 集中缺陷修复与 G4 准备：验证报告

关联 #46 #50 #51 #52 #53 #54。本批次没有调用真实 ASR、LLM，也没有向供应商发诊断请求。

结论：**PASS WITH NOTES**。#51–#54 已修复并有测试；#50 仍需所有者提供最小权限凭据，不阻塞代码合入，但阻塞 G4 的真实调用。

## 提交

| 仓库 | 分支 | 基线 → 本批次 |
|---|---|---|
| 后端 | `chore/ai-int-g0-prep` | `9e9f594` → 见提交记录（本报告同批次） |
| Android | `feature/ai-int-g0-prep` | `4071635` → 见提交记录（本报告同批次） |

## 修复内容

### #51 ASR 明确拒绝阻塞队列（P1）

- `DashScopeClient._post` 对非 2xx 且响应体是完整 JSON（含 `code`）的情况抛出新的 `ProviderRejectedError`，保留 `http_status`、`provider_code`、是否带 task id。非 JSON 响应仍是普通 `ExternalServiceError`。
- `mobile/analysis.py` 只把白名单内的拒绝视为「确定未受理」：`(400, InvalidParameter)`、`(401, InvalidApiKey)`、`(403, AccessDenied)`、`(403, AccessDenied.Unpurchased)`、`(403, AllocationQuota.FreeTierOnly)`、`(404, ModelNotFound)`，且响应里没有 task id。这类提交：阶段记为 `failed`，错误码 `rejected:<状态>:<供应商码>`，任务错误 `asr_submit_rejected`，不可重试，不重投，音频进入清理，后续排队任务可正常领取。
- 其他情况全部保持 `remote_outcome_unknown` 并继续阻塞队列：超时、断连、5xx、429、白名单外的 4xx、非 JSON 响应、带 task id 的错误、200 但没有 task id。
- 人工核销：新增 `mobile/reconcile.py` 与 `scripts/mobile_reconcile_unknown.py`。必须指定 job、stage、attempt，提供供应商 request id、4xx 状态、错误码、说明与操作人；默认只预览，`--confirm` 才在单个事务中条件更新一行，并写入只追加的 `mobile_reconciliations` 审计表（迁移 042，带禁止 UPDATE/DELETE 的触发器）。有 task id 的阶段、非终态任务、非 unknown 阶段一律拒绝。不提供批量。
- 文档：`docs/phase-11.3/README.md` 增补 `asr_submit_rejected` 与核销流程。

### #52 日志安全

- 新增 `logsafe.install()`，在 Web、worker、voice monitor 三个入口调用：`httpx`、`httpcore`、`oss2`、`urllib3` 降到 WARNING；根日志处理器加过滤器，对最终消息与异常文本去掉 URL 查询串，并屏蔽 Bearer、Authorization、签名参数、`LTAI`/`sk-` 类密钥。
- 测试使用伪造的签名 URL 和密钥字符串，覆盖普通消息、异常堆栈与 SDK 请求日志。

### #53 离线缓存与标签

- 同服务同账号的终态完整结果在能力关闭或断网时可以只读打开；新建分析、重新推荐仍按原能力门禁拦截。退出登录后缓存不可见、入口回到登录。
- 恢复任务时不再预先标「离线缓存」；打开终态结果时做一次只读状态同步，成功则显示在线，失败才显示离线缓存。不轮询、不触发付费操作。
- 服务端 warning code 改为中文说明，未知 code 只显示「另有 N 条服务提示」。
- Worker SIGTERM：用伪造配置、不同运行时长（2–20 s）各发 SIGTERM 11 次，均在 1 s 内退出，未复现挂起；systemd 单元使用 `KillSignal=SIGINT`、`TimeoutStopSec=30`。G3 中两次需要 SIGKILL 的情况没有复现，原因不明，保留在 #53 观察。

### #54 预览比例

- AI 原片预览容器按视频显示宽高比（已含旋转元数据）取比例，限制在 3:4 到 16:9 之间；视频视图在容器内等比适配，留黑边，不拉伸不裁切。定位规则与导出链路未改。
- 新增 `AiPreviewLayoutTest`：9:16、16:9、旋转 90/180/270、超宽、方形、无效尺寸。

### #50 OSS 删除工具与 G4 准备

- `scripts/mobile_oss_audit.py` 去掉全表删除，改为默认只读；`--delete-upload <id> --confirm` 只删一个上传记录对应的对象，且要求该记录已丢弃，或其任务已结束且没有未决远端调用；删除后复核对象不存在并更新数据库状态，失败报错。
- 总结模块 usage：迁移 042 给 `mobile_summary_nodes` 增加 `usage_json`，按节点累加供应商返回的 token 用量（含格式重试），没有返回时为 NULL。
- G4 样本：`docs/management/ai-int/G4-sample-annotation.md` 给出样本信息、标注规则、空白标注表和建议判定口径，**人工标注待所有者填写**。
- RAM 最小权限：仍未核实（G2 时该密钥可读 ACL、可列对象，权限偏大）。G4 前需要所有者提供限定 `mobile/v1/audio/*` 的凭据，最小动作：`oss:PutObject`、`oss:GetObject`、`oss:DeleteObject`，可选 `oss:ListObjects`（带 prefix 条件）。

## 测试结果（实际执行）

| 项 | 结果 |
|---|---|
| 后端全量 pytest + 两份设计契约（`env -i` 隔离） | 649 passed，3 skipped（FFmpeg / Noto Color Emoji），0 failed |
| 其中新增 | 明确拒绝后第二个任务正常完成；9 种不确定结果保持 unknown、阻塞队列、worker 重启后仍不重投、ASR 提交次数 1；人工核销的证据与目标校验、审计只追加、核销后队列恢复；有 task id 不能核销；日志脱敏 5 项；结构化错误与白名单 6 项；总结 usage 记录 |
| OpenAPI 契约 | `test_actual_openapi_matches_client_contract` 通过；接口未改，错误码是自由字符串 |
| Android `testDebugUnitTest` | 756 tests，0 失败 |
| `assembleDebug`、`assembleDebugAndroidTest`、`assembleAiInt` | 成功 |
| `lintDebug` | 0 errors，114 warnings。与 `assembleAiInt`（带属性）同一次构建时，lint 读到了被另一变体重建的 Hilt 生成文件而崩溃；单独运行通过 |
| aiInt 默认构建 | `AI_PRODUCTION_ENABLED=false`、`AI_USE_FAKE=false`、`AI_ALLOWED_HOST=""` |

## 真机验证（HUAWEI NOH-AN00 / Android 12）

| 场景 | 结果 |
|---|---|
| aiInt，能力关闭（后端在线，分析关）打开 G3 结果 | 可打开，标签「已完成」（不是离线），服务提示为中文 |
| aiInt，后端停止后打开同一结果 | 可只读打开，标签「离线缓存」，显示「网络请求失败 · 重新同步」 |
| Debug Fake，9:16 样本预览 | 竖屏等比，左右黑边，与原片比例一致 |
| Debug Fake，16:9 生成片预览 | 铺满宽度，无黑边 |
| Debug Fake，带 90° 旋转元数据的生成片 | 按旋转后的竖屏显示，左右黑边，不拉伸 |

未验证：aiInt 真实服务下的预览画面。G3 任务的原片关联只在旧 App 进程有效，重建后显示「原片不可用」，这次没有在 aiInt 中重新关联原片。比例修复是纯布局代码，Debug Fake 与 aiInt 共用同一组件。

## 发现

- 新问题：恢复后的 G3 任务在 aiInt 里重新选择同一视频，会被当成新的待确认素材（首页显示「待确认素材」），没有自动重新关联到已完成任务。属现有行为，非本批次引入，未修改，建议并入 #53 观察。
- 测试文件 `ar-169.mp4`、`ar-rot90.mp4` 已从手机删除；G3 隔离实例分析开关已关闭，密钥保持清空。

## G4 启动前置

1. 所有者完成 `G4-sample-annotation.md` 的人工标注。
2. #50：提供限定前缀的最小权限 OSS 凭据（或独立测试 Bucket）。
3. 所有者批准 G4 费用上限。
