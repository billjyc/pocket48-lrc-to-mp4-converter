# 发布范围与前置专项交付核对

- 审计基线：Android `3247cb4` / Backend `f6ba90f`（2026-12-22）
- 方法：以当前 main 代码、`docs/management/` 报告、GitHub PR/Issue/CI 实际状态交叉复核；**不沿用前序“通过”结论作为 FINAL 通过依据**，各项独立测试/复核见对应文档。

## 1. 发布产品范围（首版）

| 能力 | 范围 | FINAL 核验口径 |
| --- | --- | --- |
| 普通弹幕创作 | 口袋48直播分享链接/直播 ID、本地视频导入；五面板统一工作台（样式/视频/画面/剪辑/AI）；纯弹幕、完整合成、原片剪辑导出；模板 | D3-04/UE100/RELEASE-01/04 证据 + 当前生产代码未变；Gate 02 |
| 回放创作 | 直播链接解析评论、HLS 回放下载/断点续传/强杀恢复、素材复用、合成导出 | D3-04 本地真实 HLS 13+1 项与 OPPO 设备证据；外部真实供应商链路 BLOCKED |
| 任务中心与前台导出 | 只读任务聚合、进度/取消、前台导出约束、进程重启恢复、账号隔离 | D3 #145–#152；Release 临时签名冒烟；Gate 03 |
| AI 创作 | 音频提取、OSS 直传、分析任务、摘要/章节/高光、审核调整、单次/批量导出、幂等与预算门禁 | RELEASE-05 零付费跨进程 E2E；**正式 Release 默认关闭真实 AI**；真实付费 Phase B BLOCKED；Gate 07 |
| Android 发布 | 正式签名 APK/AAB、安装升级、16KB、R8 | RELEASE-06 完成机制验证；正式签名 #116 BLOCKED；Gate 11 |

明确不在范围：ASR 字幕编辑/渲染/烧录、通用多轨编辑器、生产服务器参与移动端视频处理、付费 AI 默认开启。

## 2. FINAL 前置专项交付核对

| 专项 | 目标 SHA / PR | 合并状态 | CI | 结论/证据 | 遗留 |
| --- | --- | --- | --- | --- | --- |
| D3 第一至第四批（#145–#152） | Android `4b43a86`（PR #158，合并 2026-12-22） | 已合入 main | Android CI success | PASS WITH NOTES；[d3-04/acceptance-matrix.md](../d3-04/acceptance-matrix.md)、[epic-37-closeout.md](../d3-04/epic-37-closeout.md) | #152/#37 仍 OPEN；#153 可选未实施；真实付费账单未验 |
| UE100 统一工作台 | #83–#107 已关闭并入 main；#108 仍 OPEN | 主体已合入；#108 证据部分 | 同上 | 五面板/共享素材/统一导出有证据；[ue100-e/acceptance-report.md](../ue100-e/acceptance-report.md)、[release-04](../release-04/README.md) | #108 待正式 RC、真实付费、人工逐项与多品牌 |
| RELEASE-01 统一发布质量验收 | Android PR #127（历史基线 `f5e303c`）；后续合入 main | 已合入 | 历史 CI success | 结论 CONDITIONAL GO（内部测试可用，正式发布不发）；[release-01/acceptance-report.md](../release-01/acceptance-report.md) | 仅 NOH-AN00；#116 阻塞 |
| RELEASE-02 后台/恢复/长视频 | 已合入 main（历史） | 已合入 | 历史 CI success | NO-GO；[release-02/release-readiness.md](../release-02/release-readiness.md) | #129 HarmonyOS 限制已收敛并关闭 |
| RELEASE-03 生产部署/监控/回滚 | Android PR **#162**（head `4a81d9e`）；Backend PR **#8**（head `fa1afbb`） | **均未合并（OPEN）** | 两端 CI 均 success | 隔离实现与演练完成；报告位于 PR #162/#8 分支（`docs/management/release-03/`、Backend `deploy/OPERATIONS-RUNBOOK.md`），**未入 main** | **#159/#160 未关闭；主分支无监控/域名统一代码；生产未验证** |
| RELEASE-04 多设备/媒体/历史升级 | Android PR #163（`629c843`，已合入） | 已合入 main | 历史 CI success | OPPO PGFM10 API 36 246 项、30s/3m/10m/30m 导出与媒体验证；[release-04/release-readiness.md](../release-04/release-readiness.md) | 正式签名/历史正式升级 BLOCKED；多品牌矩阵未完成 |
| RELEASE-05 AI 真实联调及计费 | Android PR #164（`dc5b881`）；Backend PR #9（`f6ba90f`） | 均已合入 main | 两端 CI success | 零费用 Phase A PASS WITH NOTES；[release-05/release-readiness.md](../release-05/release-readiness.md) | Phase B 真实付费 BLOCKED（`REAL_PAID_TEST_AUTHORIZED=false`）；真实 OSS/账单未验 |
| RELEASE-06 正式签名及 RC | Android PR #165（`3247cb4`，FINAL 前已合入） | 已合入 main | main CI success | 临时测试签名机制验证完成；正式签名 BLOCKED；[release-06/release-readiness.md](../release-06/release-readiness.md) | **#116 BLOCKED；无正式 RC** |

前置核对结论：代码类专项（D3/UE100/RELEASE-01/02/04/05/06）均已合入 main 且有可追溯证据；**RELEASE-03 未合入**，对应 Gate 08/09 不得通过。FINAL 以前序报告作为证据来源，但所有本次独立复跑与复核结果以本目录文档为准。

## 3. 证据分级口径

| 等级 | 定义 | 本审计使用方式 |
| --- | --- | --- |
| L1 独立复跑 | 本次审计实际执行的命令/探测 | Android JVM/Debug 构建/Lint、后端 pytest、媒体抽检、依赖 OSV、制品签名/16KB、健康端点 |
| L2 当前 main 证据复核 | 生产代码自证据基线起未变更且已核对代码差异 | OPPO/HUAWEI 设备证据、D3/RELEASE-04/05 报告 |
| L3 历史/夹具证据 | 早期 main 或夹具媒体、旧构建 | 仅作参考，不替代正式 RC 验收 |
| BLOCKED / NOT TESTED | 依赖所有者授权、正式签名、生产访问或环境缺失 | 明确保留门禁，不写成 PASS |

## 4. 审计边界

- 不执行正式发布、Tag、GitHub Release、商店上传、生产部署/回滚/迁移、真实付费调用、正式密钥创建。
- 不修改生产代码；本轮未发现可独立修复的新增生产缺陷（见 [defect-register.md](defect-register.md)）。
- 审计交付仅为文档与脱敏证据，位于 `docs/management/final-release/`。
