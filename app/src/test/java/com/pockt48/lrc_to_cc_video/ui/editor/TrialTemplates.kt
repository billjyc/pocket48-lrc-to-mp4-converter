package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.CustomTemplates
import kotlinx.coroutines.delay

internal class TrialTemplates(var style: VideoStyle) : CustomTemplates {
    val discarded = mutableListOf<String>()
    val used = mutableListOf<String>()
    override suspend fun list() = emptyList<CustomVideoTemplate>()
    override suspend fun importImage(uri: String) = BackgroundImage("draft-$uri", 500, 500)
    override suspend fun open(id: String, use: Boolean): VideoStyle {
        val value = style
        check(use)
        if (id == "slow") delay(500)
        if (id == "missing") error("missing")
        return value
    }
    override suspend fun discardDraft(image: BackgroundImage) { discarded += image.id }
    override suspend fun markUsed(id: String) { used += id }
    val saved = mutableListOf<CustomVideoTemplate>()
    override suspend fun save(id: String?, name: String, style: VideoStyle): CustomVideoTemplate {
        return CustomVideoTemplate(id ?: "new", name, style, 1L, 1L).also { saved += it }
    }
    override suspend fun rename(id: String, name: String) = error("unexpected rename")
    override suspend fun duplicate(id: String, name: String) = error("unexpected duplicate")
    override suspend fun delete(id: String) = error("unexpected delete")
    override suspend fun supportsOutput(size: VideoFrameSize) = error("use project fps")
    override suspend fun supportedOutputs(sizes: List<VideoFrameSize>) = error("use project fps")
    override suspend fun outputSizes(image: BackgroundImage) = error("must not change dimensions")
}
