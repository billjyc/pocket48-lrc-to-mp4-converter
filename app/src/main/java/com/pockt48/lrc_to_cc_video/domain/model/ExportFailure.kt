package com.pockt48.lrc_to_cc_video.domain.model

/**
 * 导出失败分类，对应设计 §11 的异常页。
 *
 * 分类在可检测的最早阶段确定。「取消」与「中断」不是失败，分别由
 * [ExportState.Cancelled] 与 [ExportState.Interrupted] 表达，不占用这里的类别。
 */
internal enum class ExportFailureKind {
    /** 存储空间不足。 */
    StorageFull,

    /** 素材格式超出首版合成范围：非 SDR AVC/AAC 或 HDR。 */
    UnsupportedFormat,

    /** 素材已失效：授权撤销、文件被删除或云端未下载，需要重新导入。 */
    AssetMissing,

    /** 读取素材或写入相册被系统拒绝。 */
    Permission,

    /** 编码或封装不可用，同一参数重试不会有不同结果。 */
    Encoder,

    /** 后台任务超时。 */
    Timeout,

    /** 参数或内部状态异常。 */
    Internal,

    /** 未分类。 */
    Unknown;

    /** 能否按原参数重试。格式与设备编码能力问题重试不会改变结果。 */
    val retryable: Boolean
        get() = when (this) {
            StorageFull, AssetMissing, Permission, Timeout, Internal, Unknown -> true
            UnsupportedFormat, Encoder -> false
        }
}
