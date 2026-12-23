# 剩余任务与待决策事项

- 日期：2026-12-23
- 分支：`test/ue-final-02-real-ai-acceptance`

## 1. P0（无）

- 无未解决 P0；真实任务未创建，零模型费用，无重复计费/凭据泄露/数据丢失。

## 2. P1（外部阻塞：生产授权门禁/迁移）

1. **生产一次性授权门禁阻塞真实分析**：
   - 现象：`POST /api/mobile/v1/analysis-jobs` → HTTP 409 `one_job_limit_reached`（“本次授权仅允许一个分析任务”）；所有者执行 `mobile_authorize.py issue` → `REFUSED authorization_gate_unavailable: 授权迁移未完成`。
   - 影响：无法创建本轮唯一真实分析任务；真实分析/高光/真实 AI 导出/真实并发编辑/计费账本核对全部阻塞；#108/#100 不建议关闭。
   - 最小解除步骤（生产主机，项目所有者执行，本轮未修改生产环境）：
     1. 确定当前运行 Release 与真实数据库路径：
        `systemctl cat pocket48-mobile-api.service`、`/etc/pocket48-mobile/app.env`（`DATA_DIR`/`DATABASE_NAME`），使用当前 Release 虚拟环境运行
        `scripts/mobile_authorize.py --env-file /etc/pocket48-mobile/app.env status`，确认 `migration_applied`、当前 policy、grants 状态。
     2. 若 `MOBILE_AUTHORIZATION_POLICY` 非 `g4b-multi-grant-v2`，按后端升级手册更新 app.env（保持 `MOBILE_ANALYSIS_ENABLED=true`、`MOBILE_HIGHLIGHTS_ENABLED=true`、`MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false`、`MOBILE_SINGLE_JOB_GATE_ENABLED=true`、`MOBILE_BUDGET_CNY=5`）并重启 API 与独立 Worker，使迁移 046 自动应用。
     3. 若迁移 046 缺失，排查部署/命令是否指向正确数据库与 Release；不要删除/重建历史账本或授权表。
     4. 发放新批次（先 dry-run 再 `--confirm`）：
        `scripts/mobile_authorize.py --env-file /etc/pocket48-mobile/app.env issue --scope analysis,highlights --max-budget-cny 5 --authorization-reference "<审批号>" --operator owner --expires-in-hours 24 --idempotency-key "<唯一键>" --confirm`
     5. 在设备 aiInt 客户端打开项目 → AI 面板 → “核验原请求”并确认，复用原幂等键/冻结请求/已上传音频完成唯一真实任务（无需重新上传）。
   - 注意：当前设备 aiInt 本地仍保留待核验任务（`phase=needs_verification`、`error_code=one_job_limit_reached`、原幂等键与 24h 绑定音频），请勿卸载 aiInt 或清数据，否则需重新提取与上传音频。

2. **真实 AI 结果链路补测**（待授权解除后）：
   - 真实分析状态迁移/Worker 消费、结果版本/转写/总结/高光读取；
   - 真实高光正例审核、调整、单片段/多片段/合并导出与主机探测；
   - 真实分析运行中并发编辑完整时序；
   - 真实任务费用/账本/BSS 核对与 OSS 对象清理确认。

## 3. P2 / P3

3. **DEF-01 已修复**：确定性授权门禁 409 分类（见 `defect-register.md`）；最终 APK 已构建并安装验证，待授权解除后真实任务可验证其界面提示。
4. **设备矩阵补齐**：本轮仅 API31 真机在线；OPPO PGFM10、iQOO Neo 10、API 35 模拟器等沿用 UE-FINAL-01 历史证据（注明 commit），当前构建未重跑。
5. **人工端到端 UI 走查/相册人工播放/剪映导入**：本轮以自动化与真实导出/探测为主，未做人工逐项走查；沿用历史证据并标注。
6. **历史文档脱敏**：UE-FINAL-01 已记录的历史遗留不在本轮范围。

## 4. 建议下一步

1. 项目所有者按 §2 修复生产授权策略/迁移并补发 ≤5 元授权批次；
2. 复用当前设备 aiInt 待核验任务完成唯一真实分析任务，补齐真实高光/导出/并发/计费证据；
3. 更新 `real-analysis.md`、`real-highlights.md`、`real-export.md`、`concurrent-editing.md`、`media-probe-report.md`、`acceptance-matrix.md`、`issue-108-closure.md`、`issue-100-closure.md`；
4. 复核 #108/#100 关闭条件，按需合并本 PR。
