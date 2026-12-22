# RELEASE-04 验收矩阵汇总

状态口径：`PASS` / `FAIL` / `BLOCKED` / `NOT TESTED` / `OUT OF SCOPE`。执行载体：`JVM` / `Compose`（OPPO 真机 instrumentation）/ `OPPO 真机` / `历史证据` / `未执行`。

## 1. 专项 A：多机型与系统版本兼容

| 编号 | 验收项 | 执行载体 | 结果 | 证据/说明 |
| --- | --- | --- | --- | --- |
| A1 | 设备盘点（OPPO PGFM10 / Android 16 / API 36 / ColorOS V16.0.0） | OPPO 真机 | PASS | `device-inventory.md` |
| A2-HUAWEI | HUAWEI NOH-AN00 | 未执行 | NOT TESTED | 本轮未连接；历史 D3-04/UE/RELEASE-02 证据单列 |
| A2-iQOO | iQOO Neo 10 | 未执行 | NOT TESTED | 未连接 |
| A2-Pixel36 | Pixel API 36 模拟器 | 未执行 | BLOCKED | 本机无 API 36 镜像 |
| A2-API28/29/33/35 | 其余 API 设备 | 未执行 | NOT TESTED | 无设备/模拟器 |
| A3 | 每台设备 20 项核心冒烟（安装/冷热启动/首页/新建/导入 LRC/预览/样式/视频/区域/剪辑/草稿/纯弹幕/原声合成/作品/任务中心/取消/恢复/Fake AI/进程恢复/主题） | OPPO 真机（自动化/真机） | PASS（自动化覆盖主路径） | 主回归 129 + 导出 41 + AI 1 + UI 21 + 持久化 36 + HLS 13 + H10 1 + 长视频 4；人工逐项点按 20 项见 `remaining-issues.md` |
| A4-存储/MediaStore/Scoped Storage | 分区存储、相册写入读取、权限 | OPPO 真机 | PASS（API 36 实测） | 导出批次、持久化批次、MediaStore 查询；API 28/29 未测 |
| A4-POST_NOTIFICATIONS/FGS | 通知权限、前台服务类型与限制 | OPPO 真机 + 代码审计 | PASS（使用路径）；真实系统 FGS 限制注入 NOT TESTED | Manifest `dataSync|mediaProcessing`；测试自动授权通知；`ReplayDownloadCoordinatorStartFailureTest` JVM |
| A4-EdgeToEdge/Insets/返回 | 系统返回、Edge-to-edge、状态栏/导航栏 Insets | OPPO 真机/Compose | PASS（自动化） | `D3OrientationDeviceTest`、主回归 UI 类；人工遍历 NOT TESTED |
| A4-文件选择器 | SAF 选择视频/图片、持久 URI 授权 | OPPO 真机（既有测试） | PASS（自动化） | `VideoAssetPanelTest`、持久化测试；人工文件选择器操作 NOT TESTED |
| A4-原生库/16KB | 16KB 页面支持 | 构建/配置审计 | PASS（FFmpegKit 16KB 变体 + Release 配置历史验证） | `app/build.gradle.kts` 使用 `ffmpeg-kit-lts-min-16kb`；未在 16KB 设备实测 |

## 2. 专项 B：真实回放下载与大文件

| 编号 | 验收项 | 执行载体 | 结果 | 证据 |
| --- | --- | --- | --- | --- |
| B1 | 测试边界（合法素材、本地 HTTP/HLS，无凭据/无生产上传） | — | PASS | `replay-large-file.md` |
| B2 | 外部真实回放链路 | 未执行 | BLOCKED | 无已授权真实回放源 |
| B3 | 大文件/异常分片/断流/取消/强杀恢复（本地真实 HLS） | OPPO 真机 | PASS（30s/60s 真实 HLS 全链路 + 11 项网络矩阵 + H10） | `RealHlsMediaDeviceTest` 13、H10 1、`ReplayNetworkMatrixDeviceTest` 11 |
| B3-100MB~1GB | 100/300/500MB/1GB 体积压力 | 未执行 | NOT TESTED | 需专项长时网络压力 |
| B4 | 分片复用/无效重取/不重复登记/不替换手动底片/无永久 Working/取消保留/无残留/可播放导出 | JVM + OPPO 真机 | PASS（H09 边界除外） | `replay-large-file.md`；H09 同 URL 内容替换为契约边界，不宣称解决 |

## 3. 专项 C：长视频与性能

| 编号 | 场景 | 执行载体 | 结果 |
| --- | --- | --- | --- |
| C01 | 30s 720p30 基础冒烟 | OPPO 真机 | PASS（9.164s，900 帧，2.25MB） |
| C02 | 3m 1080p30 原声合成 | OPPO 真机 | PASS（58.128s，5400 帧，35.87MB） |
| C03 | 10m 1080p30 持续编码 | OPPO 真机 | PASS（186.457s，18000 帧，128.48MB） |
| C04 | 30m 720p30 长时间运行 | OPPO 真机 | 见 `long-video-export.md`（本轮实测） |
| C05 | 30m 1080p30 完整合成 | 未执行 | NOT TESTED（超本轮时间/温控预算） |
| C06–C09 | 60/120/180 分钟 | 未执行 | NOT TESTED（JVM 覆盖帧数/PTS/时间上限边界；真机不完整编码） |
| C10–C11 | 1080p60 3m/10m | 未执行 | NOT TESTED（OPPO 编码器能力需另行验证；历史 Huawei 10m 1080p60 PASS） |
| C12–C13 | 多片段分别导出/合并导出 | OPPO 真机 + Compose/JVM | PASS（`Ue07ProjectExportDeviceTest`、`ExportClipTest`、`ExportArtifactVerifierTest` 等 41 项） |
| C14 | Fake AI 片段批量导出 | OPPO 真机 | PASS（`AiClipBatchExportDeviceTest` 4、`Ai03CloseoutDeviceTest` 1） |
| C3 | 性能监控（耗时/倍率/大小/PSS/Native/温度/热状态/存储/编码器） | OPPO 真机 + 宿主机采样 | PASS（采样见 `performance-stability.md`） |
| C4-多轮连续导出 | 同进程连续 10 次/5 次等专项 | 未编排 | NOT TESTED（本轮多次导出采样有界但非规定次数） |

## 4. 专项 D：前台导出与生命周期

| 编号 | 验收项 | 执行载体 | 结果 |
| --- | --- | --- | --- |
| D1 | 四种导出类型覆盖 | OPPO 真机 + Compose/JVM | PASS（矩阵见 `lifecycle-regression.md`） |
| D2 | 22 类系统行为逐格标记 | 见 `lifecycle-regression.md` §1 | PASS（自动化/真机）；分屏、真实系统权限弹窗、导出中人工切后台组合 NOT TESTED |
| D3 | 前台就绪才编码/常亮/安全中断/取消与系统中断区分/不自动重编/旧回调隔离/作品完整/无半成品/仅重试失败项/Unknown 先核对/无重复发布/无重复扣费/释放资源 | OPPO 真机 + JVM | PASS（`ExportWakeLockDeviceTest`、`ExportJournalTest`、`ExportCoordinatorGateTest`、`ExportArtifactVerifierTest`、`Ue07ProjectExportDeviceTest`、`AiClipBatchExportDeviceTest`） |
| D4 | OEM 差异（华为/OPPO/vivo/iQOO） | 仅 OPPO | 部分 PASS；其他 OEM NOT TESTED |

## 5. 专项 E：旧版本升级与迁移

| 编号 | 验收项 | 执行载体 | 结果 |
| --- | --- | --- | --- |
| E1 | 历史版本审计（0 tags、无历史 APK） | 仓库审计 | PASS（记录缺口） |
| E2 | 同测试签名覆盖升级（firstInstallTime 保持、数据保留、绕过恢复） | OPPO 真机 | PASS |
| E2-正式签名 | 正式签名覆盖升级 | 未执行 | BLOCKED（#116） |
| E3 | 旧版本中准备 E3 数据快照 | 未执行 | NOT TESTED（无旧 APK） |
| E4 | 升级后逐项数据完整性 | OPPO 真机自动化 + JVM | PASS（持久化/恢复/项目隔离 36 + 129 项中含项目恢复） |
| E5 | Android 运行时 org.json 持久化异常 | OPPO 真机（API 36） | PASS（36 项，含 null/truncate/emoji/长名称/重复迁移） |

## 6. 专项 F：真实媒体质量与第三方兼容

| 编号 | 验收项 | 执行载体 | 结果 |
| --- | --- | --- | --- |
| F1 | ffprobe/ffmpeg 全量检查（容器/编码/分辨率/帧率/帧数/PTS/DTS/重复/音频/同步/解码/黑段） | 宿主机 ffmpeg + OPPO 设备 | PASS（30s/3m/10m/30m 产物；见 `media-verification.md`） |
| F1-门禁 | VerifiedOutputRegistry / ExportArtifactVerifier / 24-25 FPS 门禁未被弱化 | JVM + OPPO 真机 | PASS（未改阈值；`ExportArtifactVerifierTest` 9 项、JVM 1139 全通过） |
| F2 | 系统相册识别/播放/拖动/首尾帧/分享/重命名/删除刷新 | OPPO 真机（发布/读取/清理/权限） + 人工 | 应用侧 PASS；系统相册播放/人工项 NOT TESTED |
| F3 | 剪映导入、抠图、合成、二次导出 | 未执行 | NOT TESTED（提供人工步骤；设备已安装 `com.lemon.lv`） |

## 7. 专项 G：UI、无障碍、输入法

| 编号 | 验收项 | 执行载体 | 结果 |
| --- | --- | --- | --- |
| G1 | 核心页面（19 类页面） | OPPO 真机 Compose 自动化 | PASS（主回归 129 + UI 21 覆盖主要页面） |
| G2 | 360/390dp、设备默认、横屏、分屏、字体 1.0/1.5/2.0、深浅色、长文本、空态、失败离线 | OPPO 真机 Compose | PASS（自动化）；分屏人工 NOT TESTED |
| G3 | 输入法专项（中英文、软键盘、横屏、大字体、焦点切换、返回键、重建未提交输入） | 未执行真机人工 | NOT TESTED（提供人工脚本） |
| G4 | 无障碍（语义/角色/名称/焦点/筛选状态/禁用原因/进度/错误/返回焦点） | OPPO 真机 Compose 语义 | PASS（自动化）；真实 TalkBack 语音听审 NOT TESTED（提供人工脚本） |

## 8. 专项 H：Issue #5 全量复核

| 编号 | 验收项 | 结果 |
| --- | --- | --- |
| H1–H12 | 历史问题逐项映射与执行结果 | 见 `historical-issue-5-review.md`；部分完成，保留 OPEN（阻塞项：外部回放、多品牌设备、超长真机编码、连续多轮脚本、V02.1、Phase 1–11 全量审计、正式签名） |

## 9. 专项 I：README 与用户说明

| 编号 | 验收项 | 结果 |
| --- | --- | --- |
| I1 | README 逐项与当前 UX 一致 | PASS（`readme-consistency.md`） |
| I2 | 清除后台导出/锁屏持续/未授权 AI/任务永久保留/未验证帧率/未提供入口等错误表述 | PASS |

## 10. 质量门禁

| 门禁 | 结果 |
| --- | --- |
| JVM 147 类 / 1139 tests | PASS（0/0/0） |
| 新增回归用例 | 本轮修改测试探针与竞态断言；未新增 JVM 用例（沿用 1139 基线）；新增设备测试通过 246 项 |
| Debug APK / AndroidTest APK 构建 | PASS |
| lintDebug / lintRelease | PASS（0 errors） |
| `git diff --check` | PASS（提交前核验） |
| 敏感数据/大型媒体入库 | 无（仅脱敏文本/小日志；MP4 不入库） |
