package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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

private val CHIP_GAP = 6.dp
private val ROW_GAP = 2.dp
private val SECTION_GAP = 20.dp

/** Wrapping row of section numbers under a Lesson heading, with chips opening each linked question page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HeadingLinksRow(
    lesson: Lesson,
    panel: ScratchPanelState,
    asked: List<Asked>?,
) {
    val links = headingLinks(lesson, panel, asked)
    if (links.isEmpty()) return
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(CHIP_GAP),
        verticalArrangement = Arrangement.spacedBy(ROW_GAP),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        links.forEachIndexed { index, link ->
            SectionLinksItems(link, panel, hasNext = index < links.lastIndex)
        }
    }
}

@Composable
private fun SectionLinksItems(
    link: HeadingLink,
    panel: ScratchPanelState,
    hasNext: Boolean,
) {
    val endGap = if (hasNext) Modifier.padding(end = SECTION_GAP - CHIP_GAP) else Modifier
    val hasMoreChips = link.questionIds.size > 1
    // Keep the heading number with its first chip (or empty note) so it never ends a line alone.
    Row(
        modifier = if (hasMoreChips) Modifier else endGap,
        horizontalArrangement = Arrangement.spacedBy(CHIP_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(link.heading, style = MaterialTheme.typography.labelMedium)
        when {
            link.questionIds.isNotEmpty() -> {
                QuestionChip(link.questionIds.first(), link.heading, panel)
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
    for (index in 1..link.questionIds.lastIndex) {
        val chipModifier = if (index == link.questionIds.lastIndex) endGap else Modifier
        QuestionChip(link.questionIds[index], link.heading, panel, chipModifier)
    }
}

@Composable
private fun QuestionChip(
    id: Int,
    heading: String,
    panel: ScratchPanelState,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.scratch_question, id)
    val desc = stringResource(R.string.heading_question_desc, id, heading)
    AssistChip(
        onClick = {
            panel.selected = id
            panel.open()
        },
        label = { Text(label) },
        modifier = modifier.semantics { contentDescription = desc },
    )
}
