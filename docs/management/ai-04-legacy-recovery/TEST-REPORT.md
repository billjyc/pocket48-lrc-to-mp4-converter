# 实测记录 · 2026-12-24

|检查|实际结果|
|---|---|
|ADB devices、getprop、pm、dumpsys|单设备在线，只有 Debug 业务包，详见 README|
|run-as Debug|成功。用户 0 凭据保护及设备保护目录仅 cache、code_cache，默认私有目录递归文件数 0。no_backup 不存在，注册表、最近下载、AI 各存储、草稿和索引均无文件可检索。外部专属 files 也不存在。未启动应用|
|完整三个 jobId 和三个 sourceId 精确检索|两仓 docs 仅找到 Job 3 旧证据，临时 ai04 E2E 日志无命中。未遍历私人相册，仅核对已知样本行|
|生产 api.snh48stats.top /api/mobile/v1/analysis-jobs/{id}|三条 GET 均 200，jobId 一致，completed，版本 2|
|同路径 /result|三条 GET 均 200，完整 sourceId、时长均符合预期，版本 2，摘要非空，高光依次 21、3、0|
|同路径 /highlight-reviews|三条 GET 均 200，jobId 一致、版本 2。高光数量取自 result|
|认证|未登录读 Job 1 返回 401，指定账号登录后可读，退出 204 后复用会话返回 401。第二次核对指纹后也已退出|
|隔离|Backend 本地 pytest 执行 tests/test_mobile_history.py 全部及 test_mobile_highlight_reviews.py 的 test_account_isolation_and_authentication，17 passed。生产无第二授权账号，未实测跨账号拒绝|
|Job 1 时长复核|用户确认 02:27:51.734，换算为 8871734 ms，与生产结果一致。未独立读取原视频，评级 B。|
|by-live、重装|补查 Job 1 用户指定直播号，GET /api/mobile/v1/analysis-jobs/by-live/{live_id} 返回 HTTP 200、not_found、job_id 为空，直播号原样匹配。补查会话退出 HTTP 204。Job 2、3 无直播号，未查询。未执行卸载、安装、清数据或修改视频|

业务 API 仅 GET，认证仅登录与退出。未发起分析、重试、审核写入、ASR 或 LLM 调用，本次新增分析费用 0 元，未查询账单。未验证生产重装成功。
