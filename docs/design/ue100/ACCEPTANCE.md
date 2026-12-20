# 编码任务与验收矩阵

每行可独立交给一个编码 Agent。先读仓库 AGENTS.md、对应 GitHub Issue、TECH.md 与下列 PNG。设计基线 1e010df，开始前比对最新 main。每次交付附变更清单、测试结果、设备型号和未验证项。优先复用既有能力。共享 EditorScreen、EditorViewModel、ProjectDraftStore 的修改按下列依赖顺序集成。

| 任务 | 前置 | 设计稿 | 具体交付与完成判据 |
|---|---|---|---|
| [#107](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/107) | #83、#97 | [12](screens/12.png) | 实现 v2 读写、项目索引修复、绑定与旧任务路由。先交付 ProjectContext、EditList、ProjectClip、OpenTarget 及测试夹具。通过 M1–M3 |
| [#101](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/101) | #83，采用 #107 契约 | [01](screens/01.png) [02](screens/02.png) [03](screens/03.png) [04](screens/04.png) [05](screens/05.png) | 常驻画布、五面板及旧时间功能映射，接通普通编辑和返回栈。通过 U1、U2 |
| [#102](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/102) | #101 | [14](screens/14.png) [16](screens/16.png) | 共享 Playback、时间映射、全屏 TextureView 交接、恢复锚点。通过 T1–T3 |
| [#103](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/103) | #102、#107 | [05](screens/05.png) [07](screens/07.png) [08](screens/08.png) [16](screens/16.png) [17](screens/17.png) | 嵌入 AI 面板、项目快照、授权、离线和恢复。通过 A1–A3 |
| [#104](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/104) | #102、#103 | [01](screens/01.png) [06](screens/06.png) | 增删、调整、去重、重排、选中和推荐还原。通过 C1、C2 |
| [#105](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/105) | #104 | [09](screens/09.png) [11](screens/11.png) [15](screens/15.png) | 统一预检、快照、无账号批量执行与失败恢复。通过 E1–E3。隐藏合并 |
| [#108](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/108) | #105、#107 | [13](screens/13.png) [18](screens/18.png) [19](screens/19.png) [20](screens/20.png) | 普通、AI、跨路线真机走查。核对旧导航与调用点后移除重复页面。通过 R1–R3 |
| [#106](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/106) | #105，P2 | [10](screens/10.png) | 单独实现合并计划、音视频重编码与边界验证。通过 J1、J2 后开启 |

## 可直接转成测试的场景

| ID | 输入与操作 | 断言 |
|---|---|---|
| M1 | 安装旧版建 A 带自定义背景、60 FPS、偏移、区间、位置，建 B 本地视频，升级后 A→B→A，杀进程重开 | 两份清单、背景、视频、参数独立，最近列表 ID 唯一，位置保持 |
| M2 | 同名不同来源，旧无 ID、权限丢失、损坏 JSON、未知版本；分别在三阶段中断迁移并重试两次 | 无覆盖、无重复，错误可恢复，其他项目可打开，错片拒绝关联 |
| M3 | 旧独立任务带已审核片段，账号甲恢复、退出、乙登录、甲重新登录 | 乙看不到甲的云结果，甲可找回调整，上传和创建次数均为 0 |
| U1 | 在时间输入框输入未完成值，依次切换五面板、全屏、旋转、返回 | 位置、样式、选区、临时输入一致，焦点可恢复，播放器实例计数为 1 |
| U2 | 360×740、390×844、横屏、字体 1.0/1.3/2.0、双主题、软键盘、TalkBack | 五入口和底部操作可达，无截断阻断，焦点顺序和语义符合 README |
| T1 | 原片 30:16，留言 29:47.565，偏移 ±500 ms，定位 30:10 | 原片尾部可播，偏移只生效一次，预览与导出一致 |
| T2 | 连点章节、高光、片段，进入全屏再退出，后台前台往返 | 回到首次锚点，无双音轨，旧加载回调不能污染新项目 |
| T3 | 9:16 置于 16:9，Fit/Crop 互切，拖动、缩放、复位 | 无拉伸，选框与可见区域一致，越界可修复 |
| A1 | 服务关闭、未登录、拒绝授权、快速双击确认 | 前三种上传与计费调用 0 次，模拟确认只创建 1 个任务 |
| A2 | A 分析中打开 B 并编辑，A 完成、断网、重启、恢复联网 | B 不跳转，A 离线结果可读，版本不倒退，无重复提交 |
| A3 | 丢失创建响应、部分失败、授权过期、UNKNOWN | 查原任务，失败原因与可执行操作可见，不自动重试付费操作 |
| C1 | 推荐加两次，手调区间，重新分析，混入手动片段，换序后重启 | 同推荐只加入一次，新结果不覆盖旧调整，顺序、勾选和原区间可恢复 |
| C2 | 30 FPS 输入 33333/33334 µs、负值、终点越界、换短原片 | 前者拒绝、后者通过，其余提示修复且保留已保存草稿 |
| E1 | 无原片、无留言、无音轨三类项目，分别试全片、区间、所选 | 可用模式正确，纯弹幕无声，原片剪辑无弹幕，合成保留布局 |
| E2 | 三段分别输出，第 2 段失败后重试，取消发生在提交后 ID 回写前 | 只重试第 2 段，成功文件各 1 份，取消不遗留活动编码器 |
| E3 | 权限请求期间改参数，发布前后强杀，存储不足，素材失效 | 过期快照需重新确认，核对 URI 后恢复，失败不重复发布 |
| R1 | 普通用户不登录，直播 ID → 纯弹幕 → 回放 → 原声合成 | 相册两份成片可播，探测尺寸、轨道、FPS、首尾帧及同步 |
| R2 | AI 授权 → 进度 → 重试 → 审核 → 调整 → 切片 | 分别记录模拟与获授权的真实链路，保留脱敏截图、操作次数和产物摘要 |
| R3 | 同场从 AI 与普通入口同时下载，替换视频，切换项目，重启并从旧入口进入 | 只有一次下载，迟到结果不覆盖替换，旧任务可读。复测 #92、#94–99 |
| J1 | 依次选 [10,13)、[2,5)、[4,6) 秒，30 FPS，带音频及时间标记 | 单个 8 秒 MP4、240 帧，切点第 90/180 帧，顺序正确、无黑帧、无非预期重复，标记音画误差目标 ≤1 帧 |
| J2 | 非整帧时长、VFR、旋转、静音，合并中断、失败再试 | 总帧数按累计时间计算，解码成功，输出时间戳按展示顺序递增，失败无半成品 |

## 交付检查

- JVM 覆盖时间换算、版本迁移、账号和项目竞态、去重及快照。Compose 测试给出稳定语义标签 workspace.panel.clips、workspace.panel.ai、timeline.seek、clip.<id>.edit、export.confirm、export.retryFailed。使用模拟仓库覆盖失败分支。
- 按仓库规范运行 ./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug。真机按改动范围运行 connectedDebugAndroidTest 定向类，迁移场景保留旧版本数据。使用 ffprobe 核对轨道和时间戳，完整解码并检查切点前后帧、音频标记及相册播放。
- UI 评审对照同尺寸 PNG，优先保证信息层级、触达和语义。示例帧、假数据与 Android 系统栏允许差异。涉及真实付费操作须有该次授权，模拟结果不能计入真实验收。#108 交付保留已验证的旧深链适配器和一份覆盖表，#106 单独出具结果。
