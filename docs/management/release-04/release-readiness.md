# RELEASE-04 发布门禁评估

- 评估日期：2026-12-22
- 基线：`origin/main` `d83f805`；分支 `fix/release-04-android-compatibility`
- 评估口径：仅客户端工程与设备证据；不包含 RELEASE-03 服务端、RELEASE-05 真实 AI、正式签名独立门禁的结论；**不擅自将整体正式发布状态改为 READY**。

## 1. 门禁矩阵

| 门禁 | 验收重点 | 本轮结论 | 依据 / 说明 |
| --- | --- | --- | --- |
| Android 基础功能 | 核心业务、构建、JVM 测试 | **PASS** | 147 类 / 1139 用例 0/0/0；Debug/AndroidTest 构建成功；lintDebug/lintRelease 0 errors |
| 多机型兼容 | 华为、OPPO、iQOO、Android API 矩阵 | **FAIL（未完成）** | OPPO PGFM10 Android 16/API 36 当前主线 246 项真机通过；HUAWEI/iQOO/API 28/29/33/35/API 36 模拟器未测 → 矩阵不完整，非功能失败 |
| 长视频稳定性 | 30/60/120/180 分钟 | **PASS WITH NOTES** | OPPO 前台 30s/3m 1080p 合成/10m 1080p/30m 720p PASS（3.1–3.3×，无热限制/OOM，ffmpeg 全量解码通过）；30m 1080p 合成与 60/120/180m、1080p60 NOT TESTED |
| 回放下载 | 网络、恢复、真实媒体 | **PASS WITH NOTES / EXTERNAL BLOCKED** | 本地真实 HLS 13+1 项 + 网络矩阵 11 项 + 强杀恢复 PASS；外部真实供应商链路 BLOCKED；100MB+ 单文件压力 NOT TESTED；H09 边界保留 |
| 旧版本升级 | 项目、模板、配置、AI 快照覆盖升级 | **BLOCKED** | 仓库 0 tags / 无历史 APK，旧 APK 覆盖矩阵 NOT TESTED；同测试签名覆盖安装 firstInstallTime 保持、数据保留 PASS；正式签名升级 BLOCKED（#116） |
| 前台导出 | 四种类型及生命周期 | **PASS WITH NOTES** | 四类导出真机/Compose/JVM 覆盖；前台准入/常亮/取消/中断/不自动重编/无重复发布/资源释放通过；分屏/真实 FGS 注入/人工组合 NOT TESTED |
| 媒体质量 | 音视频、时间戳、全量解码 | **PASS** | 4 个代表产物 ffmpeg 全量解码 OK、帧数精确、PTS 单调、无黑段；AI 片段与门禁/校验器 41+1 项设备通过 |
| 无障碍 | 字体、语义、焦点、真实读屏 | **PASS WITH NOTES / 人工 NOT TESTED** | 390dp×字体×深浅色、横屏、权限、语义 21 项 + 主回归相关用例 PASS；真实 TalkBack/输入法/系统权限弹窗人工 NOT TESTED |
| 第三方兼容 | 相册、播放器、剪映 | **PARTIAL / NOT TESTED** | 相册发布/读取/清理/权限恢复 PASS；系统播放器与剪映人工导入/抠图/二次导出 NOT TESTED（提供步骤） |
| 历史问题 #5 | 全部遗留 | **NOT CLOSED** | 本轮补齐当前位置的持久化/README/本地回放/长视频代表场景证据；外部回放、多设备、超长真机、连续多轮脚本、V02.1、Phase 1–11 全量审计、正式签名仍阻塞 |
| 正式签名 | #116 | **BLOCKED（独立门禁）** | 无签名资料；未生成正式 RC，未验证正式签名升级 |
| 真实 AI | 待 RELEASE-05 授权 | **OUT OF SCOPE** | Fake AI 路径 5 项设备通过；真实付费调用 0 元 |
| 服务端发布 | RELEASE-03 独立负责 | **OUT OF SCOPE** | 本轮未修改服务端代码/配置 |

## 2. 结论

1. **客户端已通过的门禁**：Android 基础功能、媒体质量；前台导出、长视频、回放本地链路、无障碍自动化达到 PASS WITH NOTES；OPPO PGFM10 Android 16/API 36 当前主线构建完成 246 项真机验证（含 30m 导出与宿主机全量解码）。
2. **仍然影响正式发布的问题**：正式签名资料缺失（#116，P0 门禁）；多品牌设备矩阵不完整（B-02）；外部真实回放链路未验证（B-03）；历史 Issue #5 尚未满足关闭条件。
3. **仅为设备/外部环境缺失**：HUAWEI/iQOO 设备、API 28–36 模拟器、已授权回放源、剪映/TalkBack 人工验收条件、RELEASE-05 授权。
4. **可由项目所有者接受为已知限制**：仅前台导出、后台/锁屏 OEM 冻结时不保证继续生成（安全停止并提示重试）；H09 同 URL 内容原地替换边界；Debug 默认 Fake AI。
5. **必须继续修复/补齐**：正式签名资料与正式 RC 验证；多品牌设备与 API 覆盖；历史 Issue #5 阻塞项；剪映/TalkBack/输入法人工验收；外部真实回放授权源验证；60 分钟以上真机长视频与连续多轮导出专项。
6. **需要后续专项**：RELEASE-03 服务端/运维（独立）、RELEASE-05 真实 AI 联调与计费核对、RELEASE-06 正式签名验收。

**整体正式发布判定：保持 BLOCKED / NO-GO（未达 READY）**。本轮为 OPPO PGFM10 当前主线构建补齐了兼容性、长视频、持久化与媒体质量证据，并修复了两项设备测试问题；不改变正式签名门禁与整体发布状态。
