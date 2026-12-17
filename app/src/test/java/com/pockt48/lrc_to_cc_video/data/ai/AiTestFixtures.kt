package com.pockt48.lrc_to_cc_video.data.ai

import com.pockt48.lrc_to_cc_video.data.ai.fake.Phase11Examples
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import java.io.File

internal object AiTestFixtures {
    const val BASE_TIME_MS = 1_800_000_000_000L
    const val DAY_MS = 24L * 60 * 60 * 1000

    val server: AiServiceAddress = requireNotNull(AiServiceAddress.parse("https://api.example.com"))

    fun examplesJson(): String {
        val candidates = listOf(
            File("docs/roadmap/muke-next/shared/phase11-examples.json"),
            File("../docs/roadmap/muke-next/shared/phase11-examples.json"),
        )
        return candidates.first { it.isFile }.readText(Charsets.UTF_8)
    }

    fun examples(): Phase11Examples = Phase11Examples.parse(examplesJson())
}
