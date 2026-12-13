# Phase 10.5 发布建议

- 评价对象：当前 `main` 工作区构建（`media3 1.11.1`，`applicationId` 与签名配置未改）
- 依据：[03-report.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/03-report.md)、[07-failure-recovery-report.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/07-failure-recovery-report.md)、[08-release-validation.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/08-release-validation.md)、[09-known-issues.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/09-known-issues.md)

## 1. 结论

**不建议发布（No-Go）**。

| 判据 | 结果 |
| --- | --- |
| A 类是否存在阻断 | **是**：P0-1 长视频合成 ≥8 分钟稳定 `glError: out of memory`（对当前 `main` 依赖 `media3 1.11.1` 原版） |
| B 类阈值是否全部达成 | 是（10.5.1 已补 T3 对照：720P −10.2%、1080P −11.1%；T1/T2 在补丁上无回退，长片 2.51–4.84×） |
| C 类是否全部达成 | 否（R8 装机门禁已修复通过但体积 +10.29% 待确认；CVE 审计已执行无阻断级；release 内真实创作/导出链路已跑通；升级/回滚仅完成数据备份还原链路，跨签名升级受环境限制） |
| 是否存在数据损坏/错误作品发布 | 否（0 次，失败轮均已清理） |
| P0-1 是否已有通过验收的修复候选 | **是**：最小依赖补丁，专项验收 10 条全部满足，等待正式接入审批 |

**核心原因**：幕刻的产品定位是「直播回放弹幕视频创作」。真实回放普遍在 30 分钟以上，而当前生产合成路径在约 7～8 分钟后必然失败。也就是说，**主场景功能在目标设备上不可用**，其余短时长指标再达标也无法支撑发布。

> **10.5.1 更新（2026-12-12）**：阻断原因已从「无修复方案」变为「**修复未接入正式依赖**」。补丁在 8/10/30/60/97 分钟与中段/尾段裁剪上全部 `done`，`fence_live` 恒为 0，性能无回退。因此本建议维持 No-Go，但放行条件收敛为「接入该补丁 + 补齐 C 类 3 项门禁」，不再需要更换合成引擎或重设计 10.4 语义。证据见 [13-p0-1-validation.md](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/docs/optimization/phase-10.5/13-p0-1-validation.md)。

## 2. 发布前必须完成（阻断项）

1. **P0-1 修复并验证**：修复方案单独提交审批；修复后按 L3（30 min）→ L2（中段/尾段）→ L1（60/97/180 min）顺序验证连续合成，并补齐 T6/T7。
   - 已完成的 PoC 验证：L3 30 min（720P/1080P）、L2 97 分钟中段与尾段、L1 60/97/180 min 全部 `done`（180 min：41.1 min 跑完、5,185,990,702 B、324,000 帧、末帧 PTS 10,799.966 s；采样轮 `fix180s2` 41.0 min、2,248 采样点，`native_peak` 31,484 KB / `graphics_peak` 86,352 KB / `FD 108→163`，均不高于 97 分钟轮）；T6 四轮 PASS、T7（12 markers）PASS、失败/取消矩阵 6 项 PASS、性能回归与 T3 对照无回退。
   - 仍待正式接入后补：R8 体积代价确认（+10.29%）、跨签名升级/回滚（见下 4–5 项）。
2. **T3 基线对照**：建立 10.4 前基线测量值，给出 ≤5% 结论。
3. ~~CVE 审计~~ **已完成**：对 `releaseRuntimeClasspath` 153 个最终解析组件做 OSV 查询，仅 `guava 33.3.1-android`（反序列化，项目无 `ObjectInputStream`/`readObject`，不可达）与 FFmpeg 6.1.4（`vf_convolution` 越界读、`mov_read_ispe` 整数溢出，仅 `-c copy` 无滤镜、恶意素材才能触发）命中，记录为已知风险，无阻断级；方法见 `08-release-validation.md` §4.1。
4. **R8 运行时修复已完成，体积待确认**：首轮 release 包启动即 `IllegalAccessError`（`optimization.packageScope` 含 `kotlin.**` 触发重打包跨包继承），已收窄为 `setOf("androidx.**")` 并复验启动/渲染通过；代价是 release 体积 38,836,178 → 42,229,790 B（相对基线 +10.29%），接入审批需确认是否接受，或另评估仅保留 `kotlinx.**` 重打包。
5. **升级/回滚演练**：覆盖安装 + 旧草稿/历史作品打开。已完成「备份旧包与数据 → 卸载 → `adb install -t` 重装 → `tar -xf` 还原」链路，跨签名真实覆盖升级未测。

## 3. 条件性风险接受（需明确书面批准才可放宽）

| 风险 | 当前状态 | 若坚持发布的代价 |
| --- | --- | --- |
| 真实 `ENOSPC` 未注入验证 | 仅 `EISDIR` 等价覆盖 | 满盘场景可能出现不可定位失败 |
| 相册发布失败未直接注入 | 仅 `IS_PENDING` 残留清理等价 | 极端情况可能残留不可见占位文件（已由 `restore()` 清理覆盖） |
| 资源泄漏 | 已补 10 轮复验（2026-12-13）：热态 FD 恒为 112、线程 33→35、PSS −0.06%、graphics 恒定；未发现线性泄漏，native 抖动未逐个归因 | 只剩「超长会话 + heap dump」未做，长会话缓慢增长的可能性显著降低 |
| T5 条件成立 | 源帧率 ≥20 fps 时 ≤50 ms | ≤15 fps 素材音画差可能超目标 |
| 采样开销 | +7.5%（与噪声不可分） | 仅影响测量，不影响产品 |

以上均**不构成发布放行理由**，只用于记录「即便 P0-1 修好，仍遗留哪些未验证面」。

## 4. 回滚方案

- 保留上一版已发布 APK；本版本未引入数据库结构变更与草稿格式迁移，回滚后旧草稿与历史作品仍可打开（`restore()` 只清理 `IS_PENDING` 残留，不触碰已发布文件）。
- 导出任务日志 `last_export.json` 为向后兼容读取：缺失字段回落到 `PureDanmu`（既有用例 `recordWithoutModeFallsBackToPureDanmu` 覆盖），旧版本忽略新增字段。
- 回滚操作：安装旧 APK 覆盖，不清理应用数据。

## 5. 流程约束（本阶段遵守）

- 未自动发布、未自动签名、未修改 `applicationId`、未修改签名配置。
- 未进入 Phase 11 及以后，未开发 ASR 字幕、未开发 11.7 批量导出。
- P0-1 修复与本建议分离：修复方案须先审批，未获批前不改动 10.4 已冻结的 `Composition` 构造、时间轴与取帧规则。
- **10.5.1 已完成的边界遵守**：补丁只落在 `tools/media3-effect-patch/`（补丁 + 构建脚本 + 文件式 Maven 仓库 + Apache 2.0 许可证），`settings.gradle.kts` 默认启用该仓库并限定 `includeModule`（`-Pmedia3EffectPatch=off` 可立即回退官方 1.11.1）；未改生产源集、未改 `applicationId`、未改签名配置、未动 Gradle 缓存 AAR、未替换生产渲染引擎；未 commit/push、未自动发布。
