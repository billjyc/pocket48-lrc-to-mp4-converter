# 性能与稳定性复核

- 基线：Android `main` `3247cb4`（生产源码与 RELEASE-04 基线 `d83f805` 一致）
- 证据：RELEASE-01（NOH-AN00 Phase 10.5 矩阵与资源采样）、RELEASE-02（长视频/冻结恢复）、RELEASE-04（OPPO 当前代码长视频 30s/3m/10m/30m）。

## 1. 性能数据（历史设备证据，Debug 构建）

### HUAWEI NOH-AN00（RELEASE-01，2026-12-20~21）

| 场景 | 中位耗时 / 实时倍率 | 阈值 | 结论 |
| --- | --- | --- | --- |
| 720P 30fps 合成 1 分钟（3 轮） | 16,765ms / 3.579× | ≥1.5× | PASS |
| 720P 30fps 合成 5 分钟（3 轮） | 98,340ms / 3.051× | ≥1.5× | PASS WITH NOTES（波动） |
| 1080P 30fps 合成 1 分钟（3 轮） | 25,372ms / 2.365× | ≥1.0× | PASS |
| 1080P 30fps 合成 5 分钟（3 轮） | 135,473ms / 2.214× | ≥1.0× | PASS |
| 720P/1080P 30fps 合成 30 分钟（单轮） | 462,148ms / 3.895×；740,132ms / 2.432× | ≥1.5× / ≥1.0× | PASS WITH NOTES（单轮） |
| 纯弹幕 720P 1/5/30 分钟 | 12,213ms / 4.913×；59,114ms / 5.075×；379,892ms / 4.738× | ≥1.5× | PASS（30m 单轮） |
| 纯弹幕 1080P 1/5/30 分钟 | 23,511ms / 2.552×；131,287ms / 2.285×；715,426ms / 2.516× | ≥1.0× | PASS（30m 单轮，5m 波动） |

- 14/14 合成轮次 `state=done`，输出帧数严格等于 `round(durationMs/1000×30)`，时长误差 <1ms；无 ANR/OOM。
- 硬件编解码器 `OMX.hisi.video.encoder/decoder.avc`；AC 供电、电量 100%、电池温度 28–30°C、thermal 0；**电池耗电 NOT MEASURED**。
- 资源采样（补充轮）：720P 1m PSS 峰值 227,457KB / FD 峰值 228；1080P 5m PSS 峰值 319,961KB / FD 峰值 229 / CPU 约 1.9 核；30m 沿同设备历史参考 PSS 247–250MB / FD 217–219（非本轮实时采样）。

### OPPO PGFM10（RELEASE-04，2026-12-22，当前生产代码 Debug）

| 场景 | 结果 | 帧数/时长 | 全量解码 |
| --- | --- | --- | --- |
| 30s 720p30 前台 | PASS | 900 帧 / 30.000s | OK（verify 摘要） |
| 3m 1080p30 原声合成 + 弹幕 | PASS | 5,400 帧 / 180s（轨差 1.5ms） | OK |
| 10m 1080p30 纯弹幕 | PASS | 18,000 帧 / 600.0s | OK |
| 30m 720p30 纯弹幕 | PASS | 54,000 帧 / 1800.0s，190,331,007 B | OK，backwards/dup=0，black=0 |

- RELEASE-04 报告长视频 3.1–3.3× 实时倍率、无热限制/OOM；1080p60 与 30m 1080p 合成未测。
- 历史 RELEASE-02（NOH）：30s/3m/10m/30m 前台与 10m 1080p60（36,000 帧，64.5fps 编码）PASS；熄屏 301s 冻结超时后清理、3s 重试成功且可读。

## 2. 稳定性与恢复

| 项 | 结论 | 证据 |
| --- | --- | --- |
| 长时间运行稳定性 | PASS WITH NOTES | 30 分钟前台导出无 ANR/OOM；RSS/PSS 有界（NOH）；当前 main 未重跑 60/120/180 分钟 |
| 冻结/锁屏恢复 | PASS WITH NOTES | 180s 无进展超时 + 心跳 gap 识别；301s 冻结实测 `Failed(Timeout)` 不发布半成品、可重试（#129 已关闭）；OEM 策略差异需保留前台 |
| 取消/失败资源释放 | PASS | 编码器/EGL/Surface/Muxer/WakeLock/FGS 终态释放；连续 3 轮资源有界；JVM/设备断言 |
| 进程强杀恢复 | PASS | 导出任务中断展示不自动重编；下载 H10 两阶段强杀恢复；AI 批次不重复发布 |
| 低内存/LMK、真实 ENOSPC | NOT TESTED | 仅 JVM 等价分类/受控异常与连续多轮资源有界回归 |
| 真实电池耗电 | NOT MEASURED | AC 供电 100%，无法测耗电 |
| 正式签名 Release 性能 | NOT TESTED | 无正式 RC；临时签名 Release 仅 6s 冒烟，无性能矩阵 |

## 3. 判定

**性能/稳定性：PASS WITH NOTES（Debug/历史证据）；不构成正式 Release 性能验收。** 当前生产代码在 OPPO/NOH 的 30 分钟前台导出稳定性有证据；缺失项为正式 RC 性能/长视频复验、60/120/180 分钟、30m 1080p 合成、1080p60 当前代码、低内存/ENOSPC/电池耗电。列入 [known-limitations.md](known-limitations.md) 与 [defect-register.md](defect-register.md) P2（正式 RC 媒体/性能矩阵缺测）。
