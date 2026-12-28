package com.rickphobia.deskwidget

import kotlinx.serialization.Serializable

const val OFF = "off"
const val NONE = "none"
const val HELPERS = "helpers"
const val WEEK = "week"
const val FIVE = "5h"

/** Everything the owner can change. [call] is the door's name for it, [args] what it takes besides his filters. */
@Serializable
sealed interface Change {
    val call: String
    val args: Map<String, String>

    /** True when it is only sent after a second tap. */
    val sure: Boolean get() = false

    @Serializable
    data class Label(
        val id: String,
        val label: String,
    ) : Change {
        override val call get() = "label"
        override val args get() = mapOf("id" to id, "label" to label)
    }

    @Serializable
    data class Due(
        val id: String,
        val due: String,
    ) : Change {
        override val call get() = "due"
        override val args get() = mapOf("id" to id, "due" to due)
    }

    @Serializable
    data class Move(
        val id: String,
        val other: String,
        val before: Boolean,
    ) : Change {
        override val call get() = "move"
        override val args get() = mapOf("id" to id, (if (before) "before" else "after") to other)
    }

    @Serializable
    data class Level(
        val level: String,
    ) : Change {
        override val call get() = "auto"
        override val sure get() = level == OFF
        override val args get() = mapOf("level" to level) + (if (sure) mapOf("sure" to "1") else emptyMap())
    }

    @Serializable
    data class Preset(
        val preset: String,
    ) : Change {
        override val call get() = "usage"
        override val args get() = mapOf("preset" to preset)
    }

    /** [by] is the last refill of the ticked plans as he saw it, [until] his own end ("0": each plan's own refill). */
    @Serializable
    data class UseAll(
        val plans: List<String>,
        val by: Long,
        val until: String?,
    ) : Change {
        override val call get() = "usage"
        override val sure get() = true
        override val args
            get() =
                mapOf("preset" to "all", "plans" to plans.joinToString(","), "by" to by.toString(), "sure" to "1") +
                    (if (until == null) emptyMap() else mapOf("until" to until))
    }

    @Serializable
    data class Keep(
        val plan: String,
        val window: String,
        val keep: Int,
    ) : Change {
        override val call get() = "usage"
        override val args get() = mapOf("plan" to plan, "window" to window, "keep" to keep.toString())
    }

    @Serializable
    data class Used(
        val plan: String,
        val used: Boolean,
    ) : Change {
        override val call get() = "usage"
        override val args get() = mapOf("plan" to plan, "used" to digit(used))
    }

    @Serializable
    data class Order(
        val role: String,
        val order: List<String>,
    ) : Change {
        override val call get() = "roles"
        override val args get() = mapOf("role" to role, "order" to order.joinToString(","))
    }

    @Serializable
    data class Effort(
        val role: String,
        val ai: String,
        val effort: String,
    ) : Change {
        override val call get() = "roles"
        override val args get() = mapOf("role" to role, "ai" to ai, "effort" to effort)
    }

    @Serializable
    data object Defaults : Change {
        override val call get() = "roles"
        override val args get() = mapOf("reset" to "1")
    }

    @Serializable
    data class Asleep(
        val until: String,
        val pause: Boolean?,
    ) : Change {
        override val call get() = "sleep"
        override val args
            get() =
                mapOf("on" to "1", "until" to until) +
                    (if (pause == null) emptyMap() else mapOf("pause" to digit(pause)))
    }

    @Serializable
    data object Awake : Change {
        override val call get() = "sleep"
        override val args get() = mapOf("on" to "0")
    }

    @Serializable
    data class Idea(
        val text: String,
        val label: String?,
        val due: String?,
    ) : Change {
        override val call get() = "idea"
        override val args
            get() = listOfNotNull("text" to text, label?.let { "label" to it }, due?.let { "due" to it }).toMap()
    }

    @Serializable
    data class Switch(
        val id: String,
        val on: Boolean,
    ) : Change {
        override val call get() = "switch"
        override val args get() = mapOf("id" to id, "on" to digit(on))
    }

    /** Uses a saved refill. [press] stays empty until it is sent: [Guesses.start] fills in the one of this press. */
    @Serializable
    data class Reset(
        val account: String,
        val press: String = "",
    ) : Change {
        override val call get() = "reset"
        override val sure get() = true
        override val args get() = mapOf("account" to account, "press" to press, "sure" to "1")
    }

    /** Answers a Needs you row. [undoable] is true for box taps and false for notification buttons. */
    @Serializable
    data class Answer(
        val id: String,
        val answer: String,
        val who: String = "",
        val undoable: Boolean = false,
    ) : Change {
        override val call get() = "answer"
        override val args get() = mapOf("id" to id, "answer" to answer)
    }

    /** Asks the desk to calm the server down. No Undo. */
    @Serializable
    data object Calm : Change {
        override val call get() = "calm"
        override val args get() = emptyMap<String, String>()
    }
}

private fun digit(on: Boolean) = if (on) "1" else "0"

/** True when the door answers with the whole list, and so takes his filters. */
val Change.lists: Boolean
    get() = this !is Change.Switch && this !is Change.Reset && this !is Change.Answer && this !is Change.Calm

fun Change.with(choices: Choices): Call = Call(call, if (lists) choices.args() + args else args)

/** What to read again when it isn't known whether the change was made. */
val Change.feeds: List<Feed>
    get() =
        when {
            this is Change.Answer -> listOf(Feed.NEEDS)
            this is Change.Calm -> listOf(Feed.DESK)
            !lists -> listOf(Feed.DESK)
            altersDesk -> listOf(Feed.TASKS, Feed.DESK)
            else -> listOf(Feed.TASKS)
        }

/** True when the Desk widget shows something of it that the change's own answer lacks: accounts, jobs, or load. */
val Change.altersDesk: Boolean get() = call in setOf("usage", "roles", "reset", "calm")
