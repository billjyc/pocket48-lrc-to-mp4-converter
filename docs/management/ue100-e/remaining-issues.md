# 未完成事项、阻塞与后续建议

## 1. 外部条件阻塞 / 未测试（不计入 PASS）

| 项 | 状态 | 原因与复现方式 |
|---|---|---|
| R1 真实有效直播 ID → 未登录导入 → 下载真实回放 → 导出 → 相册播放连续链路 | NOT TESTED | 未获得可公开测试的真实直播 ID 与数百 MB 下载授权；已用本地真实媒体夹具验证编码/导出/媒体校验，用本地可控 HLS 服务验证下载协调/取消/复用。复现：真机输入获授权公开回放链接，按 R1 步骤连续走查并 ffprobe 产物 |
| R2 真实云端 AI（OSS 上传、ASR、LLM、真实计费/额度） | BLOCKED | 任务禁止未经单独授权上传真实用户素材、调用真实付费服务、使用生产账号消耗额度；需独立测试账号、测试素材与费用授权，模拟与真实记录分开归档 |
| R3 真实同场数百 MB 双入口并发下载与真实网络断点续传 | NOT TESTED | 与 R1 相同，未在真实大文件上复验；受控 HLS 服务下并发/登记/取消/重试计数已验证 |
| TalkBack / 屏幕朗读语音内容与完整焦点顺序人工听审 | NOT TESTED | 已临时启用设备屏幕朗读确认可绑定、无崩溃、焦点高亮，并恢复关闭；无法由自动化确认语音播报准确性、焦点完整顺序与双指操作体验，发布前需人工走查 |
| 其他机型/Android 版本矩阵 | NOT TESTED | 本轮仅连接 HUAWEI NOH-AN00 / Android 12；iQOO Neo 10、OPPO PGFM10 / Android 16 等未连接。需验证 MediaCodec/Media3、MediaStore、系统播放器、安装覆盖路径 |
| 系统外部真实深链逐个唤起旧入口 | NOT TESTED | 已验证 `OpenTarget` 消费去重、旧任务路由与保留适配器；未从浏览器/外部 Intent 逐个唤起历史深链 |
| 旧版本 APK 覆盖安装探针本轮重跑 | NOT RE-RUN | 本轮复跑 `ProjectDraftStoreRecoveryTest` 6/6 与 `ProjectDraftStoreTest` 2/2，覆盖迁移/恢复/绑定逻辑；真实旧 APK 覆盖探针脚本与上一轮日志保留在 `docs/management/ue100-d/`，本轮未重新构建旧 APK 验证 |
| 系统相册作品详情逐字核对 #99、剪映内二次编辑/导出 | NOT TESTED | 本轮通过 `Mp4PresentationDurationDeviceTest`、`VideoFrameRateTest`、`CustomTemplateEditorScreenTest` 与导出产物 ffprobe 验证；未录屏逐字核对相册详情文案，也未在剪映内继续编辑导出 |
| #94 真实 638MB 下载在真实网络/通知栏手工复验 | NOT TESTED | 自动化和可控服务覆盖取消/分阶段/链接保留/就绪门禁；真实大文件未重复下载 |

## 2. 已知限制与保持项

- 未修改 `applicationId`、签名配置、RELEASE-02 分支负责的签名与后台导出实现（未改动相关配置/生产服务）。
- 未修改正式 `VerifiedOutputRegistry`、24/25 FPS 门禁、CFR/VFR 容差与纯弹幕回退策略。
- Lint 保留 0 error；149 warnings + 1 hint 为项目既有基线告警，本轮未关闭检测器、未压制检查。
- 顶部栏字体缩放上限 1.3 为保护性 UI 设计选择，正文/弹层仍遵循系统字体放大。
- 旧 AI 登录、旧任务、结果详情与深链适配器按兼容要求保留；未引入新重复页面。

## 3. 后续建议（按优先级）

1. 获取真实直播 ID 与真实付费 AI 的单独授权后，完成 R1/R2/R3 真实环境终验并补齐脱敏日志、操作次数、费用记录与产物探测。
2. 在真机上人工开启 TalkBack/屏幕朗读完成逐页焦点顺序、朗读内容、时间轴自定义操作与选中状态播报走查。
3. 在 iQOO/OPPO 等设备与不同 Android 版本执行覆盖安装探针、导出引擎回归与 MediaStore/系统播放器验证。
4. 评估是否在发布前清理既有 149 条 Lint 告警（非本轮引入，不影响构建与功能验收）。
