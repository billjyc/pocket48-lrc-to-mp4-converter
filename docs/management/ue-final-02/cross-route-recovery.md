# 跨路线素材复用与历史任务恢复（任务 H）

- 执行日期：2026-12-23 17:32–17:43 CST
- 设备：`DEVICE-API31-01`（aiInt 真实服务构建）
- 证据：[evidence/real-source-probe.json](evidence/real-source-probe.json)、[evidence/real-upload-and-task-attempt.json](evidence/real-upload-and-task-attempt.json)、[evidence/real-login-and-persistence.txt](evidence/real-login-and-persistence.txt)

## H-01 普通路线 → AI 路线素材复用（真实回放）

| 验证点 | 实际结果 |
| --- | --- |
| 获取回放素材 | 首次通过“开始创作 → 输入直播 ID → 进入编辑器”，AI 面板提示本地无回放，确认后下载 165 分段并校验保存 |
| 本地文件 | `no_backup/video-assets/<asset>.mp4`，337,432,684 bytes；FFprobe：964.063s / H.264 540×960 / AAC 44100 2ch |
| 再次进入同场回放（普通路线新项目） | 直接进入同一项目/本地素材，AI 面板无需重新下载，立即进入分析授权阶段 |
| 重复下载 | 未发生；`video-assets/assets.json` 始终仅 1 个资产（同一 assetId / sourceId） |
| 新建重复媒体文件 | 未产生；`replay-downloads` 无新增任务目录 |
| 使用 AI 结果执行本地剪辑 | 真实 AI 高光结果 BLOCKED；使用该真实回放完成了普通路线真实导出（见 `real-export.md`） |

## H-02 AI 路线 → 普通路线（真实执行）

| 步骤 | 实际结果 |
| --- | --- |
| 从 AI 历史任务/最近项目进入项目 | 成功进入同一项目，AI 待核验任务绑定正确项目 |
| 打开主时间轴/切普通面板 | 切换样式/剪辑面板正常，本地 16:04 回放可播放 |
| 修改弹幕样式 | 选择“暖金奶油”配色预设，项目持久化 style（size=LANDSCAPE_MEDIUM、颜色变更） |
| 普通视频导出 | 完整合成 + 原声 + 指定区间 00:00:00.000–00:00:08.000 → 4,212,152 bytes MP4，1280×720 30fps，保存相册并完成解码校验 |

## H-03 历史任务恢复（真实执行）

| 场景 | 实际结果 |
| --- | --- |
| AI 历史任务入口 | 首页“最近项目”与任务中心可进入；项目状态/待核验任务恢复 |
| 全局任务中心入口 | 显示 3 条本机记录：云端 AI 分析（待核验）、回放下载（已保存 100%）、视频导出（已结束 100%） |
| 应用重启 / 进程重建 | `am force-stop` 后冷启动：仍为已登录态；任务动态显示待核验；最近项目可打开并恢复样式/导出区间/播放位置/待核验任务 |
| 本地项目恢复 | `no_backup/active-project/project.json` 恢复；样式、导出区间 `[0, 8000000us)` 等字段一致 |
| 网络中断恢复 | 本轮未断网重跑真实任务；由设备/JVM 测试覆盖（`D3AiRecoveryUiTest`、`Ai02CacheAndAccountDeviceTest`、`DefaultAiRepositoryTest` 离线缓存/重新同步） |
| 登录过期后重新登录 | 真实服务未主动制造过期；由 `DefaultAiRepositoryTest#unauthorized401ExpiresSessionAndSameAccountResumesPendingCreateWithSameKey` 等覆盖；同账号重登恢复待处理操作 |
| 不会重新创建已完成分析任务 | 任务中心/工作台重入仅展示本地待核验任务，无自动 POST；核验仅在用户明确确认后以同幂等键执行（实测仍被服务端门禁拒绝，未新建任务） |

## H-04 素材复用证据（匿名）

| 项 | 值 |
| --- | --- |
| 项目标识匿名摘要 | `anon-c031eb08ca85e701`（直播 ID 摘要；项目为同名回放，本地 project id 与素材绑定） |
| 素材标识匿名摘要 | `anon-2ca6e662f45bee44` |
| 本地文件大小 | 337,432,684 bytes（单文件） |
| 是否复用同一媒体文件 | 是（两次进入同场回放共用同一 assetId 与文件） |
| 原视频下载请求次数 | 1 次回放下载任务（165/165 分段，`replay-downloads` 无第二个任务） |
| 是否新建重复媒体文件 | 否（`assets.json` 仅 1 条） |
| 音频提取 | 1 次（6,891,211 bytes，offset 40ms，sha256 a0861caf…） |
| AI 上传（OSS） | 1 次授权 + 1 次 PUT + 1 次核验（无重复上传） |
| 重复分析任务 | 无（首次创建被 409 拒绝；核验重放仍 409；`job_id=null`） |

结论：跨路线素材复用（真实回放单次下载/单资产/不重复媒体文件）、普通 ↔ AI 项目互转与进程重启恢复 PASS；真实分析任务的素材复用闭环需在授权补齐后完成。
