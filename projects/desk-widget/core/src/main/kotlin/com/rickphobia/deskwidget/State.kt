package com.rickphobia.deskwidget

import kotlinx.serialization.Serializable

enum class Feed { TASKS, DESK }

@Serializable
data class Snapshot(
    val answer: Answer? = null,
    val loaded: Long? = null,
    val error: Failure? = null,
    val attempted: Long? = null,
) {
    fun result(
        data: Answer?,
        problem: Failure?,
        now: Long,
    ): Snapshot = if (data == null) copy(error = problem, attempted = now) else Snapshot(data, now, attempted = now)
}

@Serializable
data class State(
    val phone: String? = null,
    val paired: Long? = null,
    val choices: Choices = Choices(),
    val tasks: Snapshot = Snapshot(),
    val desk: Snapshot = Snapshot(),
) {
    operator fun get(feed: Feed): Snapshot = if (feed == Feed.TASKS) tasks else desk

    fun updated(
        feed: Feed,
        snapshot: Snapshot,
    ): State = if (feed == Feed.TASKS) copy(tasks = snapshot) else copy(desk = snapshot)
}
