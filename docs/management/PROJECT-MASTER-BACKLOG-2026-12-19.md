# 幕刻项目研发总账（Project Master Backlog）

> 快照日期：2026-12-19（CST）  
> Android 仓库：`billjyc/pocket48-lrc-to-mp4-converter`  
> Backend 仓库：`billjyc/pocket48-summarizer`  
> 本文为非编码研发管理基线，不代表发布批准。

## 1. 当前基线

- Android `main`：`65416b157355bfde03c7c294bf053aeb93c237c5`（PR #75 合并）。
- Backend：本轮未发现开放 Issue 或开放 PR；正式生产部署仍未执行。
- Android 开放 Issue：本轮清理 #35、#36、#48 后，预计 21 项；以 GitHub 实时列表为准。
- 正式发布结论：**NO-GO**，以 `docs/management/release/RELEASE-ACCEPTANCE-REPORT.md` 为发布门禁权威报告。
- Android main SHA `65416b1` 对应 Android CI 已完成且 success（复核时间：2026-12-19）；文档 PR #76 自身尚待审阅/合并。

## 2. 状态定义

- **IMPLEMENTED**：主体代码已进入 main；不代表完整产品验收。
- **PASS WITH NOTES**：已按报告范围验证，仍有明确限制。
- **NOT TESTED**：没有相应执行证据，不得推定通过。
- **BLOCKED**：受安全、授权、依赖或发布门禁阻塞。
- **DEFERRED**：明确后移，不进入当前迭代。
- **CONDITIONAL**：仅在相应能力启用或场景出现时处理。

## 3. 已完成并关闭

| Issue | 事项 | 关闭依据 |
|---|---|---|
| #35 | UX-06 默认画面与默认导出设置职责统一 | PR #68 已合并；NOH-AN00 真机 Ux06SettingsTest 5/5、OutputSettingsTest 1/1、DefaultStyleScreenTest 2/2 PASS；UX-06 报告结论 PASS |
| #36 | D2 模板应用默认保护项目时间 | D2 报告 PASS；JVM 与 NOH-AN00 Compose 5/5 PASS |
| #48 | AI 登录证书异常提示与表单清理 | PR #66 已合并，TLS 错误文案区分、登录密码清理已实施 |

#56 移动端付费重试移除此前已关闭。不要重新打开或重复实现，除非新证据证明回归。

## 4. 当前主线工作

### A. AI-INT 安全与联调（最高优先级）

总账：[#46](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/46)

| Issue | 当前工作 | 优先级/状态 |
|---|---|---|
| #42 | 上传协调器并发去重、账号隔离、Create 结果未知恢复 | P1 / BLOCKED |
| #44 | 本地正式链路门禁、同任务恢复、未知计费保护 | P1 / BLOCKED |
| #51 | 区分明确 ASR 4xx 拒绝与真正未知，防止队列永久阻塞 | P1 / OPEN |
| #52 | httpx/httpcore 日志不得输出供应商签名结果 URL | P2 / OPEN |
| #50 | OSS 测试资源隔离及 RAM 最小权限证明 | P2 / BLOCKED（G4 前置） |
| #49 | upload-only 清理进程不应依赖模型凭据 | P2 / OPEN（首次部署前处理） |
| #53 | 离线读取已缓存结果、Worker 停止语义、状态文案 | P2/P3 / OPEN |
| #54 | AI 原片预览按宽高比与旋转元数据等比适配 | P2 / OPEN |

已知事实：
- G1 本地隔离鉴权：PASS WITH NOTES。
- G2 OSS 上传契约：18 项 PASS；测试 harness，不等于 App 真机上传。
- G3 历史 90 秒短样本曾完成总结和章节；高光为合法零候选。该历史证据不是当前 main/RC 的全链路复验。
- #56 已关闭；移动付费自动重试的零费用门禁测试已有证据。
- G4 真实付费执行仍 NO-GO。需核对 G3 账单/诊断提交、OSS 最小权限/风险决定、单任务技术门禁、全新隔离环境零费用 preflight，并按原授权由所有者明确放行。
- Backend 正式部署未执行；不得将本地 G1/G2/G3 或历史云测描述为生产部署。

### B. AI-01 / Phase 11.2

Issue：[#25](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/25)

主体实现已进入 main；当前不是重新开发任务。剩余为 #42/#44 安全缺陷、同任务恢复/账号隔离，以及当前 main 的真实登录→授权→提取→上传→任务创建→状态/结果恢复联合真机验收。

### C. AI-02 / Phase 11.5

Issue：[#26](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/26)

工作台主体已实现。剩余为当前 main/RC 的真实 AI-01/02 联合链路、缓存/断网/冷启动/账号切换、章节/总结/高光结果人工定性验收，以及 G4 安全和费用门禁。历史 G3 的零高光结果不能证明高光推荐质量。

明确不做：ASR 字幕编辑或烧录；字幕识别/后期继续由剪映完成。

### D. AI-03 / Phase 11.7

Issue：[#27](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/27)

主体实现已合入 main。PR #75 已补强单片段真机导出音轨断言，并更新验收报告。

已验证：NOH-AN00 单片段真实端到端导出 1/1、音轨保留、MediaStore 发布；AI 工作台 Compose 23/23。

仍 NOT TESTED：
- 多片段连续批量导出、批量警告确认、部分失败与重试；
- 弹幕画面及时间同步视觉/逐帧核验；
- 相册人工播放、系统分享、剪映导入；
- App 单入口完整手工流程；
- AI-03 真机取消/强杀/恢复、存储不足与方向组合等补充场景。

不得把单片段 PASS 扩大为多片段批量验收 PASS。不得重做媒体引擎。

## 5. UX、兼容性与技术债

| Issue | 事项 | 归类 | 处理策略 |
|---|---|---|---|
| #1 | UX-03-03-B-02-A 能力适配与 Registry/缓存装配 | 历史状态待核对 | 用户已多次报告完成；Issue 正文仍为旧待办且历史评论留有人工审批待确认。先核对对应最终报告/批准记录，不重新开发、不凭口头状态直接关闭 |
| #17 | FPS 滑条点击禁用档可能误选其他帧率 | P2 缺陷 | 与 FPS UI 回归集中处理；50/60 档点击禁用位置不得提交 |
| #22 | Media3 极端竖屏自定义规格 2160×4096 宽高交换 | P2 缺陷 | 保留独立回归，按真实画布/方向规则修复 |
| #23 | 取证工具失败后仍临时发布相册 | P2 QA 工具缺陷 | 修复测试工具失败清理/发布语义，不放宽生产产物门禁 |
| #13 | Bootstrap IO 异常缺少统一记录 | 技术债 | 后续集中处理 |
| #14 | Bootstrap 临时目录清理任务隔离 | 技术债 | 后续集中处理 |
| #16 | 24/25 FPS 从其他 FPS 切换的未来风险 | CONDITIONAL | 只有正式启用相应 Registry 能力前才处理 |
| #5 | 历史回归与发布证据缺口 | 发布总账 | 保持 OPEN；以发布报告的当前 P0/P1/NOT TESTED 清单为准 |

## 6. 后续规划（不进入当前冲刺）

- #37 D3 统一任务中心：DEFERRED。等 AI-01/02/03 稳定后再设计，避免重复任务状态机、存储和 UI。
- AI-03 每片段样式/模板选择等 P3 增强：不阻塞本轮批量闭环验收。
- 不重新启动 Phase 9/10 已完成的媒体引擎开发，除非具体缺陷有可复现证据。

## 7. 正式发布阻断项

以 `docs/management/release/RELEASE-ACCEPTANCE-REPORT.md` 为准，当前仍 NO-GO：

1. Android Release 签名配置、证书指纹、正式签名 APK/AAB 与安装升级验证。
2. Release 明文流量配置修复或经所有者书面接受；备份策略需评审。
3. 正式签名 RC 上的设备矩阵与当前版本 AI-01/02/03 联合验收。
4. iQOO Neo 10、OPPO PGFM10、Pixel API 36 等设备补测；真实强杀、ENOSPC、权限撤销、源文件删除等异常注入。
5. 多片段 AI-03、相册播放与剪映导入手工走查。
6. 生产 OSS 专用 RAM 最小权限、生产部署/HTTPS/API+Worker 同版本与单实例、容量检查、备份恢复演练。
7. 监控指标、阈值告警、通知渠道。
8. 更新当前 SHA 的 CI 与发布证据，重新评审 GO/NO-GO。

## 8. 推荐执行顺序

1. 集中修复 #42/#44/#51/#52；并行核实 #50、#49、#53、#54。
2. 完成 #46 的 G4 前置安全核对与零费用 preflight；未获新放行前不发起真实付费分析。
3. 对当前 main 完成 AI-01/02 联合验收，完成后再评估 G4 放行。
4. 对 #27 完成多片段批量导出及实际用户流程验收。
5. 集中处理 #17/#22/#23 与测试工具技术债；核对 #1 的历史关闭证据。
6. D3 后移。
7. 最后完成 #5 正式发布门禁；任何未验证项不得标记 PASS。

## 9. 管理约束

- 以 main 的实际代码、PR 合并记录、测试原始输出和真机证据为准；Issue 状态不得替代验收。
- 已合并主体代码不重新开发；只处理真实未完成验收或可复现缺陷。
- 不把 NOT TESTED 改写为 PASS；不把历史基线测试冒充当前 RC 结果。
- 不修改生产代码、不部署、不发布、不自动合并；本文件及 Issue 管理仅属于非编码研发管理。
- 真实供应商调用、OSS 写操作、生产服务器操作和费用必须严格遵守所有者明确授权。
