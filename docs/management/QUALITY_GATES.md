# 质量门禁

## 证据分级
REPORT：实施者报告；STATIC：固定 SHA 源码/测试静态核查；EXECUTED：原始测试或 CI 日志；DEVICE：指定真机真实运行、产物及证据。等级描述证据来源，不互相替代。PASS / PASS WITH NOTES / FAIL / NOT TESTED；待决 PENDING 与未经确认 UNCONFIRMED 保留。READY/PLANNED 表任务状态。

## 每阶段
- 实施前确认 HEAD、范围、脏工作区；保留用户已有改动。对比 base/head 实际差异，未跟踪文件也纳入证明。
- TRAE 执行 ./gradlew :app:testDebugUnitTest、:app:assembleDebug、:app:lintDebug；记录环境、退出状态、原始结果及新增/回归数量。不得弱化原测试或把跳过计为通过。
- 并发用确定性乱序/取消/ABA 测试，实际多线程需要独立证据。Android 运行时与 JVM 分开。
- 导出验证区分声明、实际编码器、验证记录。验证产物需容器、音轨、PTS、完整解码及已批准容差；失败不发布；旧规格结果不得授权当前请求。
- UI 测试含关闭零影响、确认/取消、预览/导出一致、大字体、暗/亮主题；真实功能未接线时只能标夹具验证。
- 不因报告中的“PASS”自动关闭 Issue；ChatGPT 依据证据审核，区分阻塞与附注，给出下一阶段指令。

当前回归报告基线 374 JVM；非真实 CI 证明。
