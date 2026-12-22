# Gate 05：设备与系统兼容性

- 审计基线：Android `main` `3247cb4`
- 证据来源：RELEASE-01（HUAWEI NOH-AN00）、D3-04（NOH-AN00 当前 main）、RELEASE-04（OPPO PGFM10 当前生产代码 Debug 246 项）、RELEASE-05（OPPO 真机隔离后端 E2E）、RELEASE-06（API31 AVD 临时测试签名 Release 冒烟）。
- 声明：**本审计未新增设备测试**；以下为按代码差异（`4b43a86`→`3247cb4` 生产源码无变化）复核的现有证据，均为 Debug 或临时测试签名 Release，**不等于正式签名 Release 设备验收**。

## 1. 设备/系统矩阵

| 设备/环境 | 系统/API | 当前代码证据 | 结论 | 缺口 |
| --- | --- | --- | --- | --- |
| HUAWEI NOH-AN00 | HarmonyOS 4.2 / Android 12 / API 31 | D3-04 主回归 187 项 + Review Fix 01 21 项 + 既有 63 项；RELEASE-01 UX06/Phase 10.5 性能/兼容/恢复/相册/剪映；RELEASE-02 长视频/冻结 | PASS（Debug 构建；历史当前 main） | 正式签名 RC；真实 TalkBack/输入法人工；60/120/180 分钟当前 main 未重测；HarmonyOS 熄屏/后台限制（#129 已收敛并关闭） |
| OPPO PGFM10 | Android 16 / API 36 / ColorOS V16.0.0 | RELEASE-04 当前生产代码 Debug 246 项（跨页/导出/AI/无障碍/HLS/长视频 30s、3m 1080p、10m 1080p、30m 720p）；RELEASE-05 AI E2E | PASS（Debug；本审计设备仍在线但未重跑） | 正式签名 Release 安装/升级/导出；锁屏/分屏人工组合；剪映人工；旧 DEBUGGABLE 包未覆盖（安全约束） |
| iQOO Neo 10 | OriginOS / 型号未连接 | 仅更早阶段历史证据 | **NOT TESTED（当前代码）** | 需要设备与授权；作为主性能设备/多品牌门禁缺项 |
| vivo / iQOO（其他） | OriginOS | 无 | **NOT TESTED** | 厂商后台策略/导出兼容未验证 |
| 原生 Android（Pixel/模拟器） | API 36 | 无 API36 镜像；仅 API31 AVD `ue04` | **NOT TESTED（API36）** | 需 API36 系统镜像/设备；RELEASE-06 仅 API31 AVD 临时签名冒烟 |
| 最低支持 API 28 | Android 9 | 无 API28 设备/镜像 | **NOT TESTED** | 存储权限（WRITE_EXTERNAL_STORAGE maxSdk 28）、MediaStore、导入路径需实测 |
| API 31 模拟器 | Android 12 / 4KB 页 | RELEASE-06 临时签名 Release 全新安装/升级/冒烟/媒体 6s | 机制验证通过（非正式、非真机） | 不代表多品牌真机 |
| 16KB 页面设备 | Android 15+/16KB | 无 16KB 页设备/模拟器 | **NOT TESTED** | 已做对齐静态检查（22 `.so` + 75 PT_LOAD 均 16KB），运行未验 |
| 分屏/横屏 | 系统多窗口 | D3-04 390dp/横屏/旋转重建、受控权限；RELEASE-04 无障碍 21 项 | PASS WITH NOTES | 真机分屏入口 dumpsys/截图已有；分屏长导出人工组合 NOT TESTED |
| 大字体/深浅主题 | 360/390dp + 1.5/2.0 字体 | Compose 夹具 + RELEASE-04 UI/无障碍 21 项；RELEASE-06 深色截图 | PASS WITH NOTES | Release 大字体未逐项；真实系统字体缩放人工走查未做 |
| 锁屏中断 | 前台导出约束 | RELEASE-02 冻结 301s 安全收敛；D3-04 冻结 200s；#129 已关闭 | PASS WITH NOTES（NOH） | OPPO/其他 OEM 熄屏/锁屏行为未逐一验证；不保证后台继续 |
| 文件分享 | ACTION_SEND | 作品页分享入口/测试覆盖 | PASS WITH NOTES | 剪映/系统播放器人工导入当前 main 未重复；剪映二次导出 NOT TESTED |
| 真实 TalkBack/输入法/权限弹窗 | 无障碍/系统交互 | Compose 语义断言、受控 URI 权限撤销/恢复 | **人工 NOT TESTED** | 未开启真实 TalkBack 听审；输入法遮挡/系统权限弹窗点击未逐页注入 |

## 2. 已通过/受限的兼容性结论

- 竖屏/横屏/旋转元数据、VFR、H.264/AAC、无音轨、MP3 音轨合成拒绝、HDR 拒绝（SDR-only 策略）由 JVM/设备测试覆盖（RELEASE-01 §4.3、D3-04）。
- Android 16 / API 36 的 OPPO 真机发现 `MediaMetadataRetriever.getFrameAtTime` 返回帧时间不准，已把设备像素校验改为随包 FFmpegKit 精确抽帧；产物 PTS 经宿主机 ffmpeg 交叉确认正确（RELEASE-04 DEF-R04-01）。
- HarmonyOS 熄屏/后台冻结（#129）：系统策略限制无法根治；当前策略为前台稳定完成 + 180s 无进展安全停止 + 清理临时文件 + 可重试 + 不发布半成品；已用 301s 冻结实测收敛。属于已接受的产品限制（需在发布说明披露）。

## 3. 缺失证据的影响评估

| 缺失范围 | 可能受影响用户 | 是否必要门禁 | 等价证据 | 结论 |
| --- | --- | --- | --- | --- |
| 正式签名 Release 在真机的安装/升级/导出 | 全部正式用户 | **是** | 无（临时测试签名 API31 模拟器仅机制） | 阻塞 |
| iQOO/vivo/HarmonyOS 多机型 + API 28 | 对应品牌/旧系统用户 | **是（发布门禁要求核心矩阵）** | NOH + OPPO 两台真机 + 测试兼容矩阵 | 未通过；需补测或所有者书面接受 |
| 16KB 页面设备运行 | Android 15+/16KB 设备用户（新旗舰/商店要求） | **是**（商店/平台要求） | 静态 16KB 对齐检查通过 | 未通过；需设备/模拟器验证 |
| 剪映/系统播放器人工 | 导入剪映的用户 | 建议门禁 | 历史人工 PASS、文件全量解码 PASS | NOTES；需人工确认或所有者接受 |
| TalkBack/输入法/分屏人工 | 无障碍/多窗口用户 | 建议门禁 | Compose 语义/受控测试 | NOTES；需人工补验或所有者接受 |

## 4. 判定：Gate 05 FAIL

设备矩阵不完整（iQOO/vivo、API 28、API 36 模拟器、16KB 设备、正式签名 RC 设备验证缺失）；不得自行降低最低验收要求。需所有者补设备/授权，或对剩余项提供书面风险接受（不等于可跳过正式签名 RC 设备验收）。
