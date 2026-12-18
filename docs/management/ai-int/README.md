# AI-INT 联调包与证据工具（G0 准备）

关联 Issue #46、#42、#44。本目录只描述工程准备，不代表任何联调门禁已通过。

## 内部联调构建 `aiInt`

| 项 | Debug | Release | aiInt |
|---|---|---|---|
| applicationId | `...lrc_to_cc_video.debug` | `...lrc_to_cc_video` | `...lrc_to_cc_video.aiint` |
| 应用名 | 幕刻 | 幕刻 | 幕刻 AI联调 |
| `AI_USE_FAKE` | true | false | false |
| `AI_PRODUCTION_ENABLED` | `-PaiProductionEnabled`，默认 false | 同左，默认 false | `-PaiIntProductionEnabled=true` 且同时给出 `-PaiIntServerHost`；默认 false |
| `AI_ALLOWED_HOST` | 空 | 空 | `-PaiIntServerHost` |

- aiInt 不含 Debug 源集中的 bootstrap/导出调试接收器，可与 Debug、Release 并存安装，数据目录与 Keystore 各自独立。
- 默认构建（不带属性）真实调用关闭，登录返回「AI 服务未启用」。
- 传入主机后，`GatedAiMobileApi` 只放行该主机名（忽略大小写，精确匹配），其他地址在到达 HTTP 层前被拒绝。服务地址仍由用户在登录页输入，必须是 HTTPS。
- 不修改 Debug 与 Release 的默认策略；正式功能保持默认关闭。

```sh
# 默认：真实调用关闭，仅用于检查安装隔离
./gradlew :app:assembleAiInt
# 获批的联调：只允许访问测试服务主机
./gradlew :app:assembleAiInt -PaiIntProductionEnabled=true -PaiIntServerHost=<测试服务主机名>
adb install -r app/build/outputs/apk/aiInt/app-aiInt.apk
```

属性只写在命令行或本机 `~/.gradle/gradle.properties`，不要提交。凭据、Token 不进入构建参数。

## 证据工具

```sh
# 记录设备/系统/构建 SHA/APK 哈希，并抓取脱敏 logcat（Ctrl-C 结束）
tools/ai-int/collect-device-evidence.sh G1 evidence/G1 app/build/outputs/apk/aiInt/app-aiInt.apk
# 对任意日志脱敏
python3 tools/ai-int/redact_log.py < raw.log > redacted.log
# 脱敏规则测试
(cd tools/ai-int && python3 -m unittest -q test_redact_log)
```

脱敏覆盖 Authorization/Bearer、Cookie、password/token/api_key 字段、OSS 签名参数与 `aliyuncs.com` 签名地址路径、`LTAI`/`sk-` 类密钥和 JWT。附件进入 Issue 前仍须人工复核。

## 设备记录模板（G1–G4 每次复制一份）

```text
门禁: G1 | G2 | G3 | G4
日期/操作人:
设备: (优先 iQOO Neo 10)  OS/构建号:
Android 构建 SHA / APK sha256 / 构建属性（不含凭据）:
后端 SHA / 部署版本 / API 与 Worker 同版本(是/否) / 迁移 038-041:
测试服务主机（脱敏）/ 账号（匿名编号）/ OSS 桶与地域（脱敏）:
输入样本: 来源授权 / 时长 / sha256 / 格式(M4A AAC 采样率 声道)
步骤与结果（逐条 PASS/FAIL/NOT TESTED）:
提交次数: create=  ASR POST=  LLM=  上传 PUT=
任务匿名 ID / 各状态时间 / 结果版本:
服务器: CPU / RSS / 状态 p95（空载基线与运行中）:
费用: 实际账单记录 / usage 是否缺失（缺失不算免费）:
证据文件: device.txt, logcat.redacted.txt, 截图（脱敏）
红线检查: 无凭据/签名地址入日志(是/否) / 无重复付费 / 无未授权调用
结论: PASS | PASS WITH NOTES | FAIL | NOT TESTED
```

## 门禁与现有保护

- #42：创建结果未知后，同键恢复遇到任何明确错误（含 422）都沿用「结果未知」，`forceNew` 不能绕过。
- #44：保护记录损坏、不可读时 fail-closed（不放行新的付费请求）；保存使用临时文件加原子替换；清除必须匹配操作 ID；仅在核验到高于基线的新结果版本且任务终态后才清除。
- 若保护记录损坏，该任务的重新推荐保持暂停，记录文件保留不删除，需在服务端核验后人工处理。
