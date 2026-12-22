# 开发基线记录（D3-04）

- 采集日期：2026-12-22（Asia/Shanghai）
- 仓库：`billjyc/pocket48-lrc-to-mp4-converter`
- 本地主工作区：`/Users/xli62/AndroidStudioProjects/Lrctoccvideo`；本轮独立 worktree：`/Users/xli62/AndroidStudioProjects/Lrctoccvideo-d3-04`
- 开发分支：`fix/d3-04-final-acceptance`

## Git 基线

| 项 | 值 |
| --- | --- |
| `git fetch origin --prune` | 失败：环境无法连接 GitHub（代理返回 `SSL_ERROR_SYSCALL`；直连超时；`gh` 未安装） |
| 本地 `main` / `origin/main` | `0d66ab716a0855dd44631d42a73addb08feeb5c9`（与任务给定已知基线 `0d66ab7` 一致） |
| 已包含 PR | #144 (`1e17a23`)、#154 (`71b782b`)、#155 (`2e120b9`/`204b812` 链)、#156 (`066641c`)、#157 (`0d66ab7`) |
| 已有 worktree | `main`、`feature/d3-03-cross-page-integration`、`fix/d3-02-export-stability-closeout`（均保留，未修改其他工作区） |
| 新 worktree | `git worktree add -b fix/d3-04-final-acceptance /Users/xli62/AndroidStudioProjects/Lrctoccvideo-d3-04 main` |

> 网络限制说明：本轮无法 fetch/push 或创建 PR/等待 GitHub Actions；所有工作在本地独立分支完成并保留提交，推送与 PR 将在网络恢复后执行（详见 `remaining-issues.md`）。

## 基线测试与构建

| 项 | 基线结果 | 说明 |
| --- | --- | --- |
| JVM 单元测试（干净 `0d66ab7` worktree，本轮实际执行） | **1100 用例 / 145 测试类，0 failures，0 errors，0 skipped**（命令：`./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain`，日志见 `evidence/test-logs` 对应基线统计） | 实际在 `main` 0d66ab7 与新建 worktree 上执行 |
| Debug APK 构建 | 通过（0d66ab7 既有记录；本轮分支最终构建通过，见 `test-results.md`） | 干净 main 上本轮构建任务与工作树并发执行时被中止，未取得独立日志；以既有 0d66ab7 交付记录对照 |
| AndroidTest APK 构建 | 通过（同上） | 本轮分支最终构建通过 |
| Lint Debug / Release | 0 errors；157 / 155 warnings，1 hint（0d66ab7 既有记录，见 `docs/management/d3-03/test-results.md`）；本轮分支最终实测 **0 errors，147 / 145 warnings，1 hint** | 修改文件无新增有效 Lint 告警，未屏蔽检查 |
| 设备 | HUAWEI `NOH-AN00`，Android 12 / API 31，`NOH-AN00 4.2.0.196(C00E182R6P6)`，`adb devices` 可见 | 设备解锁亮屏；测试前 `stay_on_while_plugged_in=7`、`screen_off_timeout=2147483647`、`font_scale=1.0`，测试后保持不变 |
| 屏幕 | 物理 1344×2772 @560dpi（默认宽度约 384dp） | 用于 E2 默认宽度说明 |

## 环境与安全限制

- 未调用真实付费 ASR/LLM；未访问生产数据库/OSS；未上传用户真实素材；未修改正式服务器、签名、applicationId、发布配置。
- 未删除用户已有项目/作品/素材；设备测试仅创建并清理测试夹具。
- 网络受限：GitHub 不可达；本地可控 HTTP 测试服务用于回放网络验收；Python 后端离线依赖缓存不足，后端测试本轮未运行（未修改后端）。
- 构建资源：多 worktree 并发 Gradle 构建会显著变慢；最终验证采用串行方式执行。
