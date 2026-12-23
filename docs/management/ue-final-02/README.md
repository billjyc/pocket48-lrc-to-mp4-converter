# UE-FINAL-02：真实 AI 服务端到端联调与统一工作台最终验收

- 执行日期：2026-12-23（Asia/Shanghai）
- Android 仓库：`billjyc/pocket48-lrc-to-mp4-converter`
- 分支：`test/ue-final-02-real-ai-acceptance`
- 基线：`origin/main` @ `79c9475`（已包含 PR #176、#178、#179）
- 后端生产：`https://api.snh48stats.top`，`/healthz` release `bb274f4d6ee98e23d73c2fbbcf7ba4fbbf90bae2`
- 设备：`DEVICE-API31-01`（HUAWEI NOH-AN00，Android API 31）
- 关联 Issue：[#100](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/100)、[#108](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/108)、[#5](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/5)
- 范围：生产能力复核、aiInt 构建、Android 真实登录、真实素材下载/弹幕/音频提取/上传、真实任务创建尝试、并发编辑/高光/导出/跨路线/计费验证、必要最小修复、回归测试与交付文档。**未关闭任何 Issue、未合并 PR、未修改生产配置/后端代码、未创建成功新的付费分析任务、未产生模型费用。**

## 1. 结论摘要

| 项 | 结论 |
| --- | --- |
| 生产健康 / 登录 / capabilities | PASS：`/healthz` 200、登录 200、`upload/analysis/highlights=true`、`features=[inline_danmaku,highlights]`（重新推荐未开放） |
| aiInt 构建与安装 | PASS：独立 applicationId `.aiint`、Fake 关闭、仅允许 `api.snh48stats.top`、HTTPS 未降级；最终 APK SHA-256 `8ed6a46d...` |
| Android 真实登录 | PASS：UI 登录成功、能力展示与后端一致、强杀冷启动保持会话 |
| 真实素材准备 | PASS：16 分钟短回放真实下载（165 分段）、本地播放、346 条弹幕 |
| 本地音频提取 + 真实上传 | PASS：6,891,211 bytes / 963,932 ms / AAC 44100 2ch / offset 40ms；1 次授权 + 1 次 OSS 直传 + 服务端核验 `verified=true` |
| 真实分析任务创建 | **BLOCKED**：HTTP 409 `one_job_limit_reached`（“本次授权仅允许一个分析任务”）；所有者补发授权报 `authorization_gate_unavailable: 授权迁移未完成` |
| 同幂等键核验重放 | PASS（保护生效）：仍 409，无新任务、无重复上传、无费用；本地待核验任务保留原幂等键与 24h 绑定音频 |
| 真实分析结果 / 高光正例 / 真实 AI 片段导出 | **BLOCKED**（未创建任务，未用 Fake/夹具替代） |
| 普通路线真实导出 + 跨路线复用 | PASS：真实 16:04 回放 8s 完整合成+原声导出（4,212,152 B / 1280×720 30fps / 8.004s / 解码 exit=0）；单资产复用、无重复下载/媒体文件 |
| 项目与进程恢复 | PASS：最近项目、任务中心、强杀冷启动恢复；未自动重建任务 |
| 缺陷 | 新增 P0/P1：无；已修复 P2：DEF-01（确定性授权门禁 409 分类）；外部阻塞：BLOCK-01（生产授权策略/迁移） |
| 回归 | JVM 1141/1141 PASS；Lint 0 error；API31 真机 108/108 PASS（4 批次） |
| #108 关闭建议 | **暂不建议关闭**（真实 AI 分析/高光/导出未闭环） |
| #100 关闭建议 | **暂不建议关闭**（依赖 #108） |
| 本 PR 合并建议 | 建议 Review 后合并（1 项 P2 修复 + 最小测试 + 文档；真实任务待所有者修复生产授权后补测） |

## 2. 文档索引

| 文档 | 内容 |
| --- | --- |
| [environment-check.md](environment-check.md) | 环境、Worktree、设备与安全边界检查 |
| [backend-capabilities.md](backend-capabilities.md) | 任务 A：生产健康/登录/capabilities 复核与授权阻塞分析 |
| [aiint-build.md](aiint-build.md) | 任务 B：aiInt 构建配置审计、APK 元数据与安装 |
| [real-login.md](real-login.md) | 任务 C：Android UI 真实登录、能力展示、持久化与异常 |
| [real-upload.md](real-upload.md) | 任务 D：真实素材、下载、音频提取、上传与任务创建尝试 |
| [real-analysis.md](real-analysis.md) | 真实分析任务尝试与生产授权阻塞根因/解除条件 |
| [real-highlights.md](real-highlights.md) | 任务 F：真实高光审核（BLOCKED）与模拟覆盖 |
| [real-export.md](real-export.md) | 任务 G：真实 AI 片段导出（BLOCKED）与真实回放本地导出 |
| [concurrent-editing.md](concurrent-editing.md) | 任务 E：分析期间继续编辑（真实待核验/编辑期间 + 自动化） |
| [cross-route-recovery.md](cross-route-recovery.md) | 任务 H：跨路线素材复用、普通↔AI 互转与历史恢复 |
| [billing-safety.md](billing-safety.md) | 任务 I：异常、计费保护与 DEF-01 修复说明 |
| [media-probe-report.md](media-probe-report.md) | 任务 G-04：主机 ffprobe/ffmpeg 探测与解码/抽帧 |
| [regression-report.md](regression-report.md) | 构建、1141 单测、Lint、API31 108 项设备回归及失败尝试分类 |
| [defect-register.md](defect-register.md) | P0/P1/P2/P3 与观察项 |
| [acceptance-matrix.md](acceptance-matrix.md) | 任务 A–I 与回归验收矩阵 |
| [issue-108-closure.md](issue-108-closure.md) | #108 逐项结论与关闭建议 |
| [issue-100-closure.md](issue-100-closure.md) | #100 完成条件评估与关闭建议 |
| [remaining-tasks.md](remaining-tasks.md) | 剩余任务、生产授权解除步骤与待决策事项 |
| `evidence/` | 脱敏执行证据（env/backend/build/login/task JSON/媒体探测/设备测试日志/截图） |

## 3. 真实服务与费用

| 项 | 值 |
| --- | --- |
| 真实服务 HTTP 检查 | `/healthz` 200、`auth/login` 200、`/capabilities` 200 |
| 创建的真实分析任务数量 | **0**（服务端 409 `one_job_limit_reached` 拒绝；核验重放同键仍拒绝） |
| 真实 ASR/LLM 调用 | **0** |
| 模型费用 | **CNY 0** |
| OSS 上传 | 1 次音频上传（6,891,211 bytes，服务端核验通过；未发生重复上传） |
| 重复计费/重复创建 | 无；原幂等键保留在原待核验任务 |
| 敏感凭据 | 未写入仓库/日志/证据/截图；截图与文档中的账号已脱敏 |

## 4. 代码变更

| 文件 | 变更 |
| --- | --- |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/ai/model/AiFailure.kt` | 新增错误码常量：`one_job_limit_reached`、`authorization_expired`、`authorization_revoked` |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/data/ai/upload/AiAudioUploadCoordinator.kt` | 确定性授权门禁 409 不再按“创建结果未知”保守处理；其余 409/网络/5xx/401 等保护不变 |
| `app/src/test/java/com/pockt48/lrc_to_cc_video/data/ai/upload/AiAudioUploadCoordinatorTest.kt` | 新增 2 项测试：确定性门禁拒绝显示服务端错误；`idempotency_conflict` 仍待核验 |
| `docs/management/ue-final-02/**` | 本轮验收文档与脱敏证据 |

## 5. 安全与脱敏

- 新增文档与证据不包含：密码、Token、AccessKey、API Key、签名 URL、真实设备序列号、完整账号资料、本机用户名/绝对路径、真实用户媒体文件、APK、大体积日志。
- 项目路径使用 `<PROJECT_ROOT>`、用户目录使用 `<USER_HOME>`、设备使用 `DEVICE-API31-01`、任务/素材/上传标识使用匿名 SHA-256 摘要。
- 凭据仅通过会话临时环境变量与设备输入使用，未写入脚本/Kotlin/Python/仓库。
- 清理与恢复：测试期间临时修改的设备动画/常亮/电池模拟设置已恢复；仅操作 aiInt 隔离测试包，未卸载或清除正式应用数据。

## 6. 关键提醒（进入下一阶段前）

1. 生产一次性授权门禁仍未就绪：`POST /analysis-jobs` 返回 409 `one_job_limit_reached`，所有者在生产主机补发授权返回 `authorization_gate_unavailable: 授权迁移未完成`。
2. 设备 `DEVICE-API31-01` 的 aiInt 包内保留了待核验任务（原幂等键 + 已上传且服务端核验的音频，24h 绑定窗口）：**请勿卸载 aiInt 或清数据**。生产授权补齐后，在 AI 面板点击“核验原请求”即可复用原请求完成唯一真实任务。
3. 详细解除步骤见 [remaining-tasks.md](remaining-tasks.md) §2。
