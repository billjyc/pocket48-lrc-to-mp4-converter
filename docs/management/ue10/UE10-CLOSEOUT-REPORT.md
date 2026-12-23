# UE10 收尾报告（#108）

- 日期：2026-12-23
- 基线：`main` @ `2417695`；集中验收分支 `docs/ue-10-acceptance`；PR #169（不自动合并、不发布）
- 本轮未修改生产代码；新增内容仅为文档与真机证据

## 1. 证据矩阵

| 验收领域 | 已完成证据 | 缺失证据 | 本轮动作 |
| --- | --- | --- | --- |
| 普通编辑 | UE07/UE100-B 历史 8 个 MP4 | 当前构建设备复跑 | 补测：Ue07 7/7 + 真机 UI 走查 + 真机导出 |
| AI 创作 | AI-CLOSEOUT / AI-03 / RELEASE-05 | 当前构建设备复跑；真实付费 | 补测模拟链路；真实服务记 BLOCKED |
| 跨路线素材 | #97 组件 + D3-04 真实 HLS | 当前构建下载/复用 | 补测：复用 2/2、真实 HLS 13/13 + H10 |
| 旧项目恢复 | #107 / UE100-C 探针 | 真实设备历史数据 | 补测：48 条作品 + 2 旧项目数据回放 |
| 统一导出 | #105 设备矩阵 | 真机 UI 全流程 | 补测：UI 导出 + 相册核验 + ffprobe |
| 旧入口清理 | UE100-C 已删旧页 | 可达性/死代码/深链 | 核查：0 死代码、14 页全可达、无深链 |
| 小屏/交互 | D3-04 390dp 矩阵 | 物理小屏、2.0 字体 | 补测：360dp + 2.0 字体 + 深色 + 键盘 |

## 2. 结果摘要

- 设备：NOH-AN00 / Android 12 / API 31（真机）；补跑 API 36（Android 16）模拟器与 API 28（Android 9）模拟器
- 设备用例：NOH-AN00 **95 通过 + 2 按设计跳过 + 0 产品失败**；API 36 模拟器 **107 通过 + 2 夹具失败**；API 28 模拟器 **70 通过 + 1 夹具失败 + 编解码 BLOCKED**
- 真实媒体：真机 UI 导出 1 个 + 真机生产管线 8 个 + 真实 HLS 14 个 + API 36 模拟器生产管线 8 个，全部 `ffprobe`/全量解码通过
- 构建：`assembleDebug` + `assembleDebugAndroidTest` 成功；PR CI `Unit tests, Lint and Debug APK` pass
- 模拟器细节见 [evidence/emulator-execution.txt](evidence/emulator-execution.txt) 与 [UE10-DEVICE-ACCEPTANCE.md](UE10-DEVICE-ACCEPTANCE.md) §5

## 3. 新发现缺陷与 Issue

**无产品缺陷**。按验收规则登记 1 个 P3 测试夹具问题：

- [#171](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/171)：统一工作台/作品库 Compose 夹具在 API 28 与 API 36 模拟器上存在滚动与可见性假设问题（`performScrollTo` 空边界 / LazyColumn 条目未组合）。产品功能经手动与探针复核正常，本轮未改测试。

首轮混跑的 3 次失败均为测试编排问题（HarmonyOS 无前台冻结、导出前台门禁、Compose 测试焦点被抢），已按正确模式复跑通过，记录于 [evidence/harness-notes.txt](evidence/harness-notes.txt)，不计缺陷。

## 4. 阻塞项

| 阻塞 | 影响 | 解除条件 |
| --- | --- | --- |
| OPPO PGFM10、iQOO Neo 10 真机未连接 | 目标设备矩阵仍缺两款真机（API 31 真机与 API 36 模拟器已覆盖） | 提供真机 |
| API 28 模拟器编解码不可用（codec2 初始化失败） | API 28 上导出/解码类用例 BLOCKED（UI/存储/复用/AI-UI 已通过） | 真机 API 28 或可用编解码器镜像 |
| 真实付费 AI 登录被服务端拒绝（401） | 真实 ASR/LLM/OSS 与计费未验 | 提供可登录账号/服务地址与费用授权 |
| 上一版 APK 为临时签名 | 无法 OS 级覆盖安装验证 | 提供同签名旧 APK 或正式签名 |
| 真实账号切换无登录态 | 跨账号隔离仅有组件级证据 | 提供测试账号 |
| 剪映导入/相册人工播放未复跑 | 依赖人工 | 人工验收 |

## 5. #108 完成标准逐条判定

| 条件 | 判定 |
| --- | --- |
| 普通编辑路线通过 | ✅ |
| 带原声合成通过 | ✅ |
| AI 路线真实服务验收通过，或明确列出阻塞与授权条件 | ⚠️ 未通过：已获口头授权但服务器 401 拒绝登录，已列 BLOCKED 与授权条件 |
| 跨路线素材共享通过 | ✅ |
| 旧项目恢复通过 | ✅ |
| 关键异常恢复通过 | ✅ |
| 目标设备验收通过 | ⚠️ 部分：API 31 真机 + API 36 模拟器通过；OPPO/iQOO 真机仍 BLOCKED，API 28 模拟器仅非媒体路径通过 |
| MP4 真实媒体证据完整 | ✅（23 个真机产物 + 8 个 API 36 产物，均主机解码校验） |
| 旧编辑入口迁移及兼容性确认 | ✅（不删页面，兼容层保留） |
| GitHub CI 通过 | ✅（PR #169） |
| 不存在未处理 P0/P1 | ✅（0 产品缺陷；P3 夹具问题见 #171） |

**结论：仍不建议关闭 #108。** API 36（Android 16）本已 GREEN，API 28 非媒体路径通过，功能面与版本兼容证据已显著补强；但 OPPO/iQOO 两款目标真机与真实付费 AI 仍未满足，属发布级阻塞；需在设备与可用账号补齐后复核，再决定关闭。真实服务验收应单独标记 BLOCKED，且**阻止 Issue 关闭**。

## 6. 交付物

- 本目录 4 份文档 + `evidence/` + `screenshots/`
- PR [#169](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/169)（集中验收，不自动合并）
- Issue [#108 验收留痕](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/108#issuecomment-7959722249)
- #100 Epic：保持 OPEN（存在其他依赖与上述阻塞）

## 7. 后续建议

1. 接入 OPPO PGFM10 与 iQOO Neo 10 真机，复跑 `D3ReviewFix390DpUiTest`、`UnifiedWorkspaceTest`、UI 导出与相册核验（API 36 模拟器已全绿，可作为预检基线；AVD `UE10_API36` 启动需加 `-feature -Vulkan`）。
2. 授权真实 AI 后补：真实 ASR/LLM 正例、计费流水、网络中断重试、账号切换隔离。
3. 取得同签名旧 APK 后补 OS 级升级（`firstInstallTime` 保持）验收。
4. 设备就绪后复用本目录脚本化命令，仅补差异化场景。
