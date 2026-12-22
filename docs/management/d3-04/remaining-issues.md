# 剩余问题与未验证事项（D3-04）

## 1. 外部/环境阻塞（非功能缺陷）

| 项 | 状态 | 说明与后续 |
| --- | --- | --- |
| GitHub 推送、创建 PR、等待 GitHub Actions CI | BLOCKED（本轮环境） | 环境无法访问 GitHub（代理 `SSL_ERROR_SYSCALL`、直连超时、无 `gh`）；本轮已在本地分支 `fix/d3-04-final-acceptance` 提交。网络恢复后执行 `git push -u origin fix/d3-04-final-acceptance` 并按任务模板创建 PR、跟进 CI |
| 真实回放供应商外网下载/播放列表切换 | BLOCKED | 无授权真实回放素材且无外网；已完成本地真实 socket HTTP 链路 A01–A28 |
| 真实付费 ASR/LLM 与真实计费流水 | BLOCKED（按范围禁止） | 零真实付费；全部使用 Fake/Mock 与 JVM 计数，不等价真实供应商计费 |
| Python 后端隔离端到端/离线测试 | BLOCKED（环境） | 默认 Python 无 pytest；`uv run --offline` 缺 fastapi 等缓存包；本轮仅静态契约核对，未修改后端 |
| 正式签名发布 #116 / 生产部署 | OUT OF SCOPE | 未修改签名、applicationId、发布配置 |

## 2. 本轮未覆盖的真机/人工场景（NOT TESTED）

| 项 | 状态 | 说明 |
| --- | --- | --- |
| 真实系统读取权限撤销与恢复 | NOT TESTED | `TaskVideoAccess.Denied` + 重新检查分支已实现，仅代码审查；未在真机注入系统权限撤销 |
| 横屏布局（任务中心/恢复/导出新页面） | NOT TESTED | 本轮未逐页横屏走查；竖屏与 360dp 已覆盖 |
| 人工 TalkBack 听审 / 焦点顺序 / 键盘遮挡 | NOT TESTED | Compose 语义与文本/可点击断言通过；未启用真实读屏人工听审 |
| 真机分屏临时失焦 | NOT TESTED | JVM 会话与卡死检测覆盖；未真机操作分屏 |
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
- 网络恢复后是否按既定 PR 模板创建 PR 并等待 Codex 独立审核（本轮未推送、未创建 PR、未关闭 Issue）。
