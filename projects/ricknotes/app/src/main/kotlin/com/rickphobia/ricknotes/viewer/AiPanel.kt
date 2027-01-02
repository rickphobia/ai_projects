package com.rickphobia.ricknotes.viewer

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.AiItem
import com.rickphobia.ricknotes.core.scratch.AiItemsSeen
import com.rickphobia.ricknotes.core.scratch.Ask
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.Lesson
import com.rickphobia.ricknotes.core.scratch.LessonTopic
import com.rickphobia.ricknotes.core.scratch.Reply
import com.rickphobia.ricknotes.core.scratch.WritingSide
import kotlinx.coroutines.launch

/**
 * What the study chat wrote for this Document and what the student asked, read-only. Tapping a Reply
 * shows its Question in [panel].
 */
@Composable
internal fun AiPanel(
    state: AiState,
    panel: ScratchPanelState,
    env: AiCircleEnv? = null,
    asked: List<Asked>? = null,
) {
    val activity = LocalActivity.current
    val view = LocalView.current
    val circling =
        env?.let {
            remember(it, state.list, view, activity) {
                AiPanelCircling(it, state.list, { state.seen?.items.orEmpty() }, activity, view)
            }
        }
    val boxModifier =
        Modifier
            .fillMaxSize()
            .then(
                if (env != null && circling != null) {
                    Modifier.onGloballyPositioned { circling.panelCoords = it }.aiPanelCircling(env, circling)
                } else {
                    Modifier
                },
            )
    Box(boxModifier) {
        val seen = state.seen ?: return@Box
        if (seen.items.isEmpty()) {
            Text(
                stringResource(R.string.ai_empty),
                Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            return@Box
        }
        // An effect runs once the list below has the items of this look.
        LaunchedEffect(state, seen) { state.bringNew() }
        LaunchedEffect(state) { snapshotFlow { state.list.layoutInfo.ended() }.collect(state::passed) }
        LazyColumn(Modifier.fillMaxSize().mouseWheel(state.list), state.list) {
            items(seen.items, key = AiItem::key) { item ->
                val itemMedia = circling?.mediaOf(item.key)
                if (circling != null) {
                    DisposableEffect(circling, item.key) { onDispose { circling.removeMedia(item.key) } }
                }
                CompositionLocalProvider(LocalItemMedia provides itemMedia) {
                    when (val content = item.content) {
                        is Reply -> ReplyWithQuestion(content, state, panel)
                        is Ask -> ArrivedItem(content.title(), content, R.string.you_asked_no_picture)
                        is Lesson -> LessonItem(content, panel, asked)
                    }
                }
            }
        }
        if (env != null && circling != null) AiLoopOverlay(env, circling, state.list)
        NewButton(state, seen, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun LessonItem(
    lesson: Lesson,
    panel: ScratchPanelState,
    asked: List<Asked>?,
) {
    val heading = lesson.topic?.heading() ?: stringResource(R.string.lesson)
    ArrivedItem(
        heading,
        lesson,
        R.string.lesson_unreadable,
        belowHeading = { HeadingLinksRow(lesson, panel, asked) },
    ) { still ->
        lesson.drawing?.let { Drawing(lesson, it, still) } ?: still()
    }
}

@Composable
private fun LessonTopic.heading(): String {
    val position = chapterAt
    val total = chapterOf
    return if (position != null && total != null) {
        stringResource(R.string.lesson_chapter, number, at, of, number.substringBefore('.'), position, total)
    } else {
        stringResource(R.string.lesson_topic, number, at, of)
    }
}

@Composable
private fun Ask.title(): String {
    val aboutLabel =
        about?.labelResource()?.let { (id, arg) ->
            if (arg == null) stringResource(id) else stringResource(id, arg)
        }
    val page = pageNumber?.let { stringResource(R.string.ask_page, it) }
    val question = questionId?.let { stringResource(R.string.scratch_question, it) }
    return stringResource(R.string.you_asked, aboutLabel ?: page ?: question.orEmpty())
}

@Composable
private fun ReplyWithQuestion(
    reply: Reply,
    state: AiState,
    panel: ScratchPanelState,
) {
    val id = reply.questionId
    val inPad = state.hasQuestion(reply)
    val title = stringResource(if (inPad) R.string.reply else R.string.loose_reply, id, reply.number)
    val tap =
        Modifier.clickable(enabled = inPad) {
            panel.selected = id
            panel.open()
        }
    ArrivedItem(title, reply, R.string.reply_unreadable, tap)
}

/** Shows while an unread item is out of view, and goes to the first one. */
@Composable
private fun NewButton(
    state: AiState,
    seen: AiItemsSeen,
    modifier: Modifier,
) {
    val outOfView by remember(state, seen) {
        derivedStateOf {
            val inView =
                state.list.layoutInfo.visibleItemsInfo
                    .mapTo(mutableSetOf()) { it.key }
            seen.unread.any { it !in inView }
        }
    }
    if (!outOfView) return
    val scope = rememberCoroutineScope()
    FilledTonalButton({ scope.launch { state.list.scrollToItem(seen.opensAt) } }, modifier.padding(8.dp)) {
        Text(stringResource(R.string.ai_new, seen.unread.size))
    }
}

/** The keys of the items whose end is on the screen. */
private fun LazyListLayoutInfo.ended(): Set<String> =
    visibleItemsInfo
        .filter { it.offset + it.size <= viewportEndOffset }
        .mapNotNullTo(mutableSetOf()) { it.key as? String }

/** Turns the writing side between the page and the scratch pad. A dot tells of something new on the other. */
@Composable
internal fun SideSwitch(
    showing: WritingSide,
    dots: Set<WritingSide>,
    show: (WritingSide) -> Unit,
) = SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
    val new = stringResource(R.string.side_has_new)
    WritingSide.entries.forEachIndexed { index, side ->
        val shape = SegmentedButtonDefaults.itemShape(index, WritingSide.entries.size)
        SegmentedButton(side == showing, { show(side) }, shape) {
            val dot = side in dots && side != showing
            BadgedBox(badge = { if (dot) Badge(Modifier.semantics { contentDescription = new }) }) {
                Text(stringResource(side.label), maxLines = 1)
            }
        }
    }
}

private val WritingSide.label: Int
    get() =
        when (this) {
            WritingSide.PAGE -> R.string.side_learning
            WritingSide.SCRATCH_PAD -> R.string.side_questions
        }
