# RELEASE-04 剩余问题与未验证事项

按状态：`BLOCKED`（外部/环境阻塞）、`NOT TESTED`（本轮未执行，具备后续条件）、`DEFERRED`（产品/历史遗留）。

## 1. 发布阻塞项（不因本轮通过而解除）

| 编号 | 优先级 | 事项 | 状态 | 说明 / 需要谁提供 |
| --- | --- | --- | --- | --- |
| B-01 | P0 门禁 | 正式 Release 签名资料缺失（#116） | **BLOCKED** | 无 keystore / keystore.properties / `MUKE_RELEASE_*`；无法构建正式签名 RC、无法验证正式签名覆盖升级。需要项目所有者提供受保护签名资料与正式版本号规划。 |
| B-02 | 设备门禁 | 多品牌设备矩阵不完整 | **BLOCKED / NOT TESTED** | 本轮仅 OPPO PGFM10（Android 16/API 36）；HUAWEI NOH-AN00、iQOO Neo 10 未连接；Pixel API 36 模拟器无镜像；API 28/29/33/35 未测。需要设备与授权。 |
| B-03 | 功能 | 外部真实直播回放供应商链路 | **BLOCKED** | 未提供已授权真实回放源；本地真实 HLS/HTTP 链路已 PASS，但不能替代外部供应商解析/鉴权/分片下载实测。 |
| B-04 | AI | 真实付费 ASR/LLM 全链路与计费核对 | **OUT OF SCOPE / NOT TESTED** | 本轮禁止调用真实付费 AI；Debug 使用 Fake AI。需 RELEASE-05 授权。 |
| B-05 | 媒体 | 剪映导入/抠图/二次导出与系统播放器人工回放 | **NOT TESTED** | 设备已安装剪映，但避免自动操作用户剪映与私人草稿；已提供逐步人工验收脚本（`third-party-compatibility.md`）。 |
| B-06 | 无障碍 | 真实 TalkBack 语音听审、真实输入法交互、系统级权限弹窗 | **NOT TESTED** | 仅完成 Compose 语义/权限受控测试；未开启系统无障碍服务；提供人工脚本（`ui-accessibility.md`）。 |

## 2. 非阻塞的未验证/部分覆盖

| 编号 | 优先级 | 事项 | 状态 | 后续建议 |
| --- | --- | --- | --- | --- |
| R-01 | P2 | 60/120/180 分钟完整真机编码；30m 1080p 合成；1080p60 | **NOT TESTED** | JVM 覆盖 240 分钟上限/帧数/PTS；真机长时需按温控与时间预算补测；不为过测改上限。 |
| R-02 | P2 | 本地真实回放大体积压力（100MB/300MB/500MB/1GB） | **NOT TESTED** | 以本地 HTTP/HLS 生成大文件，在独立设备/受控网络执行断流 10%/50%/90%、网络切换、服务启动失败重试、分片删除/损坏/manifest 损坏/URL 失效/重新解析/多项目引用/快速取消/存储不足等 20 场景。 |
| R-03 | P2 | 同 URL 原地替换远端内容（H09 边界） | **契约边界** | 缺少 ETag/版本号等权威证明时无法判定内容变化；不宣称已解决。 |
| R-04 | P2 | 单进程连续 10 次/5 次导出与 FD/线程/GC 趋势 | **NOT TESTED** | 编排同进程多轮导出脚本并配合 perfetto/simpleperf 采集。 |
| R-05 | P2 | 导出运行中主动分屏、锁屏、旋转、Home、强杀组合真机手工矩阵 | **部分自动化** | 自动化覆盖旋转/重建/权限/门禁；人工组合建议在专用机执行并记录任务中心/相册数量。 |
| R-06 | P2 | 真实系统 FGS 限制注入（`ForegroundServiceStartNotAllowedException` 等） | **NOT TESTED（设备）** | 已有 JVM T01–T15 回滚测试；设备级注入需专用系统环境。 |
| R-07 | P2 | API 28/29/31 持久化与 MediaStore 行为复跑 | **NOT TESTED** | 可用本机 `ue04`（API 31）与 API 28 镜像创建 AVD 复跑 36 项持久化与导出批；本轮未启动模拟器。 |
| R-08 | P3 | `Release02FreezeRecoveryDeviceTest` 真实 SIGSTOP 200s 编排 | **NOT TESTED（本轮）** | 执行 `bash docs/management/release-02/scripts/run_stop_freeze_recovery.sh 200`（约 5 分钟）。 |
| R-09 | P2 | 生产 `VideoAssetStore` 缩略图受 ColorOS `MediaMetadataRetriever` 行为影响的观测（OBS-R04-01） | **观测项** | 不影响导出/播放；后续机型专项复核缩略图选取帧。 |
| R-10 | P3 | 历史 Issue #5 中 Phase 1–11 全量报告审计与 V02.1 默认值优先级 | **OPEN / DEFERRED** | 历史报告逐份复核；V02.1 需产品所有者确认。 |
| R-11 | P3 | `ExportCoordinatorEngineTest` 等未在本轮 OPPO 执行的设备类 | **NOT TESTED** | 可按 `test-results.md` 备注在 OPPO 补跑。 |
| R-12 | P3 | 调试包私有目录约 356MB 测试 MP4 副本 | **已记录** | 位于 `Android/data/com.pockt48.lrc_to_cc_video.debug/files/`，不在相册、未入库；可在测试后清理调试包数据。 |

## 3. 本轮已处理并关闭

| 编号 | 事项 | 结果 |
| --- | --- | --- |
| DEF-R04-01 | ColorOS `MediaMetadataRetriever` 返回错误帧导致 AI 片段像素断言失败 | FIXED（测试改用随包 FFmpegKit 精确抽帧；产物无缺陷） |
| DEF-R04-02 | H11 下载恢复测试取消临界点竞态 | FIXED（测试改用 journal 权威确认口径；产品安全重取行为保留） |
| README 过期/错误表述 | 后台导出/锁屏持续/旧面板路径等 | FIXED（重写 README 并核对） |

## 4. 需要项目所有者提供

1. 正式 Release keystore、别名、口令（受保护配置）与正式版本号规划（#116）。
2. HUAWEI NOH-AN00、iQOO Neo 10 设备连接与授权；或接受以 OPPO + 自动化为主的设备覆盖范围。
3. 已授权真实回放源（用于外部供应商链路验收）。
4. 是否授权 RELEASE-05 真实 AI 付费验证预算；是否接受剪映/TalkBack 人工验收的执行人与时间。
