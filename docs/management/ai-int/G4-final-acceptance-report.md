# 幕刻 AI-01/02 最终验收报告（G4-B-R3 复核 · G4 遗留收尾 · D2）

日期：2026-12-19（CST）
关联：#46、#36、#48、#49、#50、#51、#52、#53、#54
执行模式：Lean Delivery Mode V2
Android PR：[#66](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/66)（分支 `fix/ai-int-g4-final-acceptance`）
Backend PR：[#4](https://github.com/billjyc/pocket48-summarizer/pull/4)（分支 `fix/ai-int-g4-final-acceptance`）

## 1. 结论摘要

| 项 | 状态 | 说明 |
|---|---|---|
| G4-B-R3 真实高光验证 | **PASS** | 已在前序执行并提交 `42789c3`；本批次未再次发起付费调用，无新 job、无新供应商调用 |
| #51 ASR 队列恢复与人工核销 | **PASS** | 代码已在 main；本批次补充 5 类白名单明确拒绝 + Worker 重启队列恢复 Mock 测试 |
| #52 签名 URL 日志脱敏 | **PASS** | 本批次补齐 `create_app` 入口日志卫生；R3 实际运行日志扫描 0 命中 |
| #50 OSS 权限风险 | **PASS WITH NOTES** | 沿用所有者确认的主账号凭据风险例外；不是 RAM 最小权限 PASS；部署前必须整改 |
| #53 离线缓存与原片 URI 恢复 | **NOT TESTED** | 本批次无可用真机（`adb devices` 为空），无法用真实 aiInt 重新验证；代码修复与 JVM 测试通过 |
| #54 原片预览比例 | **NOT TESTED** | 同上；JVM 比例/旋转布局测试通过，缺少本批次真实 aiInt 真机复验 |
| #49 OSS 上传对象清理 | **PASS WITH NOTES** | 上传专用 Worker 可在无模型凭据下独立清理；审计脚本仍无自动化测试 |
| #48 登录表单与证书异常提示 | **PASS WITH NOTES** | 已区分 TLS 证书错误与普通网络异常并补 JVM 测试；密码清理代码已复核；真机登录表单与输入法 DEL 未测 |
| D2 #36 模板时间保护 | **PASS WITH NOTES** | 功能实现完成，JVM 回归通过，Compose 用例已新增并通过编译；真机/模拟器 Compose 运行未执行 |
| AI-01/02 最终验收 | **PASS WITH NOTES** | 真实端到端闭环（R3）通过；设备依赖复验项 NOT TESTED；BSS 账单 pending；OSS 风险例外 |
| AI-03 前置（D2） | **代码前置已实现，验收待关闭** | D2 已实现并通过 JVM 回归；Compose/真机验收与 PR 合并完成前不视为关闭，不进入 AI-03 |

## 2. 代码基线与 CI

| 项 | 值 |
|---|---|
| Android 基线 main | `42789c37fdfd59353274cac2c536a47a75a6bffc`（含 R3 报告；R3 生产代码基线 `cd909e1`） |
| Android 本批次分支 | `fix/ai-int-g4-final-acceptance` → 代码提交 `5b0def2`（PR #66） |
| Backend 基线 main | `ff078acc72341f6ca740dcbfb85ff86652972a74`（高光 8192；含 `669dbb2`、`d118d70`、`d6321e42`/`48a7264`/`e04fbcb` 祖先） |
| Backend 本批次分支 | `fix/ai-int-g4-final-acceptance` → 提交 `0a88bca`（PR #4） |
| 未合并分支/PR（基线检查时） | 两仓库均无未合并 PR；本批次提交前工作区干净且与 `origin/main` 一致 |
| 基线 CI | Backend `ff078ac` run `50450038748` success；Android `cd909e1` run `50450042404` success（`42789c3` 仅 docs 路径未触发 CI） |
| 本批次 PR CI | Backend PR #4 run `50456446619` **success**（3m9s）；Android PR #66 pull_request run `50456447638` **success**（5m10s）（推送后触发，不以此替代本地测试结果） |

## 3. G4-B-R3 真实高光验证（引用已提交报告）

完整证据：`docs/management/ai-int/G4-B-R3-execution-report.md`、`docs/management/ai-int/evidence/G4B-R3/`。本批次未重复付费执行。

- 环境：隔离目录 `/tmp/p48-g4b-r3`、独立 SQLite（迁移 043/044）、独立预算账本 CNY 5.00、全新 ONEJOB 授权（可用 → 消费）、`12min.mp4` SHA-256 `e4d8939f...6381812` 复核一致、HUAWEI NOH-AN00 / Android 12 / API 31。
- 唯一 job：`job_31d915f42041e51f12396f92aec59f9c`，终态 `completed`，`result_version=2`。
- 供应商调用 7 次且每逻辑键 1 次：ASR `paraformer-v2` 1 次（80 片段），总结 LLM 4 节点全部 `done`（completion 最高 3,581），高光 LLM 2 分块全部 `done`（completion 1,954 / 3,127 < 8,192，无 `llm_output_truncated`，2/2 分块完整）。
- 高光结果 2 条合法候选（`540,440–617,620 ms` 情绪 85 分；`324,823–366,520 ms` 公告 71 分），起止时间满足 `0 ≤ start < end ≤ duration`，证据片段 ID 均存在；Schema 校验通过。
- 成本：7 笔均 `settled`，实际记账 **CNY 0.175221**（预算 5.00，reserved=0、unknown=0、guard=ok），无自动重试、无第二任务、无冻结。
- Android：总结（3 章）与高光（2 候选、证据摘录、推荐分/区间）完整展示；强杀冷启动后结果完整恢复、标题保持 `12min.mp4`；OSS 对象由隔离 Worker 自动清理为 `deleted`（仅 1 个授权对象）。
- 质量声明：仅单样本事后定性为「基本可用/总结可用」，不计算、不宣称 Precision、Recall、F1 或客观准确率。

## 4. G4 遗留问题集中收尾

### 4.1 #51 ASR 队列恢复与人工核销安全 — PASS

- 现有实现（main）：`mobile/analysis.py` 仅将白名单 `(400 InvalidParameter, 401 InvalidApiKey, 403 AccessDenied, 403 AccessDenied.Unpurchased, 403 AllocationQuota.FreeTierOnly, 404 ModelNotFound)` 且无 `task_id` 的完整 JSON 拒绝判定为确定未受理（`rejected:<status>:<code>`，阶段 `failed`，预算按 0 结算）；其他 4xx/5xx/429/超时/断连/非 JSON/带 task_id 保持 `remote_outcome_unknown` 并阻塞队列。人工核销（`mobile/reconcile.py` + `scripts/mobile_reconcile_unknown.py`）要求指定 job/stage/attempt、供应商 request id、4xx 状态与错误码、说明、操作人，默认仅预览，`--confirm` 单行条件更新并写入只追加的 `mobile_reconciliations` 审计表；有 `remote_id` 阶段与终态不匹配一律拒绝。
- 本批次新增测试（`tests/test_mobile.py`）：`test_allowlisted_asr_refusals_fail_closed_and_survive_worker_restart` 参数化覆盖 5 类白名单拒绝，逐个验证：任务 `failed`/`asr_submit_rejected`/不可重试、阶段 `failed + rejected:<status>:<code>`、账本 `settled 0`、Worker `stop()/start()` 后不重投、第二个 queued 任务在新进程周期正常 `completed`、总提交 `/transcription` 次数恰为 2。
- 仍为 Mock 验证；本批次未发起任何真实付费请求，不宣称真实拒绝场景已复演。

### 4.2 #52 签名 URL 日志脱敏 — PASS

- 现有实现（main）：`logsafe.install()` 将 `httpx/httpcore/oss2/urllib3` 降到 WARNING，为根 handler 安装 `RedactingFilter`，对最终消息与异常堆栈去除 URL 查询串/片段并屏蔽 Bearer、Authorization、Signature、OSSAccessKeyId、x-oss/x-amz 头、`LTAI...`、`sk-...` 等；worker/voice monitor/CLI 入口均已调用。
- 本批次修复：`create_app()` 也调用 `logsafe.install()`，覆盖 uvicorn/`module:app` 方式构建的 API 进程，保证每个入口都具备脱敏。
- 测试：`tests/test_logsafe.py` 使用虚假签名 URL/密钥（`LTAIFAKEFAKEFAKEFAKE`、`FAKESIG%3D`、`sk-fake...`）验证普通消息、异常堆栈与 SDK 日志脱敏；新增 `test_create_app_enables_log_hygiene_for_every_entry_point` 验证 `create_app` 后 `httpx/httpcore/oss2/urllib3` 级别 ≥ WARNING 且输出无 `Expires=`/签名/AccessKey。
- 实际日志核对：对 `evidence/G4B-R3/logs/` 执行 `Signature=|OSSAccessKeyId|Expires=|LTAI|Bearer |Authorization` 扫描，0 命中。

### 4.3 #50 OSS 权限风险 — PASS WITH NOTES（风险例外披露）

- 沿用所有者已确认的隔离测试风险例外：测试阶段使用既有主账号凭据；本批次未扩大 OSS 操作范围、未更换凭据、未进行桶范围列举或批量删除。
- 明确声明：**不是 RAM 最小权限 PASS**。生产部署前必须单独完成专用 RAM 用户与最小权限整改（仅 `mobile/v1/audio/*` 的 Put/Get/Delete，可选带 prefix 的 List）。
- 代码侧防护已验证：`MobileOSS` 的 `sign/sign_read/head/delete` 全部拒绝 `mobile/v1/audio/` 前缀之外的 key（本批次新增参数化测试）；`scripts/mobile_oss_audit.py` 默认只读、单对象 `--confirm` 删除且校验前缀。
- R3 实际运行只操作 1 个授权对象，由隔离 Worker 自动删除为 `deleted`。

### 4.4 #53 离线缓存和原片 URI 恢复 — NOT TESTED（本批次无真机）

- 本批次执行环境 `adb devices` 无连接设备；尝试启动本机 AVD（P4_API35）因 `HVF error: HV_DENIED` 失败，无法用真实 aiInt 构建重跑「完成真实分析 → 停后端 → 离线打开缓存 → 重新关联原片 → 切换账号隔离 → 恢复服务同步」链路。
- 未伪造设备结果；记为 **NOT TESTED**。
- 代码与自动化证据（不替代设备复验）：G3 修复 `0f5e350` 已实现离线只读缓存、诚实离线标签与重新关联；本批次 Android JVM 761 项全通过，包含 `AiWorkspaceViewModelTest.offlineCacheAndMissingSourceKeepResultsButRequireFingerprintToRelink`、`offlineCachedCompleteResultOpensReadOnlyAndNewAnalysisStaysGated`、`restoredResultIsNotLabelledOfflineWhenTheConfirmingSyncSucceeds`、`accountSwitchClearsVisibleStateAndLateResponseCannotPolluteNewAccount`、`activeToActiveAccountSwitchDiscardsLateRestoreResponseAndKeepsAccountsIsolated`，以及 `AiSessionJournalAndConsistencyTest`、`FakeAiAudioUploadsTest`、`AiAudioUploadCoordinatorTest`、`AiLocalStoresTest` 中账号隔离用例；Compose 用例 `AiWorkspaceScreenTest.offlineCacheBannerKeepsResultReadable`、`missingSourceDisablesPlaybackAndRelinkLaunchesPicker` 通过编译但未运行。
- 历史设备记录（仅历史参考，不作为本批次复验）：`G3-fix-report.md` 记录 aiInt 能力关闭/后端停止时可只读打开缓存并显示「离线缓存」；`G4-B-R3-execution-report.md` 记录真实任务后强杀冷启动可恢复结果与标题（后端仍在线，不属于断网离线验证）。

### 4.5 #54 原片预览比例 — NOT TESTED（真实 aiInt 真机复验）

- 同上，本批次无真机，无法用真实 aiInt 对 9:16、16:9、旋转元数据视频与高光起止画面对照复验；记为 **NOT TESTED**。
- 代码与自动化证据：`AiPreviewScreen` 按 `displayedSize`（含旋转元数据）取容器比例（3:4–16:9 限制），视频视图等比适配留黑边，不拉伸不裁切；定位仍为原片绝对毫秒一次性转微秒，不改导出架构。JVM `AiPreviewLayoutTest` 覆盖 9:16、16:9、旋转 90/180/270、超宽/方形/无效尺寸，761 项 JVM 测试全部通过；Compose `AiWorkspaceScreenTest.previewUsesSingleMillisecondToMicrosecondSeekAndReturnsToResults`、`missingSourceDisablesPlaybackAndRelinkLaunchesPicker` 已通过编译未运行。
- 历史设备记录（仅历史参考）：`G3-fix-report.md` 记录 Debug Fake 下 9:16、16:9、90° 旋转生成片的等比预览定向验证；未覆盖真实 aiInt。

### 4.6 #49 OSS 上传对象清理 — PASS WITH NOTES

- 核实结论：`MobileWorker.start()` 始终启动独立清理循环；`MOBILE_ANALYSIS_ENABLED=false`（upload-only）时 `adapter` 为 `None`，`pocket48-mobile-worker` / `worker_cli` 的 `WORKER_MODE=mobile` 可在无 `DASHSCOPE_API_KEY`/`LLM_API_KEY`/`FFMPEG_PATH` 下运行清理；API 进程永不启动 MobileWorker。`due()` 仅选取 `cleanup_after_ms` 与 `grant_until_ms+300000` 均到期、无留置期、且不存在 `unknown/submitting/submitted` 转写阶段的上传；单轮最多 20 条。删除通过固定前缀 `mobile/v1/audio/` 的 `store.delete()`，无全桶清理或批量历史删除。
- 本批次新增测试：`tests/test_mobile_worker_cli.py::test_upload_only_worker_cleans_expired_objects_without_model_credentials`（无模型凭据配置下清理过期对象并置 `deleted`）；`tests/test_mobile.py::test_unknown_transcribing_stage_blocks_upload_cleanup`（未知结果未核销前不删除对象）；`tests/test_mobile.py::test_mobile_store_rejects_objects_outside_mobile_prefix`（`sign/sign_read/head/delete` 全部拒绝 Web/剪輯/非前缀 key）。
- 备注：`scripts/mobile_oss_audit.py` 仍无自动化测试（仅依赖前缀校验与手工审计记录），不阻断本项结论。

### 4.7 #48 登录表单和证书异常提示 — PASS WITH NOTES（非阻塞项部分处理）

- 本批次处理：`HttpAiMobileApi.execute` 单独捕获 `SSLException`，展示「安全连接失败：无法验证服务器证书」，与普通 `IOException` 的「网络请求失败」区分，固定文案不携带主机名/令牌；`HttpAiMobileApiTest` 新增断言。
- 复核：密码在登录成功、退出登录、打开登录页时均被清空（`AiWorkspaceViewModel` `startLogin`/`OpenLogin`/session 变化分支）；密码仅保存在内存 UI 状态，不落盘。
- 未验证：真机登录表单交互、部分输入法 DEL 清空行为、不受信任证书真机提示（无设备）；不关闭 Issue，保留为非阻塞跟进。

## 5. D2 模板应用默认保护项目时间（#36）

### 5.1 实现

- `EditorUiEvent.ApplyTemplate` 拆分为 `keepProjectTiming`（默认保留项目导出区间与弹幕偏移）与 `keepProjectLayout`（快速应用保留项目尺寸与选区布局，默认跟随时间选项）。
- 完整应用（模板编辑页「应用模板」）确认弹窗新增复选框「同时应用模板的时间设置」，**每次打开默认不勾选**；未勾选时应用模板的背景/选区/文字/布局/尺寸，保留当前项目 `offsetMs`、`durationMs` 与 `exportRange`；勾选后按模板时间覆盖并复位非全量导出区间到全量（避免旧区间超出新时长）。
- 快速应用（模板库/导入页「使用」）保持既有行为：保留项目尺寸、弹幕偏移、时长与选区布局，不覆盖时间设置。
- 取消弹窗不派发任何事件，不提交任何配置。
- 兼容：模板时间字段（`offset`/`duration`）与既有存储格式不变；`decodeTemplate` 保持对旧模板缺失新增字段的默认读取；未改 FPS、媒体引擎、正式 Registry。

### 5.2 测试

- JVM（`EditorViewModelTest`）：`d2FullTemplateApplyKeepsProjectTimingAndRangeUntilTimingOverrideIsSelected`（模板时间与项目不同时默认保留偏移/时长/非零起点导出区间；勾选后覆盖并复位区间）、`quickTemplateKeepsProjectSizeOffsetAndDuration`、保留既有 `templateAppliesItsTimelineAndReturningToBlueRestoresThePreviousSolidSize`。
- JVM（`CustomTemplateViewModelTest`）：`applyTemplateCarriesExplicitTimingChoiceAndQuickUseKeepsProjectTiming`（Apply 携带显式时间选择；Consume 清除；快速应用恒为保留时间）。
- JVM（`CustomTemplateStoreCompatTest`）：`legacyTemplateWithoutNewerFieldsKeepsStoredTimingAndUsesSafeDefaults`（旧模板 JSON 读取兼容）。
- Compose（`CustomTemplateEditorScreenTest`）：`applyDialogDefaultsToKeepingProjectTimingAndCancelCommitsNothing`（默认未勾选、取消零提交、确认分别发出 `Apply(false)` / `Apply(true)`）；已通过 `assembleDebugAndroidTest` 编译，**未在设备/模拟器运行**。

## 6. 测试与质量门禁（真实执行结果）

### 6.1 Android

| 命令/项 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug` | **BUILD SUCCESSFUL** in 4m1s |
| JVM 单元测试 | **761 passed / 0 failed / 0 errors / 0 skipped**（758 → 761，+3 新用例；修改 1 个既有断言文件） |
| `assembleDebug` | 成功 |
| `assembleDebugAndroidTest` | 成功（新增 Compose 用例编译通过） |
| `lintDebug` | **0 error / 120 warning / 1 hint**（与基线持平） |
| `connectedDebugAndroidTest` | **NOT TESTED**：`adb devices` 无设备；AVD `P4_API35` 启动失败（`HVF error: HV_DENIED`） |
| Android PR #66 CI | pull_request run `50456447638` **success**（5m10s，含 JVM 单元测试、assembleDebug/AndroidTest、lintDebug） |

### 6.2 Backend

| 命令/项 | 结果 |
|---|---|
| `PYTHONPATH=src .venv/bin/python -m pytest -q`（本地 `.venv`，Python 3.14） | **754 passed / 0 failed / 0 skipped / 2 warnings** in 222.37s（基线 745 + 本次 9 个新用例） |
| `PYTHONPATH=src .venv/bin/python -m compileall -q src` | 通过 |
| `uvx ruff check <变更文件>` | **All checks passed!**（含顺带修正 `tests/test_mobile.py` 既有单行 import 排序） |
| `uvx ruff format --check <变更文件>` | 仍报告既有文件存在历史格式差异（含部分旧行），未做全文件批量改写 |
| Backend PR #4 CI | run `50456446619` **success**（3m9s，完整 pytest + compileall + 部署/静态检查） |

## 7. 费用与供应商账单

- 本批次新增真实付费调用：**0 次**；新增 job：**0 个**；新增上传/OSS 操作：**0 次**；新增费用：**CNY 0.00**。
- G4-B-R3 已发生费用：**CNY 0.175221**（7 笔 `settled`；`reserved=0`、`unknown=0`、`guard_state=ok`；预算 CNY 5.00 未超限）；R2 账单 CNY 0.154017 与所有历史隔离账本保留未触碰；ONEJOB 授权保持 `consumed`，未重置。
- 费用门禁：单任务硬门禁有效；`external_retry_attempts=1`；无自动重试；unknown 冻结逻辑与测试保持通过；API/Worker 使用同一隔离数据库配置与测试覆盖。
- 供应商账单：阿里云 BSS 最终账单仍 **pending**（未查询），账本金额按已核验单价 × usage 计算，不写作 0 元。
- 生产 Web 数据库未连接/未修改：SHA-256 前后一致 `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d`，size `3424256`，mtime `1797610917` 未变。

## 8. OSS 安全与清理验证

- 清理：R3 授权对象 `mobile/v1/audio/20261219/63c7c51208def9755fc21810e0ae4bf8` 由隔离 MobileWorker 自动清理（`bound → deleted`，`delete_attempts=1`），清理前后只读审计 `objects_present_for_db_rows=1→0`、`unknown_to_db=0`；未手工删除、未列举其它前缀（证据 `evidence/G4B-R3/oss-*.txt`）。
- 安全：沿用主账号凭据风险例外（见 §4.3），不是 RAM 最小权限 PASS；代码只操作固定前缀，本批次新增前缀拒绝回归测试。
- upload-only 独立清理与未知阶段保护见 §4.6。

## 9. 离线缓存、账号隔离与原片预览

| 验收点 | 状态 | 证据/说明 |
|---|---|---|
| 断网/后端停止打开已缓存结果、查看总结与高光 | **NOT TESTED（本批次 aiInt 真机）** | 历史 G3 修复与设备记录；JVM 离线只读缓存测试通过 |
| 重新关联原片 URI 并定位 | **NOT TESTED（本批次 aiInt 真机）** | JVM 缺失原片与重新关联测试通过；R3 冷启动恢复相关 |
| 切换账号隔离（旧账号数据不泄露） | **NOT TESTED（本批次真机）** | JVM 账号切换/会话隔离多处用例通过；Compose 用例已编译未运行 |
| 恢复服务后状态同步 | **NOT TESTED（本批次真机）** | 不做轮询/不触发付费的同步逻辑有 JVM 覆盖 |
| 9:16 / 16:9 / 旋转元数据预览等比 | **NOT TESTED（本批次 aiInt 真机）** | `AiPreviewLayoutTest` 全部通过；历史 Debug Fake 真机记录 |
| 原片绝对时间定位与高光起止对应 | **PASS WITH NOTES** | R3 真机预览定位证据 + JVM 定位规则测试；本批次未新增设备证据 |
| 冷启动恢复 | **PASS** | R3 真机强杀冷启动后结果与标题完整恢复（证据 `evidence/G4B-R3/`） |

## 10. Android 真机截图

- 本批次无可用真机，未新增截图。
- 保留 G4-B-R3 真机截图（16 张，`docs/management/ai-int/evidence/G4B-R3/screenshots/`）：设置/能力、素材确认、上传授权、ASR/总结/高光进度、结果高光、结果总结、首页任务、任务详情、冷启动恢复首页/详情；UI 树位于 `evidence/G4B-R3/ui/`。

## 11. 失败及未验证事项

1. **#53 真机复验 NOT TESTED**：无连接设备，AVD 因 `HVF_DENIED` 无法启动；未验证真实 aiInt 断网缓存、重新关联、账号隔离、恢复同步。
2. **#54 真实 aiInt 真机复验 NOT TESTED**：仅 JVM 布局测试与历史 Debug Fake 记录。
3. **Compose 仪器化回归 NOT TESTED**：`CustomTemplateEditorScreenTest` 新增用例及既有 Compose 用例仅通过 `assembleDebugAndroidTest` 编译，未在设备/模拟器运行。
4. **#48 真机登录表单/输入法 DEL/证书异常提示 NOT TESTED**：仅 JVM 文案断言与代码复核。
5. **BSS 最终账单 pending**：未查询核对。
6. **#50 OSS RAM 最小权限未满足**：所有者风险例外，生产部署前必须整改。
7. **#49 审计脚本无自动化测试**：`scripts/mobile_oss_audit.py` 未覆盖单测。
8. **#51 真实供应商拒绝未复演**：本批次仅 Mock 测试；R3 真实任务未触发拒绝。
9. **ruff format --check 历史差异**：未批量改写既有旧行。
10. 本批次新增代码的 PR CI 均为 success（Backend PR #4 run `50456446619`；Android PR #66 run `50456447638`），但 CI 不覆盖真机/Compose 运行项。

## 12. AI-01/02 最终验收结论

**PASS WITH NOTES。** 以 G4-B-R3 唯一真实任务闭环为主证据，本批次集中复核并补齐代码/测试门禁：

| # | 闭环项 | 结果 | 依据 |
|---:|---|---|---|
| 1 | 用户登录 AI 服务 | PASS | R3 真机登录/能力 200；JVM/Compose 覆盖 |
| 2 | 选择本地直播视频 | PASS | R3 样本确认页（`12min.mp4`、元数据、SHA 复核） |
| 3 | 提取音频 | PASS | R3 声明 `m4a/AAC/44100Hz/2ch/732334ms`，服务端核验 |
| 4 | 用户授权上传 | PASS | R3 授权页勾选后启用；R3 请求统计 grant=1 |
| 5 | OSS 上传与核验 | PASS | R3 单次 PUT/complete，`actual_bytes=5,256,348` |
| 6 | 创建唯一分析任务 | PASS | ONEJOB `available → consumed`，无第二任务 |
| 7 | ASR 转写 | PASS | 1 次提交成功，80 片段，时间在片长内 |
| 8 | AI 总结 | PASS | 4 节点全部成功，3 章 Schema 校验通过，无截断 |
| 9 | 高光分析 | PASS | 2/2 分块成功（completion 1,954/3,127 < 8,192），2 条合法候选 |
| 10 | 结果持久化 | PASS | 版本 1/2 持久化，最终版本 2 可恢复 |
| 11 | Android 首页任务展示 | PASS | R3 首页任务卡「分析已完成」 |
| 12 | 总结与高光详情展示 | PASS | R3 结果页两标签内容完整 |
| 13 | 原片定位 | PASS WITH NOTES | R3 真机结果页预览入口与 JVM 定位规则；本批次真机复验 NOT TESTED |
| 14 | 离线缓存 | NOT TESTED（本批次真机） | 历史 G3 修复与设备记录 + JVM 回归通过 |
| 15 | 冷启动恢复 | PASS | R3 强杀冷启动恢复结果与标题 |
| 16 | 账号隔离 | PASS WITH NOTES（自动化） / NOT TESTED（本批次真机） | 多处 JVM/Compose 用例 + 历史证据 |
| 17 | 失败状态及原因展示 | PASS WITH NOTES | R2 真实 `partial_failed` 展示证据 + I-02 单测；R3 成功路径无失败态 |

其他确认：普通弹幕创作不依赖 AI 服务（AI 门禁/离线不影响本地创作，JVM 覆盖）；AI 失败清理不破坏本地作品；付费任务不重复提交（单次调用语义 + 测试 + R3 请求统计）；旧结果不覆盖新结果（结果版本号单调）；账号切换隔离（测试通过，真机待复验）；失败后保留有效总结（部分失败保留章节逻辑与 R2 证据）。

## 13. AI-03 前置条件

- D2 #36 代码实现已完成并通过 JVM 回归，旧模板兼容与取消语义有测试。
- 仍待关闭：D2 Compose 真机/仪器化回归（本批次未运行）与 PR 审核合并；#53/#54 真机复验未完成。
- 因此 AI-03（#27 高光审核、片段编辑、批量导出）前置 **尚未完全满足**；本批次未修改 AI-03 范围、未进入 AI-03。

## 14. 禁止事项核对

- 未修改生产导出链路、Media3 架构、正式 Registry 或 FPS 策略；未新增模型能力；未扩大 AI-03 范围。
- 未发起自动重试或新的真实付费调用；未重置历史账本/ONEJOB；未关闭任何 Issue。
- 未修改生产数据库（SHA-256 与 mtime 未变）、未部署生产服务、未合并 PR、未发布。
- 新增依赖：无。

## 15. 本批次修改文件与 PR

### Android（PR #66，分支 `fix/ai-int-g4-final-acceptance`）

- 生产代码：`EditorUiState.kt`、`EditorViewModel.kt`、`EditorScreen.kt`、`CustomTemplateEditorScreen.kt`、`CustomTemplateViewModel.kt`、`CustomTemplateStore.kt`、`HttpAiMobileApi.kt`、`res/values/danmu_style_strings.xml`
- 测试：`EditorViewModelTest.kt`、`CustomTemplateViewModelTest.kt`、`CustomTemplateStoreCompatTest.kt`（新增）、`CustomTemplateEditorScreenTest.kt`、`HttpAiMobileApiTest.kt`
- 文档：本报告

### Backend（PR #4，分支 `fix/ai-int-g4-final-acceptance`）

- 生产代码：`src/pocket48_summarizer/app.py`（`create_app` 调用 `logsafe.install()`）
- 测试：`tests/test_logsafe.py`、`tests/test_mobile.py`、`tests/test_mobile_worker_cli.py`

### 下一步

等待 ChatGPT 与项目所有者审核 PR #66 / PR #4 及本报告；审核通过后再决定是否合并，并在具备 HUAWEI NOH-AN00 真机时补做 #53/#54、D2 Compose 回归与 #48 真机项，随后再评估进入 AI-03。
