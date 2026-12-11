使用：
- $android-kotlin-testing
- $android-testing-quality
要求 Codex 建立以下测试：
测试模块	测试内容
LRC Parser	正常、异常、空文件
Timeline	乱序、重复时间戳
Danmu Layout	长文本、Emoji、换行
ViewModel	加载、成功、失败
Renderer	帧生成、时间同步
Encoder	编码失败、资源释放
Export	保存、取消、文件完整性

特别建议增加一个测试：332 条真实留言的完整回放测试，检查最后一条留言时间、显示顺序和渲染结束时间是否正确。