# 真实素材上传与任务创建（任务 D）

- 执行日期：2026-12-23 17:32–18:45 CST
- 设备：`DEVICE-API31-01`（HUAWEI NOH-AN00，Android API 31），aiInt 构建
- 结论：**PASS（素材下载/播放/弹幕/音频提取/OSS 直传/核验/唯一真实任务创建全部完成）**
- 证据：[evidence/real-upload-and-task-attempt.json](evidence/real-upload-and-task-attempt.json)、[evidence/real-source-probe.json](evidence/real-source-probe.json)、`evidence/screenshots/02-04-*`

## D-01 测试素材

| 项 | 值 |
| --- | --- |
| 素材来源 | 项目所有者授权的短视频测试回放（16 分钟） |
| 直播 ID 匿名摘要 | `anon-c031eb08ca85e701` |
| 资产 ID 匿名摘要 | `anon-2ca6e662f45bee44` |
| 本地文件大小 | 337,432,684 bytes |
| 视频 | H.264 540×960（容器声明约 20 fps） |
| 时长 | 964.063 s（16:04） |
| 音频 | AAC 44100 Hz 2 ch |
| 弹幕 | 本地 LRC 346 条；随请求以 `inline_danmaku` 上传 346 条（≤2000） |
| 分析 Profile | `m4a / audio/mp4 / aac / 44100 Hz / 2 ch`（符合 capabilities） |
| 费用授权 | 单任务 ≤5 元（服务端一次性授权/硬上限约束） |

素材包含真实人声与弹幕，非静音样例。

## D-02 素材准备与真实上传（Android 工作台）

| 步骤 | 实际结果 |
| --- | --- |
| 新建项目（粘贴直播链接/ID） | 进入统一工作台，读取标题/弹幕，本地播放正常；AI 面板提示先准备原视频 |
| 本地回放下载 | 确认后 165/165 分段下载完成并校验，保存为本地 MP4（`status=saved`）；未上传原视频 |
| 确认分析素材 | 显示 `看看谁想我了_SNH48-胡晓慧 · 16:04 · 540×960` |
| 分析授权 | 勾选“我已知晓并同意本次上传与分析”；音频（必需）+“同时上传已校准弹幕与昵称”（可选已勾选）；费用提示明确、无自动重复计费 |
| 本地音频提取 | `m4a/AAC/44100Hz/2ch`，6,891,211 bytes，963,932 ms，`audio_offset_ms=40`，`audio_sha256=a0861caf...32b2f`，`content_md5=PxIwYvNE56cC22Yp5eh6/g==` |
| 临时文件生命周期 | 提取音频仅存应用私有目录，任务完成/失败按协调器清理；不写公共存储 |
| 上传授权 | `POST /uploads/audio` 1 次成功（`UploadGrant Succeeded`） |
| OSS 直传 | 单次 PUT 成功（私有 OSS，不保存签名 URL） |
| 服务端核验 | `POST /uploads/audio/up_<anon>/complete` 成功，`verified=true`，`bind_until_ms` 有效 |
| 绑定 | `asset_id/source_fingerprint/source_duration_ms` 与本地项目绑定 |

## D-03 真实分析任务创建

- 17:35:55 首次点击“同意并开始分析”：生产旧授权门禁返回 HTTP 409 `one_job_limit_reached`（“本次授权仅允许一个分析任务”）；服务端未创建任务、无模型费用；客户端保留 `needs_verification` 任务与原幂等键/冻结请求（当时记录见 `evidence/real-upload-and-task-attempt.json`）。
- 17:39 点击“核验原请求”以同幂等键重放仍 409，未重复上传/创建。
- 18:42 服务恢复（release `2cfe1893...`）；18:43:31 再次点击“核验原请求”复用**原幂等键、冻结请求与已上传核验音频**：`CreateJob` 成功，返回唯一真实任务（`job_id` 匿名摘要见 `evidence/real-result-redacted.json`）；本地任务变为 `phase=completed`、`create_outcome_unknown=false`。
- 客户端操作审计：`UploadGrant` 1 次 Succeeded、`CreateJob` 1 次 Succeeded，无重复上传、无重复创建、无自动重试。

## D-04 真实任务监控

状态迁移与结果见 `real-analysis.md`：创建（18:43:31）→ summarizing（18:43:46）→ highlighting/result_version 1（18:45:14）→ completed/result_version 2（18:45:30，3 条真实高光）。期间应用强杀冷启动一次，Worker 正常完成，Android UI/任务中心与后端一致，任务只创建一次。

## 费用与安全

- 最终创建真实分析任务：**1 个**；模型调用由服务端执行；客户端无法读取生产账本/BSS 明细，实际扣费金额待所有者核对，服务端硬上限 5 元；无重复任务/重复上传。
- 凭据、Token、签名 URL、真实设备序列号均未写入仓库/证据。
