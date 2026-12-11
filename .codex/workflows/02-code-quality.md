请对当前项目进行 Kotlin 和 Jetpack Compose 代码质量审查。

调用 compose-kotlin-agent-skills 和 android-kotlin-compose。

重点检查：
- Kotlin 编码规范
- Compose 状态管理
- StateFlow 和 SharedFlow 使用
- Recomposition 性能
- remember 和 derivedStateOf
- LaunchedEffect 和 DisposableEffect
- ViewModel 生命周期
- Coroutine 取消和异常处理
- UI 组件职责
- 重复代码和不必要抽象

先输出问题报告和修改计划，再分批优化。

所有修改必须保留现有功能，并通过 Gradle 编译和相关测试。