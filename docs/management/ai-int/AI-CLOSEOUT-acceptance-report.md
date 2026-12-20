# AI-CLOSEOUT 集中收尾与发布前统一验收报告

日期：2026-12-20（CST）
结论：**PASS WITH NOTES**（非付费发布范围具备进入正式发布验收条件；真实付费 AI 高光正例闭环仍未验证）

> 数据来源声明：
> - **真实正式 Backend 分析结果**：G3/G4 唯一真实任务 `job_cfe18c57ebc2eb97288d5610aeecab2e`（completed，结果版本 2），真实返回 **0 条高光候选**（`warnings` 含 `no_candidates`、`below_threshold`），本轮未新增任何真实分析任务或模型调用。
> - **本地测试夹具结果**：AI-03 高光审核/编辑/批量导出真机闭环使用的 3 条高光候选为**本地构造夹具**，绑定真实 `drift_30s.mp4` 素材身份与真实弹幕时间；**不是真实云端 AI 推荐结果**，未冒充真实服务输出、未产生费用。
> - **真实设备本地剪辑与导出结果**：在 HUAWEI NOH-AN00 真机上由生产 ViewModel、`VideoAssets`、`AiClipExports`、`ExportService`、Media3 合成编码、产物验证与 MediaStore 发布真实生成，非 Mock 产物。

## 1. 前后端代码基线

| 项 | 值 |
|---|---|
| Android 基线 | `main` @ `7292bb92c5e5a01a5ce4fa0a70ef42214775fe93`（已 `git fetch origin` 同步，与 `origin/main` 一致） |
| Android 本轮分支 | `codex/ai-closeout`，代码提交 `1a4c5053619688a3a2fa406cfe1c762c172615f1`（未修改 `applicationId`、签名、正式渲染引擎、FPS/Registry 门禁） |
| Backend 基线 | `main` @ `384239586d8d16b1a26d5c1121b85fb704fdb715`（与正式 release `3842395` 一致；已同步 `origin/main`） |
| Backend 本轮分支 | `codex/ai-closeout-audio-lifecycle`，提交 `0ebef42ca47462936779957bbe14abf162358b65`（PR [#7](https://github.com/billjyc/pocket48-summarizer/pull/7)；仅清理逻辑与回归测试；未触碰正式数据库、OSS、`.env` 或部署） |
| 设备 | HUAWEI NOH-AN00 / Android 12 / API 31（HarmonyOS 4.2.0.196）；当前环境未连接 iQOO Neo 10，跨设备矩阵未执行 |
| 设备验证构建 | Debug `app-debug.apk` SHA-256 `0bb0d42679f920ad60ff7ed97dcad978da30288a71ea3068795b00414674fe3b`；AndroidTest APK SHA-256 `909caf4d40fd354bc46db8bd14322f9d882657e1ae05b9b4b97e7ff87a3c0bc4`（与真机测试同源码提交 `1a4c505`） |
| 费用与安全边界 | 0 次真实 ASR/LLM 调用、0 新增费用；未开启正式 Backend 付费功能、未重置单任务授权门禁、未修改正式预算账本、未删除正式 OSS 音频、未修改正式数据库与服务器配置 |

## 2. 工作包 A：Issue #120 修复结果

**已修复（Android，待审核合并）**：设置页「服务能力」摘要改为由 `AiCapabilityGate` 实际能力逐项生成，上传、分析、高光、重新推荐分别展示；`highlight_reanalysis` 未开放时必须显示「重新推荐未开放」。

- 实现：`aiServiceCapabilitySummary(gate)` 依据 `canUpload`、`canAnalyze`、`canRequestHighlights`、`canReanalyzeHighlights` 生成摘要；`highlight_reanalysis` 关闭时显示 `服务能力：上传、分析、高光可用（重新推荐未开放）`，全部开放时保持 `服务能力：上传、分析、高光与重新推荐可用`。
- 门禁一致性：`canReanalyzeHighlights` / `canChooseReviewBudget` 收紧为同时要求 `canRequestHighlights`（与 Backend capabilities 生成规则一致：高光未开放时不会下发重新推荐能力），设置页、结果页入口与 `DefaultAiRepository`/`FakeAiRepository` 实际操作门禁共用同一 `AiCapabilityGate` 标志。
- 测试：JVM `AiServiceSettingsSummaryTest`（4 项，覆盖全部能力、重新推荐关闭、单能力/组合、异常组合）与 `AiCapabilityGateTest`（补高光关闭但 feature 存在时重新推荐/审核预算均不可用）；真机 Compose `AiServiceSettingsScreenTest` 2/2 PASS（关闭/开放重新推荐两种文案）。
- 未改变 Backend API 协议。

## 3. 工作包 B：AI-03 高光剪辑非付费完整闭环

测试数据：真实 `drift_30s.mp4`（640×360、30.033s、H.264+AAC）+ 3 条本地夹具高光候选（`开场互动 3–7s`、`红闪时刻 10–15s`、`结尾回顾 20–24s`，含推荐理由/评分/分类/证据）+ 3 条真实时间弹幕（`offsetMs=+500ms`，含起点前上下文弹幕）。脚本化网络边界只返回固定夹具结果，不访问真实服务。

### 3.1 验收矩阵（1–15）

| # | 验证项 | 结论 | 真机/自动化证据 |
|---|---|---|---|
| 1 | AI 高光结果展示 | PASS | `Ai03CloseoutDeviceTest`：生产 ViewModel 冷启动恢复夹具结果并展示 3 条候选（标题/评分/分类/理由/区间与夹具一致）；`AiWorkspaceScreenTest` 26/26 Compose 用例通过。**夹具结果，非真实云端推荐** |
| 2 | 高光推荐理由和时间区间展示 | PASS | 夹具 3 条理由与 `3000–7000 / 10000–15000 / 20000–24000ms` 在结果页状态与审核页输入一致（`closeout-metadata.txt`）；Compose 结果页/审核页展示用例通过 |
| 3 | 高光审核与采用状态 | PASS | h1/h2 保存为 `Adopted`，h3 忽略为 `Rejected`；冷启动后状态保持；Compose 审核标签/采用/拒绝用例通过 |
| 4 | 高光预览 | PASS | ViewModel `PreviewHighlight("h1")` → 预览页 `prepared=true`、目标 `3000–7000ms`、`sourceMissing=false`；`Ai02PreviewDeviceTest` 真实 ExoPlayer + `AiPreviewScreen` 用例（含比例/旋转/定位）全部通过，证据见 `evidence/AI-CLOSEOUT/device/ai02-preview/` |
| 5 | 开始及结束时间微调 | PASS | h1 `[3.500,7.500)s`、h2 `[9.800,13.600)s` 保存并实际导出为 4.000s / 3.800s 成片；审核页非法输入不保存 |
| 6 | 多个高光片段选择 | PASS | 仅已采用片段可勾选；h1+h2 可多选，h3（已拒绝）不可勾选；冷启动后重新多选并进入批量确认 |
| 7 | 高光时间范围合法性 | PASS | 逆序 `8.0→7.0` 与越界 `9.0→30.5`（原片 30.033s）均被拒绝并保持审核页，提示「片段需满足 0 ≤ 开始 < 结束 ≤ 原片时长」；`AiHighlightReviewRulesTest` 边界回归通过 |
| 8 | 原始视频时间轴映射 | PASS | 非零起点片段首帧为蓝底（非源 0s 红闪）；源 10.0s 红闪在编辑后 h2 `[9.800,13.600)` 中映射到输出 `233ms` 帧（阈值判定通过并保存 `clip-2-pulse-233ms.png`）；批量 Scene A 9/18/27s 红闪分别映射到 1.033/2.033/2.533s |
| 9 | D2 模板时间保护 | PASS | `CustomTemplateEditorScreenTest` 真机通过；JVM D2 用例（默认保留项目区间/偏移、取消零提交、勾选覆盖、重复应用不累计、应用后导出）通过；AI 片段使用独立快照与独立 `ExportRange`，不修改项目草稿/模板原件 |
| 10 | 弹幕时间轴及模板联动 | PASS | `+500ms` 偏移仅在 `style.timeline` 应用一次：h1 弹幕原始 4.0s+0.5s 在 `[3.5,7.5)` 输出 1.0s 出现（文本像素 1016→2350）；h2 原始 11.5s+0.5s 在 `[9.8,13.6)` 输出 2.2s 出现（2335→3666）；批量 Scene A 三段同样通过；片段快照画布 960×540、offset=500、duration=30000 |
| 11 | 草稿保存与恢复 | PASS | 新建仓库/ViewModel 冷启动恢复结果、h1/h2 已采用与编辑区间、h3 已拒绝、弹幕快照；审核记录按「服务地址+账号+任务」持久化；`AiClipRecoveryDeviceTest` 真实进程强杀恢复导出队列（见 #13） |
| 12 | 多片段批量导出 | PASS | `Ai03CloseoutDeviceTest` 通过生产 ViewModel 2 片段真实串行导出成功（文件名/URI 唯一、各 1 条相册记录）；`AiClipBatchExportDeviceTest` 3 片段串行 `maxConcurrentRunning=1`、同名 `_2` 唯一化、部分失败/重试通过 |
| 13 | 导出进度、取消及失败恢复 | PASS WITH NOTES | 批量 Scene B 中间片段失败不阻断其余片段，仅重试失败片段、已成功片段不重导；Scene C 取消当前+剩余均 `Cancelled` 且无相册产物；真实强杀 phase1→phase2 恢复 `[Succeeded, Failed(retryable), Pending]` 并仅重试未完成片段。既有 Issue #111 提交前取消窗口竞态仍 OPEN（P2，本轮未改生产代码） |
| 14 | 导出文件音画同步 | PASS | 两个闭环产物经设备 MetadataRetriever 与宿主机 ffprobe/ffmpeg 复核：H.264 High 960×540 30fps + AAC LC 44100Hz 2ch；容器/视频 4.000s、3.800s，完整解码 `decode=PASS`；音视频首帧差 6ms/22ms、末帧差 10ms/17ms（均远小于 150/200ms 阈值） |
| 15 | 相册播放及剪映导入 | PASS | 成片推送到设备 MediaStore（`_id=118478`，duration=4000ms），华为相册详情页识别可播放；点击播放调用 `com.huawei.himovie.local/FullscreenTranslucentActivity` 并抓取播放中截图；系统 `ACTION_SEND` 分享面板第 2 页选择「剪映」后进入 `com.lemon.lv/EditActivity`，时间线显示 `00:04`。证据见 `evidence/AI-CLOSEOUT/device/manual/`；验证后已删除临时相册文件 |

### 3.2 真机测试证据索引（均有实际执行）

- 闭环主证据：`evidence/AI-CLOSEOUT/device/ai03-closeout/`（`closeout-metadata.txt`、`clip-1.mp4`、`clip-2.mp4`、首帧/红闪/弹幕前后 PNG、`host-validation.txt`、`test-log.txt`）
- 批量/重试/取消/强杀证据：`evidence/AI-CLOSEOUT/device/ai03-batch/ai03-batch-evidence/`（Scene A 三片段、Scene B 部分失败重试、Scene C 取消与进程强杀恢复）
- 预览证据：`evidence/AI-CLOSEOUT/device/ai02-preview/preview/`（真实 ExoPlayer 预览截图与定位/旋转/比例文本）
- 相册播放与剪映导入：`evidence/AI-CLOSEOUT/device/manual/`（相册详情 UI、播放中截图、分享面板第 2 页含「剪映」、剪映编辑页 UI 与截图）
- 真机日志：`evidence/AI-CLOSEOUT/logs/`

## 4. 工作包 C：时间轴正确性结论

**结论：未发现会造成真实 AI 高光/章节剪辑区间偏移的缺陷；根因为容器 media duration 与 edit-list presentation duration 差异，记录观察并保留后续风险项。**

1. **时长来源与容器时间戳**（对 G3/G4 样本 `muke_real_4min.mp4`，86,473,953 bytes，SHA-256 `4e341f2a...`）：
   - ffprobe：format/video 240.004s，audio 240.001995s；
   - 解析 MP4 box：`mvhd`/`tkhd`/`elst` 展示时长 240004ms（视频 `elst` media_time=143730/90000≈1.597s，音频 70624/44100≈1.601s）；`mdhd` 媒体时长视频 21744090/90000=**241.601s**、音频 10654720/44100=**241.603628s**；流复制产生的负 PTS 经 edit list 裁剪。
   - 真机 API 实测（`evidence/AI-CLOSEOUT/timeline-probe.txt`）：`MediaMetadataRetriever`/MediaStore 返回 `duration=241604ms`；`MediaExtractor` 轨道 `KEY_DURATION` 返回 241601000/241603628us（即 mdhd 媒体时长）；但 `MediaExtractor` 按 edit list 归一后的真实 sample 时间轴为视频首 3ms、末 239.954s（50ms 帧长 → 240.004s），音频首 0.725ms、末 239.978934s（+23.220ms → 240.002s）。因此 `source_duration_ms=241604ms` 比可播放时间轴多约 1.6s。
2. **音频偏移与高光映射**：App 提取音频按首个有效 sample 归一，记录 `audio_offset_ms=1`、音频时长 240001ms（覆盖原片 1–240002ms）。Backend `normalize` 用 `start=asr+offset`、`end=min(source_duration, min(asr_end, audio_duration)+offset)`；样本 `source_duration=241604`、`audio_duration=240001`、`offset=1`，故归一后的 ASR 片段被限制在 `≤240002ms`，与真实可播放末端 240004ms 对齐（误差约 1–3ms，**不存在 1.6s 偏移**）。高光区间由归一化 segment 边界/证据融合得到，章节由章节证据引用 segment 边界汇总，均落在真实区间内（G3 实际 4 个章节最大 end 239,321ms）。
3. **关键帧边界**：样本首个 sync sample 位于 353ms；生产导出 `prerollStartUs` 对非零起点前移 ≥500ms 找前一同步帧，真机非零起点片段（3.5s/9.8s 与批量 9/18/27s）首帧与红闪映射均准确，未发现关键帧边界导致的取帧/区间偏差。
4. **残留观察（未改生产媒体管线）**：`result.durationMs`/UI 原片时长上限仍为 241604ms，`AiHighlightReviewRules.isValidRange` 允许用户**手动把高光终点或手动导出终点拖到 240004–241604ms 的 1.6s 尾部**；该风险只影响用户手工超出真实可播放末端的编辑，不属于真实 AI 结果映射偏移。为避免「简单修改时长字段掩盖问题」及无关媒体管线重构，本轮不修改全局时长读取/媒体引擎；建议后续如产品要求严格可播放上限，单独评估基于 edit list/`mvhd` 的展示时长解析。
5. **章节时间重叠**：Backend `Interval` 协议只约束 `0 ≤ start < end`，未约束章节互不重叠；总结章节来自 topic 证据引用，可重叠（G3 章节 1/2 重叠约 70s）。App 对章节逐条绝对毫秒展示/预览，无依赖不重叠的导出逻辑，未观察到功能异常或崩溃；按协议允许记录观察，不修改总结算法。

## 5. 工作包 D：Backend 音频生命周期核查

核查方式：源码审查 + 隔离 pytest（基于临时 SQLite、Mock OSS Store/Adapter，不接触正式数据库、OSS 与 `.env`）。

### 5.1 当前保留期限与删除机制

| 状态/路径 | `cleanup_after_ms` 触发 | 实际保留与清理 |
|---|---|---|
| `issued`（已授权未完成） | 申请时 `now+2h`（`reserve_until`），另需 `grant_until+5min` 已过 | 约 2 小时后由 cleanup 删除 OSS 对象 |
| `verified`（已核验未绑定） | 核验通过时 `now+1 DAY`（`bind_until_ms`） | 1 天内必须创建任务；过期后删除 |
| `bound`（已绑定分析） | 创建任务时置 `NULL` | 分析运行期间保留；`normalizing` 完成（成功或可重试失败，**本轮修复**）立即置 `now` 调度清理；后续 `summarizing/highlighting/partial_failed` 不再依赖 OSS 音频 |
| `transcribing` 失败 | 非未知结果失败：`now`（可重试失败为 `now+1 DAY`）；未知/超时/取结果失败保持 `NULL` 并由 `due()` 的 `unknown/submitting/submitted` 条件阻塞 | 可重试失败 1 天内重试会清空 `cleanup_after` 复用音频，超过 1 天重试返回 `reupload_required`；未知结果必须核销后才调度清理（`analysis.reconcile` 或人工核销） |
| 任务取消 | 队列中取消 / 运行中取消完成 → `cancel_job` 置 `now`；运行中已提交未知则先按 unknown 阻塞直到核销 | 取消后对象由 cleanup 删除；不发布结果 |
| 清理执行 | Worker 启动立即执行 cleanup，此后每 600s；`due()` 单批 20 条；`deleting` 锁定 10min | 删除失败按 `60s·2^attempts`（上限 1h）退避；首次成功删除后 +1 天复查一次迟到 PUT，复查成功后停止调度（**本轮修复**） |
| DB 保留 | `deleted` 上传记录在无任务引用且创建 ≥90 天时删除；终态任务 30 天后删 artifacts/segments/danmaku/高光块（保留结果快照），90 天后删任务（级联结果） | `retain_until_ms` 字段存在且 `due()` 检查，但当前代码无任何写入路径，实际不产生额外保留；属观察项 |
| 用户删除 | `DELETE /uploads/audio/{id}` 仅允许 `issued/verified`；`bound` 返回 409 `upload_bound` 提示在任务中取消；已有任务引用时返回 409 | 分析完成后音频由 Worker 自动清理；绑定音频需通过取消任务释放 |

### 5.2 实际缺陷与最小修复（Backend 分支）

1. **已删除上传反复执行 OSS DELETE（Issue #121）**：`due()` 不排除 `state='deleted'`，首次删除后的 +1 天复查成功仍写入未来 `cleanup_after_ms`，导致已删除记录在 90 天窗口内被反复选中删除。修复：`due()` 携带原 `state`；`deleted()` 判定复查行，复查成功后 `cleanup_after_ms=NULL` 停止调度；复查失败保留退避重试。回归：`test_deleted_upload_rechecks_once_then_stops_cleanup_churn`。
2. **normalizing 可重试失败导致绑定音频无期限残留（Issue #122）**：原条件仅 `normalizing` 成功/非重试失败才写 `cleanup_after_ms`；阶段超时等 `StageFailure(True)` 会留下 `NULL` 永久残留。修复：`normalizing` 结束（成功或失败）统一置 `cleanup_after_ms=now`；normalizing 重试只依赖已落库 ASR 产物，无需重新上传。回归：`test_retryable_normalizing_failure_still_schedules_upload_cleanup`。
3. **Worker 重启清理恢复**：cleanup 调度完全由 DB 驱动，Worker 启动即执行；单实例文件锁防止并发 Worker；现有 `test_upload_only_worker_cleans_expired_objects_without_model_credentials`、`test_mobile_worker_process_ready_signals_restart_and_lock`、`test_unknown_transcribing_stage_blocks_upload_cleanup`、`test_discard_wins_against_late_head` 等通过。
4. **OSS 与数据库一致性**：删除对象成功后才写 `deleted`；删除失败/进程崩溃留在 `deleting` 由后续 cleanup 幂等重试；首次成功删除 +1 天复查处理迟到 PUT；本轮未发现错误提前删除（unknown 冻结与 grant 缓冲均生效）。

## 6. 工作包 E：证据安全检查结果

检查范围：`docs/management/ai-int/evidence/**`（499 文件）、`docs/management/ai-03/evidence/**` 及本轮 `evidence/AI-CLOSEOUT/**` 的文本/XML/JSON/日志/diff（328 个文本文件）与新增截图。

- **未发现**：真实密码、Bearer Token、API Key、AccessKey、OSS 签名 URL/预签名参数（`Signature=`/`OSSAccessKeyId=`）、Cookie、私钥或真实 `.env` 内容。
- **发现（按最小必要披露记录，未改写 Git 历史）**：
  1. 测试占位值：`test-dashscope`、`test-llm`、`Bearer invalid-token`、`?signature=sensitive`（G4B/G4CR diff、G4C 探针脚本中的测试 stub，非真实凭据）。
  2. 真实账号标识：`muke` 出现在 `evidence/g3-g4-real-20261220/05-ai-settings.xml`（对应截图）及部分 G3/G4 报告正文；属非密钥账号标识，建议公开发布前决定是否脱敏。
  3. 生产域名与任务/上传标识：`api.snh48stats.top`（`G2-production-20261220/matrix-results.json`、`G3/G4 05-ai-settings.xml`）及 `job_*`/`up_*` ID 在 G3/G4 与历史对账/G4 证据中保留，用于验收追溯；任务均已完成/清理，但属于可减少披露的标识。
  4. 本地路径与提交元数据：历史日志/脚本/diff 含 `/tmp/p48-*` 路径；未发现 `/Users/<user>` 路径；原始设备序列号在文本中已 `REDACTED`；diff 证据含 Git 提交作者邮箱 `jiayicong@vip.qq.com`（提交元数据，非密钥）。
  5. 本轮 `AI-CLOSEOUT` 新证据扫描：0 密钥/Token/签名 URL/设备序列号/用户目录；仅含设备型号 `NOH-AN00`/SDK、App 内路径 `/storage/emulated/0/Android/data/com.pockt48.lrc_to_cc_video.debug/files/muke_real_4min.mp4` 与测试账号 `alice`/本地夹具标签；手动截图/UI 树仅含成片与剪映编辑页，无登录账号/令牌。
- 处理：未擅自重写 Git 历史；建议项目负责人评估是否对历史证据中的真实账号名/生产域名/本地路径/邮箱做后续脱敏提交（本轮仅记录报告）。

## 7. 测试与 CI 状态

### 7.1 自动化与构建（实际执行）

| 项 | 命令/范围 | 结果 |
|---|---|---|
| Backend 定向清理测试 | `.venv/bin/python -m pytest -q tests/test_mobile.py -k "...cleanup..."` | **7 passed** |
| Backend mobile 测试 | `.venv/bin/python -m pytest -q tests/test_mobile.py` | **70 passed** |
| Backend 全量测试 | `.venv/bin/python -m pytest -q` | **771 passed, 2 warnings（456.51s）** |
| Android JVM 全量 | `./gradlew :app:testDebugUnitTest` | **843 passed / 0 failed / 0 errors / 0 skipped（118 个测试类）** |
| Android Lint 与构建 | JDK 17 + `JAVA_TOOL_OPTIONS=-XX:-TieredCompilation` `./gradlew :app:lintDebug --no-configuration-cache` | **BUILD SUCCESSFUL（4m42s）；Lint 0 error / 124 warning / 1 hint**；本轮新增文件无 Lint issue |
| 真机 AI-CLOSEOUT 闭环 | `Ai03CloseoutDeviceTest`（NOH-AN00） | **OK (1 test), 10.73s** |
| 真机设置摘要 + Compose | `AiServiceSettingsScreenTest` + `AiWorkspaceScreenTest`（NOH-AN00） | **OK (28 tests), 37.512s** |
| 真机 D2 模板 + AI 预览 | `CustomTemplateEditorScreenTest` + `Ai02PreviewDeviceTest`（NOH-AN00） | **OK (14 tests), 26.863s** |
| 真机批量导出 | `AiClipBatchExportDeviceTest`（4 场景，NOH-AN00） | **OK (4 tests), 28.449s** |
| 真机强杀恢复 | `AiClipRecoveryDeviceTest` phase1 / phase2（NOH-AN00） | phase1 预期 `Process crashed.`；phase2 **OK (1 test), 6.375s** |
| 宿主机产物复核 | ffprobe + `ffmpeg -xerror -i ... -f null -` | 两份闭环产物 H.264 High 960×540 30fps + AAC LC 44.1k 2ch；长度 4.000s/3.800s；`decode=PASS` |
| GitHub CI（Android） | PR #123，`Android CI` / `Unit tests, Lint and Debug APK` | **SUCCESS（4m57s，run 50627765537）** |
| GitHub CI（Backend） | PR #7，`CI` / `Test and validate` | **SUCCESS（run 50626996889）** |

### 7.2 真机证据摘要

- 设备：HUAWEI NOH-AN00 / Android 12 / API 31（无 iQOO Neo 10）。
- AI-03 闭环日志：`OK (1 test), Time: 10.73`；导出 queue 2/2 Succeeded，文件名 `ai03-closeout-cb28e2_开场互动_00h00m03s-00h00m07s.mp4` / `ai03-closeout-cb28e2_红闪时刻_00h00m09s-00h00m13s.mp4`，SHA-256 分别为 `92ceed55…0133` / `76bf2084…f78a`。
- 批量 Scene A/B/C、强杀 phase2 均 PASS；手动相册播放与剪映导入 PASS（UI 树与截图见 §3.2）。

## 8. 新增或已解决的 GitHub Issues

| Issue | 仓库 | 状态 | 说明 |
|---|---|---|---|
| #120 | Android | **已修复（待 PR 审核关闭）** | 设置页服务能力摘要误报重新推荐可用；本轮修复并补 JVM/真机 Compose 测试 |
| #121 | 项目 Issue 跟踪（Backend 仓库已禁用 Issues，修复在 Backend 分支） | 已登记，已修复（待审核） | cleanup 对已删除上传记录持续重复 OSS DELETE；修复+回归测试 |
| #122 | 项目 Issue 跟踪（Backend 仓库已禁用 Issues，修复在 Backend 分支） | 已登记，已修复（待审核） | normalizing 可重试失败绑定音频无期限残留；修复+回归测试 |
| #111 | Android | OPEN（既有，P2） | AI 片段提交窗口内取消的短竞态；本轮未修改生产代码，Scene C 正常路径通过 |

## 9. 剩余真实付费验收缺口与未验证事项

1. **真实云端 AI 高光正例闭环未验证**：唯一真实任务返回 0 条高光，且正式 Backend 分析/高光/重新推荐功能已关闭、单任务授权已 `consumed`，本轮禁止付费调用，因此真实云端「多高光候选→审核→批量导出」未取得；需项目负责人另行授权新的付费/隔离正例样本验收（不得将本轮夹具冒充云端结果）。
2. **iQOO Neo 10 与多设备矩阵未执行**：当前仅 NOH-AN00 可用；iQOO 真机兼容性仍待补。
3. **正式 OSS/数据库只读核对未执行**：无正式服务器/OSS 只读凭据且禁止直接删除/修改，G3/G4 音频 bound 状态的物理对象清理未直接核对（按代码与隔离测试结论：normalizing 后应已被 Worker 清理；异常 unknown 需核销）。
4. **时间轴残留风险**：edit-list MP4 的 UI 原片时长上限比真实可播放末端多约 1.6s，手动编辑终点可进入尾部；真实 AI 结果不受影响，但如要求严格上限需后续单独立项。
5. **既有 Issue #111 取消竞态**与强杀对账极端重复风险未修；真机磁盘耗尽/权限撤销/编码器中途失败注入仍未测（仅 JVM 失败分类覆盖）。
6. 本机 Lint 在 JDK 20/JDK 17 均出现过 aarch64 JIT 内部错误（`Field too big for insn`，环境/JVM 问题，非项目代码），最终使用 JDK 17 + `-XX:-TieredCompilation` 完成 Lint（0 error / 124 warning / 1 hint）；GitHub CI（Android run 50627765537、Backend run 50626996889）均已 **SUCCESS**。

## 10. 是否具备进入正式发布验收的条件

**有条件具备（CONDITIONAL GO）**：

- 非付费发布范围：Issue #120 已修复并通过 JVM/真机 Compose；AI-03 非付费真机闭环 15 项完成，批量/取消/失败重试/强杀恢复/音画同步/相册播放/剪映导入通过；Backend 音频生命周期缺陷已修复并通过隔离回归；本轮无新增 P0/P1 缺陷。**可以进入正式发布验收流程**（仍待代码审核与 CI）。
- 若正式发布需要重新开放真实付费 AI 分析/高光功能，则**尚不具备**完整发布条件：仍需补充一次真实云端正例（多高光候选）完整闭环验收、确认正式 Backend 开关/预算/单任务门禁与清理状态，并在 iQOO Neo 10 等目标设备补做兼容性回归。
- 本报告不自动发布安装包，不修改正式服务器配置；前后端改动分别提交分支等待项目负责人审核。

## 11. 提交与审核入口

- Backend 分支：`codex/ai-closeout-audio-lifecycle`，commit `0ebef42ca47462936779957bbe14abf162358b65`，PR：https://github.com/billjyc/pocket48-summarizer/pull/7
- Android 代码提交：`1a4c5053619688a3a2fa406cfe1c762c172615f1`（分支 `codex/ai-closeout`；Issue #120 + AI-03 闭环真机测试）
- Android 报告与证据提交：`55fab15`（报告/证据提交，PR：https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/123，等待项目负责人审核）
- 审核人员请优先核对：`worker.py` 清理触发条件与复查停止条件、`AiServiceSettings.kt` 能力摘要、`AiCapabilities.kt` 门禁收紧、`Ai03CloseoutDeviceTest.kt` 夹具声明与真机产物证据。

## 12. RELEASE-01 归档补记（2026-12-20）

> 以下为 RELEASE-01 发布质量验收时对 AI-CLOSEOUT 收尾状态的统一归档；正式环境运行事实来自项目负责人提供的最新基线，RELEASE-01 未修改正式服务器、数据库、OSS 或配置。

### 12.1 合并与 CI 状态（已收尾）

| 项 | 归档状态 |
|---|---|
| Android PR #123 | 已合入 `main`（merge commit `f5e303c`，2026-12-20 13:11Z）；`main` CI run `50629504934` success |
| Backend PR #7 | 已合入 `main`，Backend 正式版本 `c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6`；CI run `50630699837` success |
| Backend 正式数据库迁移 045 | 已成功执行 |
| 正式 API 与独立 Worker | 均正常运行 |
| 付费能力状态 | 正式环境付费分析、高光分析、高光重新分析均保持关闭；单任务授权已 consumed；预算上限 5 CNY，已结算 0.069455 CNY，预算账本未重置 |
| OSS 最终审计 | 5 条历史上传记录全部 deleted，实际对象数量 0，未知对象数量 0 |
| Issue #121 / #122 | Backend 修复已随 PR #7 合入；RELEASE-01 在 Backend `c3fc00c` 本地隔离 pytest 全量 778 passed，定向清理用例 11 passed 后关闭 |
| Issue #120 | 随 Android PR #123 合入；RELEASE-01 在当前 main 真机 Compose 测试 `AiServiceSettingsScreenTest` 2/2 通过 |

### 12.2 部署过程记录：运行目录权限问题（非阻塞，已解决）

正式部署过程中曾因 `umask 077` 导致新版 `.venv` 和 `bin` 目录仅 root 可访问，出现 systemd `203/EXEC` 与 HTTP 502。通过修复新版运行目录的读取及执行权限，并以 `pocket48` 服务账号验证运行环境后，部署恢复成功。后续部署文档或脚本必须将运行权限检查放在停止旧服务之前。RELEASE-01 仅记录该过程，不直接操作正式服务器，也不以本次腾讯云专用脚本直接替换旧版服务器脚本。

### 12.3 仍保留的限制与观察项

1. **真实云端高光正例未验证**：唯一真实任务返回 0 条高光；正式环境付费能力保持关闭，RELEASE-01 不调用真实付费 ASR/LLM，真实云端「多高光候选→审核→批量导出」仍属后续观察项。本地高光夹具剪辑闭环已通过，不冒充实测云端结果。
2. **迟到 PUT 复查**：属于非阻塞观察项，清理逻辑保持首次删除后 +1 天复查并停止调度；复查失败退避重试。
3. **结论不变**：AI-CLOSEOUT 最终结论仍为 **PASS WITH NOTES**（核心功能及正式部署已验收；真实云端高光正例与迟到 PUT 最终复查作为后续观察项），不得改写为真实 AI 高光质量已全面通过。
