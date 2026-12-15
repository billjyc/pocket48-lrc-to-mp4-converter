package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry

/**
 * 当前 App 内置 Registry 快照来源。
 * 版本与记录从同一个已校验的不可变快照读取，避免分别读取可变版本源与记录源造成 TOCTOU。
 */
internal interface RegistryVersionSource {
    val currentSnapshot: VerifiedOutputRegistry

    /** 便捷访问当前快照版本；与 [currentSnapshot].version 同源。 */
    val current: RegistryVersion
        get() = currentSnapshot.version
}
