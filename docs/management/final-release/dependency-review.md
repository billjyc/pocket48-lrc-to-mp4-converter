# Gate 10：依赖清单与已知安全风险

- 审计日期：2026-12-22
- 方法：Android 通过 `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` 获取解析树（[evidence/deps/android-deps-release.txt](evidence/deps/android-deps-release.txt)）；Backend 以 `requirements.lock`（42 包）为准；使用 OSV API（`api.osv.dev/v1/query`，Maven/PyPI 生态）逐包/版本查询。原始结果：[evidence/deps/osv-maven.json](evidence/deps/osv-maven.json)、[evidence/deps/osv-pypi.json](evidence/deps/osv-pypi.json)、摘要 [evidence/deps/osv-summary.txt](evidence/deps/osv-summary.txt)。
- 限制：OSV 为公开漏洞库在线查询，不包含私有/未公开漏洞；`ffmpeg-kit-lts-min-16kb` 为社区 Maven 坐标，不在 OSV Maven 注册表覆盖范围；Android 解析树中同一模块的多个请求版本以最终解析版本为准（如 Guava 31.0.1-jre 被仲裁升级为 33.3.1-android）；未安装 `pip-audit`/Gradle SCA 插件，使用等价 OSV 查询替代。

## 1. Android 关键依赖清单（releaseRuntimeClasspath）

| 依赖 | 声明/解析版本 | 用途 | OSV 结果 |
| --- | --- | --- | --- |
| Kotlin stdlib | 2.3.20 | 运行时 | 无命中 |
| Compose BOM / Material3 / UI | BOM 2026.02.01（material3 1.4.0、ui 1.10.4） | UI | 无命中 |
| Activity Compose / Core KTX / Lifecycle | 1.8.0→1.8.2 / 1.10.1→1.16.0 / 2.6.1→2.10.0、2.10.0 | Android 基础 | 无命中 |
| DataStore Preferences | 1.1.7 | 本地偏好/草稿 | 无命中 |
| OkHttp | 4.12.0 | HTTP | 无命中 |
| Hilt | 2.59.2 | DI | 无命中 |
| Media3 transformer/effect/common/exoplayer | 1.11.1 | 视频导出/预览 | 无命中（其传递依赖 Guava 命中，见下） |
| FFmpegKit LTS min 16KB | 6.1.4（`io.github.jamaismagic.ffmpeg`） | 音频提取/TS→MP4 remux | OSV 未覆盖；社区 fork，许可证 LGPL-3.0 min 无 GPL 编码器；需关注来源与版本更新 |
| Guava（传递：media3-common → guava） | **33.3.1-android**（31.0.1-jre 被仲裁升级） | Media3 内部工具 | **GHSA-xxph-c9ww-hj94 / CVE-2026-102554**：CompactHashMap/CompactHashSet/MapMakerInternalMap Java 原生反序列化触发内存放大 DoS；修复 **33.7.2-android** |
| 测试依赖：JUnit 4.13.2、AndroidX Test 1.3.0、Espresso 3.7.0、coroutines-test 1.10.2、org.json 20231013 | 仅 test/androidTest | 测试 | 不进入 Release APK |

查询统计：解析树共 252 个 module:version 组合（含请求版本与被升级项）；命中仅 Guava 相关（最终解析版本 33.3.1-android 1 项 GHSA）。

## 2. Backend 依赖清单（requirements.lock，42 包）

直接依赖（pyproject）：`fastapi==0.141.1`、`httpx==0.28.1`、`ijson==3.4.0.post0`、`jinja2==3.1.6`、`oss2==2.19.1`、`Pillow==12.3.0`、`pydantic-settings==2.15.0`、`uvicorn==0.52.4`、`yt-dlp==2026.8.19`；测试 `pytest==9.1.1`、`pytest-asyncio==1.4.0`。

OSV 查询 42 包，**3 个包命中**：

| 包 | 锁定版本 | 公告 | 影响 | 修复版本 | 实际使用与风险评估 | 建议 |
| --- | --- | --- | --- | --- | --- | --- |
| **Pillow** | 12.3.0 | **44 项 GHSA**（含 PYSEC 重复记录），如 GHSA-22hg-r758-rrw9（MIC TIFF 无限循环）、GHSA-24rc-8hj2-v98c（BMP RLE 内存放大）、GHSA-332p-7hrc-92wf（TIFF 堆溢出）、GHSA-254f-3936-288h（PDF 递归）等 | 图像解析内存放大/越界/DoS/部分内存破坏 | **13.0.0**（全部记录 fixed=13.0.0） | 用于媒体叠加/字体/emoji 渲染与年报头像处理：`annual_report.py` `Image.open`、`routes.py` 头像缩略图（来源为口袋48成员头像/年报头像数据）；输入并非完全可信的本地常量，解析恶意图片存在拒绝服务/内存风险 | 升级到 13.0.0，跑全量 pytest + 图像/年报/媒体渲染回归；发布前完成 |
| **urllib3** | 2.7.0 | **3 项 GHSA**：GHSA-8988-9cw3-xx77 / CVE-2026-97687（HTTPS 代理 TLS 配置被忽略/覆盖）、GHSA-gh4c-6fx4-qh6g / CVE-2026-97688（chunked deflate 流无限循环）、GHSA-vxq7-64xx-v4gw / CVE-2026-97689（chunk-size 行无界缓冲） | 代理 TLS 绕过（需代理配置）、远端响应导致无限循环/内存放大 | **2.8.0** | 由 `requests`（oss2）、`yt-dlp` 等传递使用；后端会请求外部/CDN HTTP 响应与 OSS，chunked/streaming 路径可被恶意/异常服务端触发 DoS | 升级到 2.8.0（确认 oss2/yt-dlp 兼容），加入 CI 依赖锁定与回归 |
| **certifi** | 2026.7.22 | **GHSA-6q48-6c7w-9gw2 / CVE-2026-144304**（PYSEC-2026-4320）：捆绑 emSign ECC Root CA G3，其 8 个中间 CA 私钥泄露并被吊销，攻击者可签发被信任证书 | 极低概率中间人（需攻击者持有泄露 CA 密钥且用户连接该链）；高 CVSS（AV:N/AC:H）但触发条件苛刻 | **2026.10.18** | `httpx`/`requests`  HTTPS 客户端证书信任库 | 升级到 ≥2026.10.18；同步更新生产 venv `requirements.lock` |

未命中示例（0 项）：`fastapi 0.141.1`、`httpx 0.28.1`、`starlette 1.6.0`、`jinja2 3.1.6`、`cryptography 50.0.0`、`pydantic 2.13.4`、`pytest 9.1.1` 等。

## 3. 风险定级与处理建议

| 编号 | 项 | 级别 | 是否阻塞 | 建议 |
| --- | --- | --- | --- | --- |
| FINAL-P2-001 | Backend Pillow/urllib3/certifi 已知公告（均有修复版本） | P2 | 非 P0/P1 阻塞（发布已因签名/生产门禁 NO-GO），建议正式发布前升级 | 更新 `requirements.lock`：Pillow≥13.0.0、urllib3≥2.8.0、certifi≥2026.10.18；隔离 venv 全量 pytest + 图像/年报/媒体回归；CI 增加 `pip-audit`/OSV 扫描 |
| FINAL-P2-002 | Android 传递依赖 Guava 33.3.1-android GHSA-xxph-c9ww-hj94 | P2 | 非阻塞 | 评估在 root 约束 `com.google.guava:guava:33.7.2-android` 或升级 Media3；应用未对不可信数据使用 Guava Java 反序列化，实际风险低；需回归启动/媒体导出 |
| FINAL-P2-003 | Android 无根 LICENSE、无 SCA/许可证自动化门禁；Backend 也仅锁文件无漏洞扫描 CI | P2 | 非阻塞 | 增加根 LICENSE（或第三方 notices）、Gradle dependency verification/OSV 扫描、Backend `pip-audit`；文档化 FFmpegKit LGPL 合规 |

## 4. 结论

依赖未发现已被利用的 P0/P1 缺陷；首次发现 4 个依赖安全风险项（3 个后端包、1 个 Android 传递包），均有明确修复版本，登记为 FINAL-P2-001/002/003。**Gate 10 维持 FAIL**（主因仍为 #116 签名、#160 监控、生产不可核验与 #159；依赖问题为 P2 整改项）。建议在正式 RC 重签前完成依赖升级并重跑全量测试与制品扫描。
