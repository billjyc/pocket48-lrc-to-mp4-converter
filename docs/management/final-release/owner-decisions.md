# 需项目所有者确认/决策的事项

- 状态：**全部待确认**（本审计未代为决策、未修改生产配置、未创建正式密钥、未关闭 Issue、未合并 PR）。
- 记录方式：所有者确认后可在本文件对应项补充决定、日期与依据（不写入任何密钥/口令）。

| 编号 | 事项 | 背景/影响 | 选项/建议 | 关联门禁/Issue |
| --- | --- | --- | --- | --- |
| D-01 | **首次正式发布授权与正式签名资料** | 无正式签名无法生成正式 RC，无法验证安装/升级/Release 媒体（P0）；`environments/secrets` 为空 | 授权首次发布；提供受保护正式 keystore/Secrets（`keystore.properties` 或 GitHub `release-signing` 4 Secrets）；确认首次发布以新证书指纹登记；提供指纹预期与密钥备份方案 | #116 / Gate 11、01 |
| D-02 | **正式版本号与发布渠道/日期** | `versionCode=1`/`versionName=1.0` 仅为默认，未冻结；渠道决定回退与灰度 | 确认 `versionCode/versionName`（或调整）、发布渠道（商店/官网/内测）、灰度策略与发布日期；冻结发布提交 SHA | Gate 01、11 |
| D-03 | **是否保持首版付费 AI 关闭（书面确认）** | Release 默认 `AI_PRODUCTION_ENABLED=false`、AI 入口停用；真实付费 Phase B BLOCKED；文档仅有历史归档“付费关闭/授权 consumed”，缺少独立产品决策记录 | 建议首版明确不开放付费 AI，用户界面保持停用提示；若开放，按 RELEASE-05 `billing-verification.md` 另行授权真实付费验收（≤5 CNY、单任务、真实 OSS/账单对账）后再启用 | #116 范围 / Gate 07 |
| D-04 | **合并 RELEASE-03 PR #162 / Backend PR #8** | 域名统一、监控告警、备份恢复安全增强在 OPEN PR（CI success，mergeable clean）；未合并前 main 仍缺能力，#159/#160 无法真正关闭 | 审阅并合并 #8（Backend 代码/脚本/测试）与 #162（Android 文档/证据）；合并后在流程审批下部署生产并验证 | #159、#160 / Gate 08、09 |
| D-05 | **确认生产域名与部署拓扑** | `api.snh48stats.top` 实测 200（release `c3fc00c`），`p48.ruokezhang.com` 实测 200（release `77c3e01…`，不在审计仓库历史）；两域名关系不明 | 明确唯一生产域名（建议 `api.snh48stats.top`）、旧域名用途/重定向/下线计划；同步部署文档/Caddy/TRUSTED_HOSTS/deploy 工作流/监控检查；确认对应部署/服务器/版本 | #159 / Gate 08 |
| D-06 | **指定运维/告警/回滚负责人** | 告警接收人、通知渠道、值班升级、维护窗口、回滚决策人/实施人均未指定；阻断 Gate 09 | 指定姓名/角色/联系方式（写入运维配置，不入库敏感信息）；选择通知渠道（飞书/邮件/短信升级）；定义 P0/P1/P2 响应时限 | #160 / Gate 09 |
| D-07 | **授权生产只读核验与维护窗口演练** | 无 SSH/只读凭据，生产 env/OSS RAM/Worker/DB/备份/日志无法核验；生产备份恢复与蓝绿回滚未演练 | 授权只读账号或指定操作人按 RELEASE-03 runbook 核对；安排预发/维护窗口完成一次备份恢复与蓝绿回滚演练并记录 RPO/RTO/耗时；不擅自操作生产 | Gate 08、09 |
| D-08 | **设备矩阵最低验收范围与剩余风险接受** | 仅 NOH-AN00/OPPO PGFM10 有当前代码 Debug 证据；iQOO/vivo、API 28、API 36 模拟器、16KB 设备、剪映/TalkBack/输入法人工缺失；正式签名 RC 设备未验 | 提供可用真机/模拟器（iQOO/vivo/API28/API36/16KB）完成正式 RC 核心矩阵；或对明确列出的非核心 NOT TESTED 项提供书面风险接受（不得跳过正式签名 RC 真机核心验证） | #5、#108、#152 / Gate 05、06 |
| D-09 | **依赖安全公告处理** | OSV 发现 Backend Pillow 12.3.0（44 GHSA，修复 13.0.0）、urllib3 2.7.0（3 GHSA，修复 2.8.0）、certifi 2026.7.22（修复 2026.10.18）；Android 传递 Guava 33.3.1-android（修复 33.7.2-android） | 建议在正式 RC 前升级锁定依赖并跑全量回归/制品扫描；Android 评估 Guava 约束或随 Media3 升级；记录取舍 | FINAL-P2-001/002 |
| D-10 | **合规与 SCA 门禁** | Android 无根 LICENSE、无自动化 SCA/许可证门禁 | 补充 LICENSE/第三方 notices 与 CI 依赖漏洞/许可证扫描（可随 D-09 一并安排） | FINAL-P2-003 |
| D-11 | **AAB/16KB 验证环境** | `bundletool validate`/AAB 设备安装、16KB 页面设备运行未验证；本地缺 apkanalyzer | 提供/安装 bundletool-all 与 16KB 设备/模拟器，在正式签名 RC 上完成验证 | FINAL-P2-005 / Gate 11 |
| D-12 | **Issue 关闭与后续范围** | #152/#37 建议审核后关闭；#100/#108 保留待正式 RC/人工；#160 需整改；#159/#116 待授权；#153 可选；#5 保留 | 审阅 [issue-closeout.md](issue-closeout.md) 矩阵，决定关闭 #152/#37 与是否将 #153 移入后续版本；不自动关闭 | Gate 13 |
| D-13 | **已知产品/技术限制接受** | 前台导出限制、HarmonyOS 冻结、Release 无 LRC 直链入口、首版无历史保留策略、H09 边界、无客户端崩溃上报、历史证据域名标识 | 逐项审阅 [known-limitations.md](known-limitations.md) 并书面确认接受/安排后续版本 | 发布说明 / Gate 10 |
| D-14 | **本地工作区同步（可选）** | 主工作区 Android/Backend 本地 `main` 落后 `origin/main`，Android 主工作区在已合并分支 | 所有者自行同步/切换；审计未改用户工作区 | FINAL-NOTE-002 |
