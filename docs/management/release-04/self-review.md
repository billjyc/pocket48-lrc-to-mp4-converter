# RELEASE-04 代码审查与自检

- 日期：2026-12-22
- 基线：`d83f805`；变更范围：4 个 androidTest 文件、`README.md`、新增 `docs/management/release-04/`。

## 1. 代码审查清单

| 检查项 | 结论 |
| --- | --- |
| 变更符合产品要求、现有入口与已存数据兼容性 | 是：无生产行为变更；README 对齐当前 UX；仅测试探针/断言口径修正 |
| 未修改 applicationId / 签名配置 / 发布身份 | 是：未改 `app/build.gradle.kts`、Manifest、applicationId、签名 |
| 未修改生产渲染引擎 / 导出逻辑 / 持久化逻辑 | 是：生产代码 0 变更 |
| UI → Domain ← Data 依赖方向、Composable 无业务逻辑 | 未触及 UI/Domain/Data 生产代码 |
| 测试未删除、未跳过、未弱化断言 | 是：`AiClipBatchExportDeviceTest`/`Ai03CloseoutDeviceTest` 仅将像素探针由不可靠的 `MediaMetadataRetriever` 改为随包 FFmpegKit 按 PTS 精确抽帧，断言时间点（33ms/1033ms/2033ms/2533ms、2.0s 弹幕）与阈值均保持；`RealHlsMediaDeviceTest` H11 将“已确认分片”口径由目录文件列表修正为 journal 权威证明，新增“取消后至少 3 个已确认证明”断言，保留保留分片/无拼接/无封装/不重复请求/请求数等于未确认分片数等全部语义断言。 |
| 无固定 sleep 掩盖竞态 | 是：H11 原有等待逻辑保留，修改的是确认口径；FFmpegKit 同步执行无 sleep |
| 不依赖特定设备硬编码伪造兼容性 | 是：FFmpegKit 抽帧在宿主机与设备端结果一致（已用宿主机 ffmpeg 与 OPPO 产物交叉验证）；H11 修正用于性能较慢设备更准确识别权威确认 |
| 异常/失败可追踪 | 是：FFmpeg 抽帧失败输出 returnCode 与日志尾部；H11 断言信息包含索引集合 |
| 无敏感数据/大型媒体入库 | 是：只提交脱敏文本、日志、CSV、verify 文本和小体积截图（3 张 PNG），无 APK/MP4/HLS 分片/Token |
| 文档与实际一致 | 是：`test-results.md`/`acceptance-matrix.md`/`performance-stability.md` 数值均出自本轮实际执行（含性能采样按导出时间窗口裁剪，避免后续测试污染） |
| 未修改其他 worktree/分支 | 是：仅在 `Lrctoccvideo-release-04` 工作 |
| 不执行强制推送、不自动合并 main、不自动关闭 Issue | 是：仅推送开发分支并创建开放 PR |

## 2. 自检发现与修正

1. 初版 Lint 在测试修改前执行，已在测试修改完成后复跑 `lintDebug`/`lintRelease`（0 errors，警告数不变）。
2. 性能采样原始 CSV 跨越了后续 profile 的时间窗口，已按各 profile 导出时间窗口裁剪为 `perf-*-clean.csv` 并据此重写汇总，未使用被污染数据。
3. 3m 合成 profile 设备端摘要不包含 memoryStart/End，文档如实标注以外部采样为准，未虚构进程内数值。
4. 测试遗留的 `ai03-batch-*` 相册条目已清理（MediaStore 查询为 0）；调试包私有外部目录的验证用 MP4 已在 `remaining-issues.md` 如实记录（不在相册、未入库）。

## 3. 风险与说明

- 测试探针改用 FFmpegKit 后，AI 像素校验不再依赖系统 `MediaMetadataRetriever` 的 seek 实现，覆盖范围与时间精度更强；但 FFmpegKit 抽帧较 `MediaMetadataRetriever` 稍慢（每个探针一次进程内调用），可接受。
- H11 修改后仍断言“取消后应至少保留 3 个已确认分片证明”，若取消极端滞后导致证明数更多，断言仍成立且请求数匹配；不降低对恢复正确性的要求。
- 本轮未修改生产代码，因此未新增生产回归用例；新增的设备测试证据来自既有测试类在当前主线构建上的实际执行。
- 正式签名、外部回放、真实 AI、多品牌设备等阻塞项与未验证项已逐项列于 `remaining-issues.md`，不把未执行项记为 PASS。
