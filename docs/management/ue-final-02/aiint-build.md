# aiInt 真实联调构建与安装（任务 B）

- 执行日期：2026-12-23（Asia/Shanghai）
- 基线：`origin/main` @ `79c9475`
- 证据：[evidence/aiint-build.txt](evidence/aiint-build.txt)、[evidence/env-check.txt](evidence/env-check.txt)

## B-01 构建配置审计（`app/build.gradle.kts`）

| 构建类型 | applicationId | AI_USE_FAKE | AI_PRODUCTION_ENABLED | AI_ALLOWED_HOST | 说明 |
| --- | --- | --- | --- | --- | --- |
| `debug` | `com.pockt48.lrc_to_cc_video.debug` | `true` | 默认 `false`（可用 `-PaiProductionEnabled` 覆盖） | 空 | 默认 Fake，不发起真实 HTTP |
| `aiInt` | `com.pockt48.lrc_to_cc_video.aiint` | `false`（强制） | 仅同时传 `-PaiIntProductionEnabled=true` 与 `-PaiIntServerHost=<host>` 时为 `true` | 仅传入的主机名 | 独立安装包，禁止 Fake；默认不放行真实网络 |
| `release` | `com.pockt48.lrc_to_cc_video` | `false` | 默认 `false` | 空 | 默认 Disabled，不开放真实付费 AI |

- `aiInt` 继承 debug 签名（debug keystore），仅用于内部联调，非发布包。
- 正式 Release 签名门禁未修改；`applicationId` 与既有 release 配置未修改。
- 网络安全配置：`AndroidManifest.xml` `usesCleartextTraffic=false`，`res/xml/network_security_config.xml` `cleartextTrafficPermitted=false`，`aiInt` 仅附加本地联调证书信任锚（未修改系统信任/HTTPS 校验策略）。

## B-02 构建结果

```sh
./gradlew :app:assembleAiInt \
  -PaiIntProductionEnabled=true \
  -PaiIntServerHost=api.snh48stats.top
```

| 项 | 结果 |
| --- | --- |
| 构建 | `BUILD SUCCESSFUL`（42 tasks，耗时约 1m09s；代码修复后增量重构建亦成功） |
| APK | `app/build/outputs/apk/aiInt/app-aiInt.apk` |
| 大小 | 初始构建 109,689,074 bytes；含 DEF-01 修复 109,999,268 bytes；最终构建（含 DEF-01/02/03）111,187,292 bytes |
| SHA-256 | 初始 `e753336570302e2c6c0c7cd5c87c396e4da480150e4f6f609a32d2c2d04ffd13`；最终 `011553d67f182ff80c51588fc36dcf09879b9b6a84164c76242aa935c6411221` |
| package | `com.pockt48.lrc_to_cc_video.aiint` |
| versionName / versionCode | `1.0-aiint` / `1` |
| label | `幕刻 AI联调` |
| 允许主机 | dex 中确认存在 `api.snh48stats.top` 与 `AI_ALLOWED_HOST` 字段读取逻辑 |
| 签名 | debug 签名（用于联调，未修改正式签名配置） |

## B-03 安装

- 设备：`DEVICE-API31-01`（HUAWEI NOH-AN00，Android API 31，1344×2772 @560dpi）。
- 安装命令：`adb install -r app/build/outputs/apk/aiInt/app-aiInt.apk` → `Success`。
- 仅操作 `com.pockt48.lrc_to_cc_video.aiint` 隔离包；正式包 `com.pockt48.lrc_to_cc_video` 未卸载、未清数据。
- 为开始干净的登录验证，仅对 aiInt 测试包执行 `pm clear com.pockt48.lrc_to_cc_video.aiint`（不涉及正式应用数据）。
- 未修改系统长期设置；未卸载/清理用户正式应用与历史作品。
- 最终构建（含确定性 409 门禁分类修复）以 `adb install -r` 覆盖安装并保留数据；重新启动后本地待核验 AI 任务与已上传绑定保持可恢复（原幂等键不变）。

结论：真实联调使用的是 `aiInt` 构建，未通过修改 Debug 默认值或降低 HTTPS 校验接入真实服务。
