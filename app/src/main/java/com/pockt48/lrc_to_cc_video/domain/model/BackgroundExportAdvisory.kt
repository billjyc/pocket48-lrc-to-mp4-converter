package com.pockt48.lrc_to_cc_video.domain.model

/**
 * 针对已知后台管理较严格的厂商系统提供导出稳定性提示（#129）。
 *
 * 仅基于公开的 Build.MANUFACTURER / BRAND 判断，不读取或修改系统省电设置，
 * 不申请额外敏感权限，也不承诺绕开厂商冻结策略。
 */
internal object BackgroundExportAdvisory {
    private val STRICT_BACKGROUND_OEMS = listOf(
        "huawei",
        "honor",
        "harmony",
        "oppo",
        "vivo",
        "xiaomi",
        "redmi",
        "oneplus",
        "realme",
        "meizu",
    )

    fun shouldShow(manufacturer: String?, brand: String?): Boolean {
        val tokens = listOfNotNull(manufacturer, brand)
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        return tokens.any { token -> STRICT_BACKGROUND_OEMS.any(token::contains) }
    }
}
