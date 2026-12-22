# 回放真实网络验收证据说明

- JVM 真实 HTTP 测试：`app/src/test/java/com/pockt48/lrc_to_cc_video/data/replay/ReplayNetworkRecoveryTest.kt`（14 项）+ `TestHlsHttpServer.kt` 真实 `ServerSocket` HTTP/1.1 测试服务。
  - 命令：`./gradlew :app:testDebugUnitTest --tests "com.pockt48.lrc_to_cc_video.data.replay.ReplayNetworkRecoveryTest" --console=plain`
  - 覆盖：正常下载、30%/70% 断流、中途断流、429/503 重试、403/404/410、读取超时、缺失/截断/损坏分片、旧清单、查询参数变化、media sequence 变化、分片数缩减、Range 续传、并发证明、取消。
- 真机真实 HTTP 测试：`app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/replay/ReplayNetworkMatrixDeviceTest.kt`（11 项）+ `DeviceHlsHttpServer.kt`。
  - 日志：`../test-logs/d3-04-replay-device.log`（`OK (11 tests)`，设备回环真实 HTTP + 真实 journal/分片/协调器）。
  - 覆盖：A01 正常、A02/A05 失败重启复用、A07/A08 损坏显式重下、A09/A20 旧清单、A15/A19 签名刷新、A10 播放列表 403、A11 分片 403、A27 存储不足、A04/A06/A26 缺失分片恢复、A18 播放列表缩减、A22–A24 取消/替换竞态。
- 测试服务仅监听 `127.0.0.1` 临时端口，不访问真实回放供应商；生产 URL 白名单（`https://idol-vod.48.cn:443`）保持校验，由测试客户端拦截改写到本地端口。
- 无真实回放凭据/用户数据；请求/响应不落真实签名 URL 原文。
