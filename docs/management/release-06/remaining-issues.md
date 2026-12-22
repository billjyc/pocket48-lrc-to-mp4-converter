# RELEASE-06 剩余问题与未验证事项

按状态：`BLOCKED` / `NOT TESTED` / `N/A（不适用）` / `DEFERRED`。

## 1. 发布阻塞

| 编号 | 优先级 | 事项 | 状态 | 说明 / 需要所有者提供 |
| --- | --- | --- | --- | --- |
| B-01 | P0 | 正式签名资料缺失（#116） | **BLOCKED** | 无 `keystore.properties`、无 `MUKE_RELEASE_*`、无正式 keystore 文件、无历史正式证书指纹；场景 B 首次发布但未获"创建正式签名密钥"明确授权；不得用临时测试签名替代正式 RC。 |
| B-02 | P1 | 受保护 GitHub Environment/Secrets 未配置 | **BLOCKED（工作流）** | 远端 `environments=[]`；工作流所需 4 个 Secrets 未配置/不可见；正式 `workflow_dispatch` 构建未执行。 |
| B-03 | P1 | 正式签名 RC 产物/指纹/升级基线不存在 | **BLOCKED** | 正式 APK/AAB、正式证书 SHA-256、正式签名首次安装/升级、正式 RC 媒体/真机验收均待正式密钥后重新执行；本轮临时测试签名产物不得发布。 |
| B-04 | P2 | 发布渠道/Play App Signing 关系未知 | **待确认** | 是否使用 Google Play App Signing、上传密钥与应用签名密钥关系、正式版本号与发布渠道需所有者确认。 |

## 2. 未验证事项（需正式 RC 或补充环境）

| 编号 | 优先级 | 事项 | 状态 | 后续建议 |
| --- | --- | --- | --- | --- |
| R-01 | P1 | 16KB 页面设备/模拟器实际运行 | **NOT TESTED** | 本机仅 API31（4KB）模拟器；需 Android 15/16 16KB 镜像/真机安装正式签名 RC 执行冷启动、FFmpeg/Media3 编解码导出。APK/AAB ZIP+ELF 16KB 对齐已通过。 |
| R-02 | P1 | AAB 设备安装链路（`bundletool validate` / `build-apks` 安装） | **NOT TESTED** | 本机离线且无 standalone bundletool；可在联网环境补执行 `bundletool validate` 与生成 APK 安装。 |
| R-03 | P1 | Release 完整媒体矩阵 | **NOT TESTED（部分）** | Release 仅实跑 6s 1080p30 原声合成（PASS，ffmpeg 全量解码/PTS/相册/任务验证）；30s 720p 纯弹幕、3m 1080p 原声、1080p60、多片段分别/合并、下载素材导出、AI 结果片段导出需在正式 RC + 真机补验（Debug 证据见 RELEASE-04/05）。 |
| R-04 | P2 | Release 核心冒烟未执行项 | **NOT TESTED** | LRC 导入（Release 无该入口，产品范围）、画面区域拖拽、片段调整、多片段分别/合并、导出取消、锁屏中断、返回前台恢复、AI 已授权结果读取、大字体；需在正式签名 RC 真机补验。 |
| R-05 | P2 | 多品牌真机 Release 安装（HUAWEI/iQOO/OPPO） | **NOT TESTED** | 本轮 Release 安装/升级/冒烟在隔离 AVD API31 执行；OPPO 因已有旧包未覆盖；HUAWEI/iQOO 未连接。正式签名 RC 到位后需在真机全新/覆盖验收。 |
| R-06 | P2 | 历史正式版本覆盖升级 | **N/A（无历史正式版本）** | 仓库 0 Tags/0 Releases、无历史正式 APK/证书指纹；首次正式发布后建立后续升级基线。已用相同临时测试签名的 v1→v2 验证覆盖升级机制与历史数据保留。 |
| R-07 | P2 | Release 路径深度数据迁移快照（项目/弹幕/模板/片段/视频绑定/AI 本地结果/导出任务） | **NOT TESTED（Release 安装路径）** | 本轮 v1→v2 验证了项目/作品/任务/主题保留；深度 schema 迁移由 RELEASE-04（OPPO Android 运行时 36 项）与 RELEASE-05（设备端真实 AI 链路）证据覆盖，正式 RC 真机升级时可补充构造完整快照。 |
| R-08 | P3 | Release API28 最低版本边界与 API36 权限弹窗 | **NOT TESTED** | 本机 Release 安装仅在 API31 模拟器执行；API28 模拟器未创建启动、OPPO API36 未覆盖旧包。正式 RC 真机/模拟器补齐。 |
| R-09 | P3 | 系统相册 UI 播放/剪映/分享目标实际拉起 | **NOT TESTED** | Release 仅验证 MediaStore 记录与“分享视频”入口显示，未拉起系统相册播放器/剪映/分享目标。 |
| R-10 | P3 | GitHub Release 工作流真实执行 | **NOT TESTED** | 无正式 Secrets/受保护 Environment/触发授权；不自动触发/不创建 Release 或 Tag。 |
| R-11 | P3 | 正式签名产物经 Play Console 验证/分阶段发布暂停 | **N/A（未接入 Play）** | 若后续接入 Play App Signing 再验证。 |
| R-12 | P3 | 真实 AI 付费业务 | **OUT OF SCOPE** | 沿用 RELEASE-05 证据（零费用 Phase A；Phase B 未授权）；Release AI 默认关闭、本轮无真实调用/费用。 |

## 3. 本轮已整改/规避

- D-R06-01 README 创建入口说明与 Release 实际行为一致（已修复）。
- D-R06-02 工作流增加 `always()` 临时 keystore 清理（已修复，YAML 校验通过）。
- OPPO 既有旧 release 包未覆盖/未卸载/未清数据；Release 安装升级在隔离模拟器完成。
- 临时测试 keystore 已删除（`/tmp/release06-test/` 空）；临时签名产物保留于 `/tmp/release06/artifacts/`（本地受控，不入库），**明确非正式、不可发布**。

## 4. 需所有者提供以解除阻塞

1. **明确授权首次正式发布并创建正式签名密钥**（或提供受控正式 keystore），含 keystore 保管位置、离线备份策略、负责人。
2. 正式签名注入方式：仓库根目录未入库 `keystore.properties`（本地构建），或 GitHub 受保护 Environment `release-signing` + 4 个 Secrets（`MUKE_RELEASE_KEYSTORE_BASE64`、`MUKE_RELEASE_STORE_PASSWORD`、`MUKE_RELEASE_KEY_ALIAS`、`MUKE_RELEASE_KEY_PASSWORD`）与 Required reviewers。
3. 正式 `versionCode`（正整数单调递增）、`versionName`、发布渠道（直接分发/应用商店/是否 Play App Signing）。
4. 正式 AI 开关决策（默认关闭；如需开启另行业务授权）。
5. 正式真机验收设备/授权（HUAWEI/iQOO、专用 OPPO 测试数据环境、16KB 设备或镜像）；联网环境用于 bundletool 验证。
6. 工作流 `workflow_dispatch` 执行授权与审批人。
