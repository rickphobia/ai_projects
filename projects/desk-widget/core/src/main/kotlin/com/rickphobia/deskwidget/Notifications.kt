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
)

data class NotifyCancel(
    val id: String,
    val tag: String,
)

@Serializable
data class NotifyState(
    val enabled: Boolean = false,
    val endpoint: String? = null,
    val seenNeeds: Set<String> = emptySet(),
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

private fun Need.shouldNotify(): Boolean =
    id.isNotBlank() && ring && (state.isEmpty() || state == "failed")

/** Computes which notifications to post and cancel, updating seen IDs pruned to current feed rows. */
fun diffNotifications(
    needs: Answer,
    state: NotifyState,
): NotifyDiff {
    val openRows = needs.rows.filter { it.shouldNotify() }
    val openIds = openRows.map { it.id }.toSet()
    val presentNeedIds = needs.rows.map { it.id }.filter(String::isNotBlank).toSet()
    val presentNewsIds = needs.news.map { it.id }.filter(String::isNotBlank).toSet()
    val asleep = needs.asleep == true

    val show = mutableListOf<NotifyCard>()
    val cancel = mutableListOf<NotifyCancel>()

    val prunedActiveNeeds = state.activeNeeds.intersect(openIds)
    (state.activeNeeds - openIds).forEach { cancel.add(NotifyCancel(it, NEED_TAG)) }

    val prunedActiveNews = state.activeNews.intersect(presentNewsIds)
    (state.activeNews - presentNewsIds).forEach { cancel.add(NotifyCancel(it, NEWS_TAG)) }

    val nextSeenNeeds = state.seenNeeds.intersect(presentNeedIds).toMutableSet()
    val nextActiveNeeds = prunedActiveNeeds.toMutableSet()
    val nextSeenNews = state.seenNews.intersect(presentNewsIds).toMutableSet()
    val nextActiveNews = prunedActiveNews.toMutableSet()

    if (!asleep) {
        for (row in openRows) {
            if (row.id !in nextSeenNeeds) {
                show.add(row.toNotifyCard())
                nextSeenNeeds.add(row.id)
                nextActiveNeeds.add(row.id)
            }
        }
    }

    if (state.firstLoad) {
        // Old news is silently marked as seen on the first load after enabling notifications.
        nextSeenNews.addAll(presentNewsIds)
    } else if (!asleep) {
        for (item in needs.news) {
            if (item.id.isNotBlank() && item.id !in nextSeenNews) {
                show.add(item.toNotifyCard())
                nextSeenNews.add(item.id)
                nextActiveNews.add(item.id)
            }
        }
    }

    val nextState =
        state.copy(
            seenNeeds = nextSeenNeeds,
            seenNews = nextSeenNews,
            activeNeeds = nextActiveNeeds,
            activeNews = nextActiveNews,
            firstLoad = false,
        )
    return NotifyDiff(show, cancel, nextState)
}

private fun Need.toNotifyCard(): NotifyCard {
    val buttons =
        if (can == "answer" && questions.size == 1) chooseButtons(questions.single()) else emptyList()
    val big = questions.mapNotNull { it.text.takeIf(String::isNotBlank) }.joinToString("\n\n").ifBlank { null }
    return NotifyCard(
        id = id,
        tag = NEED_TAG,
        channel = NotifyChannel.NEEDS,
        title = title.ifBlank { card.ifBlank { "Needs you" } },
        text = line(card, needStatus(this)),
        bigText = big,
        buttons = buttons,
        canOpenBox = true,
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
