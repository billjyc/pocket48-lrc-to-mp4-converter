# 最终验收矩阵（UE-FINAL-02，最终版）

- 日期：2026-12-23（Asia/Shanghai）
- Android 基线：`origin/main` @ `79c9475`，分支 `test/ue-final-02-real-ai-acceptance`
- 后端 release：`2cfe1893fda1c9deb04b30224b99f834b6c92037`（服务恢复后）
- 设备：`DEVICE-API31-01`（HUAWEI NOH-AN00，Android API 31）；构建：Debug（测试）+ aiInt（真实服务）

## 1. 任务 A–I 验收结果

| 编号 | 验收项 | 实际结果 | 证据 | 状态 |
| --- | --- | --- | --- | --- |
| A | 生产健康 / 登录 / capabilities | 健康 200、登录 200、upload/analysis/highlights=true、features=[inline_danmaku,highlights]；恢复后 release `2cfe1893...` | `backend-capabilities.md`、`evidence/backend-*.txt` | PASS |
| B | aiInt 构建与安装 | 独立 `.aiint`、Fake 关闭、仅允许 `api.snh48stats.top`、HTTPS 未降级；最终 APK SHA-256 `011553d6...` | `aiint-build.md`、`evidence/aiint-build.txt` | PASS |
| C-01 | Android UI 真实登录与能力展示 | 登录成功、设置页能力摘要与后端一致 | `real-login.md` | PASS |
| C-02 | 登录状态持久化 | 切面板/返回首页/强杀冷启动/进程重建保持登录；Activity 重建由设备测试覆盖 | `real-login.md`、`evidence/api31-ai-export-ui.txt` | PASS |
| C-03 | 登录异常（Fake/测试） | 错误密码/401/403/429/超时/5xx/无效 JSON/版本不兼容由自动化覆盖 | `billing-safety.md`、`regression-report.md` | PASS |
| D-01 | 测试素材准备 | 16 分钟回放真实下载 165/165 分段、本地播放正常、346 条弹幕、参数合规 | `real-upload.md`、`evidence/real-source-probe.json` | PASS |
| D-02 | 音频提取与真实上传 | 6,891,211 B / 963,932 ms / AAC 44100 2ch；1 次授权 + 1 次 OSS PUT + 服务端核验 `verified=true` | `real-upload.md`、`evidence/real-upload-and-task-attempt.json` | PASS |
| D-03 | 创建真实分析任务 | 首次 409 门禁拒绝（零费用）→ 服务恢复后同幂等键“核验原请求”创建唯一真实任务成功；无重复上传/创建 | `real-upload.md`、`real-analysis.md` | PASS |
| D-04 | 真实任务监控 | 创建→summarizing→highlighting→completed（result_version 2）；期间强杀冷启动恢复；UI 与后端一致 | `real-analysis.md` | PASS |
| E | 分析期间继续编辑 | 真实任务运行中：播放/暂停、时间轴定位、改样式、手动片段、切面板、全屏往返、返回首页、强杀冷启动恢复、结果不覆盖本地编辑、无重复创建 | `concurrent-editing.md`、`evidence/api31-core-ui.txt` | PASS |
| F | 真实 AI 高光审核 | 3 条真实高光；定位/预览、接受、修改时间、拒绝、手动共存、改标题/范围、删除、排序、重启恢复全部通过 | `real-highlights.md`、`evidence/real-result-redacted.json` | PASS |
| G | 真实 AI 结果本地导出 | 真实 AI 片段分片段导出（完整合成+原片剪辑）、手动+AI 混合合并导出、相册访问、应用内预览（DEF-02 修复后）、7 个产物探测/解码/抽帧核对通过 | `real-export.md`、`media-probe-report.md`、`evidence/real-exports-probe.json` | PASS |
| H-01 | 普通 → AI 素材复用 | 同场回放单次下载、单资产、无重复媒体文件；直接进入已有分析结果/授权 | `cross-route-recovery.md` | PASS |
| H-02 | AI → 普通路线 | 项目切普通面板、改样式、普通导出与片段导出成功 | `cross-route-recovery.md`、`real-export.md` | PASS |
| H-03 | 历史任务与项目恢复 | 最近项目/任务中心/分析中与完成后强杀冷启动/重装（保留数据）恢复；无自动重建任务 | `cross-route-recovery.md` | PASS |
| H-04 | 素材复用与请求证据 | 匿名摘要、单文件、下载/提取/上传/创建次数分别记录；1 次 UploadGrant + 1 次 CreateJob | `cross-route-recovery.md`、`evidence/real-result-redacted.json` | PASS |
| I | 异常与计费保护 | 真实 409 零费用保护 + 同键恢复唯一任务；无重复上传/创建/扣费；自动化 1144 单测 + 115 设备用例；DEF-01/02/03 修复 | `billing-safety.md`、`regression-report.md`、`defect-register.md` | PASS（生产 BSS 实际金额待所有者核对；真实 UNKNOWN 注入未执行） |

## 2. 构建与回归（最终代码）

| 项 | 结果 | 证据 |
| --- | --- | --- |
| `assembleDebug` / `assembleDebugAndroidTest` | PASS | `evidence/regression-host.txt` |
| `testDebugUnitTest` | 1144 / 1144 PASS（148 类） | `evidence/regression-host.txt` |
| `lintDebug` | 0 error（156 warning + 1 hint） | `evidence/regression-host.txt` |
| `assembleAiInt`（真实联调参数） | PASS，SHA-256 `011553d6...` | `evidence/aiint-build.txt` |
| API31 真机设备测试 | 115 / 115 PASS（4 批次，去重 102 项） | `evidence/api31-*.txt` |
| 主机媒体探测 | 真实回放 + 7 个真实 AI/手动导出产物探测/解码/抽帧 | `media-probe-report.md`、`evidence/real-exports-probe.json` |

## 3. 缺陷闭环

- P0：无。
- P1：DEF-02（作品库命名过滤）已修复并实机验证。
- P2：DEF-01（确定性门禁 409 分类）已修复。
- P3：DEF-03（合并导出摘要数量）已修复；OBS-05（AI 面板定位列表显示原推荐范围）已登记不影响功能。
- 外部阻塞：早期生产授权门禁 409 已解除，真实任务完成。

## 4. 结论

真实服务全链路（登录→能力→真实素材→音频提取→上传核验→唯一真实任务→ASR/总结/3 条真实高光→审核调整→单/多/合并导出→探测/预览）已闭环通过；#108 建议关闭，#100 满足关闭条件（待最终 Review 后由所有者关闭）。
