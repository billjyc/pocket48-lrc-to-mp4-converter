# TRAE CN 多模型分阶段使用指南

> 适用场景：TRAE CN Free、自定义 API、Agent Coding、1～2 周集中冲刺开发。目标：平衡设计质量、工程质量与 API 成本。

## 1. 模型定位

| 模型 | 定位 | 使用原则 |
|---|---|---|
| DeepSeek V4.1 Flash | 日常执行模型 | 默认使用，负责阅读、整理、编码、测试与局部修改 |
| DeepSeek V4 Pro | 技术设计模型 | 复杂逻辑、架构、详细设计、疑难问题 |
| Qwen4-Max | 高质量设计与评审模型 | UI 首稿、视觉设计、截图评审、复杂方案复核 |

## 2. 分阶段模型速查表

| 阶段 | 首选模型 | 升级或复核模型 | 主要产出 |
|---|---|---|---|
| 需求分析 | DeepSeek Flash | DeepSeek Pro | 需求清单、边界条件、验收标准 |
| 现有工程分析 | DeepSeek Flash | DeepSeek Pro | 模块关系、影响范围、现状总结 |
| 总体架构设计 | DeepSeek Pro | Qwen4-Max | 架构、模块职责、技术选型 |
| 详细设计 | DeepSeek Pro | Qwen4-Max | 数据流、状态管理、接口、异常处理、测试方案 |
| UI/UX 方案 | Qwen4-Max | DeepSeek Pro（逻辑复核） | 页面布局、交互流程、视觉规范 |
| 首版 UI 原型 | Qwen4-Max | — | HTML/CSS 原型、关键页面效果 |
| UI 局部迭代 | DeepSeek Flash | Qwen4-Max | 字体、颜色、间距、组件调整 |
| UI 视觉验收 | Qwen4-Max | — | 截图评审、视觉一致性检查 |
| 开发任务拆分 | DeepSeek Flash | DeepSeek Pro | 子任务、依赖、验收条件 |
| 功能编码 | DeepSeek Flash | DeepSeek Pro | Kotlin/Java/Compose 实现 |
| 复杂功能与重构 | DeepSeek Pro | Qwen4-Max | 跨模块修改、复杂逻辑实现 |
| 构建与测试 | DeepSeek Flash | DeepSeek Pro | Gradle 构建、单元测试、回归测试 |
| Bug 排查 | DeepSeek Flash | DeepSeek Pro / Qwen4-Max | 根因分析、修复及复验 |
| 性能优化 | DeepSeek Pro | Qwen4-Max | 性能瓶颈、优化方案、验证指标 |
| 最终 Code Review | DeepSeek Pro | Qwen4-Max | 风险、缺陷、架构一致性 |
| 文档整理与发布 | DeepSeek Flash | DeepSeek Pro | 更新记录、交付文档、发布清单 |

## 3. 推荐开发流程

```text
需求分析 / 工程扫描       DeepSeek Flash
          ↓
架构与详细设计            DeepSeek Pro
          ↓
UI/UX 设计与首版原型      Qwen4-Max（仅 UI 相关需求）
          ↓
局部调整 / 任务拆分       DeepSeek Flash
          ↓
功能开发 / 构建 / 测试     DeepSeek Flash
          ↓
复杂问题 / 性能优化        DeepSeek Pro
          ↓
最终视觉评审              Qwen4-Max（仅 UI 相关需求）
          ↓
代码审查 / 文档交付        DeepSeek Pro / Flash
```

非 UI 类需求可以跳过 UI 设计和视觉评审阶段。对于 Media3、FFmpeg、视频渲染、编码器兼容性等高风险技术任务，可直接使用 Pro 设计，再交给 Flash 执行明确的子任务。

## 4. 模型切换规则

- 默认使用 Flash；任务涉及复杂架构、并发、跨模块重构时直接使用 Pro。
- Flash 连续两次修复失败、重复尝试同一方案或无法定位根因时，停止盲目重试，切换 Pro。
- Pro 给出明确方案后，常规实现和测试切回 Flash；高风险实现可继续使用 Pro。
- 需要从零设计视觉风格、直接分析截图或进行最终视觉验收时使用 Qwen4-Max。
- 只有颜色、间距、文案、按钮位置等局部调整时，优先 Flash；必要时再由 Qwen 复核。
- Pro 仍无法解决复杂任务，或方案存在重大不确定性时，使用 Qwen4-Max 独立复核，而不是让两个模型重复执行整个任务。

切换模型时，优先交接已有需求、详细设计、文件路径、Git Diff、失败日志及未解决的问题，避免重新扫描整个仓库。不要为了每个微小修改频繁切换会话，以免损失缓存收益。

## 5. TRAE Agent 配置建议

| 配置 | Flash | Pro | Qwen4-Max |
|---|---|---|---|
| 默认用途 | 执行 | 技术设计 | 视觉设计/评审 |
| Thinking | 常规任务优先关闭或降低 | 复杂任务开启 | 首稿和复杂评审开启 |
| 上下文 | 优先默认；必要时测试 64K～128K | 优先默认，按设计规模调整 | 可从 128K 测试 |
| 工具调用 | 先使用默认值 | 按任务需要调整 | 短任务可测试 20～30 轮 |
| Skills / MCP | 按需启用 | 按需启用 | UI Skills 和浏览器工具按需启用 |

以上为测试起点，不是官方强制参数。以 TRAE 当前版本实际支持的字段为准。每个模型正式使用前，验证搜索文件、读取文件、编辑文件、执行命令以及多轮工具调用。Thinking 模式出现 400 或工具调用异常时，先关闭 Thinking 对照测试。

## 6. 冲刺预算与成本控制

建议初始 Token 用量目标：Flash 50%、Pro 30%、Qwen4-Max 20%。这是起始分配，不是硬性配额；纯技术开发可以降低 Qwen 占比，UI 集中设计阶段可以适当提高。

- 初始按需充值约 ¥100；达到预算的 50% 时检查输入、输出、缓存和请求次数。
- 达到 75% 时减少非关键旗舰模型调用；达到 90% 时暂停非关键任务并决定是否追加。
- 参考上一轮约 33.52M Tokens 的统计，缓存命中率已约 88.4%，应优先减少无效调用和昂贵模型的执行工作，而不是盲目追求更高缓存命中率。
- 每完成一个 Phase 或独立设计子任务，保存设计成果与验证记录，再开启下一任务。
- 不默认购买月订阅；如果某次 Sprint 的实际按量成本明显超过可用套餐，再比较有效期、额度和工具兼容性。

预算应依据真实账单校准。模型切换可能改变 Token 消耗、缓存命中率和返工次数，因此不能保证固定节省比例。本文沿用前序讨论的模型名称及分工建议，未重新核验 API 价格或对项目进行实测。

## 7. 一句话速查

**常规执行用 Flash，技术设计用 Pro，视觉设计与最终视觉评审用 Qwen4-Max。**

详细设计：Pro → Qwen 按需复核；UI：Qwen 首稿 → Flash 局部迭代 → Qwen 最终视觉验收；开发：Flash 实现 → Pro 处理疑难问题 → Flash 测试。
