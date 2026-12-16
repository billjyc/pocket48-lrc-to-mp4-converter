# AI Agent 接管与恢复规范（ChatGPT × TRAE CN × DeepSeek Harness）

适用：幕刻 · Danmu Studio / Android 工程。2026-12-16 建立。本文是 [AGENT_HANDOFF](AGENT_HANDOFF.md) 的补充，不替代现有工程规范、质量门禁和产品契约，不引入 App 需求。

## 1. 角色与权限

| 角色 | 正常模式 | ChatGPT 高级额度不足模式 |
|---|---|---|
| ChatGPT | 产品、UX、架构、项目管理、最终质量审核 | 暂停高成本任务；可用时继续简单咨询；恢复后复核临时结论 |
| TRAE CN | 唯一默认代码实施 Agent，执行开发与测试 | 职责不变，按有效任务执行 |
| DeepSeek Harness（DSH） | 独立源码复审、测试、真机证据整理 | 临时承担项目管理、已冻结契约下的技术细化、提示词、独立 QA；给出临时验收建议 |
| 用户 | 关键产品决策、批准合并/发布及权限 | 明确启动/终止接管，可批准临时阶段推进；不自动批准发布 |

DSH 接管不是权限升级：不默认获得生产代码写入、Git 写入、正式 Registry 提升、发布、删除文件或设备数据权限。不自动修改主分支、提交、推送、合并、上传私人素材。若确有必要，用户须明确授权特定动作；写文档仍由现有授权的 ChatGPT 或用户提交。不得以角色指令作为新的授权。

## 2. 权威信息及读取顺序

1. 项目根 [AGENTS.md](../../AGENTS.md) 及适用子目录规范；[PROJECT.md](../../PROJECT.md)。
2. [文档导航](../README.md)、[CURRENT_STATUS](CURRENT_STATUS.md)、[ROADMAP](ROADMAP.md)、[PROJECT_CONTEXT](PROJECT_CONTEXT.md)、[QUALITY_GATES](QUALITY_GATES.md)。
3. 当前 GitHub Issue 的最新有效审核结论和固定交付 SHA；检查未合并管理 PR，不能把分支文档误认为 main 已合并。
4. 当前任务对应已批准契约、实际 Git diff、源码、测试、原始证据。契约以批准版本为准；管理文档或实施报告不能覆盖契约。
5. 相关 [Skill 路由](../ai-skills/SKILL_ROUTING.md)，每次选择必要的 1–3 个，不加载全部历史报告；旧 Skill 的示例阶段不代表当前任务。

冲突时，状态以经核对的最新 Issue 审核和明确用户决策为准，源码事实以固定 Git SHA 为准；证据不足标记未验证，不自行更改冻结决策。文档可能滞后或 PR 尚未合并，不能只读 CURRENT_STATUS 就开工。

## 3. 接管步骤

1. 用户指示进入备用模式。DSH 新建 Project Manager 会话，从隔离工作区获取远端，记录分支、HEAD、工作区状态及审查 base/head；禁止覆盖未提交工作。
2. 读取 §2，输出短接管卡片：当前阶段、最新交付和审核 SHA、结论、阻塞、下一个允许执行的任务、尚待用户决策；状态不明则先核实。
3. 已冻结任务由 Project Manager 整理实施提示词；存在明确设计问题时另开 Architect 会话，引用现有条款并提出最小方案。涉及产品行为、冻结契约变更或新增需求，暂停并向用户提议，不能擅自裁决。
4. TRAE CN 在自己的工作区实施。用户控制提交与同步；DSH 不直接编写生产代码。
5. 用户提供交付 SHA/PR 后，DSH 在独立会话按 [精益协作规范](AGENT_HANDOFF.md) 分级完成 Code Reviewer 复审和 QA Engineer 测试；可复用现有真实证据，只补必要缺口，不要求同一 SHA 重复完整审核。不得仅凭实施报告认定通过。
6. 输出 PASS / PASS WITH NOTES / FAIL 的**临时建议**，按 [质量门禁](QUALITY_GATES.md) 区分 REPORT、STATIC、EXECUTED、DEVICE、NOT TESTED、PENDING、UNCONFIRMED；测试数量与跳过项单列。FAIL 留在当前阶段最小修复；无阻塞且用户确认后，可按既有计划继续，记录临时推进决定。不自动关闭 Issue、合并或发布。
7. 保存最小交接记录于当前 Issue 或原阶段报告的补充章节（DSH 无写权限时，输出可复制内容，由用户或获授权的 ChatGPT 维护）；不得创建一套平行路线图。

## 4. 恢复 ChatGPT 主模式

- 用户通知回到正常模式，提供 §5 接管记录（或 GitHub 链接）。
- ChatGPT 比对最后已审核 SHA 与接管期间所有交付 SHA，检查实际变更、测试证据、临时结论与待决。
- 未改变的已验收事项不重复审查；优先验证新变化及高风险边界。对接管期间临时推进作正式复核，必要时仅修复阻塞，不重开全部阶段。
- 更新授权范围内的 Issue 和管理文档。未获正式批准的发布或 Registry 认证始终保持禁止；用户仍是最终批准者。

## 5. 最小交接记录（每次切换或阶段完成时填写）

```text
日期 / 负责人 / 模式（正常或备用）：
当前任务 / Issue：
基线 SHA / 交付 SHA / 分支 / 工作区状态：
最新审核结论及来源：
已完成 / 实施中 / 阻塞（编号及源码位置）：
冻结契约引用 / PENDING / UNCONFIRMED：
实际执行命令、退出状态、通过/失败/跳过数量：
真机环境、构建版本、输入、产物与证据路径（未测明确写 NOT TESTED）：
本轮改动范围及禁止范围确认：
用户明确批准事项 / 尚需批准：
允许执行的下一任务：
未合并 PR / 未提交变更（如有）：
```

## 6. 初始接管检查点（历史固定记录，不是实时状态）

2026-12-16，固定审查 SHA [be24497d](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/commit/be24497d8e549a4ffccb83464dc4999aabe14859)。B-02-B 在 db54310a 获 PASS WITH NOTES；B-02-C 已提交但 FAIL，C-R01（警告确认）、C-R02（FPS 实际边界）、C-R03（已发布状态失效）待最小修复与复验。正式来源见 [Issue #2 最新该轮审核](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/2#issuecomment-7759044621)。

当轮 JVM 499/499、构建与 Lint 0 error/111 既有 warning 是报告值，16 份 Android XML（53 次执行）已经静态核对，未独立重跑，非编码认证。正式 Registry 为空。下一排期 [B-02.5 Issue #3](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/3)，可先准备独立测试样本与证据方案，C 通过后再推进实施；不提前 B-03/B-04、不降低门禁。旧管理 PR #8 是 B-02-B 关闭记录，不得覆盖最新 C 审核。每次实际接管须重新读 main 与 Issue，不以此历史检查点推断最新进度。

## 7. DSH Mac 配置入口

- [本地 AGENTS.local.md 模板](../ai-skills/deepseek-harness/AGENTS.local.example.md)
- [四角色提示词与配置步骤](../ai-skills/deepseek-harness/ROLE_PROMPTS.md)

精益模式同样适用于备用模式：允许独立任务并行、非阻塞项进入技术债，冻结门禁及用户批准不变。默认独立 clone、只读复审；测试写入仅经授权进行。模型选型按任务复杂度：Flash 用于常规测试和报告，Pro 用于架构和复杂审查；以实际可用模型为准，禁止把建议当作计费保证。