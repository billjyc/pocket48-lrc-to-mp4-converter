# 剩余问题、未验证事项与阻塞说明

## 1. 已知缺陷

本轮未发现未修复的 P0/P1 产品缺陷。P1-04 走查发现的 1 个 UI 问题已修复并保留修复前后截图：

| 缺陷 | 优先级 | 复现步骤 | 根因 | 状态 |
|---|---|---|---|---|
| 2.0 倍字体下剪辑面板“总时长 00:00:30.000”在数字中间换行，与“全选/全不选”挤压 | P2（体验/大字体） | 360×740、字体 2.0、打开剪辑面板且有片段 | 总时长文本与两个选择按钮同处一行，`weight(1f)` 剩余宽度不足 | 已修复（`9ec46df`），大字体下总时长独占一行；见 `screenshots/before-360x740-dark-font2-clips.png` 与 `screenshots/360x740-dark-font2-clips.png` |

## 2. 未验证事项（不计入 PASS）

| 项 | 优先级 | 状态 | 原因 / 复现方式 |
|---|---|---|---|
| R1 真实有效直播 ID → 未登录导入 → 获取回放 → 导出的连续链路 | P1 | NOT TESTED | 未使用真实直播 ID 下载数百 MB 回放（无明确授权/避免大流量真实素材）；已用本地夹具验证导出与媒体链路、用本地可控 HLS 服务验证下载并发。复现：真机输入获授权的公开回放链接，按 R1 步骤连续走查 |
| R2 真实云端 AI 分析（ASR/LLM、上传、计费） | P1 | BLOCKED | 用户明确禁止未经授权调用真实付费服务与上传真实用户素材；需单独授权后使用独立测试账号与环境执行，并保持模拟与真实记录分离 |
| R3 真实同场双入口并发下载 | P1 | NOT TESTED | 与 R1 相同，未在真实数百 MB 回放上执行；本轮 `SharedReplayDownloadDeviceTest` 用可控 HLS 服务验证调用计数与素材登记次数 |
| TalkBack 真实语音朗读与焦点顺序人工走查 | P1 | NOT TESTED | 自动化已断言当前页面所有点击节点有可朗读文本、五入口高度 ≥48 dp；需人工开启 TalkBack 走查焦点顺序与朗读体验 |
| 真实软键盘弹出时时间输入框遮挡人工检查 | P1 | NOT TESTED | 2.0 字体下剪辑编辑弹层的时间输入/保存/取消可达与 `imePadding()` 已由自动化/源码确认，未在真机实际弹出键盘截图验证 |
| 其他机型（iQOO、OPPO/PGFM10 等）与 Android 版本 | P2 | NOT TESTED | 本轮仅连接 HUAWEI NOH-AN00 / Android 12（API 31）；其他设备未连接 |
| 系统外部真实深链逐个唤起旧入口 | P2 | NOT TESTED | 已验证 `OpenTarget` 消费去重、项目打开与旧任务项目定位；未从外部 Intent/浏览器逐个唤起真实旧链接 |
| #94 真实 638 MB 回放下载人工走查 | P2 | NOT TESTED | 已用真机 UI 状态测试与 JVM 状态机测试覆盖取消/分阶段/链接保留；未重复真实大文件下载 |
| #99 相册作品详情页显示“30 FPS”的逐字人工核对 | P2 | NOT TESTED | 已通过 `VideoFrameRateTest` 与 `MediaStoreVideos` 源码（视频轨时长+帧数）验证计算口径，并确认导出产物帧率/时长；未录屏核对结果页文案 |
| 旧版 APK 早于 v2 迁移的真实安装覆盖 | P2 | NOT TESTED（有替代覆盖） | 探针旧版 APK 为本阶段基线 `b1ab950`（versionCode 1）；更早 v1 清单的读取、派生 ID、三阶段迁移中断重试由真机 `ProjectDraftStoreRecoveryTest` 与探针手工 v1 归档覆盖，未找更早 APK 实装 |

## 3. 已知环境/策略说明

- 容器校验输出中的 `frameRateTolerancePolicy=PENDING` 为项目既有策略状态，本轮未修改正式 `VerifiedOutputRegistry`、24/25 FPS 门禁或容器容差策略；实际产物 PTS 与帧率均符合目标。
- `UpgradeProbeD.kt` 需按 [README.md] 说明复制到临时旧/新 worktree 的 `app/src/androidTest/java/UpgradeProbe.kt` 配合 `isolated.gradle` 使用，未常驻正式测试源集。
- 未修改 `applicationId`、签名配置、`main` 分支、其他 worktree；未合并 PR、未关闭 Issue。

## 4. 建议后续

1. 获得真实直播 ID 与真实付费 AI 的单独授权后，按 R1/R2/R3 做一次真实环境终验并补齐证据。
2. 在真实设备上完成 TalkBack 与软键盘人工走查，必要时补充 IME 遮挡自动化（WindowInsets 注入）。
3. 如需关闭 #108，需先完成上述真实链路与无障碍人工项；#107 已具备审核关闭条件。
