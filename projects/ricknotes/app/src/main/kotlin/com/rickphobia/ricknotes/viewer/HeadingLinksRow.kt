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
import com.rickphobia.ricknotes.core.scratch.headings
import com.rickphobia.ricknotes.core.scratch.questionPages

/**
 * One section heading under a Lesson and the question pages linked to it. [loaded] is false until
 * both the asked questions have been read and the pad is held, so loading never reads as empty.
 */
internal data class HeadingLink(
    val heading: String,
    val questionIds: List<Int>,
    val loaded: Boolean,
)

/** Links each section heading of [lesson] to the question pages in [panel]'s pad answering [asked]. */
internal fun headingLinks(
    lesson: Lesson,
    panel: ScratchPanelState,
    asked: List<Asked>?,
): List<HeadingLink> {
    val headings = lesson.headings
    if (headings.isEmpty()) return emptyList()
    val current = panel.held
    val loaded = current != null && asked != null
    val pages =
        if (current != null) {
            current.revision.let {
                current.pad.ids
                    .mapNotNull { id ->
                        current.pad
                            .question(id)
                            .asked
                            ?.askedId
                            ?.let { id to it }
                    }.toMap()
            }
        } else {
            emptyMap()
        }
    return headings.map { heading ->
        HeadingLink(
            heading = heading,
            questionIds = if (loaded) questionPages(heading, pages, asked) else emptyList(),
            loaded = loaded,
        )
    }
}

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
