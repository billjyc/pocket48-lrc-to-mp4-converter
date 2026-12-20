# G3/G4 正式 Backend Android 真机完整闭环验收报告

日期：2026-12-20（CST）
结论：**PASS WITH NOTES（AI 高光审核/批量导出真机闭环为 NOT TESTED）**

本轮严格只创建 1 个真实分析任务，未自动重试付费提交、未重置授权门禁、未绕过预算或单任务门禁。真实分析任务完成并返回 4 段章节总结，但高光推荐返回 **0 个候选**（`warnings` 含 `no_candidates`、`below_threshold`）。受单任务限制，本轮未创建第二个任务；因此 AI-03 高光审核/片段调整/批量导出页面未能在真实结果上进入，标记为 **NOT TESTED**。同一次导入的视频已在主剪辑工作台完成区间调整与真实 MP4 导出并核验产物。

## 1. 基线与环境

| 项 | 值 |
|---|---|
| Backend | `https://api.snh48stats.top`，`/healthz` release `384239586d8d16b1a26d5c1121b85fb704fdb715`，`missing_configuration=[]`，`worker_enabled=false`（API 进程） |
| 服务端配置（所有者提供） | `MOBILE_API_ENABLED=true`、`MOBILE_OSS_VERIFIED=true`、`MOBILE_UPLOAD_ONLY_ENABLED=false`、`MOBILE_ANALYSIS_ENABLED=true`、`MOBILE_HIGHLIGHTS_ENABLED=true`、`MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false`、`MOBILE_SINGLE_JOB_GATE_ENABLED=true`、预算上限 5 CNY、单任务授权 `available` |
| Android 基线 | `main` @ `d89912e`；在临时干净 worktree 构建，主工作区其他未提交改动未触碰 |
| 构建命令 | `./gradlew :app:assembleAiInt -PaiIntProductionEnabled=true -PaiIntServerHost=api.snh48stats.top` |
| 安装包 | `app-aiInt.apk`，versionName `1.0-aiint`，versionCode 1；SHA-256 `01a108f419b8fad353fd4b0339fd062679ab1aa14b32600aa1c0824bfd75d5ce` |
| 设备 | HUAWEI NOH-AN00 / Android 12 / API 31 / `NOH-AN00 4.2.0.196(C00E182R6P6)` |
| 账号 | 现有账号 `muke`（密码未写入任何证据；安装后已清空 aiInt 本地数据） |
| 设备基线证据 | [device-baseline.txt](evidence/g3-g4-real-20261220/device-baseline.txt) |

## 2. 通过 App 确认实际 capabilities

登录正式 Backend 后进入「设置 → AI 服务 → 服务与账号」，App 显示：

- 服务地址：`https://api.snh48stats.top`
- 账号：`muke`
- 服务能力：`上传、分析、高光与重新推荐可用`
- 入口：[05-ai-settings.png](evidence/g3-g4-real-20261220/05-ai-settings.png)、[05-ai-settings.xml](evidence/g3-g4-real-20261220/05-ai-settings.xml)

同时只读查询 `GET /api/mobile/v1/capabilities` 确认实际返回：

```json
{
  "upload_enabled": true,
  "analysis_enabled": true,
  "highlights_enabled": true,
  "features": ["inline_danmaku", "highlights"],
  "profiles": [{"format":"m4a","mime":"audio/mp4","codec":"aac","sample_rates_hz":[44100,48000],"channels":[1,2]}]
}
```

结果：

- `upload_enabled=true`、`analysis_enabled=true`、`highlights_enabled=true`、`profiles` 非空，符合本轮预期；
- `features` 不含 `highlight_reanalysis`，App 实际门禁 `canReanalyzeHighlights=false`（结果页未出现「调整高光偏好」），但设置页摘要却显示“重新推荐可用”——已登记 **Issue #120**（见 §8）。
- 后端只读证据：[backend-readonly-evidence.json](evidence/g3-g4-real-20261220/backend-readonly-evidence.json)。

## 3. 真实视频样本与本地音频提取

- 输入样本：从设备既有真实回放 `/sdcard/DCIM/Camera/12min.mp4` 截取 02:00–06:00 连续片段，得到 `muke_real_4min.mp4` 并推送到设备相册（MediaStore `_id=118458`）。
- 样本参数：`h264 540×960 + aac 44100Hz 2ch`，时长 `240.004s`，大小 `86,473,953 bytes`，SHA-256 `4e341f2a...`。
- 选择说明：截取片段未预先比对历史高光区间（历史 12 分钟样本的高光位于 00:07–01:59 与 06:47–07:14，均不在 02:00–06:00 范围内），这是本轮零高光候选的可能内容原因之一。
- 通过 App 发起分析后，App 本地完成音轨提取、摘要与上传，提取结果（来自 `app-upload-task.json`）：

| 参数 | 值 |
|---|---|
| 格式 / MIME / 编码 | m4a / audio/mp4 / AAC |
| 采样率 / 声道 | 44100 Hz / 2 ch |
| 提取音频大小 / 时长 | 1,724,997 bytes / 240,001 ms |
| 音频偏移 | 1 ms |
| audio_sha256 | `b26116ebad707eff04d1e2f66f7f0925721aac1799f5f41d59e453b6efe44bd4` |
| content_md5 | `TNTz/0nVOKTTOxsxWHWHpg==` |

- 证据：[samples-and-export.txt](evidence/g3-g4-real-20261220/samples-and-export.txt)、[11-ai-source.png](evidence/g3-g4-real-20261220/11-ai-source.png)、[13-consent-checked.png](evidence/g3-g4-real-20261220/13-consent-checked.png)。

## 4. 唯一真实分析任务与上传链路

操作时间线（截图文件时间与 App 记录）：

| 时间（CST） | 事件 |
|---|---|
| 19:43–19:44 | aiInt 启动、登录成功、查看 capabilities |
| 19:45:25 | 导入本地 4 分钟视频进入主剪辑工作台 |
| 19:45:43–19:46:06 | 进入 AI 确认素材页、勾选分析授权 |
| 19:46:48 | 上传授权 `UploadGrant` 成功 |
| 19:46:50 | 创建唯一分析任务成功（`CreateJob` Succeeded） |
| 19:47:00–19:48:07 | 分析进行：总结阶段 → 高光阶段 |
| 19:48:25 | App 本地结果快照更新（结果版本 2） |
| 19:48:39 | 结果页展示「已完成 · 结果版本 2」 |

客户端本地审计（`run-as` 读取 App 私有证据，无 token/密钥）：

- `declare_attempt=1`、`upload_attempted=true`、`verified=true`、`create_attempted=true`、`create_outcome_unknown=false`、`error_code=null`；
- 操作记录仅两条：`UploadGrant` Succeeded、`CreateJob` Succeeded，各 1 次，无重试；
- `upload_id=up_c1b4cfcc9b5981e62f972e4d6712999c`
- `job_id=job_cfe18c57ebc2eb97288d5610aeecab2e`
- 上传步骤界面依次完成：提取完整音轨、计算文件摘要、申请上传授权、直传私有 OSS（1.6 MB / 1.6 MB）、服务端核验、创建分析任务。
- 证据：[14-upload-step1.png](evidence/g3-g4-real-20261220/14-upload-step1.png)、[15-after-create.png](evidence/g3-g4-real-20261220/15-after-create.png)、[app-upload-task.json](evidence/g3-g4-real-20261220/app-upload-task.json)、[app-operations.json](evidence/g3-g4-real-20261220/app-operations.json)。

## 5. 真实 AI 分析结果与高光推荐

后端只读状态与结果：

- `status=completed`、`revision=10`、`result_version=2`、`error=null`；
- `modules={"transcript":"completed","summary":"completed","highlights":"completed"}`；
- `warnings=["asr_may_be_inaccurate","channel_0_only","no_candidates","below_threshold"]`；
- `provenance={"asr_model":"paraformer-v2","llm_model":"qwen3.7-plus","prompt_version":"mobile-summary-v1"}`；
- `highlights=[]`（0 条候选）。

总结：包含内容概览与 4 个章节，全部区间在 `241,604 ms` 原片范围内：

| 章节 | 标题 | 时间范围 |
|---|---|---|
| 1 | 身体状况与出行心情 | 5,307–101,127 ms |
| 2 | 明日穿搭与化妆计划 | 30,941–148,011 ms |
| 3 | 同行人员与交通安排 | 101,127–156,801 ms |
| 4 | 行程休息与酒店安排 | 166,041–239,321 ms |

App 结果页验证：

- 高光页：显示「已完成 · 结果版本 2」、「本次没有候选高光」「候选推荐分未达到阈值。可以查看总结，或在服务支持时调整高光偏好。」以及服务提示（含没有符合条件候选高光、评分未达到阈值）；未出现「调整高光偏好」入口（与服务端 `highlight_reanalysis` 关闭一致）。
- 总结页：显示内容概览与 4 个章节，时间与后端结果一致。
- 高光候选为 0 属于后端按阈值过滤后的真实结果，未观察到崩溃或错误状态；由于不允许创建第二个真实分析任务，**未重跑不同片段**。
- 证据：[18-after-analysis.png](evidence/g3-g4-real-20261220/18-after-analysis.png)、[18-after-analysis.xml](evidence/g3-g4-real-20261220/18-after-analysis.xml)、[19-result-summary.png](evidence/g3-g4-real-20261220/19-result-summary.png)、[app-snapshot.json](evidence/g3-g4-real-20261220/app-snapshot.json)。

> 观察项（未登记缺陷）：章节 1 与章节 2 时间范围存在约 70 秒重叠（5,307–101,127 与 30,941–148,011 ms），后端与 App 当前均允许并正常展示；如产品要求章节互不重叠，可另行评估。

## 6. 剪辑工作台与 MP4 导出

因唯一任务高光候选为 0，**AI 高光审核页、「审核/调整」、已采用片段勾选与 AI 批量导出队列无法在真实结果上进入，本轮标记 NOT TESTED**（未通过 Fake 或其他任务伪造验证）。在返回的同一主剪辑工作台（`EditorWorkspaceScreen`）上继续完成了真实编辑与导出：

- 操作：打开「时间」面板，精确输入导出区间终点 `00:00:15.000`，应用为 `[00:00:00.000, 00:00:15.000)`；
- 导出确认页：`muke_real_4min.mp4 1920×1080 · 00:00:15.000 自定义颜色 · H.264 MP4 · 30 FPS`，`Movies/直播弹幕`，保留原声，提示所选区间无可见留言将生成仅含背景的视频；
- 导出结果：App 显示「导出完成」「已保存到相册」「音轨 · 保留原声」「00:00:15.023 · 1920×1080 · 11.24 MB」「帧率 · 30 FPS」；
- MediaStore：`_id=118462`，`幕刻_20261220_195058_239_2480ceb7.mp4`，`Movies/直播弹幕/`，duration `15023 ms`，size `11,242,879 bytes`，1920×1080；
- ffprobe / 解码复核：

| 项 | 结果 |
|---|---|
| 视频 | H.264 High，1920×1080，30/1 fps，450 帧，15.000000 s |
| 音频 | AAC LC，44100 Hz，2 ch，15.000794 s |
| 容器 | duration 15.000794 s，size 11,242,879 bytes，bit_rate 5,995,884 |
| 完整解码 | `ffmpeg -v error -i ... -f null -` 通过（decode_check=PASS） |
| SHA-256 | `86fcf328d9121bdf3df30639a1295c0b64c3e2fb3b418edad2e8a5c906d0f7fe` |
| 画面抽帧 | 5s 帧与源视频一致，竖屏原视频等比居中于 16:9 黑色背景，无留言叠加 |

- 证据：[24-range-applied.png](evidence/g3-g4-real-20261220/24-range-applied.png)、[25-export-confirm.png](evidence/g3-g4-real-20261220/25-export-confirm.png)、[27-export-running.png](evidence/g3-g4-real-20261220/27-export-running.png)、[export-validation.txt](evidence/g3-g4-real-20261220/export-validation.txt)、[exported-frame-5s.png](evidence/g3-g4-real-20261220/exported-frame-5s.png)、[app-last-export.json](evidence/g3-g4-real-20261220/app-last-export.json)。

## 7. 约束、费用与清理状态

- 唯一任务：`job_cfe18c57ebc2eb97288d5610aeecab2e` 已 `completed`（结果版本 2），未发起第二次分析任务，未自动重试上传或创建任务；未取消任何处理中/未结算任务。
- 付费控制：未开启/修改服务端开关，未绕过预算或 ONEJOB 门禁；客户端证据仅 1 次 `UploadGrant` + 1 次 `CreateJob`；实际预算账本与 BSS 费用需由服务端/所有者核对（本轮客户端无账本/账单只读权限）。
- G2 遗留 4292 字节 OSS 测试对象：本轮环境无生产服务器/OSS 只读凭据，**未能直接核验物理清理结果**，需所有者侧最终检查；不计为客户端失败。
- Android 侧本地数据：仅使用 aiInt 隔离包（`com.pockt48.lrc_to_cc_video.aiint`），未修改生产 App 数据、未改后端代码或生产配置。
- 证据脱敏：证据目录不包含密码、Bearer token、AccessKey、API Key、预签名 URL；设备序列号已脱敏/未写入。

## 8. 发现与 GitHub Issues

已创建：

- **#120** `[P3][AI] AI 设置页服务能力摘要把“重新推荐”显示为可用，即使服务端关闭 highlight_reanalysis`
  - 位置：`app/src/main/java/com/pockt48/lrc_to_cc_video/ui/ai/AiServiceSettings.kt` 约 96–100 行
  - 现象：`features=["inline_danmaku","highlights"]`、`canReanalyzeHighlights=false` 时，App 设置页仍显示“上传、分析、高光与重新推荐可用”
  - 链接：https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/120

未登记为缺陷的观察：4 分钟片段高光候选为 0（可能由片段内容未包含高光及阈值导致）；章节时间存在重叠（当前协议允许）。

## 9. 未验证事项

1. **AI-03 高光审核、片段区间调整、已采用片段勾选与 AI 批量导出真机闭环**：唯一真实任务返回 0 高光候选，且本轮禁止创建第二个真实分析任务，因此未能进入；需项目负责人决定是否在后续授权中另选包含高光区间的 3–5 分钟片段验证（本轮未做）。
2. G2 遗留 4292 字节 OSS 对象物理清理状态（无 OSS/DB 只读凭据）。
3. 真实任务账本/BSS 账单金额（无服务端只读权限，未写入推算值）。
4. 导出 MP4 的人工相册播放、音画体验与剪映导入（本轮完成完整解码、帧数与抽帧核验，未做人工播放/剪映）。
5. 多片段 AI 批量导出、弹幕画面与时间同步（本轮无高光候选，未执行）。

## 10. 证据索引

目录：[evidence/g3-g4-real-20261220/](evidence/g3-g4-real-20261220/)

- 设备/安装包：[device-baseline.txt](evidence/g3-g4-real-20261220/device-baseline.txt)
- 后端只读 capabilities / 任务状态与结果：[backend-readonly-evidence.json](evidence/g3-g4-real-20261220/backend-readonly-evidence.json)
- App 本地上传任务/操作记录/结果快照：[app-upload-task.json](evidence/g3-g4-real-20261220/app-upload-task.json)、[app-operations.json](evidence/g3-g4-real-20261220/app-operations.json)、[app-snapshot.json](evidence/g3-g4-real-20261220/app-snapshot.json)
- 样本与导出摘要：[samples-and-export.txt](evidence/g3-g4-real-20261220/samples-and-export.txt)
- 导出核验：[export-validation.txt](evidence/g3-g4-real-20261220/export-validation.txt)、[exported-frame-5s.png](evidence/g3-g4-real-20261220/exported-frame-5s.png)、[app-last-export.json](evidence/g3-g4-real-20261220/app-last-export.json)
- 关键界面截图/UI 树：`05-ai-settings`、`11-ai-source`、`13-consent-checked`、`14-upload-step1`、`15-after-create`、`18-after-analysis`、`19-result-summary`、`24-range-applied`、`25-export-confirm`、`27-export-running`（均包含 `.png` 与 `.xml`）
