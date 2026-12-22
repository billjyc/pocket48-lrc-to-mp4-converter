# Gate 02/03：Android 核心功能、任务中心与前台导出验收

- 审计基线：Android `main` `3247cb4`
- 代码差异核对：`4b43a86`（D3-04 合并）→ `3247cb4`，`app/src/main`、`app/build.gradle.kts`、`gradle/` 无差异；RELEASE-04 OPPO 证据（基线 `d83f805`）与 D3-04 NOH 设备证据对应同一生产代码。本轮未重复执行真机仪器化测试（环境/时间限制），按 L2 证据复核并结合 RELEASE-06 临时测试签名 Release 冒烟。
- 证据来源：[d3-04/acceptance-matrix.md](../d3-04/acceptance-matrix.md)、[issue-152-final-acceptance.md](../d3-04/issue-152-final-acceptance.md)、[release-04/test-results.md](../release-04/test-results.md)、[release-05/test-results.md](../release-05/test-results.md)、[release-06/release-smoke-test.md](../release-06/release-smoke-test.md)

## 1. Gate 02：核心用户路径

| 路径 | 覆盖情况 | 结论 | 证据 |
| --- | --- | --- | --- |
| 普通创作：启动 → 新建/本地视频 → 样式 → 预览 → 画面 → 剪辑 → 导出设置 → 前台导出 → 相册 → 作品库 | 五面板统一工作台、样式切换、模板、画面区域/图片背景、片段列表、四类导出、MediaStore 发布、作品播放/重命名/分享/删除 | PASS WITH NOTES | D3-04 X1–X8 设备回归；RELEASE-04 OPPO 246 项（含 UI/无障碍/导出/持久化）；RELEASE-01 UX06 全页面走查；本轮生产代码未变 |
| 回放创作：直播链接/ID → 解析评论 → 下载回放 → 预览 → 素材复用 → 剪辑/合成/导出 | 真实 HLS 下载/续传/来源身份逐片校验/强杀恢复（H01–H14）；本地回放素材复用；真实回放供应商外网链路 BLOCKED | PASS WITH NOTES | D3-04 `real-hls-media-verification.md`、RELEASE-04 设备 HLS 13+1 项；本轮未重跑设备；外部供应商链路无授权素材 |
| AI 创作：素材 → 授权 → 上传 → 分析 → 摘要/高光 → 审核 → 调整 → 单次/批量导出 | 零付费跨进程 E2E（OPPO 真机 + 本地隔离 API/Worker/TLS/Fake 供应商/假 OSS）：1 Job、上传/分析/结果/导出、账号隔离、幂等与预算；正式 Release 默认关闭真实 AI，入口显示“正式 AI 服务尚未启用…已停用” | PASS WITH NOTES | RELEASE-05（Android PR #164 / Backend PR #9）证据与本轮复核；真实付费 Phase B BLOCKED；真实云端正例 0 高光未验证 |
| 恢复路线：中断 → 重启 → 任务中心 → 状态核对 → 手动恢复 → 查看结果 | 下载强杀两阶段恢复、导出进程强杀/冻结 200s/301s 安全收敛、AI 批次强杀不重复发布、未知状态不自动重放、任务中心只读展示 | PASS WITH NOTES | D3-04 recovery/freeze 证据、RELEASE-02 #129 收敛、RELEASE-04 OPPO 证据、RELEASE-06 force-stop 冷启恢复冒烟 |

功能要求核对：

| 检查项 | 结果 | 说明 |
| --- | --- | --- |
| 五面板统一工作台 | PASS | 样式/视频/画面/剪辑/AI 面板与折叠/常规/展开；RELEASE-06 临时签名 Release 截图与 D3/RELEASE-04 设备测试 |
| 同一素材跨业务复用 | PASS WITH NOTES | 共享素材索引/缓存与项目绑定；同场回放只下载一次（D3/UE100 证据）；外部真实供应商未验 |
| 项目独立性 | PASS | 项目草稿按项目 ID 隔离，切换/最近项目/恢复测试覆盖；Release 冒烟多项目恢复 |
| 返回路径 | PASS | 跨页返回/任务中心导航/成片页返回设备断言（D3 #148/#149） |
| 未保存输入保护 | PASS | 导出/切换/取消确认与草稿保存测试；RELEASE-04 确认框/绑定测试 |
| 文件失效处理 | PASS | 作品失效分组、素材指纹/缺失提示、失效素材不静默替换（D3-04/RELEASE-04） |
| 真实进度 | PASS | 前台导出进度与任务中心只读聚合；不伪造进度/成功（D3 #145–#148） |
| 错误提示 | PASS | 分类错误（存储不足/编码器拒绝/权限/素材不可用/超时）与建议；Release 冒烟提示 |
| 重试和取消 | PASS | 下载/导出/AI 取消与重试；取消确认；失败不发布半成品 |
| 防止重复业务提交 | PASS | 幂等键/冻结请求/导出 Journal/发布对账；零付费矩阵 D01–D30、隔离后端 AI01–AI20 |

## 2. Gate 03：任务中心与前台导出（#145–#152）

| 验收要求 | 结论 | 证据/说明 |
| --- | --- | --- |
| 任务中心按业务来源读取真实状态 | PASS | 只读聚合下载/导出/AI 上传分析/片段导出；`TaskCenterDataSourcesTest`、`TaskCenterViewModelTest`；任务中心不触发写操作 |
| 首页动态不重复 | PASS | `D3CrossPageUiTest`、`TaskCenterScreenTest` 等跨页回归（X1–X8） |
| 作品库与任务中心区分 | PASS | 作品=结果资产，任务=过程记录；EPIC-37/issue-152、`ExportHistoryScreenTest` |
| 导出期间必须保持前台 | PASS（Debug/临时签名） | README 明确；四类导出前台会话测试；临时签名 Release 冒烟导出成功 |
| 前台准入与编码状态一致 | PASS | `ExportForegroundSessionTest`、`ProjectExportCoordinatorTest`、`ExportServiceTerminalTest`；进度页就绪后才编码 |
| 取消与系统中断语义 | PASS | 取消确认、失败/中断终态、资源释放、不发布半成品；冻结 200s/301s 安全收敛 |
| 进程死亡后安全恢复 | PASS | 任务标记中断不自动重编；手动重试；下载 H10 两阶段强杀恢复 |
| 用户手动选择不被覆盖 | PASS | 手动素材保护 EXTRA-01；显式重下不静默替换；D3-04-D05 修复回归 |
| 后台/锁屏不产生重复任务 | PASS WITH NOTES | 前台约束 + 冻结超时；#129 HarmonyOS 限制为“安全停止+重试”；人工分屏/锁屏组合未全量复跑 |
| 成功输出不重复发布 | PASS | MediaStore pending 清理、导出 Journal/发布对账、AI 批次强杀不重复；RELEASE-04/06 证据 |
| 未知状态禁止未经核验重做 | PASS | D11–D14/AI05–07/AI19；未知冻结、人工核验才继续；付费任务不自动重放 |
| 导出终态释放资源 | PASS | 编码器/EGL/Surface/Muxer/WakeLock/FGS 终态释放；JVM/设备断言与冻结恢复 |
| 跨页面导航及账号切换 | PASS | 导航状态/返回；账号 scope 隔离、迟到响应丢弃、A→B→A（D3-04/RELEASE-05） |
| 普通/合并/分别/AI 片段导出 | PASS WITH NOTES | 四类导出 JVM/设备覆盖（含 OPPO 回归）；AI 真实付费片段未验；正式签名 RC 未验 |

## 3. Release 构建冒烟（非正式）

临时测试签名 Release（API31 模拟器，非正式候选）已实测：冷启动、创建 Sheet、本地视频导入（Photo Picker）、编辑器样式/五面板、原声合成导出、相册保存、作品页、任务中心、返回首页、force-stop 后恢复最近项目/作品/任务、深色模式、AI 默认停用提示（见 [release-06/release-smoke-test.md](../release-06/release-smoke-test.md)）。LRC 导入（Release 无用户入口，按产品范围）、画面区域/多片段/取消锁屏/大字体未在 Release 构建逐项执行；正式签名 RC 未构建。

## 4. 判定

- **Gate 02 Android 核心功能：PASS WITH NOTES**（当前生产代码证据充分；正式签名 RC 与外部真实回放/付费 AI 未验）。
- **Gate 03 任务中心与前台导出：PASS WITH NOTES**（D3 四批与跨页回归通过；#152/#37 仍 OPEN 建议所有者审核后关闭；正式 Release 设备矩阵未覆盖）。
- 遗留相关 Issue：#108、#100、#152、#37、#5（见 [issue-closeout.md](issue-closeout.md)）。
