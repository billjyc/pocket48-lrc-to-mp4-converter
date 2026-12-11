对当前 Android 直播弹幕生成器进行全面架构审查。

请使用：
- android-architecture-review
- android-kotlin-architecture

检查内容：

1. 项目模块划分是否合理。
2. 是否正确使用 MVVM。
3. 是否合理使用 Clean Architecture。
4. UI、Domain、Data 层是否分离。
5. Repository 和 UseCase 是否职责清晰。
6. 是否存在 God Class。
7. 是否存在循环依赖。
8. 是否存在过度设计。
9. 是否存在业务逻辑耦合。
10. 是否便于后续扩展。

输出：
- 当前架构图
- 模块依赖图
- 问题清单
- 严重程度
- 推荐架构
- 分阶段重构方案

本轮只审查，不修改代码。不得臆造不存在的模块或技术。