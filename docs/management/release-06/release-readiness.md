# RELEASE-06 发布门禁与最终评估

- 评估日期：2026-12-22
- 基线：`origin/main` `dc5b881`；分支 `fix/release-06-signed-rc`
- 评估范围：Android 正式签名/Release 候选构建、产物完整性、原生库 16KB、R8 运行时、安装升级、Release 冒烟与媒体、GitHub Release 工作流。服务端/真实 AI 付费不在本轮范围（沿用 RELEASE-03/05 结论）。

## 1. 门禁矩阵

| 门禁 | 验收重点 | 结论 | 依据 |
| --- | --- | --- | --- |
| 签名资料审计 | 正式签名/历史证书/Play/Secrets/授权边界 | **BLOCKED（P0）** | `signing-audit.md`：无正式 keystore/配置/历史证书；场景 B 未获创建授权；未擅自生成正式密钥 |
| Release 构建配置审查 | applicationId/SDK/version/R8/ABI/Manifest/BuildConfig/网络/AI 默认关闭 | **PASS** | 源码 + 合并 Manifest + release BuildConfig 核对；无 debuggable/测试组件/localhost/Fake AI/明文 |
| 签名与版本门禁 | 缺失/不完整/keystore 不存在/alias/口令/非法版本失败 | **PASS** | 6 类错误注入全部明确失败；无 Debug 签名或未签名回退；日志无口令泄露 |
| 正式 APK/AAB 构建 | 正式签名产物 + mapping/哈希/验证 | **BLOCKED（正式）；临时测试签名验证 PASS（非正式）** | 正式签名缺失；临时测试签名 `assembleRelease`/`bundleRelease` 成功并完成 apksigner/zipalign/aapt2/jarsigner/哈希/mapping 校验 |
| 原生库与 16KB | ABI、ZIP 对齐、ELF LOAD 对齐、16KB 运行 | **PASS（对齐）；NOT TESTED（16KB 设备运行/AAB 安装）** | APK/AAB 22 个 `.so` 全 16KB 对齐；仅 4KB 页 API31 模拟器运行，bundletool 离线不可用 |
| R8/Release 运行时 | Hilt/Compose/JSON/DataStore/Media3/FFmpeg/JNI/服务/任务中心/恢复 | **PASS（临时测试签名，API31 模拟器）** | 冷启动/编辑器/导出/重启/作品/任务/深色/无 R8 崩溃；正式签名 RC 运行时待正式构建复验 |
| 安装与升级 | 全新安装、覆盖升级、降级、历史正式升级 | **PASS（临时测试签名机制，API31 模拟器）；BLOCKED（正式签名）；N/A（历史正式升级）** | 0 Tags/Releases，无历史正式版本；v1→v2 同临时签名升级保留 `firstInstallTime` 与数据；默认降级被系统拒绝 |
| Release 核心冒烟 | 24 项 | **PARTIAL PASS（临时测试签名 Release）** | 冷启动/本地视频导入/预览/样式/保存恢复/原声合成/相册/作品/任务/返回/进程重启/深色/AI 停用状态 PASS；LRC 导入（Release 无入口）、画面区域、片段、多片段、取消/锁屏/恢复、AI 读取、大字体 NOT TESTED |
| Release 媒体质量 | Release 实际导出 + ffprobe/ffmpeg | **PARTIAL PASS** | 6s 1080p30 原声合成 180 帧/ffmpeg 全量解码/PTS 单调/相册/任务/无重复 PASS；30s 纯弹幕/3m 原声/1080p60/多片段/下载素材/AI 片段 NOT TESTED（Debug 证据 RELEASE-04/05 单列） |
| GitHub Release 工作流 | 触发/环境/Secret/清理/验证/不自动发布 | **PASS（审计与安全整改）；NOT TESTED（真实运行）** | `workflow_dispatch`+`release-signing`+Secrets+版本校验+验证；新增 `always()` 临时 keystore 清理；远端 Environment 未配置、未触发真实运行 |
| 发布质量缺陷 | 缺陷登记与整改 | **PASS（2 项已修复）** | D-R06-01 README 入口说明修正；D-R06-02 工作流清理步骤；无生产构建/渲染/持久化缺陷 |

## 2. 最终结论

1. **正式签名与正式 Release Candidate：BLOCKED（#116）**。未生成正式签名 RC、未获得正式 APK/AAB、未完成正式签名安装/升级与正式签名下 R8/媒体验收；不得使用临时测试签名产物替代。
2. **无需私密资料的全部可执行工作已完成**：配置审计、6 类签名门禁失败验证、临时测试签名 Release APK/AAB 构建与完整性验证、16KB 对齐检查、R8/Release 运行时与冒烟、临时签名全新安装与 v1→v2 覆盖升级机制、降级限制、Release 媒体实际导出与 ffmpeg 全量校验、工作流安全审计与整改，以及 2 项发布质量缺陷修复。
3. **正式发布判定：NO-GO / BLOCKED**（P0：#116 正式签名资料缺失；P1：正式 RC 产物/升级基线不存在、受保护 Environment/Secrets 未配置）。**不将整体状态改为 READY，不进入 FINAL 审计**，直到正式签名资料到位并重签构建正式 RC、完成剩余设备/媒体验证。
4. **#116 是否具备关闭条件：否**。关闭需要：所有者授权首次发布并提供正式密钥注入（含指纹/备份/版本号/渠道决策），基于确定发布提交生成正式签名 APK/AAB，完成正式签名全新安装/升级/核心冒烟/Release 媒体矩阵与发布工作流审批运行验证。
5. **可接受的已知限制/后续建议**：Release 不提供本地/直链 LRC 用户入口（产品范围，README 已对齐）；Release AI 默认关闭（真实付费沿用 RELEASE-05）；首次发布无历史正式升级基线（后续正式发布后建立）；AAB 设备安装与 16KB 设备运行需补充环境验证。

## 3. 进入 FINAL 审计的前置清单

- [ ] 所有者确认首次正式发布并授权/提供正式签名身份与正版 versionCode/versionName。
- [ ] 配置受保护 GitHub Environment `release-signing` 与 4 个 Secrets（或本地受控 `keystore.properties`）。
- [ ] 在确定发布提交上生成正式签名 APK/AAB；记录正式证书 SHA-256（与预期一致）、产物 SHA-256、mapping。
- [ ] 正式签名 RC 真机（至少一台真实品牌机 + 可选 API31/16KB 环境）安装、升级/首次安装、核心冒烟、完整 Release 媒体矩阵与 16KB 设备运行验证。
- [ ] 审批并运行正式 Release 工作流（核验无 Secret 泄露、产物/验证摘要、清理临时 keystore）。
- [ ] 更新 `rc-delivery-checklist.md` 为正式值并完成回退演练检查。
