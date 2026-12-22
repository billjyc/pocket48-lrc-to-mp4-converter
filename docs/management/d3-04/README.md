# D3-04：统一任务中心综合验收、下载恢复与稳定性收尾

- 仓库：`billjyc/pocket48-lrc-to-mp4-converter`
- 开发基线：本地 `origin/main` `0d66ab7`（含 PR #144、#154、#155、#156、#157）
- 开发分支：`fix/d3-04-final-acceptance`
- 独立工作树：`/Users/xli62/AndroidStudioProjects/Lrctoccvideo-d3-04`
- 对应 Issue：#150 [D3-06]（遗留验收）、#152 [D3-08]（综合验收）、Epic #37 收尾
- 设备：HUAWEI `NOH-AN00` / Android 12 / API 31 / HarmonyOS 4.2.0.196
- 范围：仅 #150/#152/#37 验收、必要缺陷修复、自动化与可控真实 HTTP 测试、真实导出媒体验证、验收文档；未实施 #153，未修改 Python 后端、正文签名/applicationId/发布配置，未调用真实付费服务。
- 推送/PR：已推送分支并创建 PR [#158](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/158)（目标 `main`）；GitHub Actions CI 状态见该 PR checks（本轮执行记录与结论见 `test-results.md` / 最终汇报）。

## 交付物索引

| 文档 | 内容 |
| --- | --- |
| [baseline.md](baseline.md) | 基线 SHA、JVM 基线、构建/Lint 基线、设备与环境限制 |
| [acceptance-matrix.md](acceptance-matrix.md) | #150 A01–A28、#152 X1–X8、专项 C/D/E/F 总验收矩阵与统计 |
| [issue-150-final-acceptance.md](issue-150-final-acceptance.md) | #150 最终验收结论、遗留项补齐、缺陷修复与证据 |
| [issue-152-final-acceptance.md](issue-152-final-acceptance.md) | #152 X1–X8 与专项 C/D/E/F 最终验收结论 |
| [epic-37-closeout.md](epic-37-closeout.md) | Epic #37 完成条件、子 Issue 对照与收尾结论 |
| [cross-page-regression.md](cross-page-regression.md) | #152 B1–B5 跨页业务验收与 X1–X8 证据 |
| [replay-network-recovery.md](replay-network-recovery.md) | #150 真实网络与恢复 A01–A28 详细记录、缺陷与证据 |
| [export-lifecycle-acceptance.md](export-lifecycle-acceptance.md) | 专项 C 四类导出、前台生命周期、关键阶段与 #129 回归 |
| [ai-idempotency-and-billing.md](ai-idempotency-and-billing.md) | 专项 D 契约核查、D01–D25 防重复提交矩阵、零费用边界 |
| [account-isolation.md](account-isolation.md) | 账号隔离 D5 全组件核对 |
| [ui-accessibility.md](ui-accessibility.md) | 专项 E 页面覆盖、显示矩阵与无障碍 |
| [media-verification.md](media-verification.md) | 专项 F 19 个本轮真实 MP4 校验与历史证据区分 |
| [defect-register.md](defect-register.md) | 缺陷清单、根因、修复与回归 |
| [self-review.md](self-review.md) | 范围/架构/安全/测试自审与独立审核关注点 |
| [test-results.md](test-results.md) | JVM、构建、Lint、设备、脚本执行统计与日志索引 |
| [remaining-issues.md](remaining-issues.md) | 外部阻塞、NOT TESTED、设计取舍与后续建议 |
| [evidence/](evidence/) | 截图、脱敏测试日志、回放网络记录、媒体校验文本、AI Mock 说明、设备信息 |

## 主要实现摘要

1. **修复 P1（D3-04-D01）**：显式中断任务“重新下载”被协调器严格续传门禁阻断。新增 `ReplayDownloads.redownload()` / `ReplayDownloadCoordinator.redownload()`，仅显式重下跳过前置硬门禁；下载器仍按当前播放列表执行索引/来源身份/media sequence/长度/SHA-256/TS 结构逐片校验，只重下缺失、损坏或身份变化分片；普通 `submit` 保持严格续传校验。
2. **修复 P2（D3-04-D02）**：进程重启恢复失败/取消任务时保留分片目录并仅清理派生大文件，使重试可复用有效分片；成功任务与孤儿目录继续回收。
3. **补齐测试基础设施（D3-04-D03）**：新增 JVM `TestHlsHttpServer` 与真机 `DeviceHlsHttpServer` 真实 socket HTTP/1.1 测试服务（请求计数、断流、延迟、HTTP 错误、Range），并在保持生产 host/HTTPS 白名单校验的前提下将测试请求改写到本地服务；为 `ReplayDownloadFiles` 增加内部可用空间注入构造，验证存储不足分支。
4. **新增自动化回归**：
   - JVM `ReplayNetworkRecoveryTest` 14 项（含 30%/70% 断流、HTTP 403/404/410/429/5xx、读超时、缺失/截断/损坏分片、旧版清单、签名/媒体序号变化、分片数变化、Range 续传、并发证明、取消）。
   - 真机 `ReplayNetworkMatrixDeviceTest` 11 项（真实协调器/journal/分片目录：正常下载、失败重启复用、损坏分片显式重下、旧清单、新签名播放列表、播放列表/分片 403、空间不足、缺失分片恢复、播放列表缩减、取消与替换竞态）。
   - `EditorViewModelTest` +3（显式重下路径、取消双击去重、快速切换项目隔离）。
   - `AiAudioUploadCoordinatorTest` +1（D14/D17：重复核验超时保持未知、同键冻结请求、改参数不能绕过）。
   - 真机 `D3CrossPageUiTest` +1（首页无任务隐藏/单条任务）、`D3RecoveryUiTest` +1（360dp + 2.0 字体重新下载可达且不误显示继续下载）。
5. **综合验收**：本轮真机主回归 128 项、恢复/证据 7 项、补充 UI 12 项、导出/日志/验证器/门禁 41 项、真实进程冻结脚本 1 项全部通过；19 个本轮真实导出 MP4 全量解码 OK、PTS 单调无重复、0 黑段；AI 幂等 D01–D25 客户端/Mock 项全部通过；账号隔离未发现泄露。明细见各专项文档。

## 验收结论

| 对象 | 结论 | 摘要 |
| --- | --- | --- |
| #150 | **建议关闭** | A01–A28 全部 PASS；新增 P1/P2 修复并回归；真实供应商外网链路与真实 OS 强杀复跑为 BLOCKED/NOT TESTED（已记录） |
| #152 | **建议关闭（PASS WITH NOTES）** | X1–X8 PASS；四类导出/前台生命周期/发布临界点/#129 冻结恢复、AI 幂等与账号隔离、真实媒体质量、核心 UI/无障碍均通过；真实权限撤销/横屏/人工 TalkBack/真实付费为 NOT TESTED/BLOCKED |
| #37 | **建议关闭（PASS WITH NOTES）** | 子 Issue 全部完成/满足或可选未启动（#153）；无未解决 P0/P1；具备进入 UE 最终验收条件 |

## 安全与范围声明

- 未调用真实付费 ASR/LLM；未使用生产数据库/OSS/凭据；未上传用户真实素材；未修改正式服务器、签名、applicationId、发布配置。
- 未清空用户已有数据、未删除用户原有作品和素材；测试仅操作测试创建的数据与夹具；测试后保持设备原设置（字体缩放 1.0；`stay_on_while_plugged_in=7`、`screen_off_timeout=2147483647` 与测试前一致）。
- 未直接合并 main、未关闭 GitHub Issue、未发布正式版本。
- 仓库不提交 APK、AAB、MP4 原始文件、缓存或真实凭据；媒体只保留脱敏 `.verify.txt` 与元数据。
- 网络/外部限制与未验证事项详见 [remaining-issues.md](remaining-issues.md)。

## Review Fix 01（PR #158 独立审核整改）

- 审核基线 `58529cd85ce384e2d2ef8ea2fe5d32e86945e033` → 本次整改见 [REVIEW-FIX-01.md](REVIEW-FIX-01.md)。
- 新增文档：[service-start-failure-recovery.md](service-start-failure-recovery.md)、[real-hls-media-verification.md](real-hls-media-verification.md)、[backend-isolated-verification.md](backend-isolated-verification.md)、[ui-accessibility-review-fix.md](ui-accessibility-review-fix.md)。
- 新增证据目录：`evidence/review-fix-01/`（`service-start`、`real-hls`、`backend-isolated`、`device`、`accessibility`、`screenshots`、`test-logs`）。
- 结果摘要：
  - P1-01 下载服务启动失败回滚与 attempt 运行身份隔离已修复（修复前 11/15 失败 → 修复后 15/15 通过）；
  - EXTRA-01 重新下载/可复用素材静默清除手动保护并替换底片缺陷已修复（新增 6 项 JVM 回归）；
  - P2-01 真实 FFmpeg HLS 媒体端到端设备矩阵 H01–H14 全部通过（含真实 `am force-stop` 进程强杀恢复），14 个真实 MP4 主机 `ffprobe`/`ffmpeg` 全量校验 PASS；
  - P2-02 独立 Python 3.12 环境后端完整 pytest **775 passed / 3 skipped / 0 failed**；隔离 API + 临时 SQLite + 隔离 Worker + Fake ASR/LLM 的 AI01–AI20 矩阵 21 行全部 PASS；真实付费 0 元；
  - P2-03 390dp×3 字体×浅深色、844×390 横屏、真机旋转/重建、真实 URI 权限撤销/恢复、Compose 无障碍语义共 21 项新增设备测试通过；真实 TalkBack 人工听审/语音听审 NOT TESTED 并附人工步骤。
- 实测门禁：JVM **1139 tests / 0 failures / 0 errors / 0 skipped**（基线 1118 + 新增 21）；Debug/AndroidTest APK 构建成功；Debug/Release Lint **0 errors**；既有设备回归 63 项通过。
