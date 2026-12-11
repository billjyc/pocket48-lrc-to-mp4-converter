package com.pockt48.lrc_to_cc_video.data.export.engine

import com.pockt48.lrc_to_cc_video.data.export.Mp4Exporter
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import java.io.File
import javax.inject.Inject

/** 现有自研管线，行为与 Phase 9 完全一致。 */
internal class LegacyExportEngine @Inject constructor() : ExportEngine {
    override suspend fun encode(
        file: File,
        plan: ExportPlan,
        images: BackgroundImageFiles?,
        onProgress: (Int) -> Unit,
    ) = Mp4Exporter.encode(file, plan, images, onProgress)
}
