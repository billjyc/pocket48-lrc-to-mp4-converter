# RELEASE-06 专项 E：R8 与 Release 运行时验证

- 日期：2026-12-22
- 对象：临时测试签名 Release APK（`versionCode=1/versionName=1.0`，非正式）安装于 AVD `ue04`（Android 12 / API 31 / arm64-v8a）
- 结论：**PASS（临时测试签名 Release 构建，在 API31 模拟器）**；未发现 R8/资源压缩导致的 `ClassNotFoundException`、`NoSuchMethodError`、反射字段丢失、JNI 加载失败、Release 专属崩溃或资源丢失。

## 1. R8 / 资源优化配置

- `app/build.gradle.kts` release：`optimization { enable = true; packageScope = setOf("androidx.**") }`（AGP 9 R8 优化；只重打包 `androidx.**`，避免 kotlin/kotlinx 跨包重打包导致启动 `IllegalAccessError` 的历史问题）。
- 仓库无自定义 ProGuard/R8 规则文件（`app/*.pro`/`proguard*` 不存在）；使用 AGP 默认规则 + 依赖自带 consumer 规则（Hilt/Compose/Media3/OkHttp/DataStore/FFmpegKit 等）。
- R8 产物：
  - `mapping.txt` 43,982,103 bytes / **347,052 行**；`mapping.prt` 4,901,804 bytes；
  - `seeds.txt` 190,570 bytes；`usage.txt` 3,501,268 bytes；`configuration.txt` 70,342 bytes；`resources.txt` 108,226 bytes（归档 `/tmp/release06/artifacts/`，不入库）。
- `lintVitalRelease` 在 `assembleRelease` 中通过（构建日志无 fatal）。

## 2. Release 运行时实测

| 能力域 | 验证方式与实际结果 |
| --- | --- |
| 冷启动 / 热启动 | v1 冷启动 `Status: ok / COLD / TotalTime 1293ms`；界面操作后热态正常；`am force-stop` 后冷启动 695ms |
| Hilt 依赖注入 | `CommentsApplication` + `@HiltAndroidApp` + MainActivity 多 ViewModel 启动成功；Hilt 生成的组件未报错 |
| Compose / Material3 / 主题 | 首页、创建 Sheet、编辑器五面板渲染正常；切换 `cmd uimode night yes/no` 深色/浅色渲染正常（截图 `evidence/emulator/06-home-dark.png`） |
| JSON / DataStore / 持久化 | 首页最近项目读取、项目保存/恢复、任务中心记录与导出历史读取正常；JSON 解析无 `JSONException`/字段丢失 |
| Media3 / FFmpeg / JNI | 本地 H.264+AAC 视频导入、预览/画布、原声合成导出成功（Media3/FFmpeg 原生库加载，无 `UnsatisfiedLinkError`） |
| 前台服务 / 通知 | `ExportService` 前台导出运行（进度页 76%→99%→保存相册）；无前台服务启动异常 |
| 文件选择 / SAF | 系统 Photo Picker 选择视频 → 应用读取并进入编辑器成功 |
| 分享入口 | 导出完成页显示“分享视频”入口（未实际拉起目标 App）；`Intent` 构造路径无崩溃 |
| 任务中心 | 列表显示导出记录（已结束/视频导出·已保存/100%）；无资源缺失 |
| 进程死亡恢复 | `am force-stop` 后重新打开：最近项目 `r06_source.mp4` 与作品/任务记录保留；无自动重编码 |
| AI 入口 | 首页“分析任务”显示“正式 AI 服务尚未启用 / AI 分析入口已停用，不会发起真实网络或付费请求”；Release 默认关闭门禁生效、无 Fake 入口、无崩溃 |
| 错误日志检查 | `logcat -d \| grep -E "FATAL EXCEPTION\|ClassNotFoundException\|NoSuchMethodError\|UnsatisfiedLinkError\|IllegalAccessError\|Resources\$NotFound"` → 无匹配 |

## 3. 历史与边界

- 与历史 RELEASE-02 临时签名 Release 验证（Huawei）相比，本轮在最新 main 代码与 AGP 9.4/Gradle 9.6 上重新验证了 R8 运行时、Compose/Hilt/Media3/FFmpeg/JNI 与前台导出主链路。
- **未验证**：正式签名 Release（#116 BLOCKED）；Release 专属的 full matrix（LRC 导入、多片段分别/合并、取消、锁屏/前台中断、下载素材导出、AI 已授权结果读取）与多品牌真机安装（OPPO 已有旧包未覆盖；API28 边界未测）。见 `release-smoke-test.md` / `remaining-issues.md`。
