# 环境与前置检查

- 日期：2026-12-23（Asia/Shanghai）
- 证据：[evidence/env-check.txt](evidence/env-check.txt)

## 1. Git 与 Worktree

| 项 | 值 |
| --- | --- |
| 主仓库 | `pocket48-lrc-to-mp4-converter`（`main` @ `79c9475`，工作区干净） |
| 既有 Worktree | `../pocket48-ue-final-01`（`chore/ue-final-01-workspace-acceptance` @ `8dd787f`，未触碰） |
| 新 Worktree | `../pocket48-ue-final-02` |
| 新分支 | `test/ue-final-02-real-ai-acceptance`（基于 `origin/main` @ `79c9475`） |
| 基线确认 | `79c9475` 为 PR #179 合并提交，包含 #176/#178/#179 |

未覆盖用户未提交修改；未执行 reset/clean/force push。

## 2. 设备

| 项 | 值 |
| --- | --- |
| 设备 | `DEVICE-API31-01`（HUAWEI NOH-AN00） |
| Android API | 31（HarmonyOS 4.2.0.196） |
| 分辨率/密度 | 1344×2772 @560dpi |
| 已有包 | 正式包 `com.pockt48.lrc_to_cc_video`（保留未动）、debug、aiInt、ue100d 等 |
| 本轮操作 | 仅 `adb install -r` aiInt/debug/test 包与 `pm clear` aiInt 测试包；未卸载正式包、未清正式数据、未删用户作品 |

## 3. 工具与服务

- 主机：`adb`、`ffprobe`、`ffmpeg`、`gh`（已登录 billjyc）、`python3`。
- 生产 API：`https://api.snh48stats.top`（历史旧域名未使用）；服务恢复后 release `2cfe1893...`。
- 后端源码仅只读审计（`pocket48-summarizer` 本地 `eb43df6`，与生产 release `bb274f4d` 授权模块一致），未修改、未部署。

## 4. 安全与授权边界

- 账号：项目所有者提供的最新测试账号（文档/证据脱敏为 `<TEST_ACCOUNT>`）。
- 费用授权：允许创建一个真实 AI 分析任务，单次费用上限 5 元；测试素材为 16 分钟短回放与 2.5 小时长回放（本轮实际使用 16 分钟短视频）。
- 实际执行：仅完成真实登录、能力查询、真实回放下载、音频提取与 OSS 上传；创建任务被服务端一次性授权门禁拒绝，未产生模型费用。
- 未修改后端代码/生产配置/数据库/预算/门禁；未部署或重启生产服务。
