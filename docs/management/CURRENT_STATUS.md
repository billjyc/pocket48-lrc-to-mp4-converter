# 当前状态更新（2026-12-19，精简研发模式 V2）

> 本节为当前交接摘要；下方较早日期的阶段记录保留为历史证据，不覆盖本节状态。

- **RELEASE-01 统一发布质量验收已完成（2026-12-20 ~ 12-21）**：结论 **CONDITIONAL GO**（内部测试可用；正式对外发布需先补齐正式签名等条件）。仅在 HUAWEI NOH-AN00 真机完成 UX06 全主要页面走查、Phase 10.5 性能/兼容/弹幕渲染、异常恢复、AI 非付费回归、相册与剪映实测；最终源码 JVM 850 passed / Lint 0 error / Release 未签名构建成功，PR [#127](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/127)。修复 #124（edit-list 展示时长）、#125（模式文案）、#126（真机测试隔离）；核验关闭 #121/#122；正式签名 #116 仍 BLOCKED，iQOO Neo 10/OPPO/Pixel 设备不可用，真实云端高光正例未验证（正式付费保持关闭）。详见 [release-01/acceptance-report.md](release-01/acceptance-report.md)、[acceptance-matrix.md](release-01/acceptance-matrix.md)、[known-issues.md](release-01/known-issues.md)；AI-CLOSEOUT 归档补记见 [ai-int/AI-CLOSEOUT-acceptance-report.md](ai-int/AI-CLOSEOUT-acceptance-report.md) §12。
- **Issue #56 已核验收尾并关闭（2026-12-19）**：移动付费调用单次化整改（PR #1）、运行安全整改（PR #2）、ONEJOB 硬门禁（PR #3）均已合入 Backend main；整改项 1–8 及第 8 项执行提示词/G4 验收门禁文档已核验完成。`tests/test_paid_call_safety.py` 33 passed；Backend 完整 pytest **744 passed / 0 failed / 0 skipped**（本地与 CI）。
- **G4-B 2026-12-19 真实联调已执行，结论 FAIL**：唯一 1 个 job（`job_f427...`）到达终态 `partial_failed`；总结 3 个分片中 2 个因输出达到 2048 tokens 上限导致 `summary_invalid`，高光未启动、`result_version=0`；无自动重试、无 unknown 冻结，实际记账 CNY 0.104301（预算 CNY 5.00 未超限）。证据见 `ai-int/G4-B-execution-report.md`。
- 失败根因 **G4B-RUN-I01** 已修复：Backend `669dbb2` 将总结单次输出上限提升到 8192 并同步预算预留与测试；**G4B-RUN-I04** 诊断补强由 `d118d70` 完成（`mobile_summary_nodes.error_code` 记录安全诊断码如 `llm_output_truncated`/`timeout`/`schema_invalid`，worker 记录阶段失败日志）。`669dbb2` CI run `50442860047` success；`d118d70` CI run `50443866770` success。
- 原 ONEJOB 授权已消费、原隔离账本保留；是否/何时另行授权新的 G4-B 真实联调由所有者重新决定，不得重置原账本或复用旧授权。
- 2026-12-19 已按 G4-C 复核 P2 备注仅清理 Android 工作区误生成的未跟踪 `data/`，无其他工作区改动。
- 下一目标：等待所有者决定 G4-B 复验授权；不扩展到 AI-03 剪辑联动、字幕或媒体导出架构。ONEJOB、CNY 5.00、unknown 不重试、OSS 主账号风险例外披露等硬门禁保持不变。

精简研发规则：[LEAN-DELIVERY-MODE-V2](LEAN-DELIVERY-MODE-V2.md)。

---

# 当前研发状态

日期：2026-12-17。下述 B-05 媒体专项验收基线 [5677c01](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/commit/5677c01d16d1fc7defa60d48223513ea720f04f0)，最终证据提交 [cfa7f92](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/commit/cfa7f92d84b2912b83091296f997dd2cda0b3405)。管理文档更新不构成执行或发布认证。

## B-02-A：已完成，报告级 PASS WITH NOTES
项目所有者已确认完成；独立提交 [1ae504f](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/commit/1ae504f94475e9c3354e38058925c3834df07d30)，关键 Registry 不可变、同源快照及 Android/DI 源码已抽查，404 JVM、6 项 Android 定向为实施报告结果。N01–03 主体已实现；N04、N05、N08 在 B-02-B 关闭。API28 真机 NOT TESTED。正式 Registry 合法空快照，无真实编码认证。

## B-02-B：PASS WITH NOTES（源码复验）
初验 [bf9302dd](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/commit/bf9302dd6588bb492608bc4ac280f330a44cb687) 发现 R01–R03，复验 [db54310a](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/commit/db54310a4a2a29581cd4c618e8b1ff6a0e95204e) 后允许进入 C。
- STATIC：同源重导入持久化与恢复、非法 FPS 计算保护、完整请求快照、消费者 scope、Superseded 恢复、无策略 UI 禁用已落实。
- DEVICE：NOH-AN00 / API31，9 轮原始 XML 共 33/33，无失败/跳过；报告 460 JVM、assembleDebug、assembleDebugAndroidTest、lint 111 既有 warning/note、0 error，未独立执行 Gradle。
- 附注：消费者 scope 生命周期清理及结果使用时快照/令牌复核转 C；非法 FPS 临时兼容回落不等同实际导出许可，长期恢复 PENDING；同源 replace 未完整保留非法类型原始字段，证据目录临时文件需后续整理。
- B-02-C 业务门禁已实施，验收见下节；标准规格在空 Registry 下按契约可能 Block，当前不可发布。PD-1 迁移/新默认、PD-3 回退关闭阈值等 PENDING 不变；API28 及真实编码认证未完成。

## B-02-C：PASS WITH NOTES（源码复验）
固定审查 [531f620](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/commit/531f620ad051d52240ec6c8588b275ebf246f637)，C-R01–04 关闭；警告确认、独立 FPS 边界、能力失效及事务内 Journal 回滚/租约取消落实，采集失效补丁已核对。第三、四轮 8 份 Android XML 49/49 次执行无失败/错误/跳过（含复跑；NOH-AN00 API31）。519 JVM、两项构建及 Lint 0 error/111 既有 warning 为报告结果，未独立运行 Gradle。保留此前审核的非阻塞附注与未验证项：同上下文 ABA、UI 窄窗口/持续失效活性、并发夹具稳定性，B-05 联合复核；API28/其它设备/全量长用例/警告弹窗独立断言 NOT TESTED。正式 Registry 仍空，非发布验收。

证据：[实施报告](../optimization/ux-03-03-b-02-c/01-implementation-report.md)、[验收报告](../optimization/ux-03-03-b-02-c/02-test-and-acceptance-report.md)、[最终审核（#2 已关闭）](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/2#issuecomment-7761046933)。

## B-02.5 / B-03 / B-04 / B-05 当前状态
- B-02.5 独立 Bootstrap：#3 已关闭；B-03/B-04/B-05 联合任务 #4 已关闭，阶段开发验收 PASS WITH NOTES，不等同正式发布。
- B-04 P1 缺陷 #18/#19 已关闭；B-05 P1 缺陷 #20/#21 已关闭（NOH 修复中间构建定向通过，最终 APK iQOO 定向通过）。
- 5677c01 最终构建：iQOO N1 31/31 两模式，N2 标准 480/720/1080p 双模式 6/6，路径 A 三组实际编码器一致，非法编码器/极端 FPS 空候选拒绝；Coordinator 14/14、Gate 20/20、Capture 6/6；546 JVM、构建及 lint 0 error 为提交证据；[CI #71](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/actions/runs/49824205056) 成功（cfa7f92 仅文档/证据）。
- 14 条旧候选标注过期；6 条 iQOO 最终构建候选 PENDING_HUMAN_REVIEW，正式 Registry 仍为空；禁止自动开放 VERIFIED。CFR/VFR、PD-3 门槛等仍 PENDING；PD-1 后续三项决策在本次用户批准后见下一任务。
- #22 极端自定义竖屏宽高交换、#23 独立取证工具验证失败后仍临时发布并删除：P2 独立跟踪；生产 Coordinator 源码在验证失败时先抛异常，再进入发布；不可将测试工具的发布记录视为实际生产发布。极端 FPS 负例预期帧数原始 JSON 为 1600（报告误记 2）。
- #5 正式发布证据缺口保持 OPEN：NOH 最终 APK、OPPO/Pixel、iQOO UI、真实 QueryFailed、相册人工播放/音画/末帧/剪映、长时性能与历史回归。审核基于源码与提交原始日志，未独立执行真机。

证据：[B-05 最终报告](../optimization/ux-03-03-b-05/01-acceptance-report.md)、[矩阵](../optimization/ux-03-03-b-05/02-device-test-matrix.md)、[候选](../optimization/ux-03-03-b-05/candidate-registry-records.json)、[阶段任务 #4](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/4)。

## UX-03-04：PASS WITH NOTES（源码审查 + CI，设备摘要）
2026-12-17 项目所有者确认完成。实现 ea86eb7，合并构建 7201af3，报告 bbc261a3。审查变更：项目 FPS 合法值优先、旧全局合法值次之、默认 30；新项目 30；设置页删除全局 FPS 写入口并保留兼容读取；浮层内部临时状态按项目 ID 隔离；未改媒体引擎/正式 Registry。CI [49837077932](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/actions/runs/49837077932) 实际成功。报告 554 JVM、NOH-AN00 Android 12 定向 30 次（8 类）通过，只有摘要，未独立执行真机或检查原始 XML。iQOO 未测，冷启动、迁移写入失败/恢复、项目切换浮层与真实媒体联合回归转 #28；设置重复入口仅审计，转 UX-05，不自行改产品语义。无已确认阻塞缺陷；非正式发布验收。[报告](../optimization/ux-03-04/01-implementation-and-acceptance-report.md)。

## UX-03-05：PASS WITH NOTES（#28 已关闭）
2026-12-17：ee57b345 仅测试代码，d953f962 仅报告/证据；未修改生产代码、媒体引擎或 Registry。实际核验 14 份原始 XML，NOH-AN00 92/92 无失败、错误或跳过；[CI 49846899872](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/actions/runs/49846899872) 成功，554 JVM 为报告统计，Gradle 原始日志 BUILD SUCCESSFUL。迁移异常/恢复和浮层切换夹具通过，冷启动记录为新建 30→60→force-stop→重启恢复 60，未独立复跑。迁移测试没有显式计数重复写入；iQOO 最终构建 NOT TESTED，人工音画/末帧、相册与剪映、发布矩阵保留 #5，不认定 VERIFIED。无阻塞缺陷；[报告](../optimization/ux-03-05/01-joint-acceptance-report.md)。

## UX-04：PASS WITH NOTES（#30 已关闭）
实现 63179d12，证据 35f3cdf8；[CI #74](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/actions/runs/49999676642) 成功。偏移重置复用既有事件；UX-05 联合补齐比例真实切换、非法偏移恢复、NOH 定向非零起点/偏移两模式导出。剩余发布证据由 #5 追踪，不等同正式发布。

## UX-05：PASS WITH NOTES（开发与视觉证据通过，#31/#33 已关闭）
截至 2026-12-17，main 7782d6c0，生产实现 08bae22a。[报告](../optimization/ux-05/01-implementation-and-acceptance-report.md)、[CI #75](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/actions/runs/50007738734) 成功、[阶段 #31](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/31) 已关闭。作品失效记录分组、模板另存为使用独立模板 ID 与图片副本；无媒体引擎、格式或 Registry 改动。实际审查 8 份设备 XML 18/18、2 份 JVM XML 78/78；全量 558 JVM、Lint 0 error/105 warning 为实施报告统计。NOH-AN00 两模式 720p30 非零起点与偏移，90 帧/3s，提交容器、ffprobe、抽帧记录；只证明定向引擎与采样间隔，不等同生产 Coordinator/相册发布或标记级音画同步。未独立复跑设备、Gradle、解码或查看全部截图。iQOO、真实项目模板应用、实际作品任务状态流程、作品/模板 360dp、横屏、TalkBack、相册/剪映人工检查仍由 #5 追踪。正式 Registry 不变。

2026-12-17 所有者已批准 D1–D3，详见 [决策索引](PROJECT_CONTEXT.md#ux-05-产品决策2026-12-17批准)。D1 [#35](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/35) UX-06；D2 [#36](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/36) AI 剪辑联动前验收；D3 [#37](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/37) AI 基础后规划统一任务中心。均不阻塞 UX-05 或 AI-01/02 基础实施，尚未实施。

## UX-05 补充视觉走查与复验
用户提出高保真稿与截图差异后，实际检查全部 21 张 UX-05 真机截图，并抽查 19 张历史阶段截图；与设计及后续冻结契约对照，确认模板编辑结构/保存职责、默认样式分区、模板库空态/卡片、HSV 色板、作品选择语义等 P1 视觉差异。详见 [视觉走查](../optimization/ux-05/02-visual-walkthrough.md)、[#33](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/33)。此前源码功能与 CI 审核 PASS WITH NOTES 保留；视觉验收 FAIL，未重新执行真机；不视为媒体链路失败。初验 FAIL 为历史记录；随后 6179542 视觉整改、79d4d0e 补充验收，源码与 26 张原截图、9 张明确标记的夹具图均已审，8 份设备 XML 23/23、2 份 JVM XML 7/7，均零失败/错误/跳过；全量 563 JVM 为报告统计。CI #76/#77 成功，复审 PASS WITH NOTES。未独立真机重跑，真实任务运行、iQOO、系统级窄屏/横屏、TalkBack 与发布验收仍未验证，#5 独立。

## 下一任务
UX-05 #31/#33 已关闭：视觉复审及产品决策门禁满足，[PR #34](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/34) 已合并至 main 39fb6135；[CI #77](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/actions/runs/50052534229) success。阶段开发验收结束，不等同正式发布。

**用户最新排期：AI 前端保持 P1，UX-05 阶段验收已结束，AI-01/02 基础实施（含协议/Mock）READY。** UX-03-05 → UX-04 → UX-05（已关闭）→ AI-01 #25 / AI-02 #26；D2 #36 与基础 AI 可独立排期，但必须在 AI-03 #27 实际剪辑联动之前验收。D3 #37 后续统一任务中心，D1 #35 后移 UX-06。启动后 Mock 可并行；真实联调与媒体门禁不变。

后端 [pocket48-summarizer@f53bd3b](https://github.com/billjyc/pocket48-summarizer/commit/f53bd3ba570a8fcf0a174ce4a7838fff3eea18be) 已实现 11.1–11.4 后端主体并有隔离真实云测试记录；生产部署、实际 capabilities、人工高光质量及真实 Android 联调尚待确认。前端直接使用 `docs/roadmap/muke-next/shared/PHASE11_ANDROID_GUIDE.md`，禁止重写后端、自动付费或启用生产开关。UX-04/05 按既有范围完成，UX-06 非阻塞工作后移，涉及阻塞的 UI 和发布证据仍按原门禁执行。正式发布依旧禁止自动批准。

## 历史基线
B-01-D [0d86fdab](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/commit/0d86fdab5857a720a0c465ce0671aaa171571a25) PASS WITH NOTES：374 JVM（报告）、Registry 序列化主体静态审核，见 [历史报告](../archive/ux-03-03-b-01/d/03-acceptance-and-git-audit.md)；N01–03 已交 B-02-A。B-00 NOTES、Phase 1–11 完整审计与 CI 执行证据仍待核齐。

每次交付记录任务 ID、基线/交付 SHA、证据等级、测试、未验证项、审查结论与下一任务。正式契约保持原路径。
