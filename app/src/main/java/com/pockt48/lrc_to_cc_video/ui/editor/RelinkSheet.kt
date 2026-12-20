package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.theme.WorkspaceSpacing
import java.util.Locale

/** 设计稿 12：原片权限失效/来源不明时的「恢复关联」底部弹层。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RelinkSheet(
    state: EditorRelinkUi,
    onSelectOriginal: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.testTag("video-relink-sheet"),
    ) {
        Column(
            Modifier.navigationBarsPadding()
                .padding(horizontal = WorkspaceSpacing.large)
                .padding(bottom = WorkspaceSpacing.large),
            verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.medium),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(R.string.video_relink_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                val closeLabel = stringResource(R.string.video_relink_close)
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(WorkspaceSpacing.touch)
                        .testTag("video-relink-close")
                        .semantics { contentDescription = closeLabel },
                ) {
                    Text(
                        "×",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                stringResource(R.string.video_relink_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        state.videoName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        relinkMetaText(state),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            state.error?.let { error ->
                Text(
                    error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("video-relink-error"),
                )
            }
            Button(
                onClick = onSelectOriginal,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.action)
                    .testTag("video-relink-select"),
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(
                    stringResource(
                        if (state.busy) R.string.video_relink_selecting else R.string.video_relink_select,
                    ),
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = WorkspaceSpacing.action)
                    .testTag("video-relink-later"),
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Text(stringResource(R.string.video_relink_later), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun relinkMetaText(state: EditorRelinkUi): String {
    val duration = state.durationMs?.let(::relinkDurationLabel)
    val resolution = if (state.widthPx != null && state.heightPx != null) {
        "${state.widthPx} × ${state.heightPx}"
    } else {
        null
    }
    val clips = stringResource(R.string.video_relink_meta_clips, state.clipCount)
    val parts = listOfNotNull(duration, resolution, clips)
    return parts.joinToString(" · ")
}

private fun relinkDurationLabel(ms: Long): String {
    val totalSeconds = (ms / 1_000).coerceAtLeast(0)
    val hours = totalSeconds / 3_600
    val minutes = totalSeconds % 3_600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}
