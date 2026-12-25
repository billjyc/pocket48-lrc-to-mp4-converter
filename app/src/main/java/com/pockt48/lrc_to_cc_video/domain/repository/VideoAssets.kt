package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset

/** 本地视频素材仓库。草稿仅保存 [VideoAsset.id] 引用，素材登记独立于模板。 */
internal class VideoRelinkMismatchException(message: String) : IllegalStateException(message)

internal interface VideoAssets {
    /** 用回放发布时的名称和原文件时间计算兼容指纹，不修改素材登记。 */
    suspend fun replayFingerprint(asset: VideoAsset, displayName: String): String? = null

    /** 导入并登记相册视频。uri 为 Photo Picker/SAF 返回的字符串。 */
    suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit = {}): VideoAsset

    /** 重新授权：用新 uri 更新同一 sourceId 的访问方式，指纹/版本重算。 */
    suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit = {}): VideoAsset

    /**
     * 恢复关联：选择原片后先校验文件指纹，再事务更新引用。
     * [expectedFingerprint] 非空且不匹配时抛出 [VideoRelinkMismatchException]，旧引用保持不变。
     * 默认实现直接转交 [reauthorize]（仅用于未覆盖该能力的测试 Fake）。
     */
    suspend fun relink(
        id: String,
        uri: String,
        expectedFingerprint: String?,
        onProgress: (ImportVideoProgress) -> Unit = {},
    ): VideoAsset = reauthorize(id, uri, onProgress)

    /**
     * 校验并返回最新访问有效性。
     * 返回 null 表示登记表里没有该素材；素材存在但已失效时返回 [VideoAsset] 且
     * access 为 [com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess.Unavailable]。
     */
    suspend fun verify(id: String): VideoAsset?

    /**
     * 按来源标识（如 `replay:<liveId>`）查找仍可读取的最新素材。
     * 仅在文件有效时返回，供编辑器与 AI 分析共享下载结果、避免重复下载整场回放。
     */
    suspend fun findReusableBySourceId(sourceId: String): VideoAsset? = null

    /** 移除素材：删除私有副本与缩略图，相册原文件不动。 */
    suspend fun remove(id: String)

    /**
     * 登记已完成校验的私有 MP4（回放下载产物）。
     *
     * 实现负责把 [file] 移入素材目录、读取真实元数据、生成缩略图并写入登记表，
     * access 固定为 [com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess.File]。
     * [sourceId] 用于同一来源的版本计数（`replay:<liveId>`）。
     */
    suspend fun adopt(file: java.io.File, displayName: String, sourceId: String): VideoAsset

    /**
     * 登记已发布到 MediaStore 公共目录的下载产物：直接以 content URI 引用，不复制回私有目录。
     * `sourceId` 同样用于版本计数（`replay:<liveId>`）。
     */
    suspend fun adoptUri(uri: String, displayName: String, sourceId: String): VideoAsset =
        error("当前 VideoAssets 实现不支持 URI 登记")

    /** 载入有界缩略图 JPEG 字节，最长边不超过 maxSidePx；不存在时返回 null。 */
    suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray?

    /**
     * 取得导出租约：重新校验访问有效性并冻结当前版本。
     *
     * 返回 null 表示登记表里没有该素材；返回的租约 [VideoLease.available] 为 false 表示
     * 素材已失效。持有期间私有副本不会被 [remove] 或「重新授权」清理，必须调用
     * [VideoLease.release] 归还。
     */
    suspend fun lease(id: String): VideoLease?
}

/**
 * 导出期间对素材的租约。
 *
 * 私有副本在归还前不会被删除或替换，否则运行中的合成会读到半截文件。
 * 租约是进程内状态：进程被杀时随之消失，未完成的清理记录在磁盘上等下次登记表读取时补做。
 */
internal class VideoLease(
    val asset: VideoAsset,
    private val onRelease: suspend () -> Unit,
) {
    /** 取租约时素材是否仍可读。 */
    val available: Boolean get() = asset.available

    private var released = false

    /** 归还租约，重复调用无副作用。 */
    suspend fun release() {
        if (released) return
        released = true
        onRelease()
    }
}

internal sealed interface ImportVideoProgress {
    /** 读取元数据、探测访问方式与生成缩略图。 */
    data object Inspecting : ImportVideoProgress

    /** 降级复制本地副本。 */
    data class Copying(val copiedBytes: Long, val totalBytes: Long) : ImportVideoProgress
}
