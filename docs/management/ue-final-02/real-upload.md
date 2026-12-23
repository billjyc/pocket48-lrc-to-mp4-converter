# 真实素材上传与任务创建尝试（任务 D）

- 执行日期：2026-12-23 17:32–17:40 CST
- 设备：`DEVICE-API31-01`（HUAWEI NOH-AN00，Android API 31）
- 构建：aiInt（真实服务），包 `com.pockt48.lrc_to_cc_video.aiint`
- 证据：[evidence/real-upload-and-task-attempt.json](evidence/real-upload-and-task-attempt.json)、[evidence/real-source-probe.json](evidence/real-source-probe.json)、[evidence/screenshots/02-playback-local-danmaku.png](evidence/screenshots/02-playback-local-danmaku.png)、[evidence/screenshots/03-consent-checked.png](evidence/screenshots/03-consent-checked.png)

## D-01 测试素材

| 项 | 值 |
| --- | --- |
| 素材来源 | 项目所有者授权的短视频测试回放（16 分钟） |
| 直播 ID 匿名摘要 | `anon-c031eb08ca85e701` |
| 资产 ID 匿名摘要 | `anon-2ca6e662f45bee44` |
| 本地文件大小 | 337,432,684 bytes |
| 视频 | H.264，540×960，可变帧率（容器声明约 20 fps） |
| 时长 | 964.063 s（16:04） |
| 音频 | AAC，44100 Hz，2 ch |
| 弹幕 | 本地 LRC 346 条；本次以 `inline_danmaku` 随分析上传 346 条（≤ `max_inline_items=2000`） |
| 分析 Profile | `m4a / audio/mp4 / aac / 44100 Hz / 2 ch`（符合 capabilities） |
| 预计费用上限 | 本轮授权：单任务 ≤ 5 元（服务端单次授权 `max_budget_micros=5,000,000`；客户端/服务端不显示固定价格，按实际用量结算） |

素材具有真实人声与弹幕内容，非静音样例。

## D-02 素材准备与上传（Android 工作台）

| 步骤 | 实际结果 |
| --- | --- |
| 新建项目（粘贴回放链接/直播 ID） | 成功进入统一工作台，读取标题/弹幕，本地播放正常（截图见 `02-playback-local-danmaku.png`） |
| 本地回放准备 | AI 面板提示先准备原视频 → “下载回放并开始 AI 分析” → 确认下载；165 分段全部完成并校验，回放保存为本地 MP4（`replay-downloads` 完成、`last_replay_download.json` `status=saved`） |
| 确认分析素材 | 显示 `看看谁想我了_SNH48-胡晓慧 · 16:04 · 540×960` |
| 分析授权 | 上传范围：音频（必需，✓）；可选“同时上传已校准弹幕与昵称”（✓ 已勾选）；原始视频不上传；需勾选“我已知晓并同意本次上传与分析”，出现费用提示（费用未确定时不显示价格、仅在本次确认后创建任务，不自动重复计费） |
| 客户端音频提取 | 成功：`m4a / AAC / 44100 Hz / 2 ch / 6,891,211 bytes / 963,932 ms / audio_offset_ms=40`；`audio_sha256=a0861caf...32b2f`；`content_md5=PxIwYvNE56cC22Yp5eh6/g==` |
| 临时文件生命周期 | 提取音频仅存应用私有 `no_backup/ai/...`，任务结束/失败清理逻辑由协调器管理；未写入公共存储 |
| 上传授权 | `POST /uploads/audio` 成功 1 次（`UploadGrant Succeeded`，1 次（幂等键未记录）） |
| OSS 直传 | 单次 PUT 成功，进度完成（步骤“直传私有 OSS 已完成”） |
| 服务端核验 | `POST /uploads/audio/up_<anon>/complete` 成功，`verified=true`，`bind_until_ms` 有效 |
| 本地绑定 | 任务记录 `asset_id/source_fingerprint/source_duration_ms` 与项目绑定（`project-bindings/...`） |

上传尝试统计：`declare_attempt=1`、`upload_attempted=true`、`verified=true`，无重复上传/重复声明；上传对象未泄露签名 URL 到证据。

## D-03 创建真实分析任务（BLOCKED）

| 检查项 | 实际结果 |
| --- | --- |
| 用户明确确认 | 已勾选授权并点击“同意并开始分析”（17:35:55 CST） |
| 费用提示 | 界面已展示“分析可能产生服务端模型费用；费用未确定时不显示价格…不会自动上传或重复计费” |
| 客户端创建请求 | `create_attempted=true`，冻结完整请求快照（含 346 条弹幕）与原幂等键 |
| 服务端响应 | **HTTP 409 `one_job_limit_reached`（“本次授权仅允许一个分析任务”）** |
| 服务端任务创建 | 未创建（`job_id=null`，无付费模型调用） |
| 本地任务记录 | `phase=needs_verification`、`create_outcome_unknown=true`、`error_code=one_job_limit_reached`（原设计：首次 409 均按结果未知保守处理） |
| 全局任务中心 | 显示“云端 AI 分析 · 待核验 / 进度未知 / AI 提交结果未知” |
| 工作台 AI 面板 | 显示“核验原请求”，明确提示不要创建新任务 |

补充：第二次点击“核验原请求”并确认（17:39 CST）时，客户端按设计使用**相同幂等键与冻结参数**重放原请求，服务端仍返回 409 `one_job_limit_reached`；未产生第二个任务，未重复上传，未产生费用。该路径验证了“未知结果不自动换键重试、不重复计费”。

阻断根因（只读后端源码 + 所有者反馈）：
- 生产 release `bb274f4d` 已包含多批次授权代码，但 `POST /analysis-jobs` 返回的 409 对应授权门禁已消费（遗留 `g4b-one-job-v1` 单行门禁或已消费批次），且所有者在生产主机补发授权时收到 `authorization_gate_unavailable: 授权迁移未完成`。
- 即生产授权策略/迁移未按升级手册完成（`MOBILE_AUTHORIZATION_POLICY=g4b-multi-grant-v2` 与 `046_mobile_authorization_grants.sql` 未同时就绪），导致无法发放新的单次授权批次。
- 本轮未绕过/修改生产门禁、预算或配置；已保留本地待核验任务（原幂等键 + 已上传且服务端核验的音频 + 24h bind 窗口），待授权补齐后可复用同一请求完成唯一真实任务，无需重新上传。

本轮实际产生费用：0 元（仅 OSS 上传，无 ASR/LLM 付费调用；模型费用未发生）。
