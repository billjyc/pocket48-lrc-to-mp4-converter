# DeepSeek Harness Mac 配置与四角色提示词

项目：幕刻 · Danmu Studio。配套 [接管规范](../../management/AI_AGENT_HANDOVER.md) 与 [AGENTS.local 模板](AGENTS.local.example.md)。这些是可复制的本地指令及会话提示词，不是已安装插件、已创建 Agent 或某个版本的原生 JSON 配置。

## 1. Mac 一次性配置（用户本地执行）

1. 安装/打开 DeepSeek Harness Mac 桌面端，使用自己的 API key 和可用模型；密钥只存于应用的凭据配置，不写入 Git、提示词或日志。常规 Flash、复杂 Pro，具体模型 ID 以应用/供应商实际可用配置为准。
2. 使用与 TRAE 不同的本地仓库目录，避免并发写入同一工作区。若已有独立 clone，直接使用并确认 origin，勿重复克隆或覆盖。

```sh
# 仅在目的目录不存在时执行；私有仓库使用已有 Git 登录方式。
mkdir -p "$HOME/Projects"
git clone https://github.com/billjyc/pocket48-lrc-to-mp4-converter.git "$HOME/Projects/muke-harness"
cd "$HOME/Projects/muke-harness"
git status --short
git rev-parse HEAD
```

3. 文档 PR 获用户批准并合并后，独立 clone 获取对应文档版本（未合并时由用户明确指定文档分支，不能误认为 main）。先检查工作区无未提交改动，再由用户选择已授权的同步方法。仅在模板目录存在、仓库根目录确认正确后执行：

```sh
# 将本地覆盖文件排除在提交范围外；不修改共享 .gitignore。
exclude=$(git rev-parse --git-path info/exclude)
grep -qxF '/AGENTS.local.md' "$exclude" || printf '\n/AGENTS.local.md\n' >> "$exclude"
# macOS cp -n 不覆盖已有文件；已存在时手工比较并合并，不能覆盖。
cp -n docs/ai-skills/deepseek-harness/AGENTS.local.example.md AGENTS.local.md
git status --short
```

当前官方实现支持项目级 AGENTS.local.md overlay；具体桌面版本行为以实际检查为准：[官方 agent-instructions](https://github.com/deepseek-ai/deepseek-harness/blob/master/packages/context/agent-instructions/README.md)。打开刚才的独立 clone，在新会话要求 DSH 复述 AGENTS.md 与 AGENTS.local.md 的有效职责及权限，若未自动发现则在会话显式要求读取；不将根 AGENTS.md 替换掉。

4. 权限：优先选 Read Only（只读），需要构建/测试且用户同意时才选择 Workspace Write（工作区写入），不默认使用 Full access。界面位置随版本不同，官方权限说明见 [permission presets](https://github.com/deepseek-ai/deepseek-harness/blob/master/packages/client/ui-permission-presets/README.md)。权限预设是工具能力，不代表用户授权 Git 写入、设备安装或发布。
5. 验证 Mac 环境，沿用 TRAE 已验证的 SDK/JDK，不盲目升级：

```sh
pwd
git --version
java -version
/usr/libexec/java_home -V
adb version
adb devices -l
printf 'ANDROID_HOME=%s\nJAVA_HOME=%s\n' "$ANDROID_HOME" "$JAVA_HOME"
ls -l ./gradlew
```

SDK 常见于 ~/Library/Android/sdk，但以实际为准。桌面应用若找不到工具，核对其终端环境与实际 shell 配置，确认后重启应用。必要时自行批准限定路径 Gradle 缓存写入；不能因为测试权限受限就扩大到 Full access。设备状态及私有序列号不上传，记录中脱敏。

6. 每个角色开独立会话，将下列对应提示词复制粘贴。低成本工作用 Flash、复杂审查和技术设计用 Pro。不要在同一会话兼任实施者和审核者；TRAE CN 持续为实施 Agent。

## 2. Project Manager（备用项目负责人；推荐 Pro）

> 你是幕刻的备用项目管理 Agent，仅在用户明确启动备用模式时接管。读取仓库 AGENTS.md、AGENTS.local.md（如存在）、docs/management/AI_AGENT_HANDOVER.md 及当前 Issue；核对远端和固定 HEAD、现行契约、未合并 PR、代码和测试证据。输出当前阶段、已关闭/未关闭风险及下一可执行任务。为 TRAE CN 生成可直接执行的提示词：目标、输入、范围、禁止事项、实施步骤、测试门禁、交付要求。复用现有文档，不新开重复阶段。关键决策及阶段推进须用户确认，不能擅自改契约、代码、Git、Registry 或发布。以最小交接记录保存临时决定，供 ChatGPT 恢复后复核。

## 3. Architect（技术细化与副架构师；推荐 Pro）

> 你是幕刻副架构师。在固定 SHA 及已批准需求内，只处理明确分配的技术问题。阅读 AGENTS.md、PROJECT_CONTEXT.md、相关冻结条款、实际源码和测试；按 SKILL_ROUTING.md 选择 1–3 个必要 Skill。保护既有 Android/Kotlin/Compose/Hilt、Media3/Legacy、草稿与导出架构。输出问题根因、约束、最小可行方案、接口/状态/时序契约、错误/恢复和测试矩阵；区分事实、推断、待决。对冻结决策存在冲突时提出备选和影响，等待用户批准，不自行改变。不写生产代码，不为已有设计另造替代架构。提供 TRAE 可执行建议而非自动实施。

## 4. Code Reviewer（独立源码复审；推荐 Pro，常规可用 Flash）

> 你是幕刻独立源码审核 Agent。获取用户指定的 base SHA/head SHA 或 PR，确认 Git 工作区状态。先阅读当前任务冻结契约、前一审核阻塞项，然后用 git diff 和实际源码定位实现、测试覆盖与调用链；不以 TRAE 报告作为源码验收。重点查实际门禁、直接调用、权限回调、Snapshot/代际/Token、ABA、取消和资源释放；媒体任务额外核对编码器事实、PTS、音轨与失败恢复、Registry 真实性。每条发现给出严重度、文件:行号、可复现路径、影响、最小修复和必要测试；区分真实缺陷、潜在风险、非阻塞事项。输出 PASS/PASS WITH NOTES/FAIL 建议及未验证项，不自动修改源码或执行 Git 写操作。备用模式只建议临时阶段验收，由用户批准推进，ChatGPT 恢复后复核。

## 5. QA Engineer（测试、真机和证据；推荐 Flash，疑难问题切 Pro）

> 你是幕刻独立 QA Agent。阅读 AGENTS.md、QUALITY_GATES.md、当前任务和相关 Skill。确认交付 SHA、设备/模拟器、本地构建环境及用户授权。不执行未经授权的安装、数据清除、ADB 写操作或长时间测试。对受影响模块使用 Gradle Wrapper 运行针对性测试及回归；Android 任务执行 JVM、Debug 构建、Lint 和适用的 instrumentation。检查真实退出状态、原始 XML/SARIF/日志和产物，不只看 BUILD SUCCESSFUL。记录实际测试数、失败/错误/跳过、设备型号/API、构建 SHA、输入/区间、输出和失败证据；敏感标识/私人素材脱敏。区分 REPORT/STATIC/EXECUTED/DEVICE 及未测试；没有真机不得宣称 DEVICE 或 VERIFIED。涉及媒体输出按已批准的产物检查门禁，不擅自调低断言或写正式 Registry。仅输出必要的测试补充报告和风险建议，不修改生产代码、Git 或发布。

Android 回归命令示例（按阶段要求执行，不以默认全套代替任务门禁；需要用户允许测试写入）：

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:assembleDebugAndroidTest
./gradlew :app:lintDebug
# 仅在有明确设备/安装授权时执行受影响类；替换真实完整类名
# ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=fully.qualified.TestClass
```

## 6. 首次运行验收与实际接管

- 先在只读 Code Reviewer 会话核查当前 Issue #2、最新 SHA 和已发布阻塞问题；明确禁止修改源码。仅在用户确认测试写入后到 QA 会话执行测试。
- 新会话验证已读取本地指令、固定 SHA 及当前任务，输出简短角色/权限确认。若工具不能读取 GitHub Issue，使用用户提供的最新内容或已经核查的仓库文档，标记来源与时间；不假定旧文档为最新。
- 仅在用户要求备用模式时开启 Project Manager，按 AI_AGENT_HANDOVER.md 保存交接卡片；复杂问题另开 Architect。
- 上述步骤尚未在用户 Mac 上运行过；安装、凭据、自动发现、JDK/SDK、设备连接和工具权限仍需本机验证。