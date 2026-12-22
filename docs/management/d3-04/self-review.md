# D3-04 自审清单

## 1. 范围与合规

- [x] 仅实施 #150、#152 及 #37 验收收尾；未实施 #153 历史库/长期保留。
- [x] 未修改 Python 后端生产代码；未调用真实付费 ASR/LLM；未使用生产数据库/OSS/凭据。
- [x] 未修改 applicationId、签名配置、发布配置；未修改生产服务器；未删除用户已有作品/素材。
- [x] 未纳入 APK/AAB/大型 MP4/缓存/真实凭据；媒体原始 MP4 仅存 `/tmp`，仓库仅提交脱敏校验文本。
- [x] 未关闭 GitHub Issue、未合并 main、未发布正式版本。
- [x] 未删除或跳过有效测试，未弱化既有断言；既有 JVM 1100 项与设备测试全部保持通过。
- [x] 不将未验证场景标记为 PASS（BLOCKED/NOT TESTED 均明确列出）。

## 2. 架构与代码质量

- [x] 依赖方向保持 `UI → Domain ← Data`：新增 `ReplayDownloads.redownload` 为 Domain 契约（默认实现委托 `submit`），`ReplayDownloadsImpl` 在 Data 层委托协调器；Composable 未新增业务逻辑。
- [x] 修改最小：集中在回放下载协调器/文件/接口与 EditorViewModel 提交分支；未触碰导出编码引擎、任务中心聚合或 AI 业务状态机。
- [x] 未引入全局可变状态、Service Locator、GlobalScope；新增测试服务器线程为 daemon 线程并在 `close()` 回收。
- [x] 协程取消传播：取消异常在下载器/协调器/ViewModel 均继续抛出；`finish` 使用 `NonCancellable` 写终态；测试确认取消无残留。
- [x] 异常处理：保留原因并转换为明确状态/本地化消息；无空 catch；`ReplayDownloadFiles` 空间不足抛出 `IOException` 并落 Failed。
- [x] 测试可测性改动仅内部构造注入（`ReplayDownloadFiles(context, availableSpaceBytes)`），生产默认路径不变。
- [x] 并发/竞态：显式重下与普通提交分离；完成先到不被取消覆盖；证明合并使用 `proofMutex`；取消双击去重。

## 3. 安全与数据完整性

- [x] 生产 host/HTTPS/白名单校验未被绕过：测试 URL 仍为 `https://idol-vod.48.cn/...`，仅测试客户端拦截改写到本地 socket。
- [x] 不持久化原始签名 URL：manifest 只存 URL SHA-256 摘要、media sequence、长度、SHA-256。
- [x] 重新下载不删除已验证且仍匹配的分片；损坏/截断/缺证据/身份变化分片不复用。
- [x] 取消/失败只清理派生与 `.part`，已发布素材/相册作品不受影响；磁盘孤儿目录在重启回收（失败/取消保留可重试分片）。
- [x] 没有真实凭据、令牌、设备标识或用户隐私写入仓库/日志；截图来自测试夹具，无用户数据。
- [x] 未修改 `keystore.properties`/签名资料；未读取或拷贝正式密钥。

## 4. 测试与证据

- [x] 新增 JVM：`ReplayNetworkRecoveryTest`（14）、`EditorViewModelTest`（+3）、`AiAudioUploadCoordinatorTest`（+1）。
- [x] 新增设备：`ReplayNetworkMatrixDeviceTest`（11）、`D3CrossPageUiTest`（+1）、`D3RecoveryUiTest`（+1）。
- [x] 测试使用真实断言与请求计数，无固定延时掩盖竞态；仅有界等待用于观察请求/终止条件。
- [x] 历史证据与本轮证据明确区分（媒体验证文档标注 `scene-c-process-kill-recovery` 为历史；X7 真实杀进程与 C4 熄屏/长视频重跑标注历史）。
- [x] 所有结论可追溯到具体日志/校验文本/截图路径。

## 5. 发现的问题与自我修正

- 审阅中发现 `ReplayDownloadsImpl.redownload` 初版调用参数顺序不兼容尾随 lambda，以及 `ReplayDownloadFiles` 次要构造上的 `@param:` 使用错误，已在提交前修复并重新构建通过。
- 发现显式“重新下载”被严格续传校验阻断（D3-04-D01，P1），已修复并补充 JVM + 真机回归。
- 发现失败任务重启后分片被清理（D3-04-D02），已修复并补充真机回归。
- 发现测试证据缺口（D3-04-D03），已新增真实 HTTP 测试服务与空间注入，A01–A28 全部可核查。

## 6. 仍需独立审核关注点

1. D3-04-D01 的语义边界：显式 `redownload` 是否与产品文案/确认弹窗一致（仅用户显式重下跳过前置硬门禁，后续仍逐片校验）。
2. D3-04-D02 对设备存储的影响：失败/取消任务保留分片直到重试或丢弃/重启回收；若用户长期不处理，可能多占一份分片空间（与原“失败保留分片”设计一致；`DismissReplayResult`/删除项目会调用 `discard`）。
3. `ReplayDownloadFiles` 新增内部测试构造与 `ReplayDownloads.redownload` 默认方法对 Hilt/Fake 的兼容性（已通过全量 JVM 与构建验证）。
4. NOT TESTED 项（真实权限撤销、横屏、人工 TalkBack、真实供应商链路、真实 OS 强杀回放重启）需在后续授权/UE 验收补充。
5. 已创建 PR #158 并等待 GitHub Actions CI 与 Codex 独立审核；CI 状态以 PR checks 为准。
