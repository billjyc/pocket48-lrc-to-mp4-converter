package com.pockt48.lrc_to_cc_video.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceMessage
import com.pockt48.lrc_to_cc_video.ui.components.WorkspaceSecondaryTabs
import com.pockt48.lrc_to_cc_video.ui.editor.Glyph
import com.pockt48.lrc_to_cc_video.ui.editor.WorkspaceGlyph

private enum class Topic(val label: Int) {
    Start(R.string.help_start), Compose(R.string.help_compose), Questions(R.string.help_faq),
}

private val steps = listOf(
    R.string.help_step_import to R.string.help_import_detail,
    R.string.help_step_layout to R.string.help_layout_detail,
    R.string.help_step_style to R.string.help_style_detail,
    R.string.help_step_export to R.string.help_export_detail,
)
private val questions = listOf(
    R.string.help_where to R.string.help_where_detail,
    R.string.help_sound to R.string.help_sound_detail,
    R.string.help_missing to R.string.help_missing_detail,
    R.string.help_default to R.string.help_default_detail,
    R.string.help_ai to R.string.help_ai_detail,
)

@Composable
internal fun HelpContent() {
    var topic by rememberSaveable { mutableStateOf(Topic.Start) }
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    WorkspaceSecondaryTabs(Topic.entries, topic, { stringResource(it.label) }, { topic = it })
    val scheme = MaterialTheme.colorScheme
    if (topic == Topic.Compose) {
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = scheme.surfaceContainer) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.help_background_title), style = MaterialTheme.typography.titleMedium)
                BackgroundGuide(GuideMode.Green)
            }
        }
        WorkspaceMessage(stringResource(R.string.help_key_tip), Modifier.padding(12.dp))
        return
    }
    val faq = topic == Topic.Questions
    val items = if (faq) questions else steps
    items.forEachIndexed { index, (label, detail) ->
        val expanded = open == index
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = scheme.surfaceContainer) {
            val action = if (faq) Modifier.clickable(role = Role.Button) { open = if (expanded) null else index }
            else Modifier
            Row(action.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!faq) {
                    Box(Modifier.size(30.dp).background(scheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Text((index + 1).toString(), color = scheme.onPrimaryContainer, style = MaterialTheme.typography.titleSmall)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
                    if (!faq || expanded) WorkspaceMessage(stringResource(detail))
                }
                if (faq) WorkspaceGlyph(if (expanded) Glyph.Up else Glyph.Down, null, tint = scheme.primary)
            }
        }
    }
}
