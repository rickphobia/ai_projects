package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.PageRect

/** Each choice is a complete send. Only Done can carry Confidence. */
enum class ScratchSend(
    val confidence: Int? = null,
) {
    GUESS(GUESS_PERCENT),
    UNSURE(UNSURE_PERCENT),
    FAIRLY_SURE(FAIRLY_SURE_PERCENT),
    SURE(SURE_PERCENT),
    SKIP,
    STUCK,

    /**
     * What is on the page when the student stops. The chat marks it, but it is no finished answer: the
     * Question stays open here, and can be sent as a Done later.
     */
    UNFINISHED,

    /** The student's own question. It never counts as an answer: not for Next, and not for which page gives way. */
    ASK,
    ;

    val isUnfinished: Boolean get() = this == UNFINISHED

    /** Whether the Question counts as answered by it. */
    val isAnswer: Boolean get() = this != ASK && !isUnfinished

    val kind: String
        get() =
            when (this) {
                STUCK -> "stuck"
                ASK -> ASK_KIND
                else -> "done"
            }
}

/**
 * A Send whose marker is on disk: the Question as it was at the tap (or pen lift), the marker's
 * [timestamp], and for a circled Ask its [boxPt] on that frozen page.
 */
class SentQuestion(
    val question: Question,
    val choice: ScratchSend,
    val timestamp: Long,
    val boxPt: PageRect? = null,
) {
    val circled: Boolean get() = boxPt != null
}

internal const val ASK_KIND = "ask"

private const val GUESS_PERCENT = 25
private const val UNSURE_PERCENT = 50
private const val FAIRLY_SURE_PERCENT = 75
private const val SURE_PERCENT = 100
