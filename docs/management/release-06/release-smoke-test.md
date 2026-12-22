# RELEASE-06 专项 G：Release 构建核心业务冒烟

- 日期：2026-12-22
- 构建：Release APK（临时测试签名，非正式 RC），`versionCode=1 / versionName=1.0`，安装于 AVD `ue04`（API 31，arm64-v8a）
- 说明：正式签名 RC 未生成；本表记录在**实际 Release 构建**上通过 UI/ADB 执行的真实结果；无法在 Release 构建上执行或环境不具备的项目明确标 `NOT TESTED`，不以 RELEASE-04/05 的 Debug/仪器化结果冒充 Release 结果（历史对照仅单列）。
- 截图证据：`evidence/emulator/01-home.png` ~ `06-home-dark.png`。

| # | 冒烟项 | Release 实际结果 | 证据/说明 |
| ---: | --- | --- | --- |
| 1 | 应用冷启动 | **PASS** | 首次 COLD 1293ms；force-stop 后 COLD 695ms；无崩溃 |
| 2 | 新建项目 | **PASS（本地视频入口）** | 创建 Sheet → “导入本地视频” → Photo Picker 选择受控视频 → 进入编辑器并创建项目 `r06_source.mp4`。正式版本无独立 LRC 导入入口（README 已修正） |
| 3 | 导入 sample.lrc | **N/A（Release 无本地/直链 LRC 用户入口）** | 校验源码：`ImportLink` 仅接受口袋48分享链接/直播 ID；`localTestAddress` 仅 `BuildConfig.DEBUG` 的 127.0.0.1/localhost。Debug 构建的 LRC 导入由 RELEASE-04/05 覆盖；不将 Release 未提供入口记为通过 |
| 4 | 本地视频导入 | **PASS** | 系统 Photo Picker 选择 `r06_source.mp4`（6s 720p30 H.264+AAC），应用读取并绑定素材 |
| 5 | 视频预览 | **PASS（编辑器画布/时间轴）** | 编辑器显示 `00:00 / 00:06`、画布、五面板；未单独验证全屏播放器帧输出（NOT TESTED） |
| 6 | 修改弹幕样式 | **PASS** | 样式面板切换“蜜桃暖橙”预设（截图 `02-editor-style.png`），界面无异常 |
| 7 | 修改画面区域 | **NOT TESTED（Release）** | 需在画面面板拖拽选区；Debug 仪器化覆盖于 RELEASE-04/05 |
| 8 | 调整片段 | **NOT TESTED（Release）** | 打开剪辑面板可见空列表/时间设置 UI；未实际添加/调整片段 |
| 9 | 保存及恢复项目 | **PASS** | 项目自动保存为最近项目；force-stop 后重启最近项目仍为 `r06_source.mp4` |
| 10 | 纯弹幕导出 | **NOT TESTED（Release）** | Release 无 LRC 入口；Debug 构建 RELEASE-04 已有 30s/10m/30m 纯弹幕导出证据，不冒充 Release |
| 11 | 视频原声合成 | **PASS** | 导出设置选“完整合成”+“保留原声”+全片 1 段 1920×1080@30 → 导出成功保存相册（见 media-acceptance） |
| 12 | 多片段合并 | **NOT TESTED（Release）** | Debug 仪器化/历史证据覆盖，Release 未手工构造多片段 |
| 13 | 多片段分别导出 | **NOT TESTED（Release）** | 同上 |
| 14 | 导出取消 | **NOT TESTED（Release）** | Debug 设备/Compose 回归覆盖（RELEASE-04/05） |
| 15 | 锁屏中断 | **NOT TESTED（Release）** | 需亮屏/锁屏真机交互；Debug 生命周期测试覆盖；模拟器无锁屏安全场景 |
| 16 | 返回前台恢复 | **NOT TESTED（Release）** | 中断/恢复流程未在 Release 手工执行；仅验证进程强杀后重启恢复 |
| 17 | 系统相册查看 | **PASS（MediaStore）** | 导出后 MediaStore `Movies/直播弹幕/幕刻_...mp4` 可查询，时长 6016ms、7.12MB；未打开系统相册 UI 播放 |
| 18 | 作品分享入口 | **PARTIAL** | 导出完成页显示“分享视频”按钮；未拉起实际分享目标/剪映 |
| 19 | 任务中心列表与详情 | **PASS（列表）** | 作品页→任务中心显示“幕刻_...mp4 / 已结束 / 视频导出·已保存 / 100%”（截图 `04-tasks.png`）；未进入详情逐个按钮 |
| 20 | AI 入口及服务状态 | **PASS** | 首页“分析任务”显示“正式 AI 服务尚未启用 / AI 分析入口已停用，不会发起真实网络或付费请求”；Release 默认 `AI_PRODUCTION_ENABLED=false` |
| 21 | AI 已授权测试结果读取 | **NOT TESTED（Release）** | Release AI 默认关闭；真实后端结果读取见 RELEASE-05 设备端 E2E（Debug/aiInt 链路） |
| 22 | 系统返回及底栏导航 | **PASS** | 创作/作品/设置底栏切换、返回首页、创建 Sheet 关闭正常 |
| 23 | 进程终止后重新进入 | **PASS** | `am force-stop` 后冷启动：最近项目、作品库、任务中心记录保留；无自动重新编码/重复作品 |
| 24 | 深浅主题和大字体 | **PARTIAL** | 深色模式切换（`cmd uimode night yes/no`）截图正常；大字体未在 Release 构建设置验证（NOT TESTED；Compose 1.5/2.0 字体矩阵历史覆盖） |

## 结论

- Release 构建（临时测试签名）已验证：冷启动、本地视频导入/预览画布、样式修改、原声合成导出、相册发布、作品库/任务中心、进程终止重启恢复、深浅主题、AI 默认关闭门禁。
- 未在 Release 构建执行的 G 项（LRC 导入、画面区域、片段编辑、多片段合并/分别、取消/锁屏/恢复、大字体、AI 已授权读取）应在正式签名 RC 到位后于真机（Huawei/iQOO，必要时专用 OPPO 数据环境）补验；不标记为 PASS。
- 历史对照（不代替 Release 结果）：RELEASE-04 OPPO 真机 246 项仪器化（含 30s/3m/10m/30m 导出）、RELEASE-05 OPPO 71 项 AI 回归 + 真实本地后端 E2E。
