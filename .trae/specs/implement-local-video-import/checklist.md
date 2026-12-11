# Checklist

> 校验方式：静态代码审查 + JVM 单测 + `assembleDebug` + `lintDebug`。
> 设备相关项（真机 URI 持久性、GB 级文件、进程重启）当前无连接设备，未执行。

## 功能范围

- [x] 「导入直播视频」入口可用，Photo Picker（VideoOnly）选择相册视频，取消无副作用
- [x] 建立稳定来源 ID、元数据指纹、URI/本地路径、访问有效性、版本
- [x] 读取真实元数据：时长、旋转、可播放宽高、帧率、视频/音频 MIME、音轨有无、大小、HDR/SDR、可 seek 性
- [x] 异步生成有界缩略图（最长边 ≤ 320px，不读整片到内存）
- [x] 素材卡展示缩略图/名称/时长/分辨率/音轨/大小 + 更换/移除/重新授权
- [x] 草稿只存 `sourceId` 引用，模板不存任何视频 URI
- [x] 更换/移除视频时重新校验 Phase 9 区间，移除后恢复纯弹幕模式
- [x] 旧草稿（无 `video` 字段）正常加载，不迁移数据

## 访问策略

- [x] URI 可跨重启访问且可 seek → 仅存 URI，不复制
- [x] SAF 持久授权成功 → 存 URI
- [x] 不可 seek / 无法持久授权 → 复制到私有目录（磁盘预检 + 进度 + 取消 + 失败清理）
- [x] 无法读取/权限撤销 → `Unavailable` + 重新授权
- [x] 云相册未下载 → 提示先下载，不静默复制失败
- [x] 不无条件复制 GB 级文件，不改写/删除相册原文件

## 异常与边界

- [x] 损坏文件 / 元数据读取失败 → 明确错误，不登记半成品
- [x] 非 SDR H.264/AAC → 识别标记、允许导入、提示「合成支持待验证」，不静默转码
- [x] 磁盘空间不足 → 预检拦截，不产生半成品（代码路径；未在真机触发）
- [x] 复制/读取取消 → 传播 `CancellationException`，清理临时文件
- [x] 进程重启后 `verify()` 刷新有效性，失效转「重新授权」

## 技术约束

- [x] 依赖方向 `UI → Domain ← Data`，Domain 无 Android 依赖（grep 校验无 `android`/`androidx` import）
- [x] `MediaMetadataRetriever`/`MediaExtractor` 仅 Data 层，用完 release
- [x] IO 线程执行阻塞 I/O，不阻塞主线程
- [x] 不新增第三方依赖，minSdk 28 兼容（API 29+ 字段用 MediaExtractor 兜底）
- [x] 不改变 applicationId/签名/既有模板/草稿/历史作品
- [x] 区间语义保留 Phase 9，不切换「视频时长为主参考」

## 测试与构建

- [x] `VideoAssetTest` 通过（指纹、旋转宽高交换、字节格式化、格式判定）
- [x] `ProjectDraftStoreCompatTest` 通过（旧 JSON 无 video 字段）
- [x] 区间越界判定逻辑单测通过（`VideoRangeConflictTest`）
- [x] `./gradlew :app:testDebugUnitTest :app:assembleDebug` 通过（71 tests / 0 failures）
- [x] `./gradlew :app:lintDebug` 通过（无新增 error）
- [x] 仪器化测试（真机 PGFM10 / API 36）：
  - `VideoAssetStoreTest` 6/6 —— 真实 MP4 元数据、缩略图 ≤320、URI 引用不复制、无音轨识别、重授权版本递增、移除清理、磁盘预检拦截、主动复制
  - `VideoAssetPanelTest` 7/7 —— 空态/复制中/素材卡/失效/越界/格式提示/错误文案 与事件派发
- [x] 真机手动验证：底部工具栏 5 Tab（样式/视频/画面/时间/导出）、视频面板空状态文案、系统 Photo Picker 为 VideoOnly
- [x] 真机端到端导入（用户手动操作 + adb 取证）：
  - 素材登记：`access.type = uri`，URI 为 `content://media/picker/0/com.coloros.gallery3d.photopicker/media/...`，`video-assets/` 下无副本 → 未复制
  - 元数据：720×1610、58.3s、avc+aac、35.5fps（frameCount/duration 估算）、SDR、seekable=true
  - 缩略图：`video-thumbs/<id>.jpg` 8.6 KB 已生成
  - 草稿：`project.json` 写入 `"video": "<uuid>"`，`version` 仍为 1，旧字段完整
  - UI：素材卡显示 `1000003866.mp4`、`720×1610 · 00:58 · 12.9 MB`、`音轨 AAC`/`SDR`/`35 fps`、`素材已就绪 · 引用相册文件，未复制`
- [x] 进程重启恢复（`am force-stop` 后重启 → 最近项目 → 视频 Tab）：素材卡完整还原，`verify()` 通过
- [x] 移除流程：UI 回到空状态、草稿 `video` 字段删除、登记表 `assets: []`、缩略图删除、相册原文件未动
- [x] Phase 9 回归（真机）：`ProjectDraftStoreTest` 1/1、`EditorWorkspaceScreenTest` 1/1、`ExportRangeControlsTest` 2/2（含大字体缩放）、`ImportScreenTest` 3/3

## 不处理项（产品决策）

- 云相册流式 URI：本阶段不处理。导入失败时由 `VideoMetadataReader` 返回「无法打开该视频，请先将视频下载到本地」，UI 走导入错误态，不做自动下载或流式复制。
- GB 级文件专项：改用相册最近的真实视频（58.3s / 12.9 MB）验证，已确认走 URI 引用、未复制、无 OOM 或卡顿；复制与磁盘预检路径由 `VideoAssetStoreTest` 覆盖（`expectedBytes = Long.MAX_VALUE/2` 触发拦截且无 `.partial` 残留）。真机不再单独构造 GB 素材。

## 真机未覆盖项

- 无。旋转元数据已通过注入 tkhd 90° 矩阵的样本 `muke-rotated90.mp4`（编码 320×240）验证：读得 `rotation=90`，`displayWidth/Height = 240/320`（宽高正确交换），`durationUs=2000000`，`access.type=uri`。
  - 注：设备相册原生视频全部为 `orientation=0` 的物理竖屏编码（720×1610），无法自然触发旋转分支，故使用注入样本验证。

## 已知数据问题

- 该设备 `MediaStore.DATE_MODIFIED` 返回 0，导致 `modifiedMs=0` 进入指纹；指纹仍可工作（其余 5 个字段参与），但「文件变化」灵敏度下降。属系统数据缺失，非实现缺陷。

## 已归因（非本次引入）

- `ExportClipTest#clipRestoresTheProjectFrameAndKeepsMuxedTimestampsRelative` 真机失败（首帧亮像素重合率 <82%）。
  **HEAD `e0e2fbc` 版本复跑同样失败，断言完全一致** → Phase 9.2 切换 Media3 默认引擎后遗留的既有问题，与 10.1 无关。

