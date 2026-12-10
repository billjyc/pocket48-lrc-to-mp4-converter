package com.pockt48.lrc_to_cc_video.data.settings

import com.pockt48.lrc_to_cc_video.domain.model.TextFormat

internal fun TextFormat.toFlags(): Int = (if (bold) 1 else 0) or
    (if (italic) 2 else 0) or (if (underline) 4 else 0)

internal fun Int?.toTextFormat(default: TextFormat): TextFormat {
    val flags = this?.takeIf { it in 0..7 } ?: return default
    return TextFormat(bold = flags and 1 != 0, italic = flags and 2 != 0, underline = flags and 4 != 0)
}
