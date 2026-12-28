package com.rickphobia.deskwidget

import kotlinx.serialization.Serializable

const val NEED_TAG = "need"
const val NEWS_TAG = "news"
const val SENDING_TEXT = "Sending…"

enum class NotifyChannel(
    val id: String,
    val label: String,
) {
    NEEDS("needs", "Needs you"),
    NEWS("news", "News"),
    NOW("now", "Now"),
}

data class NotifyButton(
    val label: String,
    val index: Int,
)

data class NotifyCard(
    val id: String,
    val tag: String,
    val channel: NotifyChannel,
    val title: String,
    val text: String,
    val bigText: String?,
    val buttons: List<NotifyButton>,
    val canOpenBox: Boolean,
    val showOpenButton: Boolean = buttons.isNotEmpty(),
)

data class NotifyCancel(
    val id: String,
    val tag: String,
)

@Serializable
data class NotifyState(
    val enabled: Boolean = false,
    val endpoint: String? = null,
    val endpointSent: Boolean = false,
    val registrationFailed: Boolean = false,
    val seenNeeds: Set<String> = emptySet(),
    val seenProblemStates: Map<String, String> = emptyMap(),
    val seenNews: Set<String> = emptySet(),
    val activeNeeds: Set<String> = emptySet(),
    val activeNews: Set<String> = emptySet(),
    val firstLoad: Boolean = false,
)

data class NotifyDiff(
    val show: List<NotifyCard>,
    val cancel: List<NotifyCancel>,
    val state: NotifyState,
)

private const val MAX_BUTTONS = 2
private const val MAX_OPTIONS_FOR_BUTTONS = 3
private const val EXPLAIN_SIMPLER = "explain simpler"

/** Picks up to two action buttons, avoiding "Explain simpler" while other options remain. */
fun chooseButtons(question: NeedQuestion): List<NotifyButton> {
    if (question.many || question.options.size !in 1..MAX_OPTIONS_FOR_BUTTONS) return emptyList()
    val indexed =
        question.options.mapIndexed { index, option ->
            NotifyButton(option.label.ifBlank { UNKNOWN }, index)
        }
    val preferred = indexed.filterNot { it.label.trim().equals(EXPLAIN_SIMPLER, ignoreCase = true) }
    val fallback = indexed.filter { it.label.trim().equals(EXPLAIN_SIMPLER, ignoreCase = true) }
    return (preferred + fallback).take(MAX_BUTTONS).sortedBy { it.index }
}

private fun Need.isProblem(): Boolean = state == "failed" || state == "unsure"

private fun Need.isOpen(): Boolean = id.isNotBlank() && (state.isEmpty() || isProblem())

private fun Need.isAlertable(): Boolean = isOpen() && (ring || isProblem())

private fun Need.needsAlert(
    seenNeeds: Set<String>,
    seenProblemStates: Map<String, String>,
): Boolean = if (isProblem()) seenProblemStates[id] != state else id !in seenNeeds

/** Computes which notifications to post and cancel, updating seen IDs pruned to current feed rows. */
fun diffNotifications(
    needs: Answer,
    state: NotifyState,
): NotifyDiff {
    val keepIds =
        needs.rows
            .filter { it.isOpen() }
            .map { it.id }
            .toSet()
    val alertable = needs.rows.filter { it.isAlertable() }
    val byId = needs.rows.filter { it.id.isNotBlank() }.associateBy { it.id }
    val newsIds =
        needs.news
            .map(News::id)
            .filter(String::isNotBlank)
            .toSet()
    val asleep = needs.asleep == true
    val show = mutableListOf<NotifyCard>()
    val cancel = mutableListOf<NotifyCancel>()
    val nextActiveNeeds = state.activeNeeds.intersect(keepIds).toMutableSet()
    (state.activeNeeds - keepIds).forEach { cancel.add(NotifyCancel(it, NEED_TAG)) }
    val nextActiveNews = state.activeNews.intersect(newsIds).toMutableSet()
    (state.activeNews - newsIds).forEach { cancel.add(NotifyCancel(it, NEWS_TAG)) }
    val nextSeenNeeds = state.seenNeeds.intersect(byId.keys).toMutableSet()
    val nextProblems = state.seenProblemStates.filter { (id, s) -> byId[id]?.state == s }.toMutableMap()
    val nextSeenNews = state.seenNews.intersect(newsIds).toMutableSet()
    for (row in if (asleep) emptyList() else alertable) {
        if (!row.needsAlert(nextSeenNeeds, nextProblems)) continue
        show.add(row.toNotifyCard())
        nextSeenNeeds.add(row.id)
        nextActiveNeeds.add(row.id)
        if (row.isProblem()) nextProblems[row.id] = row.state
    }
    if (state.firstLoad) {
        // Old news is silently marked as seen on the first load after enabling notifications.
        nextSeenNews.addAll(newsIds)
    } else if (!asleep) {
        needs.news
            .filter { it.id.isNotBlank() && it.id !in nextSeenNews }
            .forEach { item ->
                show.add(item.toNotifyCard())
                nextSeenNews.add(item.id)
                nextActiveNews.add(item.id)
            }
    }
    val nextState =
        state.copy(
            seenNeeds = nextSeenNeeds,
            seenProblemStates = nextProblems,
            seenNews = nextSeenNews,
            activeNeeds = nextActiveNeeds,
            activeNews = nextActiveNews,
            firstLoad = false,
        )
    return NotifyDiff(show, cancel, nextState)
}

/** True when a failed quick-answer tap should restore or cancel its notification right away. */
fun shouldRestoreNotification(
    row: Need?,
    afterRead: Boolean,
): Boolean = !afterRead || row == null || row.state != "sending"

/** Notification card restored after a failed quick-answer tap, keeping buttons only when not unsure. */
fun restoredNotification(
    need: Need,
    reason: String,
): NotifyCard {
    val canButtons = need.state != "unsure" && need.can == "answer" && need.questions.size == 1
    val buttons = if (canButtons) chooseButtons(need.questions.single()) else emptyList()
    return NotifyCard(
        id = need.id,
        tag = NEED_TAG,
        channel = NotifyChannel.NEEDS,
        title = need.title.ifBlank { need.card.ifBlank { "Needs you" } },
        text = reason,
        bigText = reason.takeIf(String::isNotBlank),
        buttons = buttons,
        canOpenBox = true,
        showOpenButton = buttons.isNotEmpty() || need.state == "unsure",
    )
}

private fun Need.toNotifyCard(): NotifyCard {
    val canButtons = state != "unsure" && can == "answer" && questions.size == 1
    val buttons = if (canButtons) chooseButtons(questions.single()) else emptyList()
    val big =
        if (isProblem()) {
            error.takeIf(String::isNotBlank)
        } else {
            questions.mapNotNull { it.text.takeIf(String::isNotBlank) }.joinToString("\n\n").ifBlank { null }
        }
    return NotifyCard(
        id = id,
        tag = NEED_TAG,
        channel = NotifyChannel.NEEDS,
        title = title.ifBlank { card.ifBlank { "Needs you" } },
        text = line(card, needStatus(this)),
        bigText = big,
        buttons = buttons,
        canOpenBox = true,
        showOpenButton = buttons.isNotEmpty() || state == "unsure",
    )
}

private fun News.toNotifyCard(): NotifyCard =
    NotifyCard(
        id = id,
        tag = NEWS_TAG,
        channel = if (ring) NotifyChannel.NOW else NotifyChannel.NEWS,
        title = title.ifBlank { "Desk" },
        text = text,
        bigText = text.takeIf { it.isNotBlank() },
        buttons = emptyList(),
        canOpenBox = false,
    )
