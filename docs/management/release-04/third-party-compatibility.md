# RELEASE-04 系统相册、播放器与剪映兼容

- 执行日期：2026-12-22
- 设备：OPPO PGFM10 / Android 16 / API 36 / ColorOS V16.0.0；已安装剪映 `com.lemon.lv`
- 结论：系统相册发布/读取/清理由真机仪器化与 MediaStore 查询验证 **PASS**；系统播放器与剪映人工导入/抠图/二次编辑 **NOT TESTED（人工验收步骤见 §3）**。

## 1. 系统相册与 MediaStore

| 验收项 | 结果 | 证据/说明 |
| --- | --- | --- |
| 成片发布到 `Movies/<文件夹>`（默认 `Movies/直播弹幕`） | PASS | `Ue07ProjectExportDeviceTest`、`AiClipBatchExportDeviceTest`、`Ai03CloseoutDeviceTest` 在 OPPO 真机通过真实 `ExportService`/MediaStore 发布，断言文件名唯一、相册记录数 = 1 |
| 相册记录读取与实际时长/分辨率 | PASS | 设备端 `MediaMetadataRetriever`/`MediaExtractor` 读取产物：H.264、960×540/1280×720/1920×1080、AAC（合成）、时长与导出规格一致 |
| 取消/失败不产生相册残留 | PASS | 取消场景断言未发布、临时文件清理；设备端测试结束清理已发布测试文件 |
| 文件失效/权限撤销刷新 | PASS | `D3PermissionAccessReviewTest` 3 项真机通过（受控 Provider `SecurityException`/删除 + 恢复后重新可读）；`VideoAssetPanelTest` 9 项通过 |
| 分享入口 | Compose/Intent 测试覆盖（`ExportHistoryScreenTest` 7 项等）；真机系统分享面板人工点击 NOT TESTED | 应用通过系统 `ACTION_SEND` 提供分享 |
| 文件重命名/删除后的状态刷新 | 设备端/Compose 用例（`ExportHistoryScreenTest`、`Ux05WorksEvidenceTest` 4 项）PASS；系统相册端人工刷新 NOT TESTED | — |
| 系统相册播放/拖动/首尾帧/横竖屏显示 | **NOT TESTED（人工）** | 见 §2 人工步骤；媒体文件本身已由宿主机 ffmpeg 全量解码与 PTS/帧数验证 |
| 系统播放器与第三方播放器兼容 | **NOT TESTED**（仅验证媒体规范：MP4/H.264/AAC、标准 `stts/stss/elst`、PTS 单调、可全量解码） | — |

## 2. 剪映兼容（F3）

| 步骤 | 状态 |
| --- | --- |
| 剪映安装状态确认 | PASS：设备存在 `com.lemon.lv` |
| 从相册选择成片、从幕刻分享进入剪映 | **NOT TESTED**：本轮未自动操作用户剪映（避免接触个人草稿/云端/会员特效；自动化风险 > 收益） |
| 读取视频信息/时长、预览、拖时间轴、色度抠图、底片合成、原声识别、多片段合并读取、二次编辑导出、对二次产物 ffprobe | **NOT TESTED**，保留人工验收步骤，不标记为通过 |

### 人工验收步骤（需项目所有者/测试人员在专用设备执行）

1. 在幕刻导出 5–10 秒纯弹幕绿幕成片与 3 分钟原声合成成片，记录任务中心结果。
2. 打开剪映 → 新建 16:9 项目 → **素材** 从系统相册选择两份成片；核对缩略图、时长与分辨率。
3. 绿幕成片作为画中画 → **色度抠图** 取绿色 → 拖动时间轴检查弹幕显示与消失时刻；与 9:16 原直播底片叠加，核对原声音频波形可识别。
4. 多片段合并成片单独导入，检查时长与片段顺序。
5. 二次编辑导出到本地后，把文件拉回工作站执行：
   ```sh
   ffprobe -v error -show_entries format=duration:stream=codec_name,width,height,avg_frame_rate -of default=nw=1 output.mp4
   ffmpeg -v error -xerror -i output.mp4 -f null -
   ```
6. 不使用私人草稿、不上传云端、不发布作品、不购买/调用付费特效；验收后清理本次测试项目。

## 3. 结论

- 应用侧相册发布/唯一命名/清理/权限撤销恢复链路已在 OPPO 真机验证通过。
- 剪映与系统播放器的真实交互未执行，按要求记录为 **NOT TESTED** 并给出可执行的逐步人工验收脚本；不描述为已兼容。
