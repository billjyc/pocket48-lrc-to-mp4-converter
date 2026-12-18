# AI-INT G4-B 执行报告（付费前置门禁阻断）

日期：2026-12-18（CST）
关联：#46 #50 #51 #52 #53 #54
执行提示词来源：`docs/management/ai-int/G4-B-execution-prompt.md`（存在远端分支 `docs/ai-int-g4b-authorized-gate` @ `94c8aea`，当前 `feature/ai-int-g0-prep` 工作树未包含该文件，已按该提交内容执行）。

## 1. 执行结论

**FAIL（付费前置门禁未通过，阻塞）；G4-B 真实分析：NOT TESTED（未执行）。**

- 本次真实 ASR/LLM 调用次数：**0**。
- 本次新增分析任务数：**0**；上传/创建任务/OSS 操作：**0**。
- 本次实际新增费用：**0 元**（账本保持初始零状态；未出账项不适用）。
- 阻塞原因（按提示词 §4.5 / §6 必须停止）：当前 Backend `c72c00f` 仍存在**自动付费重试路径**（高光 429 重试、高光 schema/格式失败后的自动重试），违反“禁止付费请求自动 retry、schema retry、truncation retry、429 retry”要求；且禁止在本次临时修改代码绕过。另有一项计费上界需确认（§4）。
- 按提示词 §0 未执行 git 提交/推送；本报告写入工作区，等待审核。

## 2. 基线与版本

| 项 | 结果 |
|---|---|
| Android | `feature/ai-int-g0-prep` @ `8a537bf615935dcdb7e91f240af0445203580b94`，工作区干净 |
| Backend | `chore/ai-int-g0-prep` 本地/远端 HEAD 均为 `c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0`（包含要求提交），工作区干净 |
| 提示词 | `docs/ai-int-g4b-authorized-gate` @ `94c8aea` 的 `docs/management/ai-int/G4-B-execution-prompt.md`；当前工作分支未合入该文档 |
| 设备 | HUAWEI NOH-AN00 / Android 12 / API 31（adb 已连接） |
| APK | `com.pockt48.lrc_to_cc_video.aiint`，versionName `1.0-aiint`，versionCode 1，lastUpdateTime 2026-12-18 20:34:41；本地构建 APK `app/build/outputs/apk/aiInt/app-aiInt.apk` SHA-256 `51fa9df75e9a5178c7e018ed012ed19accd33c3332b8ae9fa6f92be66e986922`（与当前已安装版本同批次；本轮未重新安装/未验证构建属性与安装包字节一致） |
| 样本 | `/sdcard/DCIM/Camera/12min.mp4` 存在，261,476,002 字节，SHA-256 `e4d8939f402772275cdc7adfd0d12e2e15a8486ae919ac30797d06c1e6381812`（与授权预期完全一致） |
| 进程/端口 | 无测试服务/Worker 进程；18765–18769 无监听 |
| 生产 Web 数据库 | 未连接/未修改，SHA-256 仍为 `240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c`（mtime 2026-12-18 21:07:18） |
| 所有者 `.env` | 权限 `0600`，本轮未读取/打印/复制内容 |

## 3. 付费前置门禁逐项核验（提示词 §3）

| 条件 | 状态 | 证据 |
|---|---|---|
| Backend 运行版本明确包含 `c72c00f`，API/Worker 同版本 | ✅ 代码基线通过；服务未启动 | 本地/远端均为 `c72c00f`；API/Worker 未启动（因下文阻塞停止，未做启动与同版本部署验证） |
| 隔离目录/数据库/端口/日志/Worker 独立；生产 Web 库未被连接或修改 | ✅ 隔离准备通过（服务未启动） | 新建 `/tmp/p48-g4b-precheck`（目录 0700、`.env` 0600，密钥栏为空、未复制所有者 `.env`）：`DATA_DIR=/tmp/p48-g4b-precheck/data`、`DATABASE_NAME=mobile-g4b.sqlite3`、`MAINTENANCE_DIR=/tmp/p48-g4b-precheck/run`、`APP_PORT=18769`、`ENABLE_WORKER=false`、旧 Web 功能/付费能力关闭；生产 Web 库哈希未变 |
| migration 043 已应用，预算账本完整且初始为零 | ✅ | 隔离库 `migrations_total=43`，含 `043_mobile_budget.sql`；`mobile_budget` 单行：`currency=CNY, limit_micros=5000000, spent=0, reserved=0, unknown=0, guard_state=ok, pricing_version=cn-2026-12`；`mobile_budget_calls=0`；`mobile_jobs/uploads/stages=0` |
| preflight 通过，无活动/未知调用 | ✅ | `scripts/mobile-preflight.sh` 输出：`mobile_jobs_active=0 mobile_jobs_leased=0 mobile_stages_in_flight_or_unknown=0 mobile_summary_nodes_calling_or_unknown=0 mobile_highlight_calls_calling_or_unknown=0`，exit=0 |
| 预算 CNY 5.00，单次报价上界与供应商计费规则已核验 | ⚠️ **部分，未完全证明** | 配置 `MOBILE_BUDGET_CNY=5`；单价与 2026-12-18 BSS 账单一致（ASR 0.00008 元/秒；qwen 输入 2 元/百万 token、输出 8 元/百万 token，原价/8 折已核对见 `evidence/G4/g4-bss-daily-bill-verification.md`）；但 `MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS=65536` 只是配置保守封顶，供应商对推理 token/计费输出上限没有可核验协议；G3 实测 completion 2732 超过设置 1536，不能证明 65536 是供应商硬上限。按提示词 §1.2/§6 需确认后再付费 |
| 主账号凭据仅在权限 0600 的本机秘密文件 | ✅ | 所有者 `.env` `0600`；本轮未复制到新目录、未打印/提交 |
| 设备、aiInt、服务主机和样本 SHA-256 核验通过 | ⚠️ 部分；服务未启动 | 设备/系统/模型/样本 SHA-256 通过；aiInt 版本与 APK 哈希已记录，但未验证安装包与本地 APK 字节一致及 `AI_ALLOWED_HOST`/生产门禁构建属性；服务主机地址未部署验证（因阻塞停止） |
| 付费调用自动重试已禁用；未知不会自动重投；无诊断性付费调用 | ❌ **FAIL（阻塞）** | 见 §4：高光存在自动 429/schema 重试路径；未执行任何付费调用 |
| 本次 job 计数器为 0，且无其他操作者使用隔离实例/账本 | ✅ | 新隔离库 `mobile_jobs=0`、`mobile_budget_calls=0`；无相关进程/监听 |

## 4. 阻塞原因与代码证据

### 4.1 P1 阻塞：存在自动付费重试路径（违反提示词 §4.5）

提示词 §4.5 要求：“禁止付费请求自动 retry、schema retry、truncation retry、429 retry 或人工点击重试。若当前代码仍存在任何可能在一次失败后产生第二次供应商计费的自动重试路径，执行前先停止并报告；不要在本次临时修改代码绕过。”

当前 Backend `c72c00f` 仍存在以下自动重试路径：

1. **高光 429 自动重试**：`src/pocket48_summarizer/mobile/highlights/scan.py:321-324` 对 HTTP 429 返回
   `StageFailure(attempt < 2, safe_to_repeat=True, code="highlight_rate_limited")`；
   `src/pocket48_summarizer/mobile/worker.py:410-424` 对 `retryable && safe_to_repeat && attempt <= 2` 自动把阶段设回 `pending`、任务重新 `queued`（延迟 5 s/30 s）→ 同一块产生第二次真实请求。
2. **高光 schema/格式失败自动重试**：`scan.py:325-327` 在第一次校验失败时 `return` 而不是终止阶段；`scan.py:341-360` 的 `for cycle in range(3)` 会重新 `prepare` 缺失块并再次 `dispatch(missing, one)`，同一块自动发起第二次请求（`scan.py:358-359` 仅 `sleep(1)`）。
3. **现有测试本身固化了自动第二次调用**：`tests/test_mobile.py:717-718` 的 `limited`/`repair` 场景、`tests/test_mobile.py:785-795` 的 429/坏 JSON 注入、`:930-931` 断言总请求数为 6（普通成功为 5），即包含第二次付费调用。
4. 客户端层 `clients/llm.py:99-149` 有重试/截断扩容循环；移动分析在 `summary.py:193` / `highlights/scan.py:173` 把 `external_retry_attempts=1` 设为 1，因此客户端层的 truncation/retry 在移动路径被关闭；但高光阶段的上述自动重试不受该设置影响。

按要求未修改生产代码绕过；在存在上述路径的情况下不能执行真实付费任务，因此停止于 G4-B 之前。

### 4.2 附加未确认点：LLM 单次计费输出硬上限

- 配置 `MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS=65536` 覆盖当前配置的 `LLM_MAX_OUTPUT_TOKENS=32768`/`LLM_TRUNCATION_RETRY_MAX_TOKENS=65536` 以及移动阶段临时设置的 2048/1536，代码会在有效输出上限超过 billable cap 时 `budget_call_unbounded` 拒绝。
- 但该 65536 是应用配置的保守封顶，不是供应商可核验的硬上限；G3 实测 `completion_tokens=2732 > 1536`（推理 token 计入 completion）说明不能仅以请求参数 `max_tokens` 证明供应商实际计费上界。按提示词 §1.2/§6“价格、计费口径或供应商输出 token 上限不确定时停止付费执行”，需所有者/供应商确认后再执行。

### 4.3 环境备注（非本次唯一阻塞，但执行前需处理）

- 标准 API 入口 `python -m pocket48_summarizer.cli` 仅启动 HTTP（`uvicorn.run` 未传 SSL 参数）；aiInt 要求 HTTPS 服务地址且 `app.py/mobile/api.py` 校验 `https`。真实执行需在标准 API 入口前配置本地 TLS 终止代理（或批准等效 HTTPS 部署方式），且确认 `X-Forwarded-Proto` 使移动 API 识别为 HTTPS；本轮因 §4.1 阻塞未启动任何服务。
- 标准 Worker 入口会同时启动既有 Web `DurableWorker` 循环（隔离空库无 Web 任务）；启动时需要设置隔离目录/关闭旧 Web 功能，且只能运行一个 Worker 进程。本轮未启动。

## 5. 唯一 job 状态时间线与调用次数

**NOT TESTED（未执行）**

- 新 job 创建次数：0
- ASR 提交次数：0
- 总结 LLM 调用：0
- 高光 LLM 调用：0
- 付费请求自动/人工重试：0
- OSS 上传/清理：0
- 阶段状态时间线：无

## 6. 预算账本与实际费用

新隔离库 `/tmp/p48-g4b-precheck/data/mobile-g4b.sqlite3` 账本快照（迁移后、未发起任何调用）：

```text
mobile_budget: currency=CNY, limit_micros=5,000,000, spent_micros=0,
               reserved_micros=0, unknown_micros=0, guard_state=ok,
               pricing_version=cn-2026-12
mobile_budget_calls: 0
mobile_jobs=0, mobile_uploads=0, mobile_stages=0
preflight: mobile_jobs_active=0, mobile_jobs_leased=0,
           mobile_stages_in_flight_or_unknown=0,
           mobile_summary_nodes_calling_or_unknown=0,
           mobile_highlight_calls_calling_or_unknown=0 (exit 0)
```

- 本次新增真实费用：**0 元**（无调用，无 pending 账单）。
- 未查询/改动新调用产生的 BSS 账单；2026-12-18 历史账单核对见 `evidence/G4/g4-bss-daily-bill-verification.md`（与本次未执行无关）。
- 提示词 §0 要求不提高费用上限、不通过新 job/幂等键/改库绕过：全部遵守。

## 7. 真机步骤、截图与脱敏日志

- 未执行 App 登录/上传/创建任务/预览等付费流程（因前置门禁失败停止）。
- 已做零付费基线核验：adb 连接 NOH-AN00 / Android 12 / API 31；已安装 aiInt `1.0-aiint`（lastUpdate 2026-12-18 20:34:41）；样本 `12min.mp4` 存在且 SHA-256 与授权预期一致；无测试进程/端口监听。
- 本轮未产生服务端/真机运行日志；未生成新截图；未打印凭据/签名 URL/Token。

## 8. AI 内容质量单样本定性评价

**NOT TESTED**（本次未创建新任务，无新结果可评价）。按 D2 不做独立标注，不计算/不宣称 Precision、Recall、F1 或客观准确率；此前历史 G4-B（20:37）结果与本轮无关，本轮未复用或修改。

## 9. OSS 对象范围与清理

- 本轮未上传、未列举、未删除任何 OSS 对象；未操作 Bucket ACL/管理接口；未触碰 `mobile/v1/audio/` 以外或历史对象。
- 未启动 Worker，未执行库清理；隔离数据库无任务/上传记录。

## 10. 偏差、未知状态、风险与遗留

1. **阻塞**：高光自动重试路径（429/格式失败）违反提示词 §4.5；需在后续修复批次中移除/关闭移动付费自动重试（不属本次允许修改范围），再重新审计门禁。
2. **待确认**：LLM 单次 billable 输出上限 65536 的供应商硬上界证明；需所有者/供应商确认，或调整配置/协议后复验。
3. **环境前置**：标准 API 入口需配合本地 HTTPS 终止代理满足 aiInt HTTPS/主机限制；标准 Worker 入口需确保旧 Web 功能关闭且单实例运行；本轮未启动验证。
4. **历史遗留**（非本轮新增）：历史旧 G4 最终任务状态/调用次数不可恢复（费用已核对约 0.089864 元）；旧 G4 输入/输出拆分推断；BSS 明细可能延迟补录。
5. 本轮未修改 Android/Backend 生产代码、未改 Registry/导出链路、未合并/推送/部署/发布、未启动 G4-C、未创建第二个任务、未人工核销、未改生产 Web 数据库。

## 11. 声明

- 本次最多一个 job：**实际创建 0 个**。
- 没有第二次真实分析；没有自动或人工重试未知付费请求；没有诊断性付费调用。
- 没有生产部署、没有合并 `main`、没有正式发布、没有 git 提交/推送。
- 完成本报告后停止，等待 ChatGPT 对源码、日志和真机证据审核及项目所有者决定。
