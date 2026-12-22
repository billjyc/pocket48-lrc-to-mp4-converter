# RELEASE-06 专项 I：GitHub Release 工作流审计

- 日期：2026-12-22
- 对象：`.github/workflows/android-release.yml`
- 结论：工作流安全设计符合要求（仅人工 `workflow_dispatch`、受保护 Environment、Secret 注入、临时 keystore、版本校验、APK/AAB 验证、哈希与脱敏证据、不自动发布/建 Release）；本轮新增**临时 keystore 显式清理步骤**并校验 YAML；**未实际触发工作流**（无正式 Secrets/受保护 Environment，未获授权）。

## 1. 只读审计结果

| 检查项 | 结果 |
| --- | --- |
| 触发方式 | 仅 `workflow_dispatch`；无 `push`/`pull_request` 触发；`permissions: contents: read`、`concurrency` 防并发 | 符合 |
| 受保护 Environment | `environment: release-signing`；要求配置 Required reviewers（审批门禁）；**远端 API 当前 environments=[]** → 尚未配置 | 需所有者配置 |
| Secret 注入 | 工作流引用 `MUKE_RELEASE_KEYSTORE_BASE64`、`MUKE_RELEASE_STORE_PASSWORD`、`MUKE_RELEASE_KEY_ALIAS`、`MUKE_RELEASE_KEY_PASSWORD`；缺失时明确失败且不打印值；远端仓库 Secrets 名称列表不可见/为空 | 工作流实现正确；远端未配置/不可见 |
| 临时 keystore 处理 | 仅在 runner `$RUNNER_TEMP/release.keystore` 解码（umask 077、chmod 600），作为 `MUKE_RELEASE_STORE_FILE` 传给 Gradle；**本轮整改：增加 `if: always()` 的 `Remove temporary signing material` 步骤删除该文件** | 已整改并通过 YAML 解析校验 |
| 签名资料泄露检查 | 未 `echo`/`cat` Secret；`set -euo pipefail`；失败摘要仅提示检查配置，不含密钥；上传工件仅 `release-artifacts/`（APK/AAB/mapping/校验摘要）与测试报告，不包含 keystore | 符合 |
| 版本参数校验 | `version_code` 正整数正则 `^[1-9][0-9]*$`；`version_name` 格式正则；`ai_production_enabled` 仅 choice false/true（默认 false） | 符合 |
| 测试/Lint 门禁 | 先跑 `testDebugUnitTest`、`assembleDebug`、`lintDebug`、`lintRelease`，失败即停止 | 符合 |
| 产物验证 | `apksigner verify --verbose --print-certs`、`zipalign -c -P 16 -v 4`、`aapt2 dump badging`、`jarsigner -verify -verbose -certs AAB`；生成 SHA256SUMS/release-info | 符合；AAB 的设备安装/`bundletool validate` 未包含（工具限制，可后续增强） |
| 构建证据/访问范围 | 工件上传 retention 90 天（公开仓库 Actions 工件访问受仓库权限/登录约束）；`release-info` 记录版本/提交/哈希/说明 | 需确认公开仓库 artifact 可见性策略；不自动创建公开 Release |
| 自动发布/商店/通知 | 未上传应用商店、未创建 GitHub Release/Tag、无外部通知；仅在失败时写 Step Summary | 符合 |
| 外部前端依赖 | 使用标准 GitHub Actions（checkout/setup-java/setup-android/setup-gradle/upload-artifact），不执行仓库外脚本 | 符合 |
| 临时凭据清理（原状态） | 原先未显式删除解码后的 keystore（依赖托管 runner 临时销毁） | **已在本轮整改**（`if: always()` 清理步骤，见 `defect-register.md` D-R06-02） |

## 2. 本轮整改

在 `.github/workflows/android-release.yml` 的 `Record failure summary` 之前新增：

```yaml
      - name: Remove temporary signing material
        if: always()
        shell: bash
        run: |
          if [ -n "${RUNNER_TEMP:-}" ]; then
            rm -f "$RUNNER_TEMP/release.keystore"
          fi
```

- 验证：`ruby -ryaml -e 'YAML.load_file(...)'` → **WORKFLOW_YAML_OK**。
- 未触发真实工作流：由于正式 Secrets 与受保护 Environment 均未配置、且未获得所有者工作流触发授权；不执行 `workflow_dispatch`，不创建 Release/Tag。工作流真实运行验证 **NOT TESTED / 待正式签名授权**。

## 3. 正式签名到位后的工作流执行前置

1. 在仓库 Settings → Environments 创建 `release-signing`，配置 Required reviewers（至少 1 名授权审批人）与部署分支限制。
2. 在该 Environment 配置四个签名 Secrets（值不入库、不打印）。
3. 确认工作流文件已合入 main 且未授予 PR 访问 Secrets。
4. 由所有者人工触发 `workflow_dispatch`：填写正式 versionCode/versionName、`ai_production_enabled=false`（除另有业务授权）与脱敏 release_note。
5. 审批通过后检查构建日志无 Secret 泄露、下载工件核验证书指纹/SHA-256，再按 RC 交付清单发布（发布动作人工执行）。
