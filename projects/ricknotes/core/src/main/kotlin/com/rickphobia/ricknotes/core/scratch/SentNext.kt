package com.rickphobia.ricknotes.core.scratch

import java.io.IOException

/** A Next tells the waiting study chat to go on. This one's marker is on disk under [timestamp]. */
class SentNext(
    /** The Question on the screen at the tap, when there was one. */
    val questionId: Int?,
    /** The timestamp of the Send or Ask to read first. */
    val after: Long?,
    val timestamp: Long,
)

/** What a tap on Next does with the writing on the page showing. */
enum class GoOn {
    /** Nothing on it is unsent. A Send made just before is still to be read first. */
    DIRECTLY,

    /** It was sent a moment ago, for this Next. If that failed the Next stays here. */
    SENT_FIRST,

    /** It stays on its page, unsent. */
    SKIPPED,
}

/** The answer a Next was to follow couldn't be sent, so going on would have skipped it. */
class AnswerNotSent : IOException("the Send before this Next failed")
