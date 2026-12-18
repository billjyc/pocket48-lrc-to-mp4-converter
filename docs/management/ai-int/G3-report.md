# AI-INT G3 联合验收报告：首次真实 AI 分析端到端

关联 #42 #44 #46 #49 #50，新登记 #51 #52 #53。结论：**PASS WITH NOTES**。端到端闭环在真机上跑通；有一个 P1 可用性缺陷（#51），没有重复付费。

## 基线与授权

| 项 | 值 |
|---|---|
| Android | `feature/ai-int-g0-prep` @ `b564a01`，aiInt：`-PaiIntProductionEnabled=true -PaiIntServerHost=127.0.0.1` |
| 后端 | `chore/ai-int-g0-prep` @ `9e9f594`，未改服务代码 |
| 设备 | HUAWEI NOH-AN00，Android 12（SDK 31）。不是 iQOO Neo 10 |
| 授权 | 所有者 2026-12-18 批准：费用上限 5 元；测试视频由所有者放入手机；#50 接受现状（共用 Bucket `pocket48-billjyc`，私有，cn-beijing） |
| 样本 | 所有者提供的 `12min.mp4` 第 60–150 s，90.0 s，540×960，AAC 44.1 kHz 双声道，有人声；sha256 `8afd981ef9991dfa20d6cd3448d94b4aadd7f422e4d60e5f25d525c294d32654`。2 小时视频未使用 |
| 环境 | 全新隔离库 `/tmp/p48-g3/data/mobile-g3.sqlite3`（G2 状态未复用），本地 HTTPS 18765，API 与 `pocket48-worker` 读取同一 `.env`，ASR `paraformer-v2`，LLM `qwen3.7-plus`（北京 MaaS 兼容地址），高光开、重排关 |

## 执行经过

1. **第一个任务（14:23）**：App 授权 → 提取 → OSS 直传 → complete → 创建任务成功。ASR 提交被 DashScope 拒绝：`403 AllocationQuota.FreeTierOnly`（账号开着「免费额度用完即停」）。后端把它记为结果未知，任务 failed。立即停止 worker，没有重试。
2. 所有者关闭该开关并授权再建一个任务。
3. **第二个任务（14:36）**：App 再次走完授权流程，创建任务成功，但**排队 23 分钟没被领取**。原因见 #51：第一个任务留下的未知 ASR 阶段使 worker 只能领取那个已失败的任务。依据供应商的明确拒绝（403、无 task id），在隔离测试库中先备份，再把该阶段手工改为 `failed`（`asr_quota_rejected_manual_reconcile`）。
4. 之后第二个任务在 82 秒内完成：转写 6.7 s，归一化 0.06 s，总结 28.5 s，高光 46.6 s，状态 `completed`，结果版本 2。

## 结果

| 项 | 结果 |
|---|---|
| 总结 | 概览 81 字；2 个章节 00:00–00:59、00:59–01:29，内容与样本语音一致（人工听过样本对照） |
| 高光 | 0 条，`no_candidates`、`review_budget_too_small`。标准档上限 = 90 s × 20% = 18 s，模型候选都比 18 s 长。属合法零高光，不算故障 |
| 时间 | 章节都在 [0, 90117 ms) 内，结果 `duration_ms=90117` |
| 定位 | 点击第二章「定位」：原片预览跳到 00:59，显示「原片绝对时间 · 不再次叠加偏移」。与 ffmpeg 在 59.533 s 截取的参考帧画面一致（截图 05、06） |
| 原视频 | 未上传；只上传了提取的 650 KB AAC 音频 |

## 测试矩阵

| 要求 | 结果 |
|---|---|
| 音频提取格式 | PASS：m4a/AAC，649977 字节 |
| 上传完整性核验 | PASS：两次 complete 都是 200 |
| 任务未重复创建 | PASS：`POST /analysis-jobs` 共 2 次，正好是两次明确授权的提交 |
| 状态流转 | PASS：queued → transcribing → normalizing → summarizing → highlighting → completed，版本单调（0 → 1 → 2） |
| ASR、总结、高光结果可获取 | PASS（高光为合法空结果） |
| 高光时间在原片内 / 点击定位 | 高光为 0 条，用章节定位代替验证，PASS |
| 原始视频不上传 | PASS |
| 进程重启 | PASS：杀进程重启后首页显示原任务，打开可见结果；create 与 upload 新增 0 次 |
| 网络异常 | PASS（不新建任务）；但断网时首页「查看」进入「AI 服务不可用」，看不到缓存结果（#53） |
| 账号切换 | PASS：g3other 首页「暂无分析任务」；用 g3other 的 Token 读该任务状态和结果均 404 |
| worker 清理 | PASS：完成任务的音频在完成后被 worker 删除（OSS 确认不存在）。失败任务的音频因阶段原为未知而保留，人工核销后只按数据库登记的这一个 key 定向删除；最终 mobile 前缀下对象数 0 |
| 普通创作不受影响 | G1 已验证入口；本次首页创作入口均可见。导出未验证 |
| `mobile-preflight.sh` | 结束时返回 0（无在途或未知调用） |

## 模型调用与费用

| 调用 | 次数 | 用量 | 耗时 | 费用 |
|---|---|---|---|---|
| ASR 提交（任务 1） | 1 | 403 拒绝 | — | 0 |
| ASR 提交（任务 2） | 1 | 90 s 音频；任务查询 2 次、结果下载 1 次 | 6.7 s | paraformer-v2 按时长计费，预估约 0.01 元 |
| LLM 总结 | 1 | 后端未记录 usage | 28.5 s | 需看账单 |
| LLM 高光扫描 | 1 | prompt 702 + completion 2732 = 3434 tokens（预留 4451） | 46.5 s | 需看账单 |
| 诊断请求（我手动） | 3 | 空 `file_urls` 的 ASR 提交 2 次（403、400），任务查询 1 次 | — | 预计 0。**注意**：最后一次用空 `file_urls` 提交 paraformer-v2 返回了 200，可能建了一个没有音频的远端任务 |

合计预估远低于 5 元上限。**实际金额未从阿里云账单核实**，请所有者核对 2026-12-18 14:20–15:05 的 DashScope 与 OSS 账单。总结调用缺少 usage，不能算作免费。

## 缺陷与问题

| # | 级别 | 内容 |
|---|---|---|
| #51 | P1 | ASR 明确 403 拒绝（无 task id）被记为结果未知，worker 之后永久只能领取这个已失败的任务，**全部移动分析被阻塞**，只能人工改库。不会重复付费，但会让服务停摆 |
| #52 | P2 | worker 日志（httpx INFO）记录了 DashScope 转写结果的完整签名 URL。证据已脱敏，本地原始日志已覆盖 |
| #53 | P2/P3 | 断网时无法从首页打开缓存结果；worker 有时不响应 SIGTERM；在线也显示「离线缓存」标签 |
| — | 注意 | 总结调用没有记录 usage |
| — | 注意 | App 在任务排队期间约每 3 秒轮询一次状态（23 分钟约 460 次） |

## 安全

- 日志与证据中，DashScope 密钥、OSS 密钥、`Bearer` 命中均为 0；签名 URL 只出现在原始 worker 日志（#52），已覆盖。
- 结束后 API、worker 已停止，`adb reverse` 已移除；`/tmp/p48-g3/.env` 与 `/tmp/p48-g1i/.env` 中的 DashScope、LLM、OSS 密钥均已清空。
- 隔离库备份 `mobile-g3.before-reconcile.sqlite3` 保留在 `/tmp/p48-g3/data`，可复核人工核销前的状态。

## 未验证

- iQOO Neo 10。
- 非零高光的定位（本次为合法空结果）。
- 导出链路。
- 实际账单。
- 长时间直播（按要求不做）。

## 证据

`docs/management/ai-int/evidence/G3/`：9 张截图、参考帧、结果 JSON（已去除来源标识）、脱敏 API 和 worker 日志、数据库状态时间线 `db-monitor.log`。
