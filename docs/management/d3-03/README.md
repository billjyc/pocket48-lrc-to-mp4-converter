# D3 第三批：统一任务中心跨页面业务联动（#149 / #150 / #151）

- 仓库：`billjyc/pocket48-lrc-to-mp4-converter`
- 开发基线：`origin/main` `066641c`（已包含 PR #144、#154、#155、#156）
- 开发分支：`feature/d3-03-cross-page-integration`
- 工作树：`/Users/xli62/AndroidStudioProjects/Lrctoccvideo-d3-03`
- 范围：仅实施 #149、#150、#151；未修改 Python 后端、未调用真实付费 ASR/LLM、未修改签名/applicationId/发布配置、未删除用户数据。
- 交付门禁：JVM 1100 项 0 失败；Debug / AndroidTest 构建通过；Debug / Release Lint 0 errors，且告警数与基线一致（157 / 155）；真机定向回归 114 项通过；PR #157 审核修复后受影响真机回归 81 项通过；最终 HLS 来源身份修复真机回归 51 项通过。
- 继续验证：真机真实导出/片段导出 7 项、回放续传与共享下载 2 项、AI 片段强杀恢复（phase1 崩溃预期 + phase2 1 项）通过；14 个真实导出 MP4 经 ffprobe/ffmpeg 全量解码 OK、PTS 单调、0 黑段。
- PR #157 独立审核定向修复（基于 `4c0523a`）：P1-01 同账号任务异步隔离、P1-02 任务请求/素材上下文隔离、P2-03 回放续传完整性校验、P2-04 核验确认绑定任务身份，详见 `implementation-design.md`、`issue-150-implementation.md`、`issue-151-implementation.md` 与 `test-results.md`。

## 交付物索引

| 文档 | 内容 |
| --- | --- |
| [implementation-design.md](implementation-design.md) | 架构复用、动作重校验、状态与返回来源设计 |
| [issue-149-implementation.md](issue-149-implementation.md) | 首页动态、作品库适配、成片来源区分与验收结果 |
| [issue-150-implementation.md](issue-150-implementation.md) | 回放下载续传/重下、取消竞态、导出恢复与验收结果 |
| [issue-151-implementation.md](issue-151-implementation.md) | AI 恢复判定统一、原请求核验确认、已知 jobId 只读打开与验收结果 |
| [cross-page-navigation.md](cross-page-navigation.md) | 跨页面导航与返回关系图 |
| [ai-idempotency-verification.md](ai-idempotency-verification.md) | AI 幂等与零重复创建验证矩阵 |
| [test-results.md](test-results.md) | JVM、构建、Lint、Compose/设备测试统计 |
| [device-acceptance.md](device-acceptance.md) | 真机型号、验证路径与限制 |
| [self-review.md](self-review.md) | 独立自审清单、发现与整改 |
| [remaining-issues.md](remaining-issues.md) | 已知限制、NOT TESTED 与后续建议 |
| [evidence/](evidence/) | 脱敏截图、测试日志与验证记录 |

## 主要实现摘要

1. **跨页面动作基础**：新增 `TaskDetailAction`、`TaskActionRequest` 与 `TaskActionRules`；任务详情动作在宿主执行前按当前权威行重新校验版本/动作，未知发布结果禁止直接重试；任务中心仍不直接调用业务协调器。
2. **首页与作品库**：首页复用任务中心聚合与排序展示最多两条任务动态（无任务隐藏），点击进入详情、可查看全部；作品页撤下“生成中”，筛选改为全部/已完成/文件失效，保留常驻任务中心入口、空库入口、列表锚点与搜索筛选恢复。
3. **成片页来源区分**：`ExportResultScreen` 新增 `ResultOrigin`（新导出/作品库/任务详情）；任务来源不自动播放、不显示“已保存”、返回任务详情、文件失效时不触发重做，并用 `checkTaskVideo` 区分缺失/权限/未知。
4. **回放与恢复**：新增 `ReplayResumeRules` / `ReplayResumeEvidence` 与纯文件级 `ReplaySegmentInspector`；仅状态、journal、来源身份、分片完整性全部通过才显示“继续下载”，否则给出“重新下载”并显式确认；取消请求按任务 ID 去重；`VideoAssetPanel` 匹配当前回放时提供“任务详情”。
5. **AI 任务联动**：新增 `AiRecoveryRules` 统一面板、独立页面与任务中心判定；`Interrupted/Failed` 增加 `needsVerification` 区分创建结果未知；用户必须确认“核验原请求”（复用原幂等键与冻结参数）后才调用 `resume`；新增 `OpenTaskFromCenter` 只读打开已知 jobId/上传记录/片段队列，不触发提交或新分析。
6. **测试**：新增 21 项 JVM 单元测试与 13 项真机 Compose/设备/证据测试（含 `ReplayResumeDeviceTest`）；旧测试仅按新需求更新作品页运行中展示断言与创建结果未知确认流程，未删除或跳过有效测试。
7. **继续验证**：真实导出与 AI 片段媒体验证、回放续传判定、强杀恢复均归档在 `evidence/media-verification/` 与 `evidence/test-logs/`。
8. **PR #157 审核修复**：
   - P1-01：`ActionContext` 增加任务导航代次，打开新任务取消旧页面读取/同步/确认，A→B、A→B→A 与退出页面迟到响应全部丢弃。
   - P1-02：打开任务前清空旧请求/素材/项目/确认/临时 UI；从权威记录恢复上下文；禁止跨任务 `lastRequest` 兜底；已取消任务缺少权威请求拒绝重提；上传完成未创建分析任务强制费用确认。
   - P2-03：分片校验合法文件名/索引、逐 TS 包同步字节、长度+SHA-256 权威清单；缺少证据或校验后变化保守要求重新解析；实际续传前 ViewModel 与协调器双重校验。
   - P2-04：确认令牌绑定 epoch/accountScope/taskId/导航代次/恢复类型；切换任务、切号、退出页面后失效；双击确认仅执行一次。
   - **最终审核 P1（HLS 分片来源身份）**：证明增加完整 URL 指纹（含查询参数摘要，不落原始 URL）与 HLS media sequence；只有索引、来源身份、media sequence、长度、SHA-256、TS 结构全部一致才复用；缺来源身份的历史 manifest 不信任；单分片身份变化仅重下该片，保留其他验证通过分片；下载残片文件名也绑定来源身份；协调器串行合并并发证明。
