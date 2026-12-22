# RELEASE-05 音频提取与上传验证

- 日期：2026-12-22
- 设备：OPPO PGFM10 / Android 16 / API 36
- 结论：提取/摘要/上传授权/直传/核验主链路在 OPPO 真机经真实本地 HTTPS 后端 **PASS**；上传生命周期/过期/清理/中断等边界由后端隔离 pytest 与 Android JVM/真机脚本化测试覆盖（分层标注）；真实 OSS 未使用（需单独授权与隔离桶）。

## 1. 真机实测（本轮）

| 项 | 结果 | 证据 |
| --- | --- | --- |
| 本地视频音轨提取（生产 `MediaExtractorAudioExtractor`） | PASS：`drift_30s.mp4`（H.264+AAC）→ 输出 M4A/AAC，时长≈30s，采样率/声道符合后端契约，文件大小与输出一致 | `evidence/device-e2e/device-evidence.json` `audio` |
| 无音轨输入 | PASS：`sample_no_audio.mp4` → `AiAudioExtractionException(code=NoAudioTrack)`，失败后无输出文件残留 | 同上 `noAudioError=no_audio_track` |
| 音频摘要（生产 `MessageDigestAiAudioDigester`） | PASS：SHA-256 小写十六进制 + MD5 Base64 + size，与上传声明/服务端核验一致 | `audio.sha256`、`upload.verifiedStatus=verified` |
| 上传声明（`POST /uploads/audio`） | PASS：真实 HTTPS 经 TLS 代理返回 Grant；`upload_id` 唯一；`uploads=1` | `host-summary.json` |
| OSS 直传（生产 `HttpAiOssClient`） | PASS：HTTPS PUT 到假 OSS 路由，携带 `Content-Type/Content-MD5/x-oss-forbid-overwrite/x-oss-meta-upload-id/x-oss-meta-sha256/Content-Length`；宿主磁盘对象字节与音频文件一致（SHA-256 一致） | host `uploads=1`、设备证据 |
| complete 核验（`POST /uploads/audio/{id}/complete`） | PASS：服务端 HEAD 核验长度/MIME/MD5/upload-id/sha256 → `status=verified`、`checksum_scope=oss_content_md5`、`bind_until_ms` 返回 | `upload.verifiedStatus` |
| 已核验后同操作重放声明 | PASS：返回 409 `already_verified`，不产生新上传记录（安全拒绝，不重复上传） | `upload.replayRejectedCode` |
| 上传后创建分析 | PASS：创建成功 1 Job，Worker 通过 `sign_read` 读取对象并校验长度/身份/类型（真实 `MobileAnalysis` 检查通过） | `host-summary.json`、provider 调用 1 次 |
| 不记录完整签名 URL | PASS：假签名仅 `?e2e=upload/read`；证据/日志只记录路径，无 token/密钥 | `evidence/device-e2e/device-e2e.logcat` |

## 2. 其他上传与生命周期边界（分层）

| 项 | 执行层 | 结果 | 依据 |
| --- | --- | --- | --- |
| 回放视频（HLS 下载产物）音频提取 | 既有设备/历史证据 + 同一生产提取器 | 本轮未在真实后端路径重复执行（同一 `VideoAssetAccess.File/Uri` 逻辑，RELEASE-04 回放素材设备回归通过） | 标注 NOT RE-TESTED |
| 长音频大小/时长限制（`MAX_MS=5h`、`MAX_BYTES`） | 后端 pytest（`test_mobile.py` 参数校验/超限） | PASS | BE-PY |
| 音频内容变化 → 旧上传不可复用 | 后端 pytest（`audio_mismatch`/`object_changed` 测试）+ Android `AiAudioUploadCoordinatorTest` 重算摘要 | PASS | BE-PY/AND-JVM |
| 上传前取消 / 本地临时清理 | Android JVM `cancelDuringUploadCleansTempAndLeavesSourceUntouched`、`cancelDuringCreateKeepsInterruptedAndSameKeyOnResume` | PASS | AND-JVM |
| 上传中断 / 网络恢复 | Android JVM（未知上传结果阻止重提、恢复同键/同 uploadId）；后端 G2 传输故障测试 | PASS | AND-JVM/BE-PY |
| 上传完成后创建任务失败（可恢复） | Android JVM `cancelAfterCreateSentRecoversWithoutSourceOrAudio`、未知创建结果用例；MTX AI13 | PASS | AND-JVM/MTX |
| 上传授权过期 / 文件过期 | 后端 pytest（`test_expired_grant_reissued_and_orphan_removed`、`upload_expired`/`upload_not_ready` 等） | PASS | BE-PY |
| OSS 返回异常 / 对象不一致 | 后端 pytest G2：`test_g2_object_mismatch_is_rejected_without_job`（多字段）、size mismatch、missing object/outage retryable、complete 幂等、cancel before put cleanup | PASS | BE-PY |
| 后端上传生命周期与过期清理 | 后端 pytest：`test_partial_failure_retry_and_cleanup`、`test_deleted_upload_rechecks_once_then_stops_cleanup_churn`、`test_worker_restart_recovers_cleanup_phase_after_claim`、`test_expire_data_keeps_uploads_with_unfinished_cleanup`、`test_expire_data_reclaims_only_fully_cleaned_unreferenced_uploads` | PASS | BE-PY |
| 不重复上传已有有效音频 | 后端 `uploads` 唯一 + Android 上传任务持久化（恢复不重复声明/PUT）；MTX AI13 | PASS | BE-PY/AND-JVM/MTX |
| 不清理仍被未决任务引用的对象 | 后端 pytest：清理仅针对未绑定/过期对象，未决任务引用保留（`test_expire_data_keeps_uploads_with_unfinished_cleanup` 等） | PASS | BE-PY |
| 真实 OSS（阿里云）与签名 URL 生命周期 | — | **NOT TESTED / BLOCKED** | 需单独授权与隔离桶/前缀；本轮使用磁盘假 OSS 与测试 TLS |

## 3. 未验证

- 真实阿里云 OSS 上传/过期/清理与真实签名 URL 行为（需要隔离 bucket/RAM，授权后验证）。
- 在真机 UI 上手动执行上传前取消、上传中断重连的界面提示（自动化已覆盖逻辑层）。
- 长音频（接近上限）在真机上真实提取与上传（本轮 30s 受控素材）。
