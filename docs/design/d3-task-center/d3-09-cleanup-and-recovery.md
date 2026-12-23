# D3-09 退出清理、历史回填、损坏重建与回滚设计（Issue #153）

- 审计基线：`main` @ `a61373b`；数据来源见 [d3-09-data-inventory.md](d3-09-data-inventory.md)，策略取舍见 [d3-09-retention-policy.md](d3-09-retention-policy.md)。
- 本文全部为设计评审；**未经项目所有者批准，不修改数据库结构、不迁移、不自动清理、不删除历史记录**。
- 标注约定：**【代码已验证】/【测试已验证】/【设计建议】/【未验证】/【待所有者决策】**。

## 0. 设计原则

1. **来源事实优先**：现有 JSON/DataStore 文件是作品、恢复、幂等、对账与人工审核事实；任务中心是只读视图，不是删除入口。
2. **退出只减内存、不删持久**：退出登录/切换账号只撤下展示与清空会话内存；作品、AI 任务记录、未决凭据相关保护记录继续保留并按 scope 隔离。
3. **幂等与可重试**：回填、重建、清理设计都必须支持中断重入且不产生重复业务记录或重复导出/计费。
4. **无法确认就不删**：损坏、归属不明、状态未知、待核验一律保留原文件并 fail-closed。
5. **不可逆操作需额外保护**：任何可能删除来源数据的清理都必须两阶段、可报告、有开关，并豁免作品与未决凭据。

## 1. 退出清理设计

### 1.1 三类数据处置表

| 层级 | 数据 | 退出登录 / 切换账号时的处理 | 依据 |
|---|---|---|---|
| 仅内存状态 | `TaskCenterViewModel.uiState` 中旧账号 AI 行、错误、选择、详情；`TaskCenterReadModel` 旧 generation 订阅；`AiWorkspaceViewModel` 可见结果/分析状态；`AiAudioUploadCoordinator._states` 与 `flows`；`DefaultAiRepository.activeToken` 与 capabilities；各确认对话框/恢复确认令牌 | **立即清除/失效**；切换时先净化 UiState 再订阅新 scope，旧请求迟到按 generation/epoch 丢弃；设备级行保留 | **代码已验证**：`TaskCenterViewModel.sanitizeForSession`、`TaskCenterReadModel.observe`、`AiAudioUploadCoordinator` 会话收集、`DefaultAiRepository.logout/expireLocked`；**测试已验证**：`TaskCenterViewModelTest`、`TaskCenterReadModelTest`、`AiWorkspaceViewModelTest`、`AiAudioUploadCoordinatorTest` |
| 可清理内存缓存（现状未清，建议补） | `AiAnalysisTaskSource.cache`、`AiClipExportTaskSource.cache`（按 `scope.key()` 持有旧账号行）；`AiClipExportCoordinator.queues`/`scopeByKey`；`AiAnalysisTaskSource` 的离线回退缓存 | **建议在会话切换/退出时清空对应内存缓存**；不影响磁盘记录；需补测试证明清空后重新登录可从磁盘恢复 | **代码已验证存在未清点**；**设计建议**清理 |
| 本地缓存（派生、可重建） | 任务中心内存展示缓存；未来历史索引（若实现）；导出诊断心跳（最近一次）；`draft-` 前缀背景临时图（已有启动清扫）；回放成功/孤儿目录（已有 `pruneExcept`） | 退出不主动删除这些磁盘数据；仅按各自原有规则收敛（如成功回放删目录、诊断覆盖）；未来索引可在退出时只隐藏/标记分区不可见，或经批准后清理已确认终态索引行 | **代码已验证**：`BackgroundImageFiles.sweeps("draft-")`、`ReplayDownloadCoordinator.restore/pruneExcept`；未来索引为**设计建议** |
| 必须持久保留 | 项目草稿与工作关联素材/背景、最近项目索引、视频素材登记与副本、回放 journal 与可续分片、单次导出/项目批量/导出 task journal 中的未决记录、AI 上传任务记录（含冻结创建请求与待核验）、AI 幂等操作日志（含 Pending/uncertain/Succeeded）、AI 快照、AI 项目绑定、高光审核记录、片段导出队列、重分析保护记录、相册成片、`ai/credentials.bin` 按现有显式登出/过期规则处理 | **不得因退出登录或切换账号自动删除**；退出登录按现有逻辑清除凭据文件（显式行为），但保留所有任务/绑定/幂等/审核/保护记录，重新登录同账号后恢复 | **代码已验证**：`DefaultAiRepository.logout` 只 `credentials.clear()`；各 AI Store 无退出清理调用点；项目草稿/素材无退出清理；**测试已验证**：`DefaultAiRepositoryTest`、`Ai02CacheAndAccountDeviceTest.persistentAccountsAreIsolatedAndReloginRestoresOwnCache` |

### 1.2 退出与切换的时序约束（设计建议）

1. 账号会话变化 → 立即递增值/generation，取消旧来源订阅。
2. 同步清理旧账号 UI 选择/详情与内存缓存（先撤下再加载）。
3. 订阅新 scope 的只读来源；设备级来源始终保持订阅。
4. 任何迟到回调在 UI 渲染前校验 `scope + generation`，A→B→A 时旧 A 结果不得覆盖新 A。
5. 退出登录后：
   - 不清理作品、草稿、素材、回放分片、单次/批量导出记录、AI 持久记录；
   - 现有 `credentials.clear()` 保留（用户显式登出）；若存在待核验任务，重新登录同一账号仍可从保留的上传记录、幂等日志与冻结请求核验原提交；不得因登出自动生成新幂等键或把待核验改成失败；
   - 进入 `Expired`（本地过期/401）同样只清凭据和内存展示，保留持久记录；同账号重新登录恢复原任务。

### 1.3 退出清理边界测试要求（本轮不实施，列入测试方案）

- A→B→A 快速切换：中间发射不出现旧账号行/标题/URI；设备行始终保留。
- 登出后重新登录同账号：原未决任务记录仍在，展示等待同步/待核验，不自动提交或重试。
- 登出后切换其他账号：看不到旧账号数据；不能取消/恢复/操作旧账号任务。
- 内存缓存清理验证：清空后重新登录能从磁盘重建同一组行，且不删除磁盘文件。
- 账号级删除与用户作品隔离：切换/登出不会删除任何项目草稿、素材、相册文件。

## 2. 历史回填设计

### 2.1 现状：读取时兼容，不需要回填库

当前没有统一历史表；旧数据通过来源适配器进入任务中心：

| 旧格式 / 旧版本 | 当前处理 | 证据 |
|---|---|---|
| 旧单次导出记录缺 `sourceKind` | `ExportSource.decode` 在 `kind` 为空时走 `fromLegacy(batchId, itemId, projectId)`：有 batch/item 视为批量子任务，否则视为 `Single`；未知 kind 为 `Unknown`（fail-closed，不冒充单次） | **代码已验证**：`domain/model/ExportSource.kt`；**测试已验证**：`TaskCenterDataSourcesReviewFixTest.exportSourceDecodeKeepsLegacyCompatibilityAndSafeUnknown` |
| 旧导出记录只有 `last_export.json`，无 task journal | 单次来源读取 `last_export.json`；若实时终态 ID 与 journal 不一致/缺失则拒绝展示（不猜归属） | **代码已验证** + `TaskCenterDataSourcesTest`/`ReviewFixTest` |
| 项目草稿 v1 无 ID/无 clips/无帧率 | `resolvedId` 按来源派生确定性 UUID（不按同名合并）；`upgradeToV2` 提升结构；迁移前写 v1 备份与分阶段 journal；`repairIndex` 按稳定项目 ID 幂等校正最近索引；同来源不唯一时不自动合并 | **代码已验证**：`ProjectDraftRecordRules`、`ProjectDraftStore`；**测试已验证**：`ProjectDraftStoreCompatTest`、仪器化 `ProjectDraftStoreRecoveryTest`（含 `m1LegacyProjectsStayIndependentAcrossSwitchingAndProcessRestart`、`m2SameNameDifferentSourcesLegacyWithoutIdAndIndexBinding`、`m2InterruptedMigrationReplaysEachStageIdempotently`） |
| 旧回放 journal 缺 `segmentManifest` | 空 manifest 表示无法确认完整性；`checkResumable` 仍校验分片结构与权威清单，校验失败拒绝伪续传 | **代码已验证**：`ReplayDownloadJournal`、`ReplayDownloadCoordinator.checkResumable` |
| AI 本地上传/绑定/队列/快照/操作记录 | 严格版本字段校验；旧缺省可选字段按默认值读取（如操作记录 `uncertain/dispatched`，上传记录 `create_attempted/create_request_snapshot/create_outcome_unknown`）；版本不符或字段不合法视为损坏，不猜测迁移 | **代码已验证**：`AiUploadTaskCodec`、`AiJsonCodec`、`FileAiProjectBindingStore`、`AiClipCodec`；**测试已验证**：`AiUploadTaskStoreTest.codecRoundTripsEveryRecoveryFieldWithoutSecrets`、`AiLocalStoresTest`、`AiClipStoresTest` |
| AI 任务中心旧行 | 只从当前可读上传记录、绑定、快照读取；缺失绑定不猜测关联；上传完成无快照显示等待同步；不凭类名/阶段名推断终态 | **代码已验证**：`AiTaskRowMapper`；**测试已验证**：`AiTaskRowMapperTest`、`AiTaskRowMapperRecoveryTest` |

### 2.2 若未来新建完整历史索引（单独审批）

索引（如 Room 或等价结构）是**派生数据**，来源文件仍是权威。回填必须满足：

1. **只读扫描**：不调用 `restore/submit/retry/syncJob` 等业务动作；不触发下载、上传、导出、云端同步；不改写来源状态机。
2. **稳定身份**：
   - `ownerPartition`：`device` 或完整 `scope.key()`（server + account），不得用账号名单独标识；
   - `kind` + `runId` 或来源稳定 ID：回放 `replay-<liveId>`；单次导出任务 ID；项目批量 `projectKey + batchId`，子项 `itemId`；AI 上传 `taskId`，云端分析以绑定 `jobId`/`operationId` 归并，片段导出 `jobId + clipId`；
   - 禁止使用标题、URL、文件路径或列表位置作为唯一键（同名项目已由 `TaskCenterAggregatorTest` 验证必须隔离）。
3. **运行身份规则**：来源接受一次运行时持久化 `runId`；重试创建/复用按现有来源语义（项目批量重试沿用原批次并按 item 状态变化；AI 上传重试用原 taskId 与幂等键；回放重下沿用 `replay-<liveId>`），不得因重启生成重复运行记录。
4. **幂等 upsert**：写入前按主键查询；存在则按来源版本/`revision`/`updatedAtMs`/freshness 规则合并（与 `TaskCenterAggregator.newer` 一致）；重复回填同一批文件不新增行。
5. **回填步骤**：
   - 启用只读 dry-run，枚举来源文件与候选记录，生成统计报告（候选数/跳过数/损坏数/冲突数），不写索引；
   - 正式回填按分区串行，单条事务性 upsert，记录 checkpoint（如最后处理的来源文件/ID），中断可重入；
   - 回填结束后只读校验：索引行与来源只读视图逐项核对；差异仅允许「来源无证据/归属不明/损坏」并明确计入缺口，不补造；
   - 来源记录保持原样，不因回填删除或移动。
6. **重复记录处理**：
   - 同主键重复：按版本/更新时间/新鲜度取优，其余不建行；
   - 同 job 多个绑定/多操作：不能静默合并成一条假历史；以来源权威绑定（同账号 jobId 绑定）建立主行，无法确定唯一绑定时保留为「归属冲突/待确认」或跳过，并记录冲突报告；不得按项目名或时间猜测；
   - 回填过程中来源更新：实时订阅优先于旧磁盘扫描快照；过期扫描结果按版本丢弃。
7. **缺失字段**：
   - 缺 `projectId`/`title`/`updatedAtMs` 允许行存在但展示为空/未知，不编造时间或标题；
   - 缺 `runId`/来源身份或归属不明：跳过写入，不生成替代 ID；
   - 缺终态证据（例如只有 `active` 记录且无法确认当前是否运行中）：标记为待核对/不写入终态索引，绝不写成成功或失败。
8. **旧版本快照**：
   - 能解码的旧快照按 `AiJobSnapshotRules` 合并；不能解码或版本不符的原文保留、不写入索引、在报告中计数；
   - 不为了回填把严格解码放宽为「尽量解析」，避免把半截数据展示给用户。
9. **账号归属不明**：
   - 仅当文件位于确定 `scope` 目录且内容校验一致时才归属该 scope；
   - 账号改名/大小写变化按 `normalizeAiAccount` 规范化后的 scope 比较；无法证明属于当前账号的记录永不写入索引、永不展示；
   - 设备级记录不得带出 AI 项目名或账号标题。

## 3. 损坏重建设计

### 3.1 分类与识别

| 分类 | 定义 | 当前代码行为（示例） | 设计建议处置 |
|---|---|---|---|
| 空记录 | 结构合法、确实没有任何条目（目录不存在/无文件/合法空数组/合法空列表） | 各 `listReadOnly/readAll/list` 返回空 + 无 errors；任务中心显示空态 | 保持空态，不触发重建；不得把「目录不存在」与「目录不可读」混为一谈 |
| 部分损坏 | 多条记录中部分可解析、部分损坏 | 项目批量 `readAll()` 返回 records + errors；绑定/快照/片段队列列表返回有效项 + unreadable 文案；任务中心显示来源失败同时保留其他行 | 保留可读行；隔离/复制坏条目原文；可重建时只在确认后重建坏条目并标注缺口；不得整目录清空 |
| 不可解析 | JSON/字段/版本无法解码 | 单次导出 journal 损坏 → `journal_unreadable`；AI 上传任务 `list()` 返回整体 Unreadable（任一坏文件）；重分析保护 fail-closed 保留文件；草稿隔离到 `corrupt/` 并抛异常；高版本项目抛 `UnsupportedProjectVersionException` | 保留原文件并隔离副本；任务中心显示明确来源失败；不要当作缺失、不要猜测归属、不要静默覆盖/删除 |
| 来源数据仍然存在 | 权威来源可重新读取或重建（如服务器快照可通过显式同步重新获取、文件仍在、分片与清单可校验、库存项目仍存在） | 已有复核/恢复入口：项目批量 `recheck()`、导出 `reconcileTaskStatus()`、回放 `checkResumable()`、AI 快照 `syncJob`（由原 AI 页显式发起） | 通过原宿主/原流程显式只读核对或重建；任务中心不自动同步/提交；重建结果写入前保留原记录副本 |
| 来源数据已经丢失 | 原片/文件/分片/服务端记录不存在，或无法访问 | 任务详情 `checkTaskVideo` 区分 Missing/Denied/Unknown；回放不可续返回拒绝；云端不可达显示离线/等待同步 | 保留已知执行结论（如曾经 Saved/Failed）并明确「结果不可用/等待同步」；不得删掉结论或伪造成功；不得把未知判成失败 |

### 3.2 重建流程（设计建议）

1. **识别**：按来源类型逐文件读取，区分 `Missing` 与 `Unreadable`，记录错误码与文件标识（不输出敏感路径/令牌到日志）。
2. **保留原始证据**：不可解析文件移动或复制到隔离区（如 `corrupt/<timestamp>-<name>` 或来源专属 quarantine 目录），原路径不存在时保留副本；写入失败则保留原文件并停止重建。
3. **重建来源选择**：
   - 有更权威副本（项目草稿归档、导出 task journal、AI 服务端快照显式同步、项目队列记录）时，从权威来源生成候选；
   - 无权威来源时：只保留「已知结论 + 缺口标记」，不生成虚假任务行；
   - 损坏的待核验记录（如 `createOutcomeUnknown`）不得删除或重建为新任务；应保留原文并通过原流程的用户显式核验处理。
4. **重建写入**：写入临时文件 → 校验 → 原子替换；成功后保留隔离副本与重建记录（来源、时间、版本、原文件摘要），失败回滚到原文件。
5. **缺口可见**：任务中心可展示来源失败/部分缺失；索引层标注 `rebuildGap` 或等价状态，不把缺失当作空或成功。
6. **待核验保护**：损坏/未知状态的 AI 上传记录阻断新创建（已有 `AiAudioUploadCoordinatorTest.corruptTaskRecordBlocksDuplicateCreationAndRecovery` 验证），修复前不得自动生成新键。

### 3.3 不得静默删除原数据的场景

- 无法解码但文件非空；
- 归属 scope 或账号无法确认；
- 待核验/未确认创建/Unknown 发布对账记录；
- 重分析保护记录损坏；
- 项目草稿损坏且用户未明确删除作品；
- 回放分片与 manifest 不一致或分片结构无法判断。

## 4. 回滚设计

### 4.1 当前版本兼容边界

- 本轮没有 schema/数据库迁移、没有新文件格式、没有清理逻辑，因此回滚风险为零；应用降级不会产生新的解析问题。
- 现有格式兼容边界（**代码已验证**）：
  - 项目草稿 v1/v2 双向考虑：新版本写 v2，旧版本若读到更高 `version` 抛 `UnsupportedProjectVersionException` 并保留文件，不覆盖；迁移保留 `backups/<id>.v1.json` 与 `migrations/<id>.json` 分阶段日志，可幂等重放；
  - 导出 journal 通过可选字段解码，旧记录缺 `sourceKind` 走兼容规则；
  - AI 本地格式严格版本校验，不支持的版本按损坏/不可读处理并保留原文件；
  - tombstone 当前用于防止已删项目复活，未被现有代码清理（降级时需注意旧版本不认识 tombstone 的行为边界，见 §4.4）。

### 4.2 迁移是否可逆

| 变更类型 | 可逆性 | 回滚要求 |
|---|---|---|
| 仅新增读取代码/开关（不改写来源文件） | 完全可逆 | 关闭开关/回退版本即可回到只读聚合 |
| 新增派生历史索引（来源文件不变） | 可逆（丢弃索引即可重建） | 索引目录独立、可整体禁用/删除重建；不反向修改来源；旧版本忽略新目录 |
| 来源文件格式升级（如草稿 v1→v2、JSON 加字段） | 有条件可逆 | 必留旧版备份与版本拒绝保护；升级前 dry-run；写入原子；旧版本必须拒绝覆盖高版本而不是清空 |
| 自动清理/删除来源记录 | **不可逆**（若没有额外保护） | 必须增加两阶段保护与撤销窗口，见 §4.4；否则禁止实施 |

### 4.3 清理操作是否可撤销 / 失败恢复

- **建议所有自动清理默认不可直接物理删除**：
  - 两阶段：标记候选（写入清理清单/manifest，含记录主键、来源版本、候选原因）→ 宽限期（可配置，数值待决策）→ 实际删除；删除前重新校验记录未变化、未被未决任务引用；
  - 任何阶段中断后，任务可重入；manifest 与来源文件一起原子写，避免“删了但清单没写”或反之；
  - 清理前生成 dry-run 报告，列出保留/豁免/待删除条目；项目所有者批准后才可运行；
  - 失败时优先保留原文件并记录错误，不回滚为“部分删除且无记录”。
- 删除索引/缓存：可撤销性来自可重建；重建失败不影响作品与未决记录。
- 删除作品/素材/相册：属于用户显式操作，不纳入本策略的自动回滚；不得被自动清理误伤。

### 4.4 不可逆清理的额外保护机制（若未来批准）

若批准对来源文件做真实删除（即使只是终态派生记录），必须同时具备：

1. **全局 kill switch**：独立开关可关闭所有清理调度；回滚版本默认关闭。
2. **绑定来源版本**：清理清单记录删除前 `version/revision/hash`，执行时再次校验；记录变化则跳过并重新评估。
3. **豁免规则硬编码 + 测试**：§策略文档 7 类永不清理对象在清理入口统一过滤，且有单元测试覆盖；未知状态默认保留。
4. **隔离区/回收窗口**：优先移动到隔离目录而非直接删除，保留可配置恢复窗口；清理隔离区前再次审计。
5. **备份与恢复指引**：升级/清理前导出或保留关键元数据快照（不复制媒体内容与令牌）；失败时给出恢复步骤。
6. **灰阶与监控**：先只读统计、再 dry-run、再小范围启用；记录清理计数、跳过原因、错误，不记录敏感内容。

### 4.5 回滚检查清单（供未来实现审批使用）

- [ ] 关闭清理/索引功能开关后，旧版本任务中心仍按现有来源只读展示。
- [ ] 降级前后作品草稿、素材、相册成片、回放分片、未决导出/上传/核验记录完整保留。
- [ ] 来源文件格式升级具备旧版备份与高版本拒绝覆盖行为。
- [ ] 清理操作两阶段且中断可重入；不存在部分删除导致未决记录丢失。
- [ ] 待核验/Unknown/凭据/保护记录在回滚后仍可继续原流程核验或恢复。
- [ ] 索引可丢弃后从来源幂等重建，重复回填不产生重复行。
- [ ] 所有失败路径有明确日志/状态，不静默吞异常或把取消当失败。

## 5. 本轮边界声明

- 本轮未新增或修改任何生产代码、数据库 Migration、清理任务或历史删除逻辑。
- 本文提到的退出内存清理补充、回填索引、损坏隔离扩展、两阶段清理均为**待批准的设计建议**；实施前需项目所有者确认范围与数据策略，并按测试方案单独拆 Issue。
