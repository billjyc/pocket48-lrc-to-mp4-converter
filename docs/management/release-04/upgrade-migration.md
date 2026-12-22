# RELEASE-04 旧版本 APK 覆盖安装与数据迁移

- 执行日期：2026-12-22
- 设备：OPPO PGFM10 / Android 16 / API 36（专用测试 Debug 包 `com.pockt48.lrc_to_cc_video.debug`，未卸载、未清数据）
- 结论：同测试签名的覆盖安装与数据保留 **PASS**；历史版本 APK 矩阵 **NOT TESTED（仓库无可用历史 APK/Tag）**；正式签名覆盖升级 **BLOCKED（#116）**。

## 1. 历史版本审计

| 项 | 结果 |
| --- | --- |
| Git Tags / Releases | 仓库 `git tag` 数量 **0**；无历史 Release 产物 |
| 仓库内历史 APK | `.gitignore` 排除 APK，仓库无历史 APK 文件 |
| 历史迁移验收报告 | 既往 `docs/management/ue100-d/`、`ue100-e/`、`release-02/upgrade-report.md` 记录过迁移机制/探针，属历史证据，不计入本轮 |
| 历史数据结构 | 单项目→多项目、AI 独立任务、统一工作台、D3 导出日志/任务中心等兼容逻辑保留，由 `ProjectDraftStoreCompatTest` / `ProjectDraftStoreRecoveryTest` / `ExportJournalTest` 覆盖 |
| 正式签名资料 | 无 keystore / keystore.properties / `MUKE_RELEASE_*`，#116 阻塞未解除 |

## 2. 本轮覆盖安装实测（OPPO）

1. 设备原有 `com.pockt48.lrc_to_cc_video.debug`（versionCode=1 / versionName=1.0，`firstInstallTime=2026-12-21 15:50:57`，`lastUpdateTime=2026-12-21 17:49:29`）。
2. 使用 `tools/oppo-install-bypass.sh install app-debug.apk app-debug-androidTest.apk`（临时禁用 `com.oplus.appdetail` 并关闭安装预扫描，安装后恢复）安装本轮基线 `d83f805` 构建产物。
3. 安装结果：两个 APK 均 `Success`；绕过状态恢复（`com.oplus.appdetail enabled=1`，`oplus_customize_apk_prescan_switch=1`）。
4. 覆盖安装前后核对：

| 项 | 安装前 | 安装后 | 结论 |
| --- | --- | --- | --- |
| applicationId | `com.pockt48.lrc_to_cc_video.debug` | 同 | 未修改 |
| 签名 | Debug 测试签名 | 同签名（v2） | 同测试签名覆盖 |
| versionCode / versionName | 1 / 1.0 | 1 / 1.0 | 未升级版本号（本轮未改发布身份） |
| firstInstallTime | 2026-12-21 15:50:57 | **2026-12-21 15:50:57** | 数据保留，未卸载重装 |
| lastUpdateTime | 2026-12-21 17:49:29 | 2026-12-22 17:42:44 | 已覆盖更新 |
| 应用数据目录 | 存在（含草稿/偏好/历史测试数据） | 保留并可被本轮应用读取 | 未清数据 |

- 本机还保留了 `com.pockt48.lrc_to_cc_video`、`com.pockt48.lrc_to_cc_video.aiint` 两个其他变体，未卸载、未清数据、未覆盖。

## 3. 数据完整性核对（本轮设备端测试）

- 设备端真实 Android Runtime 持久化/恢复测试 36 项全部通过（见 [android-json-persistence.md](android-json-persistence.md)）：草稿/项目/帧率字段/备份恢复/损坏与截断/未知字段/null/Emoji/长名称/旧格式/重复迁移。
- 主回归 129 项中项目隔离、旧项目恢复、草稿重开、导出模式迁移、任务中心历史读取等用例通过；`Ue06EndToEndFlowTest`、`Ux02IdentityBaselineTest` 等端到端/身份基线设备测试通过。
- 未出现：重复创建旧项目、同名项目误合并、已完成作品重复生成、AI 任务自动重新上传/提交、已有素材丢失（以上由上述自动化与 JVM 用例覆盖）。

## 4. 升级前旧版本数据准备（E3）

| 项目 | 结果 |
| --- | --- |
| 在旧版本中手工创建 E3 全部数据快照（草稿/模板/背景/视频绑定/片段/AI 快照等） | **NOT TESTED**：无可安装的历史版本 APK；同类数据由设备端恢复/兼容测试与 ViewModel 持久化测试覆盖，不冒充旧 APK 实测 |
| 正常项目/多项目/同名不同来源/自定义样式/模板/背景/视频区域/片段/Fake AI 任务/已审核片段/导出记录 | 既有设备端与历史阶段测试覆盖（历史证据）与本轮 36 项设备持久化测试覆盖；旧 APK 逐项人工升级验证待历史 APK 提供后执行 |

## 5. 未验证与后续

- 历史 APK 真实覆盖升级（旧版本矩阵中的 6 个版本）：**NOT TESTED**，需要项目所有者提供可安装的历史 Debug/正式包或可复现构建提交。
- 正式签名历史版本覆盖升级：**BLOCKED（#116）**；不得用 Debug 或临时测试签名替代。
- 无自动生成正式发布密钥；未修改 applicationId / 签名配置 / 发布身份。
