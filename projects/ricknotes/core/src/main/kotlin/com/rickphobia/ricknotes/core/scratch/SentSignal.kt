package com.rickphobia.ricknotes.core.scratch

import java.io.IOException

/** A Next tells the waiting study chat to go on. The kinds are named as those in [ScratchSend]. */
const val NEXT = "next"

/** Tells the study chat to wrap up. */
const val STOP = "stop"

/** Tells it that a break began. */
const val REST = "rest"

/** Tells it that the student is back from the break. */
const val BACK = "back"

/** One of the four above, which take no writing along. Its marker is on disk under [timestamp]. */
class SentSignal(
    val kind: String,
    /** The Question on the screen at the tap, when there was one. */
    val questionId: Int?,
    /** The timestamp of the Send or Ask to read first, or of the Rest that a Back ends. */
    val after: Long?,
    val timestamp: Long,
    /** How long a Rest is to last. */
    val minutes: Int? = null,
)

/** What a tap on Next or Stop does with the writing on the page showing. */
enum class GoOn {
    /** Nothing on it is unsent. A Send made just before is still to be read first. */
    DIRECTLY,

    /** It was sent a moment ago, for this tap. If that failed this one stays here too. */
    SENT_FIRST,

    /** It stays on its page, unsent. */
    SKIPPED,
}

/** The answer a Next or Stop was to follow couldn't be sent, so it would have been skipped. */
class AnswerNotSent : IOException("the Send before this failed")
