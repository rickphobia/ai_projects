package com.rickphobia.deskwidget

import kotlinx.serialization.Serializable

enum class Feed { TASKS, DESK, NEEDS }

private const val FRESH_FOR = 60_000L

@Serializable
data class Snapshot(
    val answer: Answer? = null,
    val loaded: Long? = null,
    val error: Failure? = null,
    val attempted: Long? = null,
) {
    /** The words for a widget that never had an answer, once a load has failed. */
    val neverLoaded: String?
        get() = error?.takeIf { answer == null }?.let { "The first load failed. ${it.words}" }

    /** Older than a minute, or never loaded: a box that opens on it asks again. */
    fun old(now: Long): Boolean = loaded == null || now - loaded !in 0..FRESH_FOR

    fun result(
        data: Answer?,
        problem: Failure?,
        now: Long,
    ): Snapshot = if (data == null) copy(error = problem, attempted = now) else Snapshot(data, now, attempted = now)
}

/** What the desk last said. [edits] counts the changes that ended, so that an answer from before one is noticed. */
@Serializable
data class State(
    val phone: String? = null,
    val paired: Long? = null,
    val choices: Choices = Choices(),
    val tasks: Snapshot = Snapshot(),
    val desk: Snapshot = Snapshot(),
    val needs: Snapshot = Snapshot(),
    val edits: Int = 0,
) {
    operator fun get(feed: Feed): Snapshot =
        when (feed) {
            Feed.TASKS -> tasks
            Feed.DESK -> desk
            Feed.NEEDS -> needs
        }

    fun updated(
        feed: Feed,
        snapshot: Snapshot,
    ): State =
        when (feed) {
            Feed.TASKS -> copy(tasks = snapshot)
            Feed.DESK -> copy(desk = snapshot)
            Feed.NEEDS -> copy(needs = snapshot)
        }

    /**
     * The state after a load that began at [before], or null when that load must be done again: a change ended or the
     * filters changed meanwhile, so its answer may be the older one. One [again] asks only whether the desk has read
     * something newer: lost on the way, it takes nothing from the good load just before it.
     */
    fun read(
        feed: Feed,
        before: State,
        reply: Reply,
        now: Long,
        again: Boolean = false,
    ): State? =
        when {
            phone != before.phone || (again && reply.error == Failure.NETWORK) -> this
            feed == Feed.NEEDS && reply.status == NOT_FOUND -> this
            edits != before.edits || (feed == Feed.TASKS && choices.args() != before.choices.args()) -> null
            else -> updated(feed, this[feed].result(reply.answer, reply.error, now))
        }

    /** The state after the desk made [change] and answered it. */
    fun changed(
        change: Change,
        answer: Answer,
        now: Long,
    ): State {
        val next = copy(edits = edits + 1)
        return when (change) {
            is Change.Reset, is Change.Calm -> next
            is Change.Answer -> next.copy(needs = needs.result(answer, null, now))
            else -> next.afterList(change, answer, now)
        }
    }

    private fun State.afterList(
        change: Change,
        answer: Answer,
        now: Long,
    ): State {
        val old = desk.answer ?: Answer()
        // The answer about usage lacks the accounts, so they keep the guess until they are read again.
        val seen = old.afterDesk(change, answer)
        // The Desk widget keeps its own age: its other numbers weren't read again.
        val nextDesk = if (desk.answer == null) desk else desk.copy(answer = seen)
        // A saved idea may come back without the list, when the desk couldn't read it again.
        val listed = change.lists && !(change is Change.Idea && answer.total == null)
        return copy(desk = nextDesk, tasks = if (listed) tasks.result(answer, null, now) else tasks)
    }

    private fun Answer.afterDesk(
        change: Change,
        answer: Answer,
    ): Answer =
        when (change) {
            is Change.Switch -> copy(chats = answer.servers ?: chats)
            is Change.Level -> copy(auto = answer.auto)
            is Change.Asleep, is Change.Awake -> copy(sleep = answer.sleep)
            else -> if (change.call == "usage") guess(change).copy(usage = answer.usage) else this
        }
}

private const val NOT_FOUND = 404
