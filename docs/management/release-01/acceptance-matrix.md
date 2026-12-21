# RELEASE-01 统一验收矩阵

日期：2026-12-20 ~ 2026-12-21（CST）
说明：状态口径 PASS / PASS WITH NOTES / FAIL / BLOCKED / N/A；`BLOCKED` 表示因设备、环境、授权或素材缺失无法完成，不代表通过；`PASS WITH NOTES` 表示通过但有明确非阻塞限制。设备默认 HUAWEI NOH-AN00 / Android 12 / API 31（唯一可用真机）。证据路径相对 `docs/management/release-01/`。

| 验收编号 | 模块 | 测试场景 | 设备 | 输入素材 | 预期结果 | 实际结果 | 状态 | 证据路径 | 对应 Issue | 是否阻塞发布 |
|---|---|---|---|---|---|---|---|---|---|---|
| A01 | 基线 | Android 工作分支基于最新 main | 宿主机 | `origin/main` @ f5e303c | 分支干净、基线固定 | `release/release-01-quality-gate` 自 origin/main 创建；提交见 PR | PASS | git log / PR | — | 否 |
| A02 | 基线 | Backend main 与 CI | 宿主机 | Backend `c3fc00c` | 与正式版本一致、CI 成功 | main 与 PR #7 合并一致；CI run 50630699837 success；本地 pytest 778 passed | PASS | logs/backend-pytest.log | #121 #122 | 否 |
| A03 | 构建 | 全量 JVM 单元测试 | 宿主机 | 最终分支源码 | 0 失败/0 跳过 | **850 passed / 0 failed / 0 errors / 0 skipped**（新增 Mp4PresentationDurationTest 6 项、OutputSpecPresentationTest +1 项） | PASS | logs/final-gate-gradle.log | — | 否 |
| A04 | 构建 | Debug 与 AndroidTest APK | 宿主机 | 最终分支源码 | 构建成功 | 构建成功（基线 13m5s；最终分支增量构建成功） | PASS | logs/final-gate-gradle.log | — | 否 |
| A05 | 构建 | Android Lint | 宿主机 | 最终分支源码 | 0 error | 0 errors / 124 warnings / 1 hint | PASS | logs/final-gate-gradle.log | — | 否 |
| A06 | Release | Release 构建（无签名） | 宿主机 | 最终分支源码 | 可产出未签名 APK | BUILD SUCCESSFUL；`app-release-unsigned.apk` SHA-256 `6924f5787bc5d3e8ae2d20241e43990a2065d75f383c4d0aff2739dda781b543`（44,696,034 B） | PASS WITH NOTES（未签名） | logs/final-gate-gradle.log、logs/release-audit.txt | #116 | 否 |
| A07 | Release | 包名/版本/SDK/ABI/权限/明文/备份/R8 审计 | 宿主机 | Release APK | 符合发布约束 | applicationId/version 未改；min28/target37；arm64+armeabi-v7a；cleartext=false/allowBackup=false；R8 mapping 存在 | PASS | logs/release-audit.txt | #117（已修） | 否 |
| A08 | Release | 正式签名 RC 可安装/升级 | NOH-AN00 | Release APK | 可验证签名并安装升级 | 无 keystore；`apksigner verify` DOES NOT VERIFY；未创建替代密钥 | BLOCKED | logs/release-audit.txt | #116 | 是（正式发布） |
| A09 | CI | GitHub Android CI（PR） | GitHub Actions | 分支代码提交 | 成功 | PR run 50649546152 success（5m27s）；push run 50649525369 success（5m0s） | PASS | PR checks | — | 否 |
| B01 | UX06 | 首页/首次启动/空态/最近项目 | NOH-AN00 | Debug 最终 APK | 信息层级清晰、无遮挡 | 正常；空态文案与入口可达；截图 01/41 | PASS | screenshots/01-home.png、41 | — | 否 |
| B02 | UX06 | 新建项目 Bottom Sheet 与本地视频导入 | NOH-AN00 | `muke_real_4min.mp4`、`muke-real-4min-editlist.mp4` | 弹层/选择器/导入流程清晰 | 弹层主按钮在窗口内、可导入本地视频；截图 02/05 | PASS | screenshots/02-import.png、05 | — | 否 |
| B03 | UX06 | 编辑器四工具栏（样式/视频/画面/时间） | NOH-AN00 | 本地视频项目 | 面板信息完整、切换正常 | 样式预设/视频信息/画面背景/时间区间显示正常；截图 05/11/12/13 | PASS | screenshots/11–13 | — | 否 |
| B04 | UX06 | 输出规格浮层与锁定说明修复 | NOH-AN00 | 有视频无弹幕项目 | 正确区分锁定原因 | 修复前显示「导入可用视频后…」；修复后显示「当前项目没有弹幕，仅支持完整合成。」；JVM 单测通过 | PASS | screenshots/14、screenshots/45；OutputSpecPresentationTest | #125 | 否 |
| B05 | UX06 | 全屏预览/播放控制/底部导航 | NOH-AN00 | 本地视频项目 | 预览与操作可用 | 全屏预览、播放/拖动/回到样式正常；截图 16 | PASS | screenshots/16 | — | 否 |
| B06 | UX06 | 导出确认、生成进度、导出完成 | NOH-AN00 | 0–5s 1080p | 流程可达、状态正确 | 确认弹窗展示区间/规格；99% 封装与成功页正常；截图 19–21 | PASS | screenshots/19–21 | — | 否 |
| B07 | UX06 | 作品历史、失效记录、详情播放 | NOH-AN00 | 3 个导出作品 | 分组/删除/播放可达 | 已完成与失效分组正常；详情播放打开并收起预览；截图 22/52 | PASS | screenshots/22、52 | — | 否 |
| B08 | UX06 | 设置首页、深色/浅色/跟随系统 | NOH-AN00 | 主题切换 | 对比度与层级正常 | 深浅主题均正常；截图 23/31/32 | PASS | screenshots/23、31、32 | — | 否 |
| B09 | UX06 | 默认弹幕样式/默认画面/默认导出设置 | NOH-AN00 | UX-06 职责统一 | 默认画面唯一编辑入口、导出只读摘要 | 摘要同步与显式保存正确；Ux06SettingsTest/OutputSettingsTest 通过；测试使用真实偏好快照并在 finally 恢复，不写固定默认值；截图 24–26 | PASS | screenshots/24–26；logs/instr-ui2.log、instr-review-fix.log | #126 | 否 |
| B10 | UX06 | 存储管理/保存文件夹/封面缓存 | NOH-AN00 | 文件夹输入 | 合法校验与保存 | 非法路径禁用、合法保存并同步摘要；截图 27；OutputSettingsTest（含非默认配置与失败恢复用例）通过 | PASS | screenshots/27；logs/instr-review-fix.log | #126 | 否 |
| B11 | UX06 | 我的模板与自定义模板编辑器 | NOH-AN00 | 空态与进入编辑器 | 空态说明与编辑入口可达 | 模板空态/编辑器提示正常；截图 03/42；MyTemplates/CustomTemplate 测试通过 | PASS | screenshots/03、42 | — | 否 |
| B12 | UX06 | AI 登录/设置/授权/进度/结果/不可用态 | NOH-AN00 | Debug Fake 数据 | 门禁与失败态清晰、不真实付费 | 素材确认/授权禁用/部分失败/高光不可用/弹幕未授权态均正常；截图 28、33、35–40；为 Fake 数据非真实云端结果 | PASS WITH NOTES（Fake/非付费范围） | screenshots/28、33、35–40 | #120 | 否 |
| B13 | UX06 | 360dp/1.3 字体/浅色/无障碍可点击标签 | NOH-AN00 | Compose 测试夹具 | 操作可达、可朗读 | Ux06SettingsTest 窄屏用例通过；ImportScreenAccessibilityTest 从真实活跃项目草稿读取比例并精确断言朗读内容包含「· 预期比例」，保留项目名与编辑时间断言 | PASS WITH NOTES（未逐页 TalkBack 人工审阅） | logs/instr-ui2.log、instr-postfix2.log、instr-review-fix.log | #126 | 否 |
| B14 | UX06 | 长文件名/长模板名/截断/键盘/横竖屏 | NOH-AN00 | 长名称夹具与主要页面 | 不溢出、不遮挡 | 主要页面手工走查无截断；MyTemplates 长名、导入软键盘弹层等自动化通过；未逐页横屏人工审阅 | PASS WITH NOTES | screenshots/01–53；logs/instr-ui2.log | — | 否 |
| B15 | UX06 | 修复前后对照（edit-list 时长/模式文案） | NOH-AN00 | 真实 edit-list 回放、无弹幕视频项目 | 修复后行为与文案正确 | `00:04:01.604`→`00:04:00.004`；越界终点被拒绝；文案修复；截图 13/43/44/14 | PASS | screenshots/13、14、43、44 | #124 #125 | 否 |
| C01 | Phase10.5 | 主性能设备 iQOO Neo 10 核心矩阵 | iQOO Neo 10 | long_30m 等 | 3 轮中位数 | 设备未连接，无法执行 | BLOCKED | — | #5 | 是（正式发布条件） |
| C02 | Phase10.5 | 视频合成 720P/30FPS/1 分钟 | NOH-AN00 | long_30m | ≥1.5× | 3 轮 15.490/16.765/17.368s，中位 16.765s，3.579×，1800 帧 | PASS | performance/composition-performance-matrix.csv | — | 否 |
| C03 | Phase10.5 | 视频合成 720P/30FPS/5 分钟 | NOH-AN00 | long_30m | ≥1.5× | 3 轮 103.534/69.707/98.340s，中位 98.340s，3.051×，9000 帧；组内波动大 | PASS WITH NOTES | performance/composition-performance-matrix.csv | — | 否 |
| C04 | Phase10.5 | 视频合成 1080P/30FPS/1 分钟 | NOH-AN00 | long_30m | ≥1.0× | 3 轮 25.557/25.372/25.220s，中位 25.372s，2.365×，1800 帧 | PASS | performance/composition-performance-matrix.csv | — | 否 |
| C05 | Phase10.5 | 视频合成 1080P/30FPS/5 分钟 | NOH-AN00 | long_30m | ≥1.0× | 3 轮 144.140/133.275/135.473s，中位 135.473s，2.214×，9000 帧 | PASS | performance/composition-performance-matrix.csv | — | 否 |
| C06 | Phase10.5 | 视频合成 720P/30FPS/30 分钟 | NOH-AN00 | long_30m | 长时可用、≥1.5× | 1 轮 462.148s，3.895×，54000 帧，65.9MB；单轮非 3 轮中位；产物质量/解码/标记同步见 C20 | PASS WITH NOTES | performance/composition-performance-matrix.csv；media/long-video-verification.txt | — | 否 |
| C07 | Phase10.5 | 视频合成 1080P/30FPS/30 分钟 | NOH-AN00 | long_30m | 长时可用、≥1.0× | 1 轮 740.132s，2.432×，54000 帧，66.8MB；单轮；产物质量/解码/标记同步见 C20 | PASS WITH NOTES | performance/composition-performance-matrix.csv；media/long-video-verification.txt | — | 否 |
| C08 | Phase10.5 | 纯弹幕 720P/30FPS/1 分钟 | NOH-AN00 | Media3DanmuBenchmark early | 3 轮中位数 | 3 轮 12,924/12,070/12,213ms，中位 12,213ms，4.913×，1800 帧 | PASS | performance/puredanmu-performance-matrix.csv | — | 否 |
| C09 | Phase10.5 | 纯弹幕 720P/30FPS/5 分钟 | NOH-AN00 | early/five | 3 轮中位数 | 3 轮 59,097/59,354/59,114ms，中位 59,114ms，5.075×，9000 帧 | PASS | performance/puredanmu-performance-matrix.csv | — | 否 |
| C10 | Phase10.5 | 纯弹幕 720P/30FPS/30 分钟 | NOH-AN00 | long | 长时可用 | 1 轮 379,892ms，4.738×，54000 帧，219.4MB；性能/帧数指标有效，基准产物测试后删除未留存，FFmpeg 完整解码与标记同步 **NOT VERIFIED**（纳入后续主设备验收） | PASS WITH NOTES（单轮；仅性能指标） | performance/puredanmu-performance-matrix.csv | — | 否 |
| C11 | Phase10.5 | 纯弹幕 1080P/30FPS/1 分钟 | NOH-AN00 | early | 3 轮中位数 | 3 轮 25,715/23,503/23,511ms，中位 23,511ms，2.552×，1800 帧 | PASS | performance/puredanmu-performance-matrix.csv | — | 否 |
| C12 | Phase10.5 | 纯弹幕 1080P/30FPS/5 分钟 | NOH-AN00 | five | 3 轮中位数 | 3 轮 115,585/131,287/150,694ms，中位 131,287ms，2.285×，9000 帧 | PASS | performance/puredanmu-performance-matrix.csv | — | 否 |
| C13 | Phase10.5 | 纯弹幕 1080P/30FPS/30 分钟 | NOH-AN00 | long | 长时可用 | 1 轮 715,426ms，2.516×，54000 帧，326.5MB；性能/帧数指标有效，基准产物测试后删除未留存，FFmpeg 完整解码与标记同步 **NOT VERIFIED**（纳入后续主设备验收） | PASS WITH NOTES（单轮；仅性能指标） | performance/puredanmu-performance-matrix.csv | — | 否 |
| C14 | Phase10.5 | 短视频输出质量：容器/编码/分辨率/帧率/时长/音轨/解码 | NOH-AN00 + 宿主机 | 3 个新导出（5s 合成、edit-list 尾部 4s 合成、25s 纯弹幕） | ffprobe 与完整解码通过 | 3 个短视频导出 H.264/AAC 规格正确、FFmpeg 完整解码 PASS（`-xerror`）；本行仅覆盖短视频产物，长视频另见 C20 | PASS | media/ffprobe-verification.txt、sha256sums.txt | — | 否 |
| C15 | Phase10.5 | 兼容性矩阵（竖屏/横屏/旋转/VFR/AAC/无音轨/MP3/HDR/长视频/中段） | NOH-AN00 | Phase10.5 夹具 | 规格与门禁正确 | 9 项媒体测试类通过；HDR 无夹具真机 NOT TESTED（策略明确拒绝） | PASS WITH NOTES | logs/instr-media1.log、instr-media2.log、instr-postfix1.log | — | 否 |
| C16 | Phase10.5 | 长源随机 Seek/非零起点/裁剪边界 | NOH-AN00 | 夹具与样片 | 取帧与时间映射准确 | ExoVideoPlayerTest、ExportEngineParityTest non-zero、VideoRegionExportTest、ExportRangeTest 全量通过 | PASS | logs/instr-postfix1.log、instr-media2.log、instr-media4.log | — | 否 |
| C17 | Phase10.5 | 弹幕渲染回归（背景/模板/文字格式/emoji/中文/长弹幕/高密度/偏移/区间/草稿/预览一致） | NOH-AN00 | sample.lrc + 夹具 | 渲染与时间轴正确 | sample.lrc 1080p 25s 导出抽帧验证中文/emoji/顺序；相关自动化全通过；未做真实新直播样本与逐帧全样式人工审阅 | PASS WITH NOTES | media/puredanmu-sample-15s.png、19s.png；logs/instr-media1.log | — | 否 |
| C18 | Phase10.5 | 性能修复原则（无重复解码/资源释放/无回退） | NOH-AN00 | — | 无新性能问题 | 未改 Media3/编码链路；重复导出/取消/释放测试通过；无新缺陷 | PASS WITH NOTES | performance/、logs/ | — | 否 |
| C19 | Phase10.5 | G3/G4 edit-list 时长差异修复与兼容性 | NOH-AN00 + JVM | muke-real-4min-editlist.mp4、editlist_trim.mp4 | 展示时长 ≤ 可播放边界、越界拒绝、旧草稿/旧指纹/relink/重复导入兼容 | 新导入 240.004s；越界输入拒绝；尾部 4.004s 导出 121 帧/4.033s，解码 PASS；旧记录 verify/lease/按来源复用按 mvhd 惰性纠正并保留 ID/指纹/草稿，越界旧草稿被解析拒绝；非 MP4/无 mvhd 保持回退；等值指纹/展示时长合法；JVM 6 项 + 真机 6 项通过 | PASS | screenshots/43–45；logs/instr-postfix1.log、instr-review-mp4.log | #124 | 否 |
| C20 | Phase10.5 | 30 分钟长视频产物质量：720P/1080P 各 1 轮 | NOH-AN00 + 宿主机 | r01_720_30mr1 / r01_1080_30mr1（long_30m 合成产物） | FFmpeg 完整解码、轨道/实际时长、可获得的音画同步与累计漂移 | 两产物均 54000 帧/1799.999933s（H.264 1280×720 / 1920×1080 30fps）+ AAC 1799.987710s；`ffmpeg -xerror -f null` 解码 exit=0（12s/37s）；12 个夹具红闪+音频脉冲标记全部定位，flash 最大误差 0.067ms（0.002 帧）、pulse 0.043ms、音画最大偏差 0.078ms、1795s 累计变化 <0.1ms（<0.01 帧） | PASS WITH NOTES（合成压力夹具、单轮、各分辨率 1 轮；不代表真实直播/弹幕逐帧/主设备性能；纯弹幕长产物未留存未验证） | media/long-video-verification.txt；performance/composition-performance-matrix.csv | — | 否 |
| D01 | 异常恢复 | 导出取消与清理 | NOH-AN00 | 导出计划 | 快速终止、无残留 | 取消到达终态（≤3s）且无残留产物；自动化通过 | PASS | logs/instr-coordinator-methods.log、instr-media4.log | — | 否 |
| D02 | 异常恢复 | 导出中杀进程恢复 | NOH-AN00 | 120s 导出 | 标记 Interrupted、可重新导出 | phase1 预期崩溃；phase2 恢复 Interrupted 且新导出成功 | PASS | logs/kill-phase1.log、kill-phase2.log | — | 否 |
| D03 | 异常恢复 | 导出中前台/熄屏/切后台 | NOH-AN00 | 90s 导出 | 前台服务持续推进 | 前台可见导出通过；`exportKeepsProgressingWhileScreenOff` 单独运行 OK（195.861s，设备 suspend 拉长），批量无可见前台时被 HarmonyOS 冻结导致失败/挂起；后台/熄屏导出受限，产品文案提示保持前台与屏幕常亮，已建 #129 跟踪绕行与后续改进 | PASS WITH NOTES（前台 PASS；后台/熄屏受限） | logs/instr-screenoff.log；evidence/device-test-summary.txt | #129 | 否 |
| D04 | 异常恢复 | 存储空间不足 | NOH-AN00 | JVM/等价 | 明确失败提示、不损坏 | JVM ENOSPC 分类通过；真实 ENOSPC 未注入 | PASS WITH NOTES | logs/final-gate-gradle.log | — | 否 |
| D05 | 异常恢复 | 内存压力/重复导出资源有界 | NOH-AN00 | 连续导出 3 轮 | FD/线程/PSS 有界 | `repeatedExportsKeepResourcesBounded` 通过；历史 10 轮无线性泄漏 | PASS | logs/instr-coordinator-methods.log | — | 否 |
| D06 | 异常恢复 | 权限失效/源文件删除 | NOH-AN00 | 夹具/Relink | 提示重授权/重新选择 | RelinkSheetTest 等通过；真机撤销权限/删除未注入 | PASS WITH NOTES | logs/instr-ui3.log | — | 否 |
| D07 | 异常恢复 | 源文件损坏/产物校验失败 | NOH-AN00 | 损坏/错误规格夹具 | 安全失败、不发布 | ExportArtifactVerifierTest 9/9 fail-closed | PASS | logs/instr-media1.log | — | 否 |
| D08 | 异常恢复 | 重复点击/失败重试/批量部分失败 | NOH-AN00 | 导出/AI 批次 | 防重、仅重试失败项 | duplicateSubmit、GateTest 11/11、AiClipBatchExport 4/4 通过 | PASS | logs/instr-coordinator-methods.log、instr-ai-device.log | — | 否 |
| D09 | 异常恢复 | App 重启草稿/AI 任务恢复 | NOH-AN00 | 冷启动 | 状态一致 | 冷启动恢复最近项目与 0–5s 区间；ProjectDraftStoreRecovery 5/5；AI 恢复测试通过 | PASS | screenshots/41；logs/instr-media1.log、instr-ai-device.log | — | 否 |
| D10 | 异常恢复 | 网络超时/登录失效/账号隔离 | NOH-AN00 | Fake API | 有限重试/明确错误/清空旧账号 | AiWorkspace/Ai02 测试覆盖过期、失败恢复、切换清空；非真实网络故障 | PASS WITH NOTES | logs/instr-ai-ui.log、instr-ai-device.log | #120 | 否 |
| D11 | 异常恢复 | 下载中断网/断点续传 | 宿主机/NOH | JVM/历史 | 可续传/清理 | 全量 JVM 覆盖；ReplayDownloadSmokeTest 依赖真实外网未跑完，未计通过 | PASS WITH NOTES | logs/final-gate-gradle.log | — | 否 |
| E01 | AI | 服务能力门禁（#120） | NOH-AN00 | Fake capabilities | 上传/分析/高光/重新推荐分别展示 | AiServiceSettingsScreenTest 2/2 与 JVM 通过；关闭重新推荐文案正确 | PASS | logs/instr-ai-ui.log、instr-postfix2.log | #120 | 否 |
| E02 | AI | AI-01 音频提取/上传授权/取消/失败恢复 | NOH-AN00 | 夹具/脚本化 API | 状态机与门禁正确 | MediaExtractorAudioExtractorTest、AiWorkspace/Ai02 测试通过；未上传真实音频 | PASS | logs/instr-postfix1.log、instr-ai-ui.log | — | 否 |
| E03 | AI | AI-02 任务进度/部分失败/重试/缓存/恢复 | NOH-AN00 | 脚本化 Mock | 结果与异常处理正确 | AiWorkspaceScreenTest 26、Ai02CacheAndAccount 4、Ai02Recovery 等通过；手工走查部分失败态 | PASS | logs/instr-ai-ui.log、instr-ai-device.log | — | 否 |
| E04 | AI | AI-03 高光审核/编辑/预览/D2/批量/取消/强杀/同步 | NOH-AN00 | 本地夹具 + drift_30s | 非付费完整闭环通过 | Ai03CloseoutDeviceTest、AiClipBatchExportDeviceTest 4 场景、Ai02PreviewDeviceTest 7 项、AiClipRecovery 通过 | PASS | logs/instr-ai-device.log；../ai-int/AI-CLOSEOUT-acceptance-report.md | #111（边缘竞态） | 否 |
| E05 | AI | 真实云端高光正例闭环 | 正式环境 | 真实任务 | 多高光候选→审核→导出 | 唯一真实任务 0 高光；付费关闭；本轮不调用真实付费服务 | BLOCKED | ../ai-int/AI-CLOSEOUT-acceptance-report.md | AI-CLOSEOUT 观察项 | 否（付费关闭）；如开放付费则阻塞 |
| E06 | AI | 真实 ASR/LLM 分析质量 | 正式环境 | 真实音频 | 真实转写/总结质量 | 未执行真实付费调用；不以 Mock 结果替代 | BLOCKED | ../ai-int/AI-CLOSEOUT-acceptance-report.md | — | 否（付费关闭） |
| E07 | AI | Backend 清理/迟到 PUT/Worker 重启/迁移兼容回归 | 宿主机 | 隔离 SQLite/Mock OSS | 清理不循环、可恢复 | 全量 778 passed；定向 11 passed；#121/#122 已关闭 | PASS | logs/backend-pytest.log | #121 #122 | 否 |
| E08 | AI | AI-CLOSEOUT 文档归档 | 文档 | 合并/部署证据 | 统一归档且结论不变 | 已更新 AI-CLOSEOUT §12；结论保持 PASS WITH NOTES | PASS | ../ai-int/AI-CLOSEOUT-acceptance-report.md §12 | — | 否 |
| F01 | 相册/剪映 | 纯弹幕 1080P 25s 无音轨 | NOH-AN00 | sample.lrc | 相册可播、剪映可导入 | MediaStore 登记成功；剪映显示 1080P/00:25、播放显示中文 emoji、无音轨条 | PASS | screenshots/47、50、51；media/export-puredanmu-sample.mp4 | — | 否 |
| F02 | 相册/剪映 | 合成 1080P 5s 横屏带音轨 | NOH-AN00 | muke_real_4min.mp4 | 保存相册、播放与规格正确 | ffprobe/解码 PASS；MediaStore 5039ms/1920×1080；结果页预览正常 | PASS | screenshots/19–21；media/export-composition-5s.mp4 | — | 否 |
| F03 | 相册/剪映 | 合成 1080P edit-list 尾部 4.004s 带音轨 | NOH-AN00 | muke-real-4min-editlist.mp4 | 相册/剪映认同规格与时间轴 | MediaStore 4033ms；作品详情播放；剪映显示 1080P/00:04、画面缩略图与原声可用 | PASS | screenshots/45、52、53；media/export-editlist-tail.mp4 | #124 | 否 |
| F04 | 相册/剪映 | 竖屏 720P/横屏 720P/AI 高光导出兼容 | NOH-AN00 | 历史同日产物 | 相册/剪映可用 | Phase10.5/AI-CLOSEOUT 同日真机证据（含高光 4s 剪映导入）；本轮未全部重新导出 | PASS WITH NOTES | ../ai-int/AI-CLOSEOUT-acceptance-report.md；../release/PHASE10-5-MEDIA-RELEASE-ACCEPTANCE.md | — | 否 |
| F05 | 相册/剪映 | 系统相册独立浏览与大文件剪映预览/再导出 | NOH-AN00 | 轮次产物 | 系统相册/剪映正常 | 本轮以 MediaStore 查询+应用内播放+剪映导入替代系统相册手工浏览（AI-CLOSEOUT 同日已人工验证）；未做剪映再导出 | PASS WITH NOTES | screenshots/50–53；../ai-int/AI-CLOSEOUT-acceptance-report.md §3 | — | 否 |
| G01 | Release/安全 | applicationId/versionName/versionCode/minSdk/targetSdk/ABI | 宿主机 | Release APK | 未被修改 | com.pockt48.lrc_to_cc_video / 1.0 / 1 / 28 / 37 / arm64-v8a+armeabi-v7a | PASS | logs/release-audit.txt | — | 否 |
| G02 | Release/安全 | Manifest 权限/前台服务声明 | 宿主机 | Release APK | 最小必要、类型正确 | 权限清单与前台服务 dataSync/mediaProcessing 类型声明正常，服务 exported=false | PASS | logs/release-audit.txt | — | 否 |
| G03 | Release/安全 | 网络安全配置与备份规则 | 宿主机 | Release APK | 禁止明文、不云备份 | usesCleartextTraffic=false；networkSecurityConfig 拒绝明文；allowBackup=false；备份/提取规则排除全部本机数据 | PASS | logs/release-audit.txt | #117（已修） | 否 |
| G04 | Release/安全 | R8/ProGuard/native/16KB 对齐 | 宿主机 | Release APK | 混淆可用、ABI 完整 | optimization.enable+R8 mapping 约 44MB；2 ABI 各 11 个 .so；历史 16KB 对齐证据沿用 | PASS | logs/release-audit.txt；../release/evidence/phase10-5/release-artifacts-audit.txt | — | 否 |
| G05 | Release/安全 | Debug 功能/测试入口/测试账号隔离 | 宿主机 | Release APK | 无调试入口进入正式包 | 无 DebugExportEngineReceiver/BootstrapRunner/B05PublishGate；AI_USE_FAKE=false；FakeAiRepository 类保留但不可达；无 Debug 横幅 | PASS WITH NOTES | logs/release-audit.txt | — | 否 |
| G06 | Release/安全 | 硬编码 Token/API Key/OSS AccessKey/签名 URL 扫描 | 宿主机 | 源码/资源/Release | 无真实密钥 | 未发现真实凭据；仅 Fake 占位 demo/example；无 OSS 长期密钥入 APK | PASS | logs/security-scan.txt | — | 否 |
| G07 | Release/安全 | Git 新增敏感内容扫描 | 宿主机 | 分支 diff | 无新增敏感信息 | 本轮 diff 无密钥/Token/设备序列号/用户隐私；历史 AI-CLOSEOUT 已披露项沿用 | PASS WITH NOTES | logs/security-scan.txt | ai-int 报告 §6 | 否 |
| G08 | Release/安全 | 正式服务配置与能力门禁 | 宿主机 | Release 构建参数 | 正式地址不硬编码、付费默认关闭 | Release 默认 AI_PRODUCTION_ENABLED=false、AI_USE_FAKE=false；未调用正式环境/付费；未修改生产配置 | PASS | logs/release-audit.txt | — | 否 |
