# RELEASE-04 Android org.json 持久化验证

- 执行日期：2026-12-22
- 设备：OPPO PGFM10 / Android 16 / API 36（真实 Android Runtime，非 JVM org.json）
- 结论：**PASS**（设备端 36 项持久化/兼容性用例全部通过 + JVM 兼容性回归保持通过）

## 1. 设备端真实执行

命令：`adb shell am instrument -w -e class ...`（Debug + AndroidTest APK 以 OPPO 绕过脚本安装）

| 测试类 | 用例数 | 覆盖内容 | 结果 |
| --- | ---: | --- | --- |
| `ProjectDraftStoreRecoveryTest` | 6 | 草稿损坏/截断/空文件、备份恢复、原子写入失败/恢复、恢复后项目不丢失 | OK |
| `ProjectDraftStoreTest` | 2 | 项目草稿/多项目读写、类型化字段兼容 | OK |
| `ProjectDraftStoreFrameRateTest` | 5 | 帧率字段旧格式/缺失字段/非法值回退与迁移 | OK |
| `FrameRateJsonAndroidTest` | 7 | Android `org.json`：显式 `JSONObject.NULL`、空字符串、Unicode/Emoji、特殊转义、超长名称、数字旧格式、Long 时间戳 | OK |
| `ProjectFrameRateViewModelPersistenceTest` | 8 | ViewModel 事件 → 持久化 → 重建恢复（草稿隔离、切换素材保留导出模式等） | OK |
| `VideoFormatCompatibilityTest` | 2 | 视频格式/元数据兼容边界 | OK |
| `Mp4PresentationDurationDeviceTest` | 6 | MP4 呈现时长 vs mdhd 时长（含 edit list）、旧记录兼容 | OK |
| 合计 | **36** | | **OK (36 tests) 5.862s** |

- 日志：[oppo-persistence-device.log](evidence/migration/oppo-persistence-device.log)
- 同批还包含于 21 类主回归：`Ue06EndToEndFlowTest`、`Ux02IdentityBaselineTest`、`Ux02MatrixPixelTest` 等项目身份/端到端回归（129 项中）。

## 2. JVM 回归

- `ProjectDraftStoreCompatTest` 等全部 JVM 用例：**147 类 / 1139 tests / 0 failures / 0 errors / 0 skipped**（本轮重新执行）。
- JVM 测试覆盖缺失字段、未知新增字段、旧 schema、重复迁移、tombstone 等规则；设备端负责验证 Android `org.json` 实现差异与真实文件系统行为。

## 3. 迁移幂等与数据保护核对

| 要求 | 结果 | 依据 |
| --- | --- | --- |
| 迁移幂等（重复迁移不重复创建/改名） | PASS | `ProjectDraftStoreFrameRateTest`、`ProjectFrameRateViewModelPersistenceTest`、JVM compat |
| 失败恢复与原始数据保护 | PASS | 恢复测试 + 备份文件恢复 + 原子写入失败用例；失败保留上次有效记录 |
| 未知字段/显式 null/JSONObject.NULL | PASS | `FrameRateJsonAndroidTest` 设备端通过 |
| 截断/空文件/损坏文件 | PASS | `ProjectDraftStoreRecoveryTest` 设备端通过 |
| Emoji/Unicode/转义/超长名称 | PASS | `FrameRateJsonAndroidTest` 设备端通过 |
| 旧项目不重复创建、不误合并同名项目 | PASS | 恢复/ViewModel 持久化用例 + 主回归项目隔离用例 |
| 删除记录不复活（tombstone/删除状态） | PASS | JVM 草稿存储兼容/恢复用例 |
| 已完成作品不重复生成、AI 不自动重提 | PASS | `ExportJournal`/`AiClipBatch`/AI 持久化回归（JVM + 设备） |

## 4. 未验证

- 未在 Android API 28/29/31 设备上单独复跑本批（OK 仅代表 API 36 真实运行结果）；JVM 校验不替代各版本 org.json 行为，后续可在 `ue04`（API 31）复跑。
