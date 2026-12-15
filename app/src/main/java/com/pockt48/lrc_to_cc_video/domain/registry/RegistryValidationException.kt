package com.pockt48.lrc_to_cc_video.domain.registry

/** Registry 校验失败。调用方应将其映射为 [RegistryBuildResult.Failure]，不得发布快照。 */
internal class RegistryValidationException(message: String) : IllegalArgumentException(message)
