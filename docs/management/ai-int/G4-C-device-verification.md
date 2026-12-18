# AI-INT G4-C 真机验证报告

日期：2026-12-18（CST）
关联：`G4-C-implementation-report.md`、`G4-C-test-matrix.md`

## 1. 设备与构建信息

| 项 | 值 |
|---|---|
| 设备 | HUAWEI NOH-AN00 |
| 系统 | Android 12 / API 31 |
| 系统构建 | `NOH-AN00 4.2.0.196(C00E182R6P6)` |
| 应用包 | `com.pockt48.lrc_to_cc_video.aiint`（应用名：幕刻 AI联调） |
| versionName / versionCode | `1.0-aiint` / `1` |
| 安装 / 更新时间 | 2026-12-18 20:34:41（首次安装与最近更新一致） |
| APK 路径 | `app/build/outputs/apk/aiInt/app-aiInt.apk` |
| APK SHA-256 | `51fa9df75e9a5178c7e018ed012ed19accd33c3332b8ae9fa6f92be66e986922`（设备安装包与本地构建一致） |
| 网络配置 | `GatedAiMobileApi` 只放行 `AI_ALLOWED_HOST=127.0.0.1`（精确匹配，无通配符）；仅 HTTPS；`network_security_config` 未放开明文，附加信任本轮自签测试证书 |
| 端口映射 | `adb reverse tcp:18770 tcp:18770`（设备 `127.0.0.1:18770` → 主机 TLS 终止代理） |
| 测试账号 | `g4cuser`（隔离库本地非管理员账号；密码与 Token 仅保存于 `/tmp/p48-g4c/` 的 0600 文件，不入仓库/日志） |

设备原始记录见 `evidence/G4C/device-info.txt`。

## 2. 联调流程与结果

### 2.1 初始状态与登录（PASS）

1. 启动 AI 联调包，首页显示“AI 直播创作 / 发现直播精彩片段”“分析任务：暂无分析任务”“我的模板：还没有保存的模板”。
2. 进入“设置 → AI 服务地址与账号”，输入服务地址 `https://127.0.0.1:18770`、用户名 `g4cuser` 与密码，点击登录。
3. 后端代理日志（`evidence/G4C/logs/https-proxy.log`）记录：
   - 22:58:14 `POST /api/mobile/v1/auth/login` → 200
   - 22:58:15 `GET /api/mobile/v1/capabilities` → 200（两次）
4. 设置页显示：`g4cuser`、`已登录 · https://127.0.0.1:18770`、`服务能力：上传或分析能力未开放，AI 入口不可用`。
5. 返回首页/进入 AI 入口显示：“AI 服务不可用 / 暂时无法启动 AI 分析 / 服务器未开放上传或分析能力。普通弹幕创作仍可使用。”并提示“能力缺失时不会请求高光重排、取消云端任务或上传弹幕；本地创作入口保持独立可用。”

说明：隔离配置 `MOBILE_OSS_VERIFIED=false`、`MOBILE_ANALYSIS_ENABLED=false`、`MOBILE_HIGHLIGHTS_ENABLED=false`、`MOBILE_UPLOAD_ONLY_ENABLED=false`，因此 capabilities 返回 `upload_enabled=false, analysis_enabled=false, highlights_enabled=false, profiles=[], features=[]`；App 按能力门控关闭 AI 分析入口，符合零费用与最小权限预期。

### 2.2 Host 白名单（PASS）

- 在登录页把服务器地址改为 `https://localhost:18770`（同一代理，但主机名不在 APK 白名单）并点击登录：
  - UI 显示“无法登录 / 当前服务未开放该能力”。
  - 该时间点 `https-proxy.log` 与 `api.log` 无新增登录/能力请求，说明在 `GatedAiMobileApi` 本地门禁即被拒绝，未发出网络请求。
- 恢复为 `https://127.0.0.1:18770` 后重新登录成功。

### 2.3 网络中断与恢复（PASS）

1. 停止主机 TLS 终止代理（API 进程保持运行）：
   - HTTPS 探测连接失败（ConnectError）；直连 API `http://127.0.0.1:18771/healthz` 仍返回 200，确认仅链路中断。
   - Android 首页仍可正常渲染，显示“暂无分析任务”；AI 设置页展示缓存登录状态（未触发新请求）。
2. 重启代理：
   - 代理日志恢复 `GET /healthz 200`。
   - Android 退出登录（22:59:07 `POST /auth/logout` → 204）后重新登录（22:59:39 `POST /auth/login` → 200、`GET /capabilities` → 200），确认恢复后真实请求成功。
   - 因能力仍为禁用，首页显示“暂时无法启动 AI 分析 / 服务器未开放上传或分析能力。普通弹幕创作仍可使用。”

### 2.4 未执行的真实任务操作（按零费用门禁）

- 未上传 `12min.mp4` 或任何音频；未创建上传/分析任务；未触发高光重排、取消云端任务或弹幕上传请求（能力禁用 + 零费用约束）。
- 任务列表/详情/取消/恢复的真实数据闭环未在设备端执行，原因与替代验证见 `G4-C-test-matrix.md` C10/C12（Note-3）。

## 3. 截图证据

截图位于 `docs/management/ai-int/evidence/G4C/screenshots/`（设备分辨率 1344×2772；密码输入框均为系统掩码）：

| 文件 | 内容 |
|---|---|
| `initial-screen.png` | 初始首页（AI 直播创作与空任务态） |
| `settings-screen.png`、`ai-settings-screen.png` | 设置页与“AI 服务地址与账号”页面（登录前） |
| `device-ai-settings-logged-in.png` | 登录后设置页：`已登录 · https://127.0.0.1:18770`、服务能力未开放 |
| `device-after-login.png` | 登录后 AI 入口：“AI 服务不可用 / 暂时无法启动 AI 分析” |
| `device-wrong-host.png` | 输入 `https://localhost:18770` 被拒绝：“无法登录 / 当前服务未开放该能力” |
| `device-network-down.png` | 代理停止期间首页仍可显示“暂无分析任务” |
| `device-after-network-recovery.png` | 网络恢复后的 AI 服务页（已登录态） |
| `device-recovered-login.png` | 恢复 `127.0.0.1` 并重新登录后首页的能力禁用提示 |

UI 层级文本摘录（脱敏，已去除密码掩码）见 `evidence/G4C/device-ui-texts.txt`。

## 4. 脱敏 Logcat 证据

- AI 联调包不输出应用级业务日志：`adb logcat -d --pid=<app pid>` 采集结果为空（`evidence/G4C/logcat-aiapp-pid.log`，0 字节）。
- 按 `pockt48|aiint|OkHttp|SSLHandshake|CertPath|ConnectException|Cleartext|NetworkSecurity` 过滤近 4000 行 Logcat，仅命中 1 条系统可见性记录（`evidence/G4C/logcat-aiapp-filtered.log`）：

```text
12-18 23:01:25.456  1680  3113 D HwActivityTaskManagerServiceEx: getVisibleTasks ... topActivity : ActivityRecord{a70ecb u0 com.pockt48.lrc_to_cc_video.aiint/com.pockt48.lrc_to_cc_video.MainActivity t54}
```

- 过滤结果不含 Token、密码、Authorization、签名 URL 或证书私钥内容；设备原始 Logcat 中未发现本应用持久化凭据。

## 5. 已知限制与说明

1. 设备端未验证真实任务创建/取消/结果展示（零费用门禁禁止创建任务；隔离配置能力未开放）。
2. 测试账号 `g4cuser` 与 2 条 `mobile_tokens` 记录仅存在于隔离数据库 `/tmp/p48-g4b-final-gate/data/mobile-g4b-final-gate.sqlite3`，未进入生产库。
3. 测试证书为本地自签证书（CN/SAN=127.0.0.1），仅用于本轮联调；APK 未关闭证书/主机名校验。
4. `device-wrong-host.png` 中密码框为系统圆点掩码；截图与 UI 文本已人工与脚本复核无明文密码/Token。
