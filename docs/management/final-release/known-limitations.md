# 已知限制、NOT TESTED 与需所有者接受事项

- 基线：Android `3247cb4` / Backend `f6ba90f`（生产 `c3fc00c`）
- 原则：NOT TESTED 不写成 PASS；不给“隐性通过”。

## 1. 阻塞发布（必须解除，不接受为“已知限制”）

1. **正式 Release 签名缺失（#116，P0）**：无正式 APK/AAB、证书指纹、正式签名安装/升级/Release 运行时与媒体验收。不得以临时测试签名产物替代。
2. **生产监控/告警缺失（#160，P1）**：无指标/告警/负责人/通知渠道/真实送达；#160 未关闭。
3. **生产就绪不可独立核验 + 域名拓扑/RELEASE-03 未合并（#159/#162/#8，P1）**：主分支部署文档/工作流仍写旧域名；旧域名 `p48.ruokezhang.com` 实测在线且 release `77c3e01…` 不在审计仓库历史；生产 env/OSS RAM/Worker/DB/日志/备份无只读访问。
4. **备份恢复/蓝绿回滚未演练与决策人未指定（P1）**：隔离演练不能替代生产/预发演练。
5. **设备矩阵与正式 RC 证据缺失（P1）**：iQOO/vivo、API 28、API 36 模拟器、16KB 设备、正式签名 RC 真机未验证；剪映/TalkBack/输入法人工未执行。
6. **真实付费 AI 计费与正例未验证（P1，若启用）**：Phase B BLOCKED；如首版停用付费 AI，需所有者书面确认停用范围与用户提示。

## 2. 可接受但需所有者确认的已知产品/技术限制

| 限制 | 影响 | 当前缓解/说明 | 是否需要所有者接受 |
| --- | --- | --- | --- |
| 导出只支持前台，不后台/锁屏持续编码 | 切后台/锁屏会中断未完成项 | 进度页就绪才编码、常亮、180s 超时安全停止、可重试、不发布半成品 | 是（已在 README/发布说明披露） |
| HarmonyOS 熄屏/后台冻结（#129 已关闭为系统限制收敛） | NOH 熄屏长导出冻结后超时失败 | 超时清理 + 重试；不承诺后台生成 | 是 |
| Release 不提供 LRC 直链/本地 LRC 用户入口 | 用户只能通过直播链接/ID 或本地视频；LRC 在读取回放时解析 | README 已对齐；Debug 保留 127.0.0.1 自动化入口 | 是（产品范围确认） |
| Release 默认关闭真实 AI | AI 面板显示停用；仅配置后使用 | `AI_PRODUCTION_ENABLED=false`、无明文/无密钥；付费能力归档关闭 | 是（书面确认首版停用） |
| 首版历史保留策略 | 任务历史覆盖范围有限（#153 可选） | 不删除作品/未决凭据；#153 后续评审 | 是（是否推迟 #153） |
| H09 同 URL 远端内容替换 | 无 ETag/版本头时无法检测内容变化 | 契约边界，已在文档披露 | 是 |
| 首版不提供客户端崩溃上报 | 崩溃不可观测 | 无 Crashlytics/Sentry；后评估 | 是（或后续版本补） |
| 真实 AI 结果质量未验证 | 真实高光正例 0 条 | 付费关闭；启用前需 Phase B 正例与人工评阅 | 是（启用前） |

## 3. NOT TESTED 清单（按门禁）

| 项 | 状态 | 原因/后续 |
| --- | --- | --- |
| 正式签名 APK/AAB 生成、安装、覆盖升级、降级 | BLOCKED | #116 |
| 正式签名 RC 的 R8 运行时/核心冒烟/媒体矩阵 | BLOCKED | #116；临时测试签名仅 API31 模拟器 6s 冒烟 |
| 16KB 页面设备运行 | NOT TESTED | 无 16KB 设备/模拟器；静态对齐检查通过 |
| AAB `bundletool validate` 与生成 APK 安装 | NOT TESTED | 离线无 standalone bundletool |
| `apkanalyzer` 分析 | NOT TESTED | 本地 SDK cmdline-tools 未安装 |
| Release 媒体矩阵：30s 纯弹幕、3m 1080p 原声、1080p60、多片段、下载素材、AI 片段 | NOT TESTED | 临时签名 Release 仅 6s 1080p30 原声合成 |
| 长视频 60/120/180 分钟、30m 1080p 合成、1080p60 当前生产代码 | NOT TESTED | 仅 30m 720p/10m 1080p OPPO Debug 与历史 NOH/RELEASE-02 数据 |
| iQOO Neo 10、vivo/iQOO、其他 OEM 真机；API 28；Pixel API 36 模拟器 | NOT TESTED | 设备/镜像缺失 |
| 真实 TalkBack 听审、真实输入法遮挡、系统权限弹窗点击、分屏长导出人工组合 | NOT TESTED | 仅 Compose 语义/受控异常/分屏入口记录 |
| 剪映导入/抠图/二次导出、系统播放器人工回放 | NOT TESTED（当前 main）；历史 PASS | 避免自动操作用户私人剪映/相册；提供步骤 |
| 真实 ENOSPC、低内存/LMK、系统 FGS 限制注入、真实电池耗电 | NOT TESTED | JVM 等价/受控异常/AC 供电；后续专用环境 |
| 真实回放供应商外部链路（解析/鉴权/分片下载/播放列表切换） | BLOCKED | 无授权真实回放源；本地真实 HLS/HTTP 已验证 |
| 真实付费 AI（Phase B）、真实 OSS 上传/生命周期、真实供应商账单/调用明细、真实模型质量人工评阅 | BLOCKED | `REAL_PAID_TEST_AUTHORIZED=false`；0 调用/0 元 |
| 生产服务器/Worker/DB/OSS RAM/日志/环境变量/备份恢复/蓝绿回滚 | BLOCKED / NOT TESTED | 无 SSH/只读凭据；未获授权操作生产 |
| 生产域名拓扑确认（`api.snh48stats.top` vs `p48.ruokezhang.com`） | NOT TESTED | 需所有者确认（#159） |
| GitHub `android-release.yml` 真实运行 | NOT TESTED | `release-signing` Environment/Secrets 未配置、未审批触发 |
| 历史正式版本覆盖升级 | N/A | 0 Tags/Releases，首次发布；首次发布后建立基线 |
| 新版本→旧版本降级数据兼容、正式签名热修流程 | NOT TESTED | 无正式版本；临时签名降级仅验证系统拒绝 |
| Android 当前 main 手动走查（30 步人工 UI、相册/剪映人工） | 部分 NOT TESTED | 已有大量自动化与历史人工证据；正式签名 RC 后补人工 |
| 真实生产崩溃日志/客户端崩溃率 | NOT TESTED | 无崩溃上报 SDK，生产日志不可访问 |
