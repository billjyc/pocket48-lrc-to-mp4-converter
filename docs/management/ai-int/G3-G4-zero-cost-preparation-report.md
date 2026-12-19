# AI-INT G3/G4 零成本准备报告（2026-12-19）

关联：#46、#42、#44、#50、#51。  
范围：**仅零成本准备与门禁核对**。未调用真实 ASR/LLM、未写入真实 OSS、未发起真实任务，费用 **CNY 0.00**。G3/G4 真实执行仍需所有者单独授权、费用/预算确认与单任务门禁，不在本报告内自动放行。

## 1. 当前基线

| 仓库 | main | 状态 |
|---|---|---|
| Android | `15afad7773f75f55d701bbcd98c7e46ef4b73317`（PR #78 已合并） | main CI run `50493029924` success；PR #79（G0-G2 收尾文档）仍 OPEN/待审阅 |
| Backend | `384239586d8d16b1a26d5c1121b85fb704fdb715`（PR #6 已合并，含 `3d2666b`） | main CI run `50494116205` success |

## 2. G3 / G4 历史事实与当前差距

| 项 | 历史事实 | 当前 main 状态 |
|---|---|---|
| G3 首次真实联调 | 2026-12-18，Backend `9e9f594` / Android `b564a01`；90s 样本完成总结 2 章、高光合法 0 候选；暴露 #51/#52/#53；历史费用约 0.04 CNY（所有者控制台数字，未独立复核） | Android/Backend 已合并 #51/#52/#53 等修复；**当前 main 未做 G3 真实复验** |
| G4-B 首次真实任务 | 2026-12-19，`partial_failed/summary_invalid`（2048 输出截断），高光未启动；账本 CNY 0.104301；无自动重试/无第二任务 | 根因已修复（`669dbb2`/`d118d70`/`ff078ac`，8192 上限） |
| G4-B-R3 真实联调 | 2026-12-19，Backend `ff078ac` / Android `cd909e1`；12min.mp4 由 1 个 job 完成 ASR/总结/高光/展示/冷启动恢复；7 次调用均为单次、无自动重试、无 unknown；账本 CNY 0.175221；ONEJOB consumed；OSS 对象由 Worker 自动清理 | 历史证据保留；**旧隔离库/ONEJOB/账本不得复用或重置**；当前 main 新增 P1 修复与测试，未在真实云链路复验 |
| #50 OSS 权限 | 主账号 AccessKey，超出 `mobile/v1/audio/`；所有者风险接受并关闭 Issue #50 | 仅隔离测试沿用风险例外；**非最小权限技术 PASS**；正式生产前仍建议专用 RAM/独立 Bucket |
| 账单 | G3/G4-B 历史费用与 R3 账本费用；R3 BSS 最终账单 pending | 新任务费用以账本与实际账单分别记录，不得将账本等同账单 |

结论：历史 G4-B-R3 PASS 不代表当前 main/当前 P1 修复后的全链路已实时通过；若要在当前 main 执行 G3/G4，需要全新隔离环境、全新 ONEJOB 授权与新的费用授权。

## 3. 本轮零成本实际核对

| 检查项 | 结果 |
|---|---|
| 两仓库 main 与 CI | Android `15afad7` / Backend `3842395`；最新 main CI 均 success |
| 全新隔离 SQLite（`/tmp/p48-g3g4-prep.VVvtWB/data/prep.sqlite3`） | 迁移 44 个（含 `043_mobile_budget.sql`、`044_mobile_g4b_one_job_gate.sql`）；`mobile_jobs=0`、`mobile_uploads=0`；`mobile_g4b_authorization` 初始 `state=available` |
| 预算账本（`budget.ensure`） | `currency=CNY`、`limit_micros=5,000,000`、`spent/reserved/unknown=0`、`guard_state=ok`、`pricing_version=cn-2026-12` |
| `scripts/mobile-preflight.sh` | exit **0**，六项计数全 0 |
| 隔离配置模板 | `MOBILE_SINGLE_JOB_GATE_ENABLED=true`、`MOBILE_BUDGET_CNY=5`、`DASHSCOPE_ASR_MODEL=paraformer-v2`、`LLM_MODEL=qwen3.7-plus`、`MOBILE_BUDGET_PRICING_VERSION=cn-2026-12`；默认分析/高光/重排开关为 false（需按阶段单独开启） |
| 移动端有效 LLM 配置 | Summary/Highlight 代码通过 `model_copy` 覆盖为 `external_retry_attempts=1`、`llm_token_limit_field=max_completion_tokens`、输出上限 8192；基础 Web 配置保持 `max_tokens`/retry=3，不修改共享 Web 模型 |
| 生产 Web DB | SHA-256 仍为 `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d`，未触碰 |
| 本机 `.env` 权限 | `0600`（仅检查权限，未读取/输出内容） |
| 设备状态 | **当前已连接 HUAWEI NOH-AN00（Android 12 / API 31，1344×2772，HarmonyOS `NOH-AN00 4.2.0.196(C00E182R6P6)`）**；已加入设备验证名单与内置 Verified Registry（720p@30 PureDanmu + Composition）；样本 `/sdcard/DCIM/Camera/12min.mp4` 存在，SHA-256 `e4d8939f402772275cdc7adfd0d12e2e15a8486ae919ac30797d06c1e6381812` 已核验（不记录完整设备序列号） |
| aiInt 证书资源 | 仓库默认 `app/src/aiInt/res/raw/ai_int_local_cert.pem` SHA-256 `0a34c821…`；历史 R3 使用临时匹配证书（已还原） |

## 4. 重新进入 G3/G4 真实执行的前置条件（缺一不放行）

### 4.1 需要所有者明确的授权

1. **阶段范围**：仅 G3（短样本单任务），还是 G3 + G4（G4 高光重排另行授权、另行隔离环境）。
2. **样本**：使用设备上已有授权 `12min.mp4`（SHA `e4d8939f…6381812`），还是新的 60–120 秒有人声样本；确认来源授权与预期时长。
3. **费用授权**：新隔离实例累计预算上限 **CNY 5.00**、**最多 1 个真实 job**；确认历史 pending 账单先核对/接受（G4-B 0.104301 / R3 0.175221 / G3 历史约 0.04，后者未独立复核）。
4. **设备与时间窗口**：NOH-AN00 当前已连接且样本哈希已核验；仍待确认执行窗口（如改用其他设备需重新核验）。

### 4.2 隔离与安全清单（执行前逐项核对）

- [ ] 新建独立目录（0700）与 `.env`（0600），全新 SQLite；不复用 `/tmp/p48-g4b-r3`、旧 G4-B/G3 库、旧 ONEJOB 授权或旧账本；不重置旧账本。
- [ ] API 与独立 Worker 加载同一 `.env`/数据库；`ENABLE_WORKER=false`、`WORKER_MODE=mobile`、`MOBILE_SINGLE_JOB_GATE_ENABLED=true`。
- [ ] 阶段开关逐项开启：G3 `MOBILE_ANALYSIS_ENABLED=true`、`MOBILE_HIGHLIGHTS_ENABLED=true`、`MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false`；`MOBILE_OSS_VERIFIED=true`；G4 重排仅在 G3 通过并另行授权后开启。
- [ ] 密钥仅通过本机未跟踪隔离文件注入；不打印密钥/Token/签名/OSS URL/音频正文；#50 沿用所有者风险接受，不修改 Bucket/ACL/生产凭据，不称最小权限 PASS。
- [ ] 全新隔离库 `mobile-preflight.sh` exit 0；确认 043+044、预算账本 `CNY/5,000,000/0/0/0/ok`、`mobile_g4b_authorization=available`、任务/上传计数 0。
- [ ] 从当前 main 构建 aiInt（`-PaiIntProductionEnabled=true -PaiIntServerHost=127.0.0.1`），临时匹配本地 TLS 证书并在构建后逐字节还原仓库证书，工作区保持干净；记录 APK SHA-256 与设备安装 SHA-256 一致。
- [ ] 设备样本存在且 SHA 与授权一致；本地 HTTPS 代理 + `adb reverse` 仅绑定约定端口；隔离账号专用且密码不入仓库/日志。
- [ ] 备份策略：隔离 DB 备份仅在本机临时目录；不触碰生产 Web 数据库/配置；不部署、不合并代码。
- [ ] 执行前记录：Git SHA、APK/证书/样本 SHA、隔离库路径、端口、账号匿名编号、预算上限、ONEJOB 初始状态、BSS 历史账单状态。

### 4.3 执行与停止规则

- 仅创建 **1 个**真实 job；不更换幂等键、不使用 `forceNew`、不点击重试、不创建第二任务。
- 出现 429/5xx/超时/断连/unknown/预算 guard 异常/高光或总结失败时：立即停止新增提交，保留隔离库与账本，不自动重试、不手工释放 unknown；等待同键核验/人工核销或所有者决定。
- 每个逻辑调用键最多 1 次供应商请求；每阶段记录调用次数、usage、账本 `reserved/unknown/spent`；`unknown` 不能当 0 费用。
- 结束/失败后：停止 API/Worker、移除 `adb reverse`、只通过 Worker 清理或只读审计记录对象；不运行全表删除工具；`mobile-preflight.sh` 结束检查 exit 0（或保留实际异常状态）。
- 账本费用与实际 BSS 账单分别记录；实际账单未核对前保持 pending，不称免费。

## 5. 建议的最小执行顺序（待授权）

1. **零成本预演**：完成 4.2 清单；启动隔离 API/Worker（分析/高光关闭）完成登录/capabilities/健康检查；确认无任务后停止或进入下一步。
2. **G3 单任务**：开启分析+高光，`allow_paid_scan=false`；Android aiInt 走同意→提取→直传 OSS→complete→创建→ASR→总结→高光→结果展示/冷启动恢复；记录时间线、调用次数、usage、账本、截图/日志（脱敏）。
3. **G3 结束核对**：ONEJOB consumed、`mobile_jobs=1`、无自动重试/第二任务、预算一致、OSS 对象清理、preflight exit 0；所有者核对 BSS。
4. **G4 另行授权**：仅在 G3 通过且所有者批准后，新建隔离环境/新 ONEJOB/新预算授权，开启高光重排；优先验证 `allow_paid_scan=false` 缓存重排零新增模型调用路径，再评估是否有付费补扫授权。

## 6. 当前阻塞与待确认

- 设备已重新连接（HUAWEI NOH-AN00，Android 12/API31），样本 `12min.mp4` 存在且 SHA-256 已核验；执行前如设备断开或样本变化需重新核验。
- PR #79（G0-G2 收尾文档）及后续隐私脱敏 PR 已合并；Android/Backend main CI 已绿。
- 生产部署内部状态与 `deploy-common.sh` mobile drain 仍未核验/修复；不影响本机隔离 G3/G4 准备，但阻断生产部署。
- 当前没有任何真实 G3/G4 授权；**尚未产生新一轮费用**（本准备 CNY 0.00）。

## 7. 费用

本准备阶段真实 ASR/LLM/OSS 调用 **0 次**，费用 **CNY 0.00**。后续真实任务预算硬上限 5 CNY；参考历史账本 G4-B-R3 0.175221 CNY，仅作参考，不构成费用承诺。
