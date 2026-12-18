# G4 执行进度（交接记录）

记录时间：2026-12-18 17:51 CST。所有者要求在此暂停，后续由所有者接手。本文件只记录事实与待办，不含凭据。

## 1. 已完成

- G4-A 无付费准备完成，见 `G4-report.md`、`G4-sample-annotation.md`、`evidence/G4/`。
- 所有者决定：沿用当前 OSS 凭据（主账号 AccessKey，接受风险）；豁免事前人工标注；费用上限 5 元；**G4-B 已放行**。
- G3 账单已核对：合计 0.04 元，无遗留计费风险。

## 2. G4-B 当前状态

| 项 | 值 |
|---|---|
| 设备 | HUAWEI NOH-AN00，Android 12，aiInt（允许主机 127.0.0.1） |
| 账号 | g3user（密码在 `/tmp/p48-g3/pw-g3user`，权限 600） |
| 样本 | `/sdcard/DCIM/Camera/12min.mp4`，sha256 `e4d8939f…6381812`，732.405 s |
| 后端 | `/tmp/p48-g3` 隔离实例，端口 18765，本机 HTTPS；后端代码 `d22c89b` |
| 已启动进程 | API（`serve.py`）、worker（`pocket48_summarizer.worker_cli`）、费用守护（`g4guard.py`），**仍在运行** |
| 守护阈值 | 新增 LLM 调用 > 20 次、或预留 token > 200,000、或 ASR 提交 > 1 次、或新任务 > 1 个时，向 worker 发 SIGINT |
| 任务 | **唯一一个** G4 任务 `job_c5a949e5…`（完整 ID 见数据库），17:49:41 创建 |
| 17:50:33 时进度 | ASR 已完成（提交 1 次）；归一化完成；总结进行中：3 个节点完成、1 个调用中；高光未开始；预留 token 30,975 |

### 执行中发生的情况

1. 第一次点击「开始分析」时 `adb reverse` 已失效（手机重新连接后丢失），App 在「申请上传授权」一步报「网络请求失败」，服务端没有收到任何上传或任务请求，未产生费用。
2. 恢复 `adb reverse` 后点击 App 的「重试恢复」，沿用同一个本地任务与同一幂等键，没有新建任务。之后上传、核验、创建任务、ASR 依次成功。

### 未做

- 后台 worker 会继续把这一个任务跑完（总结 → 高光）。没有停止它，因为中途停止会让在途模型调用变成「结果未知」。如需立即停止，见第 4 节。
- 尚未查看结果、未做内容质量审核、未做原片定位、#53/#54 真机复验、G4-C 缓存与安全复验，也没有写入 `G4-report.md` 的 G4-B 部分。

## 3. 接手步骤

1. 查看任务是否结束（只读）：

```sh
sqlite3 /tmp/p48-g3/data/mobile-g3.sqlite3 \
  "select id,state,failed_stage,result_version from mobile_jobs order by created_ms desc limit 1"
tail -3 /tmp/p48-g3/g4-guard.log
```

2. 结束后检查不再有在途调用（应返回 0）：

```sh
bash ~/PycharmProjects/pocket48-summarizer/scripts/mobile-preflight.sh /tmp/p48-g3/data/mobile-g3.sqlite3
```

3. 在 App 中打开结果（首页「分析任务 → 查看」），按 `G4` 任务书第 6–8 节完成：结果展示、章节与高光定位、9:16 预览（#54）、返回与重启、真正停掉后端后的离线查看（#53，确认 18765 端口无监听）、g3other 账号隔离、原片重新关联。
4. 缓存重排（G4-C）需要把 `MOBILE_HIGHLIGHT_REANALYSIS_ENABLED` 改为 true 并重启 API 与 worker；提交时必须保持 `allow_paid_scan=false`，若 App 弹出付费确认，选择不付费。
5. 用量记录：

```sh
sqlite3 /tmp/p48-g3/data/mobile-g3.sqlite3 \
  "select state,calls,usage_json from mobile_summary_nodes where job_id like 'job_c5a949e5%';
   select state,attempt,reserved,usage_json from mobile_highlight_calls where job_id like 'job_c5a949e5%';"
```

6. 日志检查：`/tmp/p48-g3/g4-api.log`、`g4-worker.log` 中不应出现 `Signature=`、`OSSAccessKeyId=`、`Bearer `、密钥原文。

## 4. 停止与清理

- 正常停止 worker：`pkill -INT -f pocket48_summarizer.worker_cli`（任务未结束时会留下 unknown 状态，不要手工改库或用核销工具解除）。
- 停止 API：`pkill -f /tmp/p48-g3/serve.py`；停止守护：`pkill -f g4guard.py`。用 `lsof -nP -iTCP:18765 -sTCP:LISTEN` 确认已停。
- 结束后把 `/tmp/p48-g3/.env` 中 `ALIYUN_ACCESS_KEY_ID`、`ALIYUN_ACCESS_KEY_SECRET`、`DASHSCOPE_API_KEY`、`LLM_API_KEY` 清空，分析与高光开关改回 false。
- 测试音频对象由 worker 生命周期清理，不使用手工删除工具。
- G4 前的数据库备份：`/tmp/p48-g3/data/mobile-g3.before-g4.sqlite3`。

## 5. 其他发现（待并入报告）

- 设置页显示「服务能力：上传、分析、高光与重新推荐可用」，但服务端 features 只有 `inline_danmaku`、`highlights`，重新推荐实际未开启。文案可能不准确，P3，待复核。
- 手机重新连接 USB 后 `adb reverse` 会丢失，联调前需重新执行 `adb reverse tcp:18765 tcp:18765`。
- worker 启动时会访问 `h5.48.cn` 同步成员目录（Web 旧逻辑，返回 502），与移动分析无关。

## 6. 本地文件（不提交）

- `/tmp/ev/G4/`：本轮截图（素材页、授权页、本地处理失败页）。
- `/tmp/g4-sample/`：样本副本与标注辅助材料。
