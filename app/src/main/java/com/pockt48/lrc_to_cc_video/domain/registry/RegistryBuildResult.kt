package com.pockt48.lrc_to_cc_video.domain.registry

import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry

/** 正式 Registry 构建结果：验证通过发布快照，验证失败不发布版本。 */
internal sealed interface RegistryBuildResult {
    data class Success(val registry: VerifiedOutputRegistry) : RegistryBuildResult
    data class Failure(val reason: String) : RegistryBuildResult
}
