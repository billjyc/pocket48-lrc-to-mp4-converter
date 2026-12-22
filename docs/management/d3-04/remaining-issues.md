# 剩余问题与未验证事项（D3-04）

## 1. 外部/环境阻塞（非功能缺陷）

| 项 | 状态 | 说明与后续 |
| --- | --- | --- |
| GitHub 推送、创建 PR、等待 GitHub Actions CI | 已执行（PR #158） | 网络恢复后已推送分支并创建 PR [#158](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/158)；CI 最终结论以该 PR checks 为准（初始 fetch 失败记录见 `baseline.md`） |
| 真实回放供应商外网下载/播放列表切换 | BLOCKED | 无授权真实回放素材且无外网；已完成本地真实 socket HTTP 链路 A01–A28 |
| 真实付费 ASR/LLM 与真实计费流水 | BLOCKED（按范围禁止） | 零真实付费；全部使用 Fake/Mock 与 JVM 计数，不等价真实供应商计费 |
| Python 后端隔离端到端/离线测试 | **已解除（Review Fix 01）** | 独立临时虚拟环境 `/tmp/pocket48-d3-04-review-python`（Python 3.12.12）安装锁定依赖；完整 pytest 775 passed/3 skipped/0 failed；隔离 AI01–AI20 矩阵 21 行 PASS；未修改后端生产代码。物理 Android 客户端 ↔ 本地隔离 API 跨进程联调仍 NOT TESTED，详见 [backend-isolated-verification.md](backend-isolated-verification.md) |
| 正式签名发布 #116 / 生产部署 | OUT OF SCOPE | 未修改签名、applicationId、发布配置 |

## 2. 本轮未覆盖的真机/人工场景（NOT TESTED）

| 项 | 状态 | 说明 |
| --- | --- | --- |
| 真实系统读取权限撤销与恢复 | **已补验（PASS，Review Fix 01）** | 受控 Debug Provider 真实构造 `SecurityException`/`FileNotFoundException` + 真实 MediaStore 删除；任务详情前台 RESUMED 自动复核与点击打开前复核；恢复授权后恢复按钮；未修改系统/其他应用权限。见 [ui-accessibility-review-fix.md](ui-accessibility-review-fix.md) |
| 横屏布局（任务中心/恢复/导出新页面） | **已补验（PASS，Review Fix 01）** | 真机 MainActivity 横竖屏切换/横屏重建/返回路径 + 844×390 Compose 矩阵（8 类页面/弹窗 × 字体 1.0/2.0） |
| 人工 TalkBack 听审 / 焦点顺序 / 键盘遮挡 | TalkBack 人工听审仍 NOT TESTED；Compose 语义已补验 | 设备 `accessibility_enabled=0` 且无 TalkBack；新增 5 项 Compose 语义测试（选中态/进度/禁用/弹窗模态/阅读顺序）；人工步骤与预期见 ui-accessibility-review-fix.md；键盘遮挡未单独注入 |
| 真机分屏临时失焦 | **分屏入口已实测（PARTIAL）** | 真机进入分屏（应用主窗 + 系统设置副窗），dumpsys/截图证据；临时失焦/后台/取消规则由 ExportForegroundSession JVM + 真机旋转/重建覆盖；导出运行期主动切换分屏/锁屏/旋转全组合 NOT TESTED（人工步骤见文档） |
| 真机系统权限弹窗点击/回调 | NOT TESTED | JVM 覆盖等待/迟到回调与焦点未恢复 |
| 连续临时失焦 >180s 设备保持 | NOT TESTED | JVM 可控时钟覆盖；未人工保持 180s |
| Finalizing/Saving 真实卡死设备注入 | NOT TESTED（本轮） | JVM `ExportStallDetectorTest`/`ExportServiceTerminalTest` + 历史 Release-02 设备证据；本轮未重复该阶段真机卡死 |
| 熄屏 >180s 恢复脚本 | NOT TESTED（本轮） | 历史 `run_freeze_recovery.sh` 300s 证据；本轮重跑真实进程冻结 200s（`run_stop_freeze_recovery.sh`） |
| 10 分钟 / 30 分钟长视频本轮重跑 | NOT TESTED（本轮） | 沿用第二批/Release-02 历史长视频基线；本轮真实导出 19 个 MP4 均短片段/局部验证 |
| 真实 OS 杀进程后回放恢复 | NOT TESTED（本轮） | 以新协调器 + 真实 journal/分片目录验证重启恢复；真实强杀此前用于导出/AI 片段 |
| 连接超时黑洞单独注入 | NOT TESTED（单独） | 读取超时真实注入；连接超时共用 OkHttp 客户端配置 |
| 其他 OEM 后台策略 | NOT TESTED | 仅 HUAWEI NOH-AN00 / HarmonyOS 4.2.0.196 |

## 3. 已记录的非阻塞限制/设计取舍

- 任务中心为只读聚合，不提供批量取消/自动重试/AI 直接取消重试；AI 创建/重试/重新分析留在原授权流程（避免第二套状态机与重复计费）。
- 回放下载 journal 仍只跟踪最近一场任务（#153 历史库/长期保留未实施）；不同回放的新下载可覆盖旧任务记录（旧任务分片目录按孤儿缓存回收）。
- 不可续传/旧版本缺完整性或来源身份的历史分片保守判定为需重新下载；不会盲目复用。
- 单次导出有真实已耗时；批量/AI 队列未持久化开始时间，不展示已耗时（不伪造）。
- 后端与真实服务联调、正式签名与发布审批属于外部阶段，不在本批范围。
- 本轮新增了 `ReplayDownloadFiles` 的内部可用空间注入构造与 `ReplayDownloads.redownload()` 契约方法；均为内部/向后兼容变更（默认方法委托 `submit`，现有 Fake 无需修改）。

## 4. 需所有者决策

- 是否在获得授权后补充：真实供应商回放链路、真实付费 ASR/LLM 计费核对、真实系统权限/分屏/横屏/人工 TalkBack 走查、#153 历史保留策略评审。
- 已按模板创建 PR #158，保留 GitHub Issue 等待 Codex 独立审核（未合并 main、未关闭 Issue）。
