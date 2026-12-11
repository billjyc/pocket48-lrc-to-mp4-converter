# Tasks

- [x] Task 1: 领域模型与仓库契约
  - [x] SubTask 1.1: 新增 `domain/model/VideoAsset.kt`（`VideoAsset` / `VideoAssetAccess` / `VideoMetadata`）
  - [x] SubTask 1.2: 新增 `domain/repository/VideoAssets.kt`（`VideoAssets` / `ImportVideoProgress`）
  - [x] SubTask 1.3: 新增 `VideoAssetTest`（指纹稳定性/敏感性、旋转 90/270 宽高交换）

- [x] Task 2: Data 层素材实现
  - [x] SubTask 2.1: 新增 `data/video/VideoMetadataReader.kt`（`MediaMetadataRetriever` + `MediaExtractor` 只读元数据）
  - [x] SubTask 2.2: 新增 `data/video/VideoAssetFiles.kt`（缩略图/副本读写、磁盘预检、流式复制、失败清理）
  - [x] SubTask 2.3: 新增 `data/video/VideoAssetStore.kt`（AtomicFile JSON 登记表 + `VideoAssets` 实现）
  - [x] SubTask 2.4: `data/di/*` 新增 `@Binds VideoAssets → VideoAssetStore`

- [x] Task 3: 草稿字段扩展与兼容
  - [x] SubTask 3.1: `ProjectDraft` 新增 `videoSourceId: String? = null`
  - [x] SubTask 3.2: `ProjectDraftStore` 增 `"video"` 字段编解码（缺省 null）
  - [x] SubTask 3.3: 新增 `ProjectDraftStoreCompatTest`（旧 JSON 无 `video` 字段兼容）

- [x] Task 4: UI 接入
  - [x] SubTask 4.1: `EditorUiState` 增 video 状态、`EditorUiEvent` 增视频事件
  - [x] SubTask 4.2: `EditorViewModel` 处理导入/更换/移除/重授权/取消事件
  - [x] SubTask 4.3: `EditorScreen` 新增 `PickVisualMedia.VideoOnly` launcher + 回调
  - [x] SubTask 4.4: `EditorWorkspaceScreen.EditorTool` 增 `Video`；新增 `VideoAssetPanel`（空/解析中/复制中/素材卡/失效/越界/格式）
  - [x] SubTask 4.5: `res/values/editor_workspace_strings.xml` 补文案

- [x] Task 5: 构建、测试与真机回归
  - [x] SubTask 5.1: `./gradlew :app:testDebugUnitTest :app:assembleDebug` 通过
  - [x] SubTask 5.2: `./gradlew :app:lintDebug` 通过
  - [x] SubTask 5.3: 仪器化测试（真实 MP4 元数据/缩略图/授权/失效/恢复）— 真机 PGFM10 通过：`VideoAssetStoreTest` 6/6、`VideoAssetPanelTest` 7/7；并完成手动端到端导入、进程重启恢复、移除流程取证
  - [x] SubTask 5.4: 真机回归 Phase 9 — `ProjectDraftStoreTest` 1/1、`EditorWorkspaceScreenTest` 1/1、`ExportRangeControlsTest` 2/2、`ImportScreenTest` 3/3 通过；`ExportClipTest` 1 例失败，正在 HEAD 版本归因

# Task Dependencies

- Task 2 依赖 Task 1（Data 实现 Domain 契约）。
- Task 3 依赖 Task 1（草稿引用 `VideoAsset.id` 语义）；可与 Task 2 并行。
- Task 4 依赖 Task 2、Task 3（UI 消费 `VideoAssets` 与 `ProjectDraft`）。
- Task 5 依赖 Task 1–4。
