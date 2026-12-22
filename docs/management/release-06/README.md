# RELEASE-06：正式签名、Release 候选版本及安装升级验收

- 日期：2026-12-22（Asia/Shanghai）
- Android 仓库：`billjyc/pocket48-lrc-to-mp4-converter`
- 基线：`origin/main` `dc5b881`（PR #164 / RELEASE-05 已合入）；分支：`fix/release-06-signed-rc`；工作树：`/Users/xli62/AndroidStudioProjects/Lrctoccvideo-release-06`
- 关联 Issue：Refs #116、#5、#108、#100
- 结论：**正式签名仍缺失（#116 BLOCKED），未生成正式 Release Candidate**；已完成全部无需正式私钥的配置审计、签名门禁失败验证、**临时测试签名（明确非正式）** Release APK/AAB 构建、R8/原生库/16KB 对齐/模拟器安装升级/核心冒烟/媒体验证，并整改 2 项发布质量缺陷（README 过期入口说明、Release 工作流临时 keystore 清理）。

## 关键结论

| 项 | 结果 |
| --- | --- |
| 正式签名资料 | **缺失**：无 `keystore.properties`、无 `MUKE_RELEASE_*` 环境变量、无 keystore 文件、0 Tags/0 Releases、无历史正式证书指纹；未擅自创建正式密钥 |
| 正式 Release Candidate（APK/AAB） | **BLOCKED（#116）**；未签名/无正式 RC |
| 临时测试签名 Release 构建（非正式） | **BUILD SUCCESSFUL**：APK 46,471,874 B / AAB 24,412,831 B；临时测试证书 SHA-256 `4508c763...66061d`；明确**不得作为正式发布包** |
| 签名门禁负向验证 | 6 类失败注入全部按预期失败（缺失/不完整/keystore 不存在/alias 错误/口令错误/非法 versionCode/versionName），无 Debug 签名回退、无未签名回退 |
| 产物完整性 | APK v2 签名验证通过、zipalign `-P 16 -c 4` 通过、badging 核对一致、AAB jarsigner 验证通过、mapping.txt 347,052 行；`debuggable=false`、AI 默认关闭、无测试/Debug 组件 |
| 16KB 兼容 | APK/AAB 全部 22 个 `.so`（arm64-v8a 11 + armeabi-v7a 11）ZIP 对齐与 ELF LOAD p_align=16384 通过；**16KB 页面设备实际运行 NOT TESTED**（仅 API31 4KB 模拟器）；AAB→设备 APK 安装验证 NOT TESTED（bundletool 离线不可用） |
| R8/Release 运行时 | 在 API31 模拟器安装临时测试签名 Release：冷启动 1293ms，Hilt/Compose/DataStore/JSON/Media3/FFmpeg/前台服务/任务中心路径运行正常，无 ClassNotFound/NoSuchMethod/UnsatisfiedLink/IllegalAccess；JNI 媒体编码导出实际成功 |
| 安装与升级 | 模拟器干净首次安装成功；同临时测试签名 v1(code 1)→v2(code 2, 1.0.1) 覆盖安装成功，`firstInstallTime` 保持、项目/作品/任务/设置保留；无 `-d` 降级被 `INSTALL_FAILED_VERSION_DOWNGRADE` 拒绝；历史正式版本升级 **不适用/无历史正式 APK**，历史深迁移依赖 RELEASE-04/05 证据 |
| Release 核心冒烟 | 模拟器 Release：冷/热启动、导入本地视频、编辑器/样式切换/五面板、原声合成导出、作品/任务中心、进程强杀重启恢复、深色模式；**LRC 导入/视频区域/裁剪/多片段分别与合并/取消/锁屏中断在 Release 构建未逐项执行**（详见报告） |
| Release 媒体 | 实际导出 6s 1920×1080@30 完整合成 + AAC 原声：180 帧、ffmpeg 全量解码 OK、PTS 单调无重复、相册发布成功、任务记录成功；30s 720p 纯弹幕/3m 1080p 原声/多片段/1080p60/下载素材/AI 片段在 Release 构建 **NOT TESTED**（Debug 证据见 RELEASE-04/05，不冒充 Release 结果） |
| GitHub Release 工作流 | 仅 `workflow_dispatch` + 受保护 Environment + Secret 注入；远端当前 `environments=[]`、仓库 Secrets 名称不可见/为空 → 正式流水线未执行；已增加 `always()` 清理临时 keystore 步骤并验证 YAML |
| 发布阻塞 | 正式签名资料缺失（#116）为 P0 阻塞；生产签名历史/Play App Signing 关系未知；16KB 设备运行、AAB 设备安装、多品牌真机 Release 与完整 Release 媒体矩阵未验证 |
| 是否进入 FINAL 审计 | 否：正式签名到位并重签构建正式 RC、完成正式签名安装/升级与剩余设备/媒体验证后再进入 |

## 文档索引

| 文档 | 内容 |
| --- | --- |
| [baseline.md](baseline.md) | 基线、分支、工具链与前置 PR 状态 |
| [signing-audit.md](signing-audit.md) | 签名资料只读盘点、历史版本/证书/Play 签名审计、授权边界与场景判定 |
| [release-build.md](release-build.md) | Release 配置审查、合并 Manifest、签名门禁负向测试、临时测试签名构建记录 |
| [artifact-verification.md](artifact-verification.md) | APK/AAB 签名、zipalign、badging、哈希、权限/导出组件/网络安全配置核对 |
| [native-16kb-compatibility.md](native-16kb-compatibility.md) | 原生库 ABI、ZIP 对齐、ELF LOAD 16KB 对齐与 16KB 设备验证边界 |
| [r8-runtime-verification.md](r8-runtime-verification.md) | R8 配置、mapping、Release 运行时冒烟与崩溃日志检查 |
| [installation-upgrade.md](installation-upgrade.md) | 模拟器全新安装、v1→v2 临时签名覆盖升级、降级限制、OPPO 保护与历史版本边界 |
| [release-smoke-test.md](release-smoke-test.md) | Release 构建核心业务 24 项冒烟逐项状态 |
| [media-acceptance.md](media-acceptance.md) | Release 实际导出媒体验证、Debug 历史对照与缺口 |
| [github-release-workflow.md](github-release-workflow.md) | 工作流安全审计、远端环境/Secrets 核对、清理步骤整改 |
| [rc-delivery-checklist.md](rc-delivery-checklist.md) | RC 交付清单（当前为阻塞占位，正式资料到位后重签） |
| [rollback-plan.md](rollback-plan.md) | versionCode/数据兼容/同签名热修/降级与回退策略 |
| [defect-register.md](defect-register.md) | 本轮缺陷与观测（2 项文档/工作流安全整改 + 观测） |
| [test-results.md](test-results.md) | 本轮全部命令、统计与证据索引 |
| [remaining-issues.md](remaining-issues.md) | 阻塞项、未验证项与需所有者提供资料 |
| [release-readiness.md](release-readiness.md) | 发布门禁与最终建议 |
| `evidence/` | 脱敏构建/验证/签名门禁日志、模拟器截图、媒体校验摘要（不含私钥/口令/APK/AAB） |
