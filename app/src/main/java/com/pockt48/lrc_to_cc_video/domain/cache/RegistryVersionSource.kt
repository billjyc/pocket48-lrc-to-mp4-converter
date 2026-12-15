package com.pockt48.lrc_to_cc_video.domain.cache

import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion

/** 当前 App 内置 Registry 版本来源。contentHash 计算暂缓，仅暴露已冻结的数据模型。 */
internal interface RegistryVersionSource {
    val current: RegistryVersion
}
