# AI-INT G1 联合验收报告：本地鉴权与 capabilities

关联 #42 #44 #46 #47。结论：**PASS WITH NOTES**（本地隔离环境 + 真机，未部署）。

## 基线

| 项 | 值 |
|---|---|
| Android | `feature/ai-int-g0-prep` @ `9a28d340888b4648dd881d95a12ea5fbbb7c7144` |
| 后端 | `chore/ai-int-g0-prep` @ `23d25ccde8d1c561d1c1c6c673f7e03e6df44b9f` |
| 设备 | HUAWEI NOH-AN00，Android 12（SDK 31），NOH-AN00 4.2.0.196。不是 iQOO Neo 10，作为补充设备记录 |
| aiInt APK | `app-aiInt.apk` sha256 `7e5f2b49…a535b`，`assembleAiInt -PaiIntProductionEnabled=true -PaiIntServerHost=127.0.0.1` |
| 安装 | `…lrc_to_cc_video.aiint`（1.0-aiint）与 `…lrc_to_cc_video.debug`（1.0）并存，互不覆盖。此设备未安装正式包 |

## Step 1 自动化测试（实际执行）

| 项 | 结果 |
|---|---|
| 后端全量（`env -i` 隔离，含两份设计契约） | 627 passed，3 skipped（缺 FFmpeg / Noto Color Emoji），0 failed |
| mobile integration profile + preflight | 29 passed |
| 隔离库路径与迁移 | `database_path=/tmp/p48-g1i/data/mobile-integration.sqlite3`；真实迁移 038–041 已应用；维护目录 `/tmp/p48-g1i/run`；未触碰默认 `./data` |
| `./gradlew :app:assembleAiInt` | BUILD SUCCESSFUL（上一轮同 SHA：JVM 748 tests 0 失败，Lint 0 errors） |

## Step 2 本地后端

按 `deploy/mobile-integration.env.example` 生成 `.env`（只改两个目录到可写的 /tmp 路径），端口 18765，`AUTH_REQUIRED=true`、`MOBILE_API_ENABLED=true`；上传、分析、高光、重排全部关闭；DashScope/LLM/OSS 凭据全部为空。HTTPS 使用自签名证书，App 侧只在 aiInt 构建里信任该证书，未关闭校验。

## Step 4 联调矩阵

| # | 场景 | 结果 | 证据 |
|---|---|---|---|
| 1 | 错误密码 | PASS：提示「用户名或密码错误」，服务端 401 | 01 |
| 2 | 正确登录 + capabilities | PASS：login 200，capabilities 200 | 02 |
| 3 | AI 能力关闭提示 | PASS：「暂时无法启动 AI 分析…普通弹幕创作仍可使用」，可返回普通创作 | 02 |
| 4 | 进程被杀后重启 | PASS：设置页「已登录 · g1tester」，重启时重新查询 capabilities | 04 |
| 5 | Activity 重建（切换深浅色，同进程） | PASS：登录状态保留 | 12 |
| 6 | Token 失效 | PASS：服务端 401，App 回到未登录，设置页「登录已过期」 | 05b |
| 7 | 退出 / 重新登录 | PASS：logout 204；再次登录 200 | 07 |
| 8 | 账号切换 g1tester→g1other | PASS：设置页只显示 g1other | 08 |
| 9 | 后端不可达 | PASS：登录提示「网络请求失败」；已有会话下首页和普通创作可用 | 10 |
| 10 | HTTPS 证书异常（服务端换成不受信证书） | PASS：登录失败「网络请求失败」，服务端 0 个请求到达 | 11 |
| 11 | 普通创作 | PASS：首页创作入口、模板编辑器、作品页可打开 | 13 |

## Step 5 安全验收

| 项 | 结果 |
|---|---|
| 分析任务 | `mobile_jobs`、`mobile_stages`、`mobile_summary_nodes`、`mobile_highlight_calls` 均为 0 |
| OSS 上传 | `mobile_uploads` 0；OSS 凭据为空 |
| ASR / LLM | 凭据为空，worker 未启动，调用次数 0 |
| 服务端处理的请求 | 仅 `auth/login`、`auth/logout`、`capabilities`（login 200×5、401×3；capabilities 200×15、401×2；logout 204×2）。其中包含 3 次 curl 预检 |
| 日志泄露 | 手机 logcat 全量和服务端日志中，密码、`Bearer`、`access_token`、`Signature=` 命中均为 0 |
| 生产数据 | 未使用生产库或凭据；`mobile-preflight.sh` 对隔离库返回 0 |

## 发现与注意事项（未改代码）

1. **证书错误与网络不可达同文案。** 两种情况都显示「网络请求失败」，用户和日志无法区分。P3。
2. **离线退出登录只清本地。** 服务器不可达时退出，本地会话清除，但服务端 Token 仍有效，直到过期。符合预期的最佳努力撤销，G3 前需要确认策略。P3。
3. **登录表单保留旧输入。** 同一进程内再次进入登录页，字段保留上次内容。
4. **Android 登录密码框在部分输入法里无法用 DEL 清空。** 这只影响自动化脚本，已改为每次新进程再输入。
5. **未验证项。** 未验证账号间任务和结果隔离，因为服务端没有任务（JVM 测试覆盖）。未验证导出，没有视频样本。没有在 iQOO Neo 10 上验证。
6. **CI。** workflow 里没有 `assembleAiInt` 步骤，aiInt 构建证据来自本地命令。
7. 默认库 `./data/pocket48.sqlite3` 在仓库目录下由既有测试创建（git 已忽略），与本次联调无关。

## 证据

`docs/management/ai-int/evidence/G1/`：10 张截图、设备记录、脱敏的服务端日志和手机 logcat、后端测试输出。

## 清理

本地服务已停止，`adb reverse` 已移除，测试账号与数据库在 `/tmp`，不会随仓库提交。

## G2 前置

仍需所有者提供：隔离 HTTPS 测试地址与部署授权、私有 OSS 授权与地域。Android 没有独立的 upload-only 入口，G2 需要 harness。
