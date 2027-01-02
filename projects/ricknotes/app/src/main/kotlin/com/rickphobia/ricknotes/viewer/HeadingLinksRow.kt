package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.Lesson

/** Wrapping row per section number under a Lesson heading, with chips opening each linked question page. */
@Composable
internal fun HeadingLinksRow(
    lesson: Lesson,
    panel: ScratchPanelState,
    asked: List<Asked>?,
) {
    val links = headingLinks(lesson, panel, asked)
    if (links.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        links.forEach { SectionLinksRow(it, panel) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SectionLinksRow(
    link: HeadingLink,
    panel: ScratchPanelState,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(link.heading, style = MaterialTheme.typography.labelMedium)
        when {
            link.questionIds.isNotEmpty() -> {
                link.questionIds.forEach { QuestionChip(it, link.heading, panel) }
            }

            link.loaded -> {
                Text(
                    stringResource(R.string.heading_no_question),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun QuestionChip(
    id: Int,
    heading: String,
    panel: ScratchPanelState,
) {
    val label = stringResource(R.string.scratch_question, id)
    val desc = stringResource(R.string.heading_question_desc, id, heading)
    AssistChip(
        onClick = {
            panel.selected = id
            panel.open()
        },
        label = { Text(label) },
        modifier = Modifier.semantics { contentDescription = desc },
    )
}
