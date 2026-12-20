# G2 移动端真实上传联调验收报告（腾讯云正式 Backend）

日期：2026-12-20（CST）
结论：**PASS WITH NOTES**。正式 Backend 的 upload-only 真实上传链路、取消与异常分支均符合契约；分析能力关闭时 App 门禁与提示正确。未创建任何真实 ASR / LLM 分析任务，未产生模型费用。

## 1. 环境与基线

| 项 | 值 |
|---|---|
| 正式 Backend | `https://api.snh48stats.top` |
| `/healthz` release | `384239586d8d16b1a26d5c1121b85fb704fdb715`（与本地 Backend 仓库 HEAD 一致）；`missing_configuration=[]`；`worker_enabled=false`（API 进程不承载 Web Worker，符合独立 Mobile Worker 部署形态） |
| 服务模式 | `MOBILE_UPLOAD_ONLY_ENABLED=true`；`analysis_enabled=false`、`highlights_enabled=false` |
| 账号 | 已有账号 `muke`（凭据仅保存在验证脚本内存中，未写入报告或证据） |
| Android 基线 | `main` @ `1e010dfe7db1b222bcafdda3a317b31f4af5b898` |
| 真机设备 | HUAWEI NOH-AN00 / Android 12 / API 31 |
| 验证方式 | 后端 API 使用临时 Python 客户端按 OpenAPI 契约直连；本地音频提取与 App 提示使用真机仪器化测试。仪器化测试在临时干净 worktree（同一提交 `1e010df`）执行；主工作区存在另一任务的未提交改动，本轮未修改、未触碰 |
| 约束遵守 | 未修改后端生产代码；未开启付费 AI；未创建真实分析任务；未输出 token、AccessKey、密码或完整签名 URL（仅记录 URL 的 8 位哈希标记） |

## 2. 验收结果总览

| 步骤 | 结果 | 摘要 |
|---|---|---|
| 1. `GET /healthz` | PASS | 200，`status=ok`，`missing_configuration=[]`，release 为真实提交哈希 |
| 2. 登录 | PASS | 200，返回 Bearer token（仅内存保存） |
| 3. `GET /capabilities` | PASS | `upload_enabled=true`、`analysis_enabled=false`、`highlights_enabled=false`、`profiles` 非空（1 个 m4a/AAC profile） |
| 4. 短时真实音频样本本地提取 | PASS | 真机 `MediaExtractorAudioExtractorTest` 3/3 PASS；本地生成 4.017s AAC/M4A 样本 |
| 5. 申请 OSS 上传授权 | PASS | 200，返回 `upload_id`、对象键、PUT 方法、5 个必需请求头、HTTPS 签名 URL |
| 6. 签名 PUT 直传 OSS | PASS | 200，客户端耗时 176.0 ms，带 ETag |
| 7. 上传完成核验 | PASS | 200，`status=verified`，`size_bytes=4292`，`checksum_scope=oss_content_md5`；重放响应一致 |
| 8. 取消、清理与异常处理 | PASS | 已核验丢弃 204、PUT 前取消 204、MD5 篡改 400 `InvalidDigest`、缺失对象核验 409 `upload_missing`、丢弃后核验 410 `upload_expired`、不支持采样率 422 `unsupported_audio` |
| 9. 分析能力关闭时 App 提示 | PASS | 真机 Compose 测试 1/1 PASS；门禁 `canUpload=true / canAnalyze=false`；拦截页与设置页文案正确 |
| 10. 分析任务门禁 | PASS | `POST /analysis-jobs` 返回 503 `worker_unavailable`（“分析服务尚未启用”），无任务创建、无付费调用 |

## 3. 实际请求结果与耗时

客户端步骤耗时合计约 2.08 s（不含本地样本提取与报告生成）。

### 3.1 健康检查、登录与能力

| 请求 | 状态 | 耗时 | 关键结果 |
|---|---|---|---|
| `GET /healthz` | 200 | 412.8 ms | `{"status":"ok","release":"384239586d8d16b1a26d5c1121b85fb704fdb715","worker_enabled":false,"missing_configuration":[],"emoji_font":"Noto Color Emoji"}` |
| `POST /api/mobile/v1/auth/login` | 200 | 242.7 ms | `token_type=Bearer`，`expires_at_ms` 有效；未输出 token |
| `GET /api/mobile/v1/capabilities` | 200 | 56.6 ms | `upload_enabled=true`、`analysis_enabled=false`、`highlights_enabled=false`、`features=[]`、`profiles=[{format:m4a, mime:audio/mp4, codec:aac, sample_rates_hz:[44100,48000], channels:[1,2], max_bytes:268435456, max_duration_ms:18000000}]` |

### 3.2 正常上传链路（declare → PUT → complete → replay → discard）

| 步骤 | 状态 | 耗时 | 结果 |
|---|---|---|---|
| `POST /uploads/audio`（declare） | 200 | 65.7 ms | `upload_id=up_206db43c3b6987ee21ad9996b27e694a`，`method=PUT`，URL 为 HTTPS，`object_key` 前缀 `mobile/v1/audio/` |
| 签名 URL `PUT` 直传 OSS | 200 | 176.0 ms | 请求头 `Content-Type`、`Content-MD5`、`x-oss-forbid-overwrite`、`x-oss-meta-upload-id`、`x-oss-meta-sha256`；返回 ETag |
| `POST /uploads/audio/{id}/complete` | 200 | 258.5 ms | `status=verified`、`size_bytes=4292`、`checksum_scope=oss_content_md5`、`bind_until_ms` 返回 |
| `complete` 幂等重放 | 200 | 55.6 ms | 响应与首次完全一致 |
| `DELETE /uploads/audio/{id}`（已核验后丢弃） | 204 | 49.0 ms | 取消成功，进入服务端清理流程 |
| 丢弃后再次 `complete` | 410 | 53.3 ms | `error.code=upload_expired`（“请重新申请上传”），符合预期 |

### 3.3 取消与异常处理

| 场景 | 请求 | 状态 | 耗时 | 结果与原因 |
|---|---|---|---|---|
| PUT 前取消 | declare → `DELETE` → `complete` | 200 / 204 / 410 | 73.8 / 71.1 / 49.4 ms | 取消成功；之后核验返回 `upload_expired`，未产生对象 |
| 内容 MD5 篡改 | declare → 篡改内容 PUT → complete → DELETE | 200 / 400 / 409 / 204 | 52.8 / 170.9 / 104.1 / 79.3 ms | OSS 返回 400 `InvalidDigest` 拒绝写入；对象不存在，complete 返回 409 `upload_missing`；随后丢弃成功 |
| 不支持采样率 | declare `sample_rate_hz=22050` | 422 | 60.8 ms | `error.code=unsupported_audio`（“音频参数不受支持”），未访问 OSS |
| 分析能力关闭 | `POST /analysis-jobs`（合法最小请求，`highlights=false`） | 503 | 52.7 ms | `error.code=worker_unavailable`（“分析服务尚未启用”），未创建分析任务，无付费调用 |

## 4. 音频样本与本地提取

### 4.1 Android 本地音频提取（真机）

在 NOH-AN00 / Android 12 执行 `:app:connectedDebugAndroidTest` 定向测试：

| 测试类 | 用例 | 结果 |
|---|---|---|
| `MediaExtractorAudioExtractorTest` | `extractsAacMonoStereoAndNormalizesTimeline`（`drift_30s.mp4`：AAC 44.1 kHz 双声道，时间轴归零） | PASS |
| 同上 | `extractsAacWithNonZeroAudioStartOffset`（`hole_10s.mp4`：非零音频起点约 1.476 s） | PASS |
| 同上 | `rejectsNoAudioAndUnsupportedCodecWithoutLeavingOutput`（无音轨 / MP3 音轨拒绝且不留输出） | PASS |
| 合计 | 3/3 | **PASS**，见 [device-audio-extraction-test.xml](evidence/G2-production-20261220/device-audio-extraction-test.xml) |

### 4.2 上传样本参数

样本由本地从真实夹具 `docs/optimization/phase-10.5/fixtures/drift_30s.mp4` 截取前 4 秒音频流生成（`ffmpeg -vn -c:a copy`，无重编码）：

| 参数 | 值 |
|---|---|
| 文件 | `drift_4s.m4a` |
| 容器 / MIME / 编码 | m4a / `audio/mp4` / AAC |
| 采样率 / 声道 | 44100 Hz / 2 ch |
| 大小 / 时长 | 4292 bytes / 4017 ms |
| SHA-256 | `248d03f9856336f2c1a505139bf4d56e4603604ca8e6fbffeb1a03343f4c4ca4` |
| Content-MD5（Base64） | `en1JKdO9S9m9N/fTk+zHzw==` |

样本哈希清单见 [samples.sha256](evidence/G2-production-20261220/samples.sha256)。

## 5. 取消与对象清理说明

- API 层清理状态已实测确认：已核验上传丢弃返回 204，之后 `complete` 返回 410 `upload_expired`；PUT 前取消返回 204，之后 `complete` 返回 410；未生成任何分析任务。
- 本轮仅 1 个 4292 bytes 的已丢弃测试对象实际写入 OSS（`up_206db43c...`），其余未产生对象。
- **未直接验证**：本轮没有 OSS 只读凭据，未直接查询 OSS 对象是否已被物理删除。按 Backend 源码，Mobile Worker 的 `cleanup` 循环周期为 600 s，且删除条件要求 `cleanup_after_ms <= now` 且 `grant_until_ms + 300000 <= now`；本次授权 15 分钟，因此物理删除最早在授权过期 5 分钟后由独立 Mobile Worker 执行。建议运维侧按既有流程核对 `mobile/v1/audio/` 前缀无残留对象；该项不作为接口契约失败。

## 6. 分析能力关闭时 App 交互提示验证

`capabilities` 中 `upload_enabled=true`、`analysis_enabled=false` 时：

- 门禁推导：`AiCapabilityGate.from` 得到 `canUpload=true`、`canAnalyze=false`（`canAnalyze = uploadEnabled && analysisEnabled`）。
- 页面路由：`AiWorkspaceViewModel` 在会话为 Active 且 `canAnalyze=false` 时，将 `Source`/`Consent` 页面切到 `Blocked`；`AiPresentation.resumeScreen` 同样在非缓存终态结果时返回 `Blocked`。
- 提示文案：`AiBlockedScreen` 在会话已登录、capabilities 非空且仅分析不可用时显示：
  - 标题：“暂时无法启动 AI 分析”
  - 正文：“服务器未开放 AI 分析所需能力，相关入口已禁用。普通弹幕创作仍可使用。”
  - 操作：“检查服务设置”“返回普通创作”
- 设置页摘要：`AiServiceSettingsSection` 显示“上传或分析能力未开放，AI 入口不可用”。
- 兜底：`AiAudioUploadCoordinator` 在上传入口再次检查门禁，`!canAnalyze` 时拒绝并返回 `capability_disabled`（“当前服务未开启 AI 分析”）。

真机验证：在 NOH-AN00 上以真实 `capabilities` 字段形态构造 upload-only 状态，执行临时 Compose 仪器化测试 `G2UploadOnlyPromptTempTest#uploadOnlyCapabilitiesShowAnalysisDisabledPrompt`，断言 `canUpload=true`、`canAnalyze=false`、上述文案与两个按钮事件均正确；结果 1/1 PASS，见 [device-upload-only-prompt-test.xml](evidence/G2-production-20261220/device-upload-only-prompt-test.xml)。临时测试仅在验证用干净 worktree 中创建，未写入 main 仓库。

## 7. 安全、配额与费用

- 凭据：登录密码、token、签名 URL 未进入任何输出或证据文件；`matrix-results.json` 中 URL/object_key 仅保存 SHA-256 前 8 位标记。
- 配额：本轮共申请 3 次上传授权（账号每小时上限 6 次、并发未清理上传上限 2）；3 个记录均已丢弃，未触发限流。
- 分析任务：未创建（`POST /analysis-jobs` 在能力门禁处直接 503），`mobile_jobs` 无新增；ASR / LLM 调用次数 0，模型费用 CNY 0。
- OSS：仅 1 个 4292 bytes 测试对象已上传并在核验后丢弃，等待 Mobile Worker 按周期清理；未触碰其他前缀或生产数据。

## 8. 发现与未验证事项

- 发现问题：无。未创建 GitHub Issue。
- 未验证：
  1. OSS 对象的最终物理删除（无 OSS 只读凭据，见 §5）。
  2. 独立 Mobile Worker 进程存活与清理日志（按要求未重复服务器基础设施验收）。
  3. 真实 App 手工连接正式 Backend 的完整登录 UI 操作（App 正式真实网络门禁需专门构建；本轮通过真机 Compose 测试验证上传能力开启、分析关闭时的门禁与提示分支）。
  4. 大文件、弱网、签名过期重签等场景（本轮范围仅 G2 短时真实样本上传联调；历史隔离实例已覆盖长场景）。

## 9. 证据

- 脱敏请求矩阵与耗时：[matrix-results.json](evidence/G2-production-20261220/matrix-results.json)
- 样本哈希：[samples.sha256](evidence/G2-production-20261220/samples.sha256)
- 真机本地音频提取测试 XML：[device-audio-extraction-test.xml](evidence/G2-production-20261220/device-audio-extraction-test.xml)
- 真机 upload-only 提示测试 XML：[device-upload-only-prompt-test.xml](evidence/G2-production-20261220/device-upload-only-prompt-test.xml)
