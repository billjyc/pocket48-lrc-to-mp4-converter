# RELEASE-04 缺陷登记表

统一状态：`OPEN` / `FIXED` / `WONT FIX` / `BLOCKED` / `NOT A DEFECT`。
本轮在 OPPO PGFM10（Android 16 / API 36 / ColorOS V16.0.0）真机发现 2 项设备测试问题，未发现产品导出/持久化缺陷；均在测试侧修复并回归通过。

| 编号 | 优先级 | 类型 | 问题与复现环境 | 根因 | 修复方案 | 回归结果 | 状态 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| DEF-R04-01 | P2（测试可靠性/兼容性观测） | 设备 ROM 行为差异 | OPPO PGFM10 / Android 16：`AiClipBatchExportDeviceTest#exportsThreeClipsSeriallyVerifiesArtifactsDanmakuTimingAndEvidence` 失败，断言“源红闪应映射到输出 1033ms”得到 `red=0 blue=516942`。同一导出文件在宿主机 ffmpeg 逐帧扫描为红闪 1.000–1.067s，帧 PTS 0–4.9667s 正常、`stts/stss` 标准。 | ColorOS/Android 16 的 `MediaMetadataRetriever.getFrameAtTime(timeUs, OPTION_CLOSEST)` 对同一文件返回错误时间点的帧。已用独立探针（每次新建 Retriever、同一字节文件）复现：查询 1.0–1.1s 返回蓝底、2.0–2.1s 返回红闪；对 `drift_30s.mp4` 查询 10.0s 也返回蓝底；对 `color_switch.mp4` 返回错误颜色。宿主机 ffmpeg 与设备内 FFmpegKit 抽帧均为正确帧。产品导出链路使用 Media3/FFmpeg 引擎，不使用该方法决定帧时间；生产代码仅在元数据/缩略图处使用 `MediaMetadataRetriever`。 | 修改测试夹具 `AiClipBatchDeviceSupport.frameAt/frameStats`：使用随包 FFmpegKit 按 PTS 精确抽帧（`-ss <us> -i <file> -frames:v 1`），并同步修改 `AiClipBatchExportDeviceTest`、`Ai03CloseoutDeviceTest` 的像素探针改用本地导出副本文件。断言时间点与阈值保持不变（未弱化）。 | OPPO：`AiClipBatchExportDeviceTest` 4/4 OK（28.0s）；`Ai03CloseoutDeviceTest` 1/1 OK；导出设备批 41/41 OK。宿主机 ffmpeg 验证 30s/3m/10m 产物帧时间与像素分布正确。 | **FIXED** |
| DEF-R04-02 | P2（测试竞态） | 下载恢复测试 | OPPO PGFM10 / Android 16：`RealHlsMediaDeviceTest#h11_cancelThenResubmitReusesConfirmedSegments` 在整类批跑时偶发失败：“已确认分片 1 不应再次请求”；单独复跑与第二次整类复跑 13/13 通过。 | 测试以“取消时目录中已存在 .ts 文件列表”作为“已确认分片”。设备性能差异下，取消临界点可能存在文件已原子改名但 `recordSegmentProof` 尚未写入 journal 的极窄窗口；恢复流程按规则不信任无权威证明的分片并重新获取，这是安全行为。测试断言与权威确认口径不一致导致误判。 | 修改测试：取消落定后以 journal 中 `ReplaySegmentManifest` 权威分片证明集合为“已确认分片”（要求至少 3 个），断言其不被重复请求、总请求数 = 未确认分片数，并保持取消后保留全部已落盘分片、无拼接/封装残留等断言。产品代码未改。 | OPPO：`RealHlsMediaDeviceTest` 13/13 OK（29.2s）；`RealHlsProcessDeathDeviceTest` H10 两阶段 OK。 | **FIXED** |

## 其他登记（非本轮缺陷 / 外部边界）

| 编号 | 优先级 | 事项 | 结论 |
| --- | --- | --- | --- |
| OBS-R04-01 | P2（生产观测） | 生产 `VideoAssetStore` 缩略图使用 `MediaMetadataRetriever.OPTION_CLOSEST_SYNC`，ColorOS Android 16 上该类 seek 行为异常可能影响缩略图选取帧；不影响导出、播放或数据。 | 记录为 OEM 兼容性观测，未改生产代码；后续机型专项复核。 |
| LIM-R04-01 | P2 | 外部真实回放供应商链路未验证（无已授权测试源） | BLOCKED，不描述为已解决 |
| LIM-R04-02 | P0 门禁 | 正式签名资料缺失（#116） | BLOCKED，正式 RC 与正式签名升级未验证 |
| LIM-R04-03 | P1 | 仅前台导出；后台/锁屏长导出受 OEM 冻结策略限制 | 设计约束/系统限制，安全收敛已由历史与设备测试覆盖，不作为缺陷修复 |
| LIM-R04-04 | P2 | 同 URL 原地替换远端内容（H09）缺少 ETag/版本号等权威证明 | 契约边界，保留说明，不宣称已解决 |
