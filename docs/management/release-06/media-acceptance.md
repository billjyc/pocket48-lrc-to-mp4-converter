# RELEASE-06 专项 H：Release 媒体质量验收

- 日期：2026-12-22
- 构建：临时测试签名 Release APK（非正式 RC），AVD `ue04`（API31 / arm64-v8a / 4KB 页）
- 结论：**Release 实际导出 1 个完整合成成片（6s 1920×1080@30 + AAC 原声）通过 ffprobe/ffmpeg 全量解码、PTS 单调、相册发布与任务记录验证**；要求中的 30s 720p 纯弹幕、3m 1080p 原声、1080p60、多片段分别/合并、下载素材导出、AI 结果片段导出在 Release 构建 **NOT TESTED**（受 Release 无本地 LRC 入口、模拟器性能与非正式签名环境限制，不把 Debug 证据冒充 Release 结果）。

## 1. Release 实际产物验证

| 项 | 结果 |
| --- | --- |
| 生成路径 | Release App UI：导入本地视频 `r06_source.mp4`（6s 720p30 H.264+AAC）→ 样式切换 → 导出设置“完整合成 / 全片 / 保留原声” → 导出 |
| 输出文件 | `Movies/直播弹幕/幕刻_20261222_194831_964_5b33206e.mp4`（MediaStore 可见；已拉取到 `/tmp/release06/media/` 校验，不入库） |
| 大小 / SHA-256 | 7,115,641 bytes；`e95779b3cc668dee728e1078f42eded97f98b0525aa0c0a1822ec7d0071ac905` |
| 容器 / 视频 | MP4（`mov,mp4,m4a,3gp,3g2,mj2`）；H.264 Constrained Baseline，1920×1080，yuv420p，30/1 fps（r/avg），time_base 1/90000，时长 6.000s，**180 帧** |
| 音频 | AAC LC，48000 Hz，2 声道，282 帧/包，时长 5.9947s（与视频尾部差 ≤ 5.3ms） |
| 帧率/帧数 | 实测 30/1 fps，`nb_frames=180`，`video_packets=180` |
| 时间戳 | video PTS：180 包，first 0.000 / last 5.967，backwards=0，duplicates=0；audio PTS：282 包，first -0.021 / last 5.973，backwards=0 |
| 全量解码 | `ffmpeg -v error -xerror -i <file> -f null -` → **OK**（无错误输出） |
| 片段边界/音画同步 | 单片段全片 6s；视频 6.000s vs 音频 5.9947s，符合 AAC 编码帧边界；首帧/尾帧内容未逐帧抽帧对照（NOTE） |
| 系统相册发布 | MediaStore 查询：`_display_name=幕刻_20261222_194831_964_5b33206e.mp4, duration=6016, _size=7115641, relative_path=Movies/直播弹幕/` |
| 重复输出 | 仅 1 条作品记录（作品库 1 项、任务中心 1 条）；未出现重复发布 |
| 临时文件清理 | 未在应用私有目录发现残留（导出成功后界面显示已保存；未做 `run-as` 深入目录审计，release 不可调试） |
| 任务记录 | 任务中心显示“幕刻_...mp4 / 已结束 / 视频导出·已保存 / 100%” |

- 验证文本：`evidence/media/release-6s-1080p30-composition.verify.txt`。

## 2. 与 RELEASE-04 Debug 媒体证据对照

| 项目 | Debug（RELEASE-04，OPPO PGFM10 / Android 16，历史/他轮证据） | Release（本轮，临时测试签名，API31 模拟器） |
| --- | --- | --- |
| 30s 720p30 纯弹幕 | PASS（900 帧/30s/解码 OK） | **NOT TESTED**（Release 无本地 LRC 入口；未手工构造在线链接） |
| 3m 1080p30 原声合成 | PASS（5400 帧/音频 7752 包/尾部差 2.3ms） | **NOT TESTED**（仅执行 6s 合成；非正式签名阶段未做长时模拟器导出） |
| 10m 1080p30 / 30m 720p30 | PASS（18000/54000 帧、ffmpeg 全量解码 OK） | **NOT TESTED** |
| 1080p60 | NOT TESTED（OPPO 未执行） | **NOT TESTED** |
| 多片段合并/分别导出 | PASS（Ue07 7 项等设备用例；合成为 7 项中的合并/分别范围） | **NOT TESTED（Release）** |
| 下载素材导出 | PASS（RELEASE-04 RealHls H14 等） | **NOT TESTED（Release）** |
| AI 结果片段导出 | PASS（RELEASE-05 OPPO 71 项 AI 回归） | **NOT TESTED（Release，AI 默认关闭）** |
| 产物是否显示退化迹象 | Debug 媒体指标正常 | Release 6s 合成指标正常；完整矩阵待正式 RC 在真机补验 |

- 对照结论：同一套导出代码/渲染依赖（Media3/FFmpeg、MediaStore 发布、ExportArtifactVerifier）在 Release R8 构建下实际导出并全量解码通过，未观察到 Release 专属退化；但**尚不能据此对 30s/3m/多片段/长视频 Release 媒体矩阵作 PASS 结论**，需在正式签名 RC 上补验。

## 3. 缺口与补验步骤（正式 RC 到位后）

1. 在你指定真机安装正式签名 RC，构造受控长视频素材（FFmpeg 生成）与 30s/3m/多片段项目，按 RELEASE-04 脚本执行 30s 720p 纯弹幕、3m 1080p30 原声合成、多片段分别/合并、下载素材与 AI 结果片段导出。
2. 用 `docs/management/release-02/scripts/verify_media.sh` 全量校验产物并保存脱敏摘要。
3. 在支持设备补验 1080p60 与 16KB 页面环境。
