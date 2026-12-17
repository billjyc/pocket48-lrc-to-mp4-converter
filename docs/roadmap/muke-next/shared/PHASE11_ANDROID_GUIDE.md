# Phase 11 Android 前端接入指南

2026-12-13 · 对应 pocket48-summarizer 的 11.1–11.4 实现。本文供 Android 开发和联调使用，客户端尚未实现。页面行为与本地存储方案是开发建议，接口字段以随附快照为准，实际部署能力以登录后的 capabilities 为准。

## 2026-12-17 · 启动基线及并行实施边界

UX-05 #31/#33 已关闭，AI-01 [#25](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/25) / AI-02 [#26](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/26) 基础实施 READY。已核对后端 main `f53bd3ba570a8fcf0a174ce4a7838fff3eea18be`，移动 API、schema、repository/worker 与高光模块在仓库存在；随附 OpenAPI rc.3 与后端快照 blob `dc371242b9240ef058e287b0aca5efb0eab4dbd6` 完全相同。尚未确认真实部署、实际 capability 开关或付费联调，不推断生产已可用。

- **先共享最小契约**：由 AI-01 独占 mobile DTO、业务 API/OSS 分离、Domain Repository 接口及 Fake fixture 适配层；以 OpenAPI 和 phase11-examples 为准。建议放入独立 AI 包，遵循既有 Kotlin/Hilt/StateFlow 结构；不重复实现网络/状态模型。AI-02 读取同一接口，不重复修改公共文件；公共契约先交付并 review 后再并行。未选定新的持久化库、后台机制等不可逆技术决策，实施前核实现有组件并说明最小选型。
- **AI-01**：独立分支，以本地可读 VideoAsset 为首条路径，复用 `VideoAssets` 登记、verify/lease 及释放隔离；后续复用 `ReplayDownloads` 回放入口，不新造下载器；提取完整 AAC/M4A、计算摘要、声明、直传、核验、创建任务、恢复/取消；Fake/local HTTP 验证先行。业务 API 走 Bearer，OSS 独立无业务授权、无重定向。现有 OkHttp 在回放链路已使用；不共享含认证的客户端/拦截器。后台任务不依附 Compose 页面。真实云联调须另外获服务地址/账户/权限/费用批准。
- **AI-02**：在公共契约可用后，可独立分支基于 Fake Repository 实现工作台状态、总结/高光/弹幕页、版本单调和离线缓存；页面方案基于现行主题及草图，新增导航和高保真布局须产品确认。保留创作/作品/设置及普通创作独立；不得把 mock 显示为真实任务。不请求不存在的列表/分页或历史版本接口。
- **首切片验收**：登录/能力禁用、Fake 任务 partial_failed + 可读总结、重试到版本 2、迟到旧状态不覆盖、同账号同键恢复、切账号隔离；项目原有功能回归。第二切片验证本地音频及可控 PUT/complete/幂等任务创建（不调用真实云）。
- **后续门禁**：D2 #36 在 AI 高光实际进入项目剪辑前验收（默认保护当前项目时间，主动覆盖才允许）；AI-03 #27 仍依赖 AI-01/02 与媒体/产物门禁；D3 #37 后续统一任务中心，AI 基础只保留必要身份/状态/恢复及幂等，不扩建历史数据库；D1 #35 留 UX-06。无自动付费、生产开关、Registry 或发布动作。

## 先跑通一个离线场景

1. 打开 [11.5 工作台需求](../requirements/Phase11.5_AI_Workspace.md) 和 [高光草图](../ui/screens/12-highlights.png)。用 Fake Repository 读取 [模拟数据](phase11-examples.json)。顶层键用于选择样例，HTTP 请求和响应只取对应键的值。
2. 先返回 `Status` 和 `Result`。任务 job_demo 的总结可读，高光失败，显示重试入口。点击总结章节应定位到原片 00:11。
3. 模拟用户重试后返回 `StatusV2` 和 `ResultV2`。同一任务更新为版本 2，显示一张「回应观众」卡片，预览 00:11–00:41。没有证据摘录时隐藏该行。再投递旧 Status，页面应保留版本 2。
4. 接入 [11.2 音频上传](../requirements/Phase11.2_Audio_Upload.md) 和真实任务，再做重新分析。最后按 [11.7 审核与导出](../requirements/Phase11.7_Highlight_Export.md) 衔接本地编辑。样例中的地址、摘要和时间仅供模拟，不能拿来上传真实文件。

[OpenAPI 快照](mobile-v1.openapi.json) 来自后端 `docs/phase-11.4/mobile-v1.openapi.json`，包含可选的重新分析路由。后端变更时从该文件同步并重新核对样例。[早期协议提案](CONTRACT.md) 仅供了解背景，例如当前创建任务不能传 replay_id，也没有任务列表、结果分页或历史版本下载接口。

## 页面和数据边界

| 页面 | 数据来源和交互 |
| --- | --- |
| [创作](../ui/screens/01-home.png) | 保留创作、作品、设置。普通 LRC 导入、预览、导出与已保存样式独立可用。AI 入口接 10.1 本地视频或 10.2 分享链接下载，先取得可读原片。近期任务来自本地记录。 |
| [授权](../ui/screens/09-ai-consent.png) | 展示音频时长、大小、网络和可能费用。说明上传音频、可选弹幕及昵称，原片留在手机。用户可拒绝或仅分析音频。 |
| [上传](../ui/screens/10-upload.png) | 下载、提取、计算摘要、直传、核验是手机阶段。按已传字节显示上传进度，单独呈现核验。 |
| [任务](../ui/screens/11-ai-job.png) | 创建成功后依据服务端状态展示，允许离开再回来。取消按钮明确区分停止本地上传与请求取消云任务。 |
| [高光](../ui/screens/12-highlights.png) | 默认保留服务端推荐顺序，支持按起点排序、类型筛选。展示标题、时段、时长、理由、待审核标记。score 是 0–100 相对推荐分。摘录仅供审核，提示识别可能有误。 |
| [总结](../ui/screens/13-summary.png) | 展示 summary.overview 和 chapters 的标题、描述与区间。默认纯文本，若支持 Markdown 则禁用原始 HTML 和自动加载外部资源。 |
| [弹幕](../ui/screens/14-danmu.png) | 从本地校准后的 LRC 统计曲线和关键词。服务端仅给证据 ID，按提交时的弹幕快照查找。无数据时显示导入提示。 |
| [审核](../ui/screens/15-review-list.png) | 11.7 保存本地选择和起止修订。缺原片仍可浏览缓存，提示重新关联并校验指纹。播放、编辑、批量导出仅在能力就绪时开放。 |

ASR 只用于分析。客户端不请求全文，不增加字幕页、SRT 或证据烧录。

## 联调顺序

服务地址在设置中配置，使用 HTTPS。下表路径均相对 `/api/mobile/v1`，只拼一次前缀。除登录外，业务请求带 `Authorization: Bearer <access_token>`。OSS 使用独立客户端。

| 方法与路径 | 请求体 | Idempotency-Key | 成功响应 |
| --- | --- | --- | --- |
| POST /auth/login | `{"username":"demo","password":"example"}` | 无 | 200 Token，保存 access_token 和 expires_at_ms |
| GET /capabilities | 无 | 无 | 200 Capabilities |
| POST /uploads/audio | Declare | 必填 | 200 Grant |
| PUT Grant.url（OSS） | 文件原始字节 | 无 | 成功后向业务端核验 |
| POST /uploads/audio/{id}/complete | 无 | 无 | 200 Verified |
| DELETE /uploads/audio/{id} | 无 | 无 | 204，放弃未绑定上传 |
| POST /analysis-jobs | Create | 必填 | 202 Status，立即持久化 job_id |
| GET /analysis-jobs/{id} | 无 | 无 | 200 Status |
| GET /analysis-jobs/{id}/result | 无 | 无 | 200 Result，最新快照 |
| POST /analysis-jobs/{id}/retry | 无 | 必填 | 202 Status |
| POST /analysis-jobs/{id}/cancel | 无 | 必填 | 202 Status |
| POST /analysis-jobs/{id}/highlight-runs | Reanalysis | 必填 | 202 或 200 Status |
| POST /auth/logout | 无 | 无 | 204，清除本地凭据 |

上传路径的 id 是 upload_id，分析路径的 id 是 job_id。无体请求发送零字节，避免序列化成 `{}`。204 不解析 JSON。登录体上限 4 KiB。其余 JSON 用未压缩 UTF-8 和 application/json，按序列化字节检查 max_json_bytes（当前 262144）。请求严格按字段和类型发送，避免多余字段、重复键或重复请求头。ID 用字符串，毫秒和版本用 Long。

每次新操作先落库一个随机 UUID 作为幂等键（允许 1–128 个可见 ASCII 字符，不含空格），同时保存操作类型和请求快照。超时、断网、进程重启后用同一账号、同一键和同一请求恢复。修改参数或用户发起新操作才换键。凭据安全保存，日志排除密码、令牌、签名 URL、弹幕和音频内容。

### 能力决定入口

- upload_enabled 且 analysis_enabled 才开放完整分析。仅允许上传时关闭一键分析，避免上传后无法建任务。服务不可用时保留本地创作和已有缓存。
- highlights_enabled 且 features 包含 highlights 才允许请求高光。仅总结时明确发送 `options.highlights=false`。inline_danmaku 控制弹幕提交。
- highlight_reanalysis 控制重新分析，highlight_review_budget 控制档位选择。缺失能力按关闭处理，忽略未知功能。登录或切换服务后重查，不能通过快照推断线上开关。

### 音频直传和时间对齐

1. 用 MediaExtractor 读取连续 AAC 轨，MediaMuxer 封装 M4A。最终文件必须匹配同一条 profiles 的格式、编码、采样率、声道数、大小和时长。常见为 audio/mp4、44100 或 48000 Hz、单或双声道，上限 256 MiB、5 小时。无音轨或不满足条件时说明原因，保留普通创作。
2. 文件封装完成后再生成 Declare，记录准确字节数、音频时长、SHA-256 小写十六进制和 MD5 原始摘要的标准 Base64（保留填充）。申请 Grant 后原样使用 URL 和 headers，设置准确 Content-Length，禁止重定向、附带业务令牌、multipart 或重新编码。
3. PUT 响应丢失或 OSS 报对象已存在时，先调 complete 核验。不要覆盖对象。区分 Grant.expires_at_ms 的签名期限和 Verified.bind_until_ms 的绑定期限。仅 verified 后创建分析。已绑定时通过云任务取消。
4. Create.source 记录稳定 source_id、source_fingerprint 和原片时长。audio 的哈希、格式、时长与 Declare 相同。options 仅有 language（zh）和 highlights。使用样例中的 Create 对照请求。

| 时间值 | 样例怎么算 |
| --- | --- |
| audio_offset_ms | 首个有效音频样本相对原片可播放起点晚 1000 ms，填 +1000。后端把 ASR 的 11000 映射为原片 12000。 |
| danmaku.offset_ms | 原始 time_ms 12200，偏移 −200，原片时间同为 12000。提交原值，服务端过滤落在原片范围外的条目。 |
| Result.time_base | source_video_ms，章节和高光均为原片半开区间 [start_ms, end_ms)。直接 seek，禁止再加音频偏移、弹幕偏移或高光算法的反应延迟。 |

不上传弹幕时传 `{"mode":"none"}`。inline 提交完整 items 和 offset_ms。每条 id 唯一，time_ms 非负，nickname 必填可空且最多 64 字符，text 为 1–512 字符。检查 max_inline_items（当前 2000）和整个请求字节数。超限让用户选择调整数据或仅用音频，禁止静默截断。

## 任务恢复和结果缓存

建议在 data 层分别处理业务 HTTP、OSS、媒体读取和本地快照。Domain 使用纯 Kotlin 模型和 Repository 契约。通过 Hilt 注入，ViewModel 暴露单一只读 StateFlow，Compose 用 collectAsStateWithLifecycle() 订阅。长上传由具有明确生命周期的后台执行器持有。页面离开只停止观察，取消协程时继续传播 CancellationException。

| status | 页面行为 |
| --- | --- |
| queued | 等待执行，各模块之间可能再次排队，保留已发布内容 |
| transcribing / normalizing | 语音识别 / 整理识别结果 |
| summarizing / highlighting | 生成总结 / 提取高光，可先打开已完成的总结 |
| cancelling | 显示取消中，禁止重复点击，继续查状态 |
| completed / partial_failed / failed / cancelled | 拉取缺失快照后停止常规轮询。保留成功模块，按 error.retryable 决定是否提供重试 |

modules 中 transcript、summary、highlights 分别处理 pending、running、completed、failed、skipped、cancelled。progress 为 null 时只展示阶段。任务状态决定当前操作，快照中的 modules 决定该版本可展示的内容。

建议前台每 3 秒串行查询，网络异常指数退避至 30 秒，恢复前台立即刷新。这些间隔可调。按服务地址、账号和 job_id 隔离记录，持久化来源指纹、原片 URI、上传及任务 ID、请求快照、revision、result_version 和原始结果。

```text
收到 Status
  只接受同一任务且 revision 不落后的状态
  若 result_version > 0 且本地最新完整版本低于它，或该版本文件缺失
    GET result，校验 job_id、来源身份、时长、schema_version 和 time_base
    按返回的 result_version 原子写入快照，最新指针只前进
    若版本与状态不同，刷新状态并再次比较
  若结果下载失败，保留旧缓存并标记待同步，即使任务已结束也允许补拉
```

revision 变化不代表有新结果。重分析失败可能沿用原版本，界面同时展示“上次结果”和本次错误。审核草稿额外按来源、结果版本和 highlight.id 隔离，禁止用新结果覆盖用户调整。离线打开已有快照，恢复网络只补状态和结果。重启后若临时音频丢失，先检查云任务或核验已上传文件，再决定是否重新提取。

## 11.4 高光重新分析

首轮使用 standard。用户主动调整后，以当前结果版本提交以下完整请求。不会自动跟随本地 LRC 编辑重新分析。

```json
{
  "base_result_version": 2,
  "preferences": {"review_budget": "compact", "prefer": ["singing"], "avoid": []},
  "danmaku": {"mode": "reuse"},
  "allow_paid_scan": false
}
```

- compact、standard、extended 分别限制候选覆盖原片的 10%、20%、30%。重叠区间只计一次，最多 30 条。档位表示审核时长上限，候选可能重新排序或替换。
- 类别为 humor 搞笑、singing 演唱、interaction 互动、opinion 观点、announcement 公告、emotion 情绪。prefer 和 avoid 各最多六项，内部去重且互斥。两者均提交完整选择。
- reuse 继承基准版本的弹幕及偏移，none 排除弹幕，inline 全量替换。结果未回传偏好，客户端分开记录提交中的选择和已确认生效的选择，不能从条数反推档位。
- 202 继续查同一 job_id，200 同样以返回状态为准，版本可能不变。仅在 paid_scan_required 后明确说明可能产生新费用，用户同意后换新幂等键提交 allow_paid_scan=true。拒绝时保留原结果。

## 错误与验收

业务错误参见样例 Failure 的 error 对象。任务内错误直接读 Status.error。按 code 分支，保留 request_id 方便排查。

| 情况 | 处理 |
| --- | --- |
| 401 | 暂停请求并重新登录，同账号恢复。无刷新令牌接口 |
| 409 result_not_ready / version_conflict | 前者退避后补拉，后者刷新最新结果并让用户重新确认 |
| 409 idempotency_conflict / not_retryable / terminal_state | 检查原始请求与键，或刷新任务并关闭无效操作，禁止循环重试 |
| 410 upload_expired / reupload_required / evidence_expired | 分别重新申请上传、提示重新上传、提示分析证据已过期。需要新分析时重新取得同意 |
| 413 / 422 / 429 | 分别检查字节上限、字段与能力约束、限流退避 |
| highlight_outcome_unknown / remote_may_bill | 告知远端可能已计费。仅在允许重试且用户确认后请求 retry，避免自动新建任务 |

联调前用 Fake 和可控调度器覆盖以下场景，联调时再用真实音频验证 OSS 签名、后台恢复和原片定位。

- [ ] 未登录或服务关闭，普通 LRC 导入、预览、导出和设置仍可用。
- [ ] 双击提交、创建响应丢失、杀进程再进入，恢复到同一任务。切换账号不会看到其他账号的缓存。
- [ ] PUT 中断、签名到期、超限弹幕、取消与完成同时发生，都有明确操作和最终状态。
- [ ] 总结先完成、高光失败后重试、旧响应迟到、离线浏览和原片失效，均保留可用结果和本地修订。
- [ ] no_speech_detected 显示未检测到语音。no_candidates 结合 no_semantic_events、below_threshold 或 review_budget_too_small 解释空列表，档位过小时建议放宽限制。
- [ ] highlights_truncated 提示候选已截取。channel_0_only、asr_may_be_inaccurate、danmaku_outside:N 和 dropped_segments:N 展示相应声道、识别质量、越界和丢弃数量提示。
- [ ] 重分析分别验证缓存命中、拒绝付费、确认付费、版本冲突和证据过期。禁止自动付费或重复创建 ASR。
