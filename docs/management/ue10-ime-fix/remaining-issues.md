# 剩余问题与未验证事项（Issue #177，第二轮整改后）

| 项目 | 状态 | 说明 |
| --- | --- | --- |
| Issue #171 回归依赖 | 已解决 | PR #176 已合并到 main；API 36 D3 gallery 5/5、API 28 UnifiedWorkspace temporaryTiming 5/5 通过；10 类回归 102 项通过 |
| API 28 MediaStore 测试权限 | 已解决（测试层） | debug Manifest 增加 `READ_EXTERNAL_STORAGE maxSdkVersion=28`，测试 Rule 仅 API<=28 授予 READ/WRITE；API 28 全新安装目标测试 5/5、完整 TaskCenter 9/9 通过；release Manifest 未变 |
| API 35 真机 | NOT TESTED | API 35 在 `P4_API35` 模拟器验证；未连接 API 35 真机 |
| OPPO PGFM10 真机 | NOT TESTED | 当前未连接，不影响 #177 主缺陷验收 |
| API 36 模拟器 AVD `hw.keyboard` | 验收期间临时调整并已恢复 | 为使 API 36 模拟器真实弹出软键盘，验收期间临时设 `hw.keyboard=no`（原 `yes`，已备份）；完成后恢复原配置 |
| 截图覆盖 | 部分 | 修复前后截图覆盖 API 36 原始问题（1080×2340 竖屏 1.0 深色 IME 可见/输入错误/收起）；其余尺寸/字体/主题通过断言与测量日志验证 |
| 滚动位置策略 | 已文档化 | IME 收起后保留必要自动滚动后的位置并在恢复范围合法 clamp；无额外跳动；实测数据见 `review-fixes-round2.md` |
| 极窄/折叠屏/多窗口 | NOT TESTED | 本轮覆盖 360dp、384dp、390dp、411dp 与横屏；未逐一覆盖折叠屏/多窗口 |
| API 28 release 读取 MediaStore | 范围外 | 本次权限解决仅限定 debug/test；当前产品范围不依赖 API 28 MediaStore 读取；若未来支持需单独评估 |
| 真实付费 AI / 导出编码 | 不在范围 | 未调用真实付费 AI；导出引擎相关仅回归既有夹具 |
