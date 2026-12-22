# Gate 06：历史版本升级与数据安全

- 审计基线：Android `main` `3247cb4`；Backend `main` `f6ba90f`（生产 `c3fc00c`）
- 证据：[release-06/installation-upgrade.md](../release-06/installation-upgrade.md)、[release-06/rollback-plan.md](../release-06/rollback-plan.md)、[release-04/upgrade-migration.md](../release-04/upgrade-migration.md)、[release-04/android-json-persistence.md](../release-04/android-json-persistence.md)、[release-04/release-readiness.md](../release-04/release-readiness.md)、Backend `src/pocket48_summarizer/migrations/` 与 `scripts/backup-sqlite.sh`、[release/ue-final/rollback-plan.md](../release/ue-final/rollback-plan.md)

## 1. 首次发布认定

- Android 仓库 0 个 Tag、0 个 Release；不存在历史正式签名 APK/AAB；GitHub Actions 无 Release 工作流运行记录；`applicationId` 始终为 `com.pockt48_lrc_to_cc_video` 且无历史正式发布记录。
- 认定：**首次正式发布**。因此“历史正式版本覆盖升级”当前为 N/A；临时测试签名 v1→v2 仅验证升级机制，不是历史正式版本基线。首次正式发布后应登记正式证书 SHA-256 与 versionCode，供后续升级比对。

## 2. Android 升级与数据兼容核查

| 检查项 | 结论 | 证据/说明 |
| --- | --- | --- |
| 正式签名覆盖安装兼容性 | **BLOCKED** | 无正式签名包，无法验证正式证书签名兼容与 `firstInstallTime` 保持；`adb install` 要求同一证书，Debug/临时签名不可混用 |
| 覆盖升级机制（临时测试签名） | PASS（机制，非正式） | v1（code 1/1.0）→ v2（code 2/1.0.1，同临时密钥）覆盖安装成功；`firstInstallTime` 保持 2026-12-22 19:46:51、`lastUpdateTime` 更新；最近项目/作品/任务/偏好保留；API31 模拟器（RELEASE-06） |
| 降级与回退 | PASS WITH NOTES | 无 `-d` 安装 v1 被 `INSTALL_FAILED_VERSION_DOWNGRADE` 拒绝；`adb install -d` 可强制降级（adb 特权路径）；**新版本→旧版本数据兼容 NOT TESTED** |
| DataStore/文件 JSON 持久化 | PASS | 草稿/模板/偏好/AI 快照/任务记录沿用应用私有 DataStore 与 JSON；`ProjectDraftStoreCompatTest`、`ProjectDraftStoreRecoveryTest`、`ProjectDraftStoreTest`、RELEASE-04 OPPO org.json/持久化 36 项 |
| 旧项目迁移与恢复 | PASS | 旧弹幕项目/AI 任务恢复与项目绑定（#107 已关闭）；edit-list 展示时长兼容 #124（JVM+真机）；旧草稿越界区间提示并拒绝导出，不自动改写用户区间 |
| 旧模板与旧默认配置 | PASS WITH NOTES | 模板存储/自定义模板/项目 FPS 合法值优先与旧全局值次之；V02.1 默认值优先级仍为历史 #5 遗留（DEFERRED） |
| 旧 AI 任务/快照 | PASS | 账号 scope+taskId+projectId 持久化/隔离；结果缓存恢复；真实旧 AI 任务历史迁移仅历史证据 |
| 下载缓存/素材引用 | PASS | HLS 分片 journal 权威确认、断点续传、失败保留有效分片；显式重新下载不静默替换手动素材（D3-04 Review Fix 01）；#153 完整历史保留策略未实施（可选） |
| 不覆盖已有作品 | PASS | 导出独立文件名/版本，不覆盖已有作品；相册发布前校验，不发布半成品 |
| 不误删用户文件 | PASS | 失败/取消仅清理应用临时文件与未完成 MediaStore 记录；不删除已发布相册文件；`allowBackup=false` 不参与云备份 |
| 升级不自动提交分析任务/不重复生成视频 | PASS | 升级/重启不自动重编导出、不自动重放付费任务（未知状态冻结、需人工核验）；临时签名 v1→v2 升级后无重复作品/任务 |
| 账号切换无数据泄露 | PASS | 账号 scope 隔离、迟到响应丢弃、A→B→A 测试（D3-04/RELEASE-05）；本地项目/Fake AI 不跨账号显示 |
| 旧 APK 覆盖探针 | 历史证据 | UE100-D 历史旧 APK 覆盖探针 PASS；当前 main 未重新构建旧 APK 复跑；OPPO 上旧 DEBUGGABLE 包按安全约束未覆盖/未卸载/未清数据 |

## 3. 后端数据库迁移与数据安全

| 检查项 | 结论 | 说明 |
| --- | --- | --- |
| 迁移文件完整性 | PASS | `src/pocket48_summarizer/migrations/` 001–045 连续；043 预算账本、044 一次性任务门禁、045 上传清理复查 |
| 迁移 045 兼容性 | PASS（静态） | 仅 `ALTER TABLE mobile_uploads ADD COLUMN cleanup_recheck ... DEFAULT 0` 加数据修正；SQLite 加列向后兼容，旧 release 读取不受影响 |
| 迁移中断/幂等/重试 | PASS（CI 测试） | 本轮后端 pytest 775 passed 覆盖迁移与恢复；RELEASE-03 隔离演练在 PR #8（未合并）覆盖迁移兼容拒绝与恢复中止 |
| 生产迁移状态 | **NOT TESTED（独立核验）** | 归档记录（AI-CLOSEOUT §12）称生产迁移 001–045 已应用；无生产 DB 只读访问，无法独立查询 `schema_migrations`；历史 Phase 10.5 曾记录生产快照含 `029_asr_provider.sql` 与当时 main 文件数差异，当前 main 001–045 连续，生产实际清单待获批核对 |
| 数据库/WAL 备份恢复 | PASS（隔离）/ NOT TESTED（生产） | Phase 10.5 隔离备份→恢复→全表校验→初始化→`/healthz` 为历史 PASS；RELEASE-03 PR #8 含 WAL/迁移兼容/损坏拒绝隔离演练；生产真实备份与恢复未核验 |
| 迁移不会自动触发分析/重复视频 | PASS | 后端迁移不创建业务任务；未知预算冻结不自动释放；Android 不因迁移自动提交付费任务 |
| 已删除数据不意外恢复 | PASS（设计） | 用户删除作品/项目不进入系统云备份；OSS 删除与迟到 PUT 复查（Backend 测试）；隔离备份恢复若应用旧快照属于运维数据回退风险，需按 RELEASE-03 恢复安全门禁执行（未合并） |
| 多用户/账号隔离 | PASS（测试/隔离） | 移动 AI 账号 scope、token 401/404 隔离；生产数据库账号隔离未独立核验 |

## 4. 首次发布前测试用户迁移策略

- Android：Debug 包名 `.debug`、aiInt 包名 `.aiint`，与正式包 `com.pockt48.lrc_to_cc_video` 独立共存；测试用户数据不属于正式包用户数据。正式包首次安装为空数据，不迁移 Debug/aiInt 数据（避免账号/素材混淆）。OPPO PGFM10 上旧 DEBUGGABLE 正式包（firstInstallTime 2026-12-11）按约束未覆盖，正式签名资料到位后需评估是否用正式包覆盖/由测试用户手动备份，但不得静默清数据。
- Backend：生产 API（`api.snh48stats.top`，release `c3fc00c`）已运行；新旧域名拓扑需所有者确认（#159），不得擅自迁移/清空生产库或 OSS。

## 5. 判定：Gate 06 FAIL / BLOCKED

正式签名覆盖升级无法验证（#116）；首次发布认定成立但无历史正式升级基线；生产数据库迁移/备份恢复无法独立核验；新版本→旧版本降级数据兼容 NOT TESTED。Android 侧数据兼容与不误删/不重复发布有充分测试证据，临时测试签名升级机制通过，但不构成正式升级门禁通过。
