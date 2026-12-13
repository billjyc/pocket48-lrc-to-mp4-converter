# 双端统一协议 v1（修订提案：ASR 仅用于分析，需审计后冻结）

Android 开发请先读 [Phase 11 前端接入指南](PHASE11_ANDROID_GUIDE.md)，内含后端已实现的接口、离线样例和页面验收用例。

本文件为接口设计依据，不表示现有 Python 已实现这些端点。双方先核对实际 OpenAPI、认证方式、ASR 模型、源视频格式；必要调整通过契约版本管理，不在不同阶段各造一套协议。

**本期客户端最低结果集**：任务状态、来源身份、原视频时间基准、总结、带起止时间的高光、推荐理由及必要告警。ASR 全量时间戳转录由后端持久化并用于分析；移动端不依赖完整转录。若既有 API 提供完整转录，保留兼容性，手机可忽略；不为本期开发全文转录同步、字幕编辑/渲染或 SRT 功能。证据摘录可选，只用于审核，不能烧录到 MP4。

## 1. 时间与素材

- API 时间为非负整数毫秒（Long）；Android 媒体内部使用 Long 微秒，边界统一转换一次。原始视频逻辑时间从可播放媒体起点 0 开始，不直接使用容器非零 PTS；保留原始时间戳证据和映射。区间左闭右开 `[start_ms,end_ms)`，校验 `0 <= start < end <= duration`。
- 正偏移表示该轨道延后；沿用 Phase 9 既有语义，若历史实现不同必须统一适配，而非静默改变。对于视频作为参考时轴：`projectTimeUs = exportStartUs + outputTimeUs`；`danmuSourceUs = projectTimeUs - danmuOffsetUs`。导出 PTS 从零起算。视频原声取与视频相同源区间。若剪辑区间 12:30–18:00，原 12:40 的弹幕（偏移为零）在输出 00:10 进入弹幕时间轴。偏移只能应用一次。
- 音频提取不得删除静音或拼接不连续音频。`audio_offset_ms` 表示上传音频 0 对应源视频时间；如源音轨开始延后，按实际 PTS/填充策略记录；ASR 时间加该偏移得到源视频时间。音频压缩不得改变时间速率，检测编码 priming、时长误差。P0 只支持连续音频映射；不能保证映射时明确阻止分析或输出警告。
- `source_id` 是稳定来源标识（本地文件或 replay ID + 版本）；`source_fingerprint` 用于验证视频身份，`audio_sha256` 为实际上传文件哈希；若同名/同长不能证明同素材。源视频替换后不得沿用不匹配的分析结果/高光。
- 模板只保存背景、各归一化图层区域和样式/适配策略，不绑定视频 URI、ASR 转录、LRC、任务 ID、剪辑区间。用户对高光区间的修订保存在项目中，AI 原始结果单独保留。导出快照固定素材、区间、样式、LRC 版本及偏移、原声设置；不包含 ASR 字幕渲染参数。

## 2. API 建议路径与状态

所有端点建议挂在 `/api/mobile/v1`，具体路径按现有服务决定。App 仅传音频登记信息及可选 LRC 文本/结构化数据，不传视频或服务器应抓取的任意 URL。

| 方法及路径 | 语义 |
|---|---|
| GET /capabilities | 协议、音频 MIME/容器/时长/大小限制、支持功能；不暴露密钥 |
| POST /uploads/audio | 上传授权，声明大小、格式、哈希；返回 upload_id、对象键、短期 PUT 签名或范围受限 STS、必要请求头及到期时间 |
| POST /uploads/audio/{id}/complete | 后端 HEAD 核验对象归属、实际长度/格式元数据、支持的校验和；登记可用对象。客户端 SHA256 不等于服务端独立验证，不能把 multipart ETag 当 SHA256 |
| POST /analysis-jobs | 绑定已验证 upload_id，传 source、时间、可选弹幕；幂等提交，202 返回 job_id |
| GET /analysis-jobs/{id} | 阶段状态、错误/可重试、已完成模块、更新版本；进度未知返回 null |
| GET /analysis-jobs/{id}/result | 分析结果（总结、高光及可选证据摘录）；长结果使用分页或版本化数据包，支持部分完成；全量 ASR 转录不是移动端必需字段 |
| POST /analysis-jobs/{id}/retry | 仅重试失败阶段，不自动重做成功 ASR；需重新上传时明确提示 |
| POST /analysis-jobs/{id}/cancel | 停止后续阶段；远程 ASR 不支持取消时告知可能仍计费，迟到结果不得覆盖取消状态 |
| GET/POST /replays/resolve（如需） | 只解析合法口袋48回放元数据与 LRC/授权媒体地址，不转发媒体二进制；实际接口按源码复用 |

状态建议：`queued → transcribing → normalizing → summarizing → highlighting → completed`，另有 `partial_failed`、`failed`、`cancelling`、`cancelled`；上传/本地下载/提取状态仅在手机本地，服务端不虚报这些阶段。已完成的总结可以独立查看；ASR 完成状态可见，原始转录由服务端保留，不要求手机展示全文。错误结构含 `code`、安全的 `message`、`retryable`、`request_id`，不返回堆栈和签名 URL。

`Idempotency-Key` 由客户端为一次逻辑操作生成并持久化，服务端按用户及操作唯一约束，相同 key + 不同请求内容返回冲突；同请求返回原任务 ID。服务器只接受自己签发的对象登记，不接受任意公网 URL 触发抓取。认证兼容既有体系，所有任务/上传/结果校验归属，避免 IDOR。

## 3. 请求示例（虚构测试数据）

```json
{
  "schema_version": 1,
  "upload_id": "up_demo",
  "source": {"source_id": "local_demo", "source_fingerprint": "demo-fingerprint", "duration_ms": 3600000},
  "audio": {"audio_sha256": "<actual sha256>", "duration_ms": 3600000, "audio_offset_ms": 0, "format": "m4a"},
  "danmaku": {"mode": "inline", "offset_ms": 0, "items": [{"id":"d1", "time_ms":1330000,"nickname":"示例用户","text":"好听"}]},
  "options": {"language":"zh", "highlights":true}
}
```

音频 `format` 仅为例；实际模型可接受格式、大小、时长须由 11.1/11.2/11.3 验证。LRC 可为 `none`、`inline` 或经鉴权的 `replay_id` 引用；长 LRC 分批登记，限制 JSON 大小、字段长度和数量。用户须能选择是否将弹幕送入 AI。服务端保留 LRC 原时间及偏移；用于高光分析时转换至视频时轴，返回的高光时间已是视频时间。

## 4. 返回示例（虚构测试数据）

```json
{
  "schema_version": 1,
  "job_id": "job_demo",
  "result_version": 1,
  "source_id": "local_demo",
  "source_fingerprint": "demo-fingerprint",
  "duration_ms": 3600000,
  "time_base": "source_video_ms",
  "summary": {"overview":"直播包含聊天与歌曲环节。", "chapters":[{"start_ms":1295000,"end_ms":1465000,"title":"演唱环节","description":"示例章节"}]},
  "highlights": [{"id":"h1","start_ms":1295000,"end_ms":1465000,"category":"singing","title":"演唱片段（待审核）","score":86,"reason":"语音提到演唱，弹幕出现好听","evidence_segment_ids":["s1","s2"],"evidence_danmaku_ids":["d1"],"evidence_excerpt":"那我先唱一首。","needs_review":true}],
  "modules": {"transcript":"completed","summary":"completed","highlights":"completed"},
  "provenance":{"asr_model":"example","llm_model":"example","prompt_version":"v1"},
  "warnings": []
}
```

`evidence_segment_ids` 引用后端保存的真实转录段，手机无需加载全部转录来解析 ID；可选 `evidence_excerpt` 供人工审核，明确标为 AI 转录可能有误。`modules.transcript` 表示服务端 ASR 处理状态，并不要求结果包含全文。既有接口如返回 `transcript_segments` 可保留为可选兼容字段。

`score` 为排序启发式值，不是概率或真实准确率。无高光返回空数组与真实原因，不伪造候选。无法判断演唱或无声表情时标记不确定；不捏造证据。结果版本持久化，用户选择/修订是本地独立数据，不写回原始 AI 候选。

## 5. 缓存与重试边界

- ASR 缓存键：用户/权限域 + 实际音频 hash + ASR 模型/参数/规范化版本；音频偏移、源映射另存并校验，ASR 原始时间可安全复用再映射。总结键增加转录版本、模型和 prompt；高光键再增加弹幕内容 hash/偏移、偏好、算法版本。
- 更换模板、颜色、选择区间、调整本地高光或弹幕或重新导出不得触发上传或 ASR。重新分析需用户主动操作，明确是重跑总结/高光还是 ASR，显示可能成本。原始结果和本地修订分开保存，更新 AI 结果不静默覆盖用户编辑。
- OSS 临时上传地址到期只刷新授权或重试传输；ASR 尚需读取时不能清理对象；远端成功且转录已可靠入库后可清理音频，LLM 重试直接用转录。已删音频且 ASR 必须重跑时提示重新上传。签名有效期与生命周期以实际队列与 ASR SLA 为准。
