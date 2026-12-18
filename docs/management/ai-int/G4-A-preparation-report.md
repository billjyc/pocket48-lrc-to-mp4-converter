# AI-INT G4-A 无付费准备报告（统一版）

日期：2026-12-18（CST）。关联 #46 #50 #51 #52 #53 #54。

结论：G4-A 无付费准备的文档与证据已存在于功能分支 `feature/ai-int-g0-prep`，不在 `main`。准备项中存在 **2 项未完成/豁免门禁**（OSS 专用 RAM 最小权限核验、独立人工高光标注），另有 1 项需所有者确认的 Registry 人工批准记录问题。**本轮只补充 G4-A 文档与证据，未修改生产代码，未发起任何真实模型调用或 OSS 请求。G4-B 暂停，等待 ChatGPT 审核及项目所有者最终放行。**

标记：[事实] 本轮实际读取/执行得到；[声明] 来自已归档报告或证据；[推断] 基于事实的推理；[未验证]。

## 0. 为什么在 `bd169126` 没找到 G4-A 文件

- [事实] GitHub `main` 最新提交为 `bd169126`（`feat(registry): populate builtin verified registry with approved V2463A records`），`main` 上没有任何 `docs/management/ai-int/` 文件。
- [事实] G4-A 准备内容在已推送的分支 `feature/ai-int-g0-prep` @ `3f6c19e`（比 `main` 领先 13 个提交）。相关提交：
  - `68692dd` G4-A 无付费准备、OSS 探测脚本与结果、门禁清单
  - `2bfd530` 所有者决定、G3 账单证据、修订费用预估
  - `5ee9425` 记录所有者豁免事前人工标注
  - `3f6c19e` G4 进度交接记录
  - 另有 `4071635`（G3 报告）、`0f5e350`（G3-fix 与 G4 样本模板）
- 本报告与新增证据提交在同一功能分支；未改动 `main`，未合并。

## 1. 七个问题的核实答复

| # | 问题 | 结论 |
|---|---|---|
| 1 | G4-A 无付费准备实际完成了哪些工作？ | 已完成环境/队列核对、只读 OSS 范围探测、凭据扫描、样本元数据记录、G3 费用证据整理、费用预估、门禁清单与所有者决定记录（见 §2） |
| 2 | 现有 OSS Bucket 专用 RAM 权限核验？ | **未完成/未验证**。当前凭据经 STS 探测是阿里云**主账号 AccessKey**，无 RAM 策略可核对；已补脱敏策略证据（探测结果 + 建议最小权限策略 + 复核步骤）。所有者 2026-12-18 决定沿用当前凭据并接受风险，不记为通过 |
| 3 | G3 历史账单及未知远端任务核查？ | 已按归档证据完成：未处理未知远端调用 0，账单合计 0.04 元（所有者提供的控制台数字），细节见 §3 |
| 4 | `12min.mp4` 获取并完成 SHA-256、媒体信息记录？ | **已完成**。设备端本轮复核 SHA-256 一致；元数据与证据已归档；原视频未提交、未上传（§4） |
| 5 | 独立人工高光标注？ | **未完成**。标注表为空白模板；所有者 2026-12-18 豁免事前人工标注，改为结果后人工审核（非独立基准） |
| 6 | 单次分析保守费用预估？ | 预计约 **0.34 元**，保守上限约 **0.80 元**（原价，重试全用满）；外部守护阈值约 1.7 元；代码硬上限超过 5 元（§6） |
| 7 | 本次 Registry 两条 VERIFIED 记录的人工批准依据？ | 技术证据存在且可核对，但仓库内没有可追溯的人工批准记录（§7） |

## 2. 问题 1：G4-A 已完成的工作

来自 `G4-report.md`、`G4-progress.md`、`G4-sample-annotation.md` 与 `evidence/G4/`（均在 `feature/ai-int-g0-prep`）：

1. [事实/声明] 环境与隔离核对：Android `feature/ai-int-g0-prep` @ `0f5e350`，后端 `chore/ai-int-g0-prep` @ `d22c89b`；隔离实例 `/tmp/p48-g3`（独立库、维护目录、端口 18765、本机 HTTPS）；分析/高光/重排/上传开关全部 false；队列 preflight 返回 0（无活动任务、无租约、无在途或未知调用）。
2. [事实/声明] 只读 OSS 范围探测：新增 `tools/ai-int/g4_oss_scope_probe.py`，结果见 `evidence/G4/oss-scope-probe-current-key.json`（主账号 AccessKey，多前缀可访问、可列举、可读 ACL）。
3. [事实/声明] 凭据扫描：`evidence/G4/credential-scan.txt`，密钥在两仓库文件与完整 git 历史、本地日志和证据中命中 0。
4. [事实] 样本元数据：`evidence/G4/sample-12min-metadata.json`；本轮追加 `sample-12min-sha256-recheck.txt` 记录设备端 SHA-256 复核。
5. [事实/声明] G3 费用与未知调用证据：`evidence/G4/g3-cost-evidence.json`；并更正 G3-fix 报告中「后端已停止」的离线证据描述（当时后端进程实际仍在运行，结论仍成立）。
6. [声明/事实] 样本与标注模板：`G4-sample-annotation.md` 补全样本信息、规则、空白标注表和判定口径；辅助材料（有声片段时间表、15 秒缩略图）当时只放在 `/tmp/g4-sample/review/`（本轮检查该临时目录已不存在）。
7. [事实/声明] 费用预估与门禁清单：`G4-report.md` §6、§7。
8. [声明] 所有者决定记录（2026-12-18）：沿用当前 OSS 凭据并接受风险；豁免事前人工标注；费用上限 5 元。
9. [事实] 本轮补齐：统一报告 `G4-A-preparation-report.md`、脱敏 OSS 权限策略证据 `oss-ram-policy-evidence.md`、样本 SHA-256 复核记录。

未完成或未验证：OSS 专用 RAM 最小权限核验；独立人工高光标注；iQOO 设备验证（全程使用 NOH-AN00）；真实 G4-B 结果（本轮不做）。

## 3. 问题 3：G3 历史账单与未知远端任务核查

证据：`docs/management/ai-int/evidence/G4/g3-cost-evidence.json`、`evidence/G3/db-monitor.log`、`G3-report.md`、`G3-fix-report.md`。

[事实/声明]

| 项目 | 结果 |
|---|---|
| 未处理的未知远端调用 | 0（`preflight_exit_code=0`） |
| G3 任务 1（`job_3ebb337f`）ASR | 1 次提交，403 `AllocationQuota.FreeTierOnly`，无 task id，未受理 |
| G3 任务 2（`job_16937646`）ASR | 1 次提交，供应商任务查询状态 SUCCEEDED，计费时长 84 s |
| 空 `file_urls` 诊断提交 | 账单显示 paraformer-v2 计费 2 次、合计 84 s，与任务 2 一致；推断空文件任务计费 0 s |
| LLM | 账单 qwen3.7-plus 2 次、共 5,873 tokens；高光记录 3,434 tokens，差额 2,439 tokens 推断为总结调用（G3 时总结 usage 未落库） |
| 账单金额 | 所有者提供的控制台数字：ASR 0.01 元，LLM 0.03 元，合计 **0.04 元**；OSS 未单列（预计 < 0.01 元） |
| 人工改库 | G3 中曾手工把任务 1 的转写阶段从 unknown 改为 failed（当时尚无审计工具），备份保留记录；#51 修复后提供带审计的核销工具 |

限制：本轮检查时 `/tmp/p48-g3`（隔离库、备份、日志）已不在本机；本轮未重新查询供应商或控制台。以上结论依赖归档证据与所有者提供的账单数字，无法在本机二次复核。

## 4. 问题 4：`12min.mp4` 样本

- [事实] 路径：设备 `/sdcard/DCIM/Camera/12min.mp4`（所有者放入，未提交仓库、未上传）。
- [事实] 2026-12-18 设备端只读复核：大小 261,476,002 字节，SHA-256 `e4d8939f402772275cdc7adfd0d12e2e15a8486ae919ac30797d06c1e6381812`，与 `sample-12min-metadata.json` 记录一致。证据：`evidence/G4/sample-12min-sha256-recheck.txt`。
- [声明] 媒体信息：732.405 s（12:12.405），540×960（9:16，无旋转），H.264 High 约 19.99 fps（轻微可变帧率），AAC LC 44.1 kHz 双声道约 56 kbps，音视频起点均为 0，音频比视频早结束 0.071 s；完整字段见 `evidence/G4/sample-12min-metadata.json`。
- 说明：原视频与本地副本不提交；本轮检查 `/tmp/g4-sample` 已不存在。

## 5. 问题 5：独立人工高光标注

- [事实] `G4-sample-annotation.md` 中 P1–P5、N1–N3、T1–T3、F1–F3 仍为空白模板，**未完成人工标注**。
- [声明] 所有者于 2026-12-18 豁免事前人工标注（提交 `5ee9425`）；G4 质量评估改为结果出来后人工审核，标注为「非独立基准」，不计算独立 Precision/Recall。
- [事实] 标注前未使用任何模型输出作为标注依据，AI Agent 也未代填。

## 6. 问题 6：单次分析费用预估

依据（`G4-report.md` §6，均按原价、不计折扣与缓存命中）：ASR `paraformer-v2` 0.00008 元/秒；LLM `qwen3.7-plus` 输入 2 元/百万 token、输出 8 元/百万 token（限时 8 折未计入）。

| 情形 | ASR | LLM | 合计 |
|---|---|---|---|
| 预计（1 次 ASR + 4 次总结 + 3 次高光，输入约 2 万/输出约 3 万 token） | 0.06 元 | 0.04 + 0.24 = 0.28 元 | **约 0.34 元** |
| 保守上限（重试全部用满：总结最多约 12 次、高光最多 6 次，输入约 5 万/输出约 8 万 token） | 0.06 元 | 0.10 + 0.64 = 0.74 元 | **约 0.80 元** |
| 外部守护触发阈值（总结与高光合计调用 > 20 次或预留 token > 20 万时停 worker） | 0.06 元 | 约 1.6 元（20 万 token 按输出价） | **约 1.7 元** |
| 代码硬上限（总结与高光各 60 万预留 token，全按输出价） | 0.06 元 | 约 9.6 元 | **超过 5 元预算，不能作为保证** |

参照：G3 的 90 s 样本实际账单 0.04 元，按时长线性放大到 732 s 约 0.33 元，与预计值一致。

## 7. 问题 7：Registry 两条 VERIFIED 记录的人工批准依据

提交 `bd169126` 在 `BuiltinVerifiedRegistrySource.kt` 中新增两条正式记录：

| 字段 | 记录 1 | 记录 2 |
|---|---|---|
| 设备 | vivo V2463A（iQOO Neo 10），Android API 37 | 同左 |
| 环境指纹 | `vivo/PD2463/PD2463:17/CP2A.260605.016_V000L1/261119012143:user/release-keys`；4 个 AVC 编码器；media3 1.11.1；pipelineVersion 1 | 同左 |
| 编码器 | `c2.qti.avc.encoder`（硬件加速） | 同左 |
| 规格 | 1280×720 @ 30 fps | 同左 |
| 模式 | PureDanmu | Composition |
| evidenceRef | `docs/optimization/ux-03-03-b-05/evidence/perf/final-iqoo-n2-720p-pure-B/result.json` | `docs/optimization/ux-03-03-b-05/evidence/perf/final-iqoo-n2-720p-comp-B/result.json` |
| verifiedAtUtc | `2026-12-16T15:00:22.605701Z` | `2026-12-16T15:00:30.195926Z` |

**可核对的技术证据**（本轮实际读取）：

- 两个 `result.json` 均为 `status=PASS`、60/60 帧、PTS 严格递增、`container.failures=[]`、FFmpeg 完整解码 `returnCode=0`、相册发布可读、临时文件已清理、实际编码器 `c2.qti.avc.encoder`，环境指纹与正式记录一致。
- B-05 最终验收报告 §0.3 记录最终构建 `5677c01`（Debug APK SHA-256 `5195a120…`）在 iQOO 的 720p@30 PureDanmu 与 Composition 均 PASS；`candidate-registry-records.json` 包含这两条候选，字段与正式记录一致。

**人工批准依据的缺口**：

- [事实] 仓库中唯一关于「人工批准」的表述来自 `bd169126` 的提交说明与 `BuiltinVerifiedRegistrySource.kt` 注释（“仅包含经项目所有者人工审核批准的 VERIFIED 记录……当前批准范围：vivo V2463A … 720p@30，PureDanmu 与 Composition”）；提交作者为项目所有者本人。
- [事实] `docs/optimization/ux-03-03-b-05/candidate-registry-records.json` 中这 6 条最终构建候选仍全部为 `reviewStatus=PENDING_HUMAN_REVIEW`、`verified=false`，未更新为已批准。
- [事实] B-05 最终报告 §0.7、§0.9、§10 写明「未写入正式 Registry」「不得自动标记 VERIFIED」「正式 Registry 审批开放」；Issue #4 的 B-05 收尾审核评论也未记录对这两条记录的批准。
- 结论：技术证据链可核对，但**可追溯的人工批准记录（审批清单、签署或 Issue 评论）在仓库中缺失**。该问题不属于 G4-A 文档范围，本轮未修改 Registry、候选记录或测试代码，请所有者补充确认批准依据（例如更新候选状态记录批准时间/范围，或提供审批记录）。

## 8. G4-B 真实付费门禁状态

| 条件 | 状态 |
|---|---|
| OSS 专用 RAM 最小权限已验证 | ❌ **未验证**；所有者 2026-12-18 接受风险继续使用主账号 AccessKey（#50 仍 OPEN，建议提升为 P1）。脱敏证据见 `evidence/G4/oss-ram-policy-evidence.md` |
| 测试与生产隔离 | ✅ 独立库/端口/维护目录（但 OSS 凭据与 Web 共用，见上） |
| G3 历史账单与未知远端任务已核查 | ✅ 按归档证据完成（§3）；实际金额为所有者提供的控制台数字 |
| `12min.mp4` 样本已准备 | ✅ 设备端本轮复核 SHA-256 一致 |
| 独立人工质量基准已准备 | ❌ **所有者豁免**事前标注，改为结果后人工审核（非独立基准） |
| 单次完整分析保守预估 ≤ 5 元 | ✅ 约 0.80 元（原价）；外部守护约 1.7 元；注意代码硬上限超过 5 元 |
| 无自动重复提交或诊断性付费请求 | ✅ 代码与 G3 记录符合；G4-B 仍需外部费用守护 |
| 所有者最终放行（经 ChatGPT 审核） | ❌ 未放行；等待审核 |

**G4-B：暂停，等待 ChatGPT 审核及项目所有者最终放行。**

## 9. 当前运行状态与重要提示

- [事实] `G4-progress.md`（提交 `3f6c19e`，2026-12-18 17:51 CST）记录：所有者当时已放行 G4-B，并在 17:49:41 创建了一个 G4 任务，API、worker 与费用守护进程当时仍在运行；ASR 已完成，总结进行中。该文件属于历史交接记录，保留原样。
- [事实] 本轮核查时：无 `serve.py`、`worker_cli`、`g4guard.py` 进程；`127.0.0.1:18765` 无监听；`/tmp/p48-g3` 已不存在；adb 连接的设备为 NOH-AN00。因此**上述历史 G4 任务的最终状态、用量与是否产生费用在本机无法核实**，请所有者核对 DashScope/OSS 实际账单后再决定下一步。
- [事实] 本轮未修改任何生产代码，未发起任何模型调用或 OSS 请求；仅进行只读设备检查与文档/证据补充。
- 按本轮指令，G4-B 不再推进，需等待 ChatGPT 审核与项目所有者最终放行；重新启动前建议先确认 #50、历史 G4 账单、独立标注或书面豁免，以及单任务/费用守护配置。

## 10. 本轮文件清单

新增：

- `docs/management/ai-int/G4-A-preparation-report.md`（本报告）
- `docs/management/ai-int/evidence/G4/oss-ram-policy-evidence.md`（脱敏策略与核验证据）
- `docs/management/ai-int/evidence/G4/sample-12min-sha256-recheck.txt`（设备端 SHA-256 复核记录）

未修改：生产代码、测试代码、Registry、`G4-report.md`、`G4-progress.md`、`G4-sample-annotation.md` 及既有证据文件。

## 11. 待 ChatGPT 审核与所有者确认事项

1. OSS 最小权限（#50）：确认为 G4 改用限定 `mobile/v1/audio/*` 的专用 RAM 用户并复核探测，或明确接受风险（当前状态记为未验证）。
2. 独立人工高光标注：确认接受「非独立事后审核」豁免，或在 G4-B 前完成标注。
3. 核对 2026-12-18 17:49 启动的 G4 任务是否产生费用及最终状态（本机实例与日志已不存在）。
4. 补充 Registry 两条 VERIFIED 记录的人工批准记录，或确认 `bd169126` 的批准范围与时间。
5. 在 ChatGPT 审核完成后给出 G4-B 最终放行指令。
