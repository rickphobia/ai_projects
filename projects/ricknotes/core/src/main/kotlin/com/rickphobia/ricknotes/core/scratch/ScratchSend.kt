package com.rickphobia.ricknotes.core.scratch

/** Each choice is a complete send. Only Done can carry Confidence. All but [ASK] are answers. */
enum class ScratchSend(
    val confidence: Int? = null,
) {
    GUESS(GUESS_PERCENT),
    UNSURE(UNSURE_PERCENT),
    FAIRLY_SURE(FAIRLY_SURE_PERCENT),
    SURE(SURE_PERCENT),
    SKIP,
    STUCK,

    /** The student's own question. It never counts as an answer: not for Next, and not for which page gives way. */
    ASK,
    ;

    val kind: String
        get() =
            when (this) {
                STUCK -> "stuck"
                ASK -> ASK_KIND
                else -> "done"
            }
}

/** A Send whose marker is on disk: the Question as it was at the tap, and the marker's [timestamp]. */
class SentQuestion(
    val question: Question,
    val choice: ScratchSend,
    val timestamp: Long,
)

internal const val ASK_KIND = "ask"

private const val GUESS_PERCENT = 25
private const val UNSURE_PERCENT = 50
private const val FAIRLY_SURE_PERCENT = 75
private const val SURE_PERCENT = 100
