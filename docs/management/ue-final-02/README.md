# UE-FINAL-02：真实 AI 服务端到端联调与统一工作台最终验收

- 执行日期：2026-12-23（Asia/Shanghai）
- Android 仓库：`billjyc/pocket48-lrc-to-mp4-converter`
- 分支：`test/ue-final-02-real-ai-acceptance`
- 基线：`origin/main` @ `79c9475`（包含 PR #176、#178、#179）
- 后端生产：`https://api.snh48stats.top`；服务恢复后 release `2cfe1893fda1c9deb04b30224b99f834b6c92037`
- 设备：`DEVICE-API31-01`（HUAWEI NOH-AN00，Android API 31）
- 关联 Issue：[#100](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/100)、[#108](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/108)、[#5](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/5)
- 范围：真实服务全链路联调、必要最小修复、回归测试与交付文档。**未关闭 Issue、未合并 PR、未修改生产配置/后端代码。**

## 1. 最终结论摘要

| 项 | 结论 |
| --- | --- |
| 生产能力 / 登录 / 能力 | PASS：`/healthz` 200、登录 200、upload/analysis/highlights=true（features=[inline_danmaku,highlights]） |
| aiInt 构建 | PASS：独立 `.aiint`、Fake 关闭、仅允许 `api.snh48stats.top`、HTTPS 未降级；最终 APK SHA-256 `011553d6...` |
| Android 真实登录 | PASS：UI 登录成功、能力展示一致、强冷启动保持会话 |
| 真实素材与上传 | PASS：16:04 回放 165 分段、346 条弹幕；音频 6,891,211B/963,932ms；1 次授权+PUT+核验 `verified=true` |
| 真实分析任务 | PASS：首次 409 门禁零费用阻塞 → 服务恢复后同幂等键“核验原请求”创建唯一任务并完成（result_version 2，18:43:31→18:45:30） |
| 真实结果 | PASS：3 章节总结 + 3 条真实高光（76/68/61 分，humor/emotion/interaction），时间边界合法 |
| 真实高光审核 | PASS：采用 2 条（1 条修改 13:07–13:20）+ 拒绝 1 条；改标题/范围/删除/排序/重启恢复 |
| 分析期间继续编辑 | PASS：真实任务运行中播放/定位/改样式/加手动片段/切面板/全屏往返/返回首页/强杀恢复；结果不覆盖本地编辑 |
| 真实 AI 结果导出 | PASS：分片段（完整合成+原片剪辑）7 个 MP4、手动+AI 混合合并 1 个 MP4；全部探测/解码/抽帧核对 |
| 相册与作品库 | PASS（修复 DEF-02 后）：8 个作品识别正确、应用内作品详情预览可用；MediaStore 记录正确 |
| 跨路线复用/恢复 | PASS：单次下载/单资产/无重复媒体文件；普通↔AI 互转；强杀/重装保留数据恢复；无自动重建任务 |
| 缺陷 | P0 无；P1 DEF-02 修复；P2 DEF-01 修复；P3 DEF-03 修复；OBS-05（P3 展示）登记 |
| 回归 | JVM 1144/1144 PASS；Lint 0 error；API31 真机 115/115 PASS |
| #108 建议 | **建议关闭**（待最终 Review 后由所有者操作） |
| #100 建议 | **建议关闭**（子任务均已完成，满足完成条件） |
| PR | Draft PR #180；真实费用/BSS 金额待所有者核对 |

## 2. 文档索引

| 文档 | 内容 |
| --- | --- |
| [environment-check.md](environment-check.md) | 环境、Worktree、设备与安全边界 |
| [backend-capabilities.md](backend-capabilities.md) | 生产健康/登录/capabilities 及恢复后复核 |
| [aiint-build.md](aiint-build.md) | aiInt 构建配置、APK 元数据与安装 |
| [real-login.md](real-login.md) | Android UI 真实登录、能力展示与持久化 |
| [real-upload.md](real-upload.md) | 真实素材、下载、音频提取、上传与任务创建（含 409→恢复） |
| [real-analysis.md](real-analysis.md) | 唯一真实任务状态迁移、耗时与结果概览 |
| [real-highlights.md](real-highlights.md) | 真实高光读取、定位/预览、审核/调整/拒绝与持久化 |
| [real-export.md](real-export.md) | 真实 AI 片段单/多/合并/原片剪辑导出与缺陷修复 |
| [concurrent-editing.md](concurrent-editing.md) | 真实分析运行期间继续编辑与强杀恢复 |
| [cross-route-recovery.md](cross-route-recovery.md) | 跨路线素材复用、双向互转与历史恢复 |
| [billing-safety.md](billing-safety.md) | 计费/幂等保护、真实 409 场景与代码修复 |
| [media-probe-report.md](media-probe-report.md) | 7 个真实导出产物探测、完整解码与抽帧顺序/边界核对 |
| [regression-report.md](regression-report.md) | 最终构建、1144 单测、Lint、115 项设备回归 |
| [defect-register.md](defect-register.md) | 缺陷与观察项（DEF-01/02/03、OBS-05） |
| [acceptance-matrix.md](acceptance-matrix.md) | 任务 A–I 最终验收矩阵 |
| [issue-108-closure.md](issue-108-closure.md) | #108 逐项结论与关闭建议（建议关闭） |
| [issue-100-closure.md](issue-100-closure.md) | #100 完成条件评估与关闭建议（建议关闭） |
| [remaining-tasks.md](remaining-tasks.md) | 待所有者核对/决策事项与下一步 |
| `evidence/` | 脱敏证据（后端/构建/任务/结果/导出探测/设备测试日志/截图） |

## 3. 真实服务与费用

| 项 | 值 |
| --- | --- |
| 创建的真实分析任务 | **1 个**（completed，result_version 2，3 条真实高光） |
| 客户端操作记录 | `UploadGrant` 1 次 Succeeded、`CreateJob` 1 次 Succeeded；无重复上传/创建/自动重试 |
| 真实 ASR/LLM | 由服务端 Worker 对 1 个任务执行（paraformer-v2 / qwen3.7-plus） |
| 实际费用 | 服务端一次性授权/5 元硬上限内完成；客户端无生产账本/BSS 读取权限，实际扣费金额待所有者核对 |
| OSS | 1 次音频上传（6,891,211 B，服务端核验通过，无重复上传） |
| 敏感凭据 | 未写入仓库/日志/证据/截图；标识已脱敏/匿名摘要 |

## 4. 代码变更

| 文件 | 变更 |
| --- | --- |
| `AiFailure.kt` / `AiAudioUploadCoordinator.kt` + Test | DEF-01：确定性授权门禁 409 不再误判为未知；保留其他不确定保护（+2 测试） |
| `MediaStoreVideos.kt`（新增 `ManagedExportFileNames`）+ Test | DEF-02：作品库识别项目片段/合并等新导出命名，修复作品页误报文件不存在与无法预览（+2 测试） |
| `ProjectExportModels.kt` + `ProjectExportPlannerTest.kt` | DEF-03：合并导出摘要输出数量为 1（+1 测试） |
| `docs/management/ue-final-02/**` | 最终验收文档与脱敏证据 |

## 5. 安全与脱敏

- 文档与证据不包含密码、Token、AccessKey、API Key、签名 URL、真实设备序列号、完整账号资料、本机绝对路径、APK 或大体积日志；任务/素材/上传标识使用匿名摘要。
- 仅操作 aiInt 隔离测试包；正式应用数据未清除；测试期间设备临时设置已恢复。

## 6. 备注

- 其他设备矩阵（OPPO/iQOO/API 35/36 等）沿用 UE-FINAL-01 历史证据并注明 commit，本轮仅 API31 真机在线。
- 人工逐项 UI 走查/相册人工播放/剪映导入/长视频性能未在本轮完整复跑，沿用历史证据并标注。
