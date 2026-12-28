package com.rickphobia.ricknotes.core.scratch

import kotlinx.serialization.Serializable

/** What names one tap to the receiver: its marker's [kind] and [timestamp]. */
data class TapKey(
    val kind: String,
    val timestamp: Long,
)

/** How far a tap got, as far as the app itself can tell. */
enum class SendWay {
    /** The marker is on disk and the request is on its way. */
    SENDING,

    /** The receiver has it. */
    SENT,

    /** The receiver couldn't be reached, so the folder sync brings the marker. */
    BY_SYNC,

    /** The page is too big for the receiver, so the folder sync brings it. */
    TOO_BIG,

    /** Only the marker is known of: there is no receiver, or the app was stopped while sending. */
    SAVED,

    /** There is no marker, so it goes nowhere. */
    FAILED,
}

/**
 * One Done, Stuck, Next, Ask, Start, Stop or Back whose answer the student waits for. A page's Ask
 * has a [pageNumber] instead of a Question; an AI panel item's Ask has [about].
 */
@Serializable
data class Awaited(
    val kind: String,
    val timestamp: Long,
    val questionId: Int?,
    val pageNumber: Int?,
    val way: SendWay,
    /** The newest Reply to the Question that is no answer to this one. */
    val replyBefore: Int = NONE,
    /** The newest Lesson or asked question that is no answer to this one. */
    val itemBefore: Long = 0,
    /** The student tapped its line away. It still counts when an item comes that answers only one. */
    val isHidden: Boolean = false,
    val about: ItemAbout? = null,
) {
    val key: TapKey get() = TapKey(kind, timestamp)
    val isAsk: Boolean get() = kind == ASK_KIND
    val isNext: Boolean get() = kind == NEXT
    val isStart: Boolean get() = kind == START
    internal val isStop: Boolean get() = kind == STOP

    /** Whether the study chat goes on to something of its own for it: a question or a Lesson. */
    internal val goesOn: Boolean get() = isNext || isStart || kind == BACK

    /** Whether a Lesson can answer it. The last one of a session answers a Stop. */
    internal val getsLesson: Boolean get() = goesOn || isAsk || isStop

    /** Whether an answer can still come. */
    val waits: Boolean get() = way != SendWay.FAILED

    internal fun isLike(other: Awaited) =
        signal == other.signal &&
            questionId == other.questionId &&
            pageNumber == other.pageNumber &&
            about == other.about

    private val signal: String? get() = kind.takeIf { it in setOf(NEXT, STOP, BACK) }

    companion object {
        internal const val NONE = -1

        fun of(
            sent: SentQuestion,
            way: SendWay,
        ) = Awaited(sent.choice.kind, sent.timestamp, sent.question.id, null, way)

        fun of(
            sent: SentAsk,
            way: SendWay,
        ) = Awaited(ASK_KIND, sent.timestamp, null, sent.ask.pageNumber, way)

        fun of(
            sent: SentItemAsk,
            way: SendWay,
        ) = Awaited(ASK_KIND, sent.timestamp, null, null, way, about = sent.ask.about)

        fun of(
            signal: SentSignal,
            way: SendWay,
        ) = Awaited(signal.kind, signal.timestamp, null, null, way)

        /** A Start the receiver has. It leaves no marker, so before that nothing waits. */
        fun start(timestamp: Long) = Awaited(START, timestamp, null, null, SendWay.SENT)
    }
}

/** What the study chat has written so far: the number of the newest Reply to each Question, and the rest by time. */
internal class ItemsHere(
    val replies: Map<Int, Int>,
    val asked: List<Long>,
    val lessons: List<Long>,
) {
    val newest: Long get() = maxOf(asked.maxOrNull() ?: 0, lessons.maxOrNull() ?: 0)
}

/** Those still waiting now that the items [here] have come. No clocks are compared: the computer's can differ. */
internal fun List<Awaited>.stillWaiting(here: ItemsHere): List<Awaited> {
    val unanswered =
        filterNot { tap ->
            val reply = tap.questionId?.let(here.replies::get)
            val question = tap.goesOn && here.asked.any { it > tap.itemBefore }
            tap.waits && (question || (reply != null && reply > tap.replyBefore))
        }
    return here.lessons.sorted().fold(unanswered, List<Awaited>::afterLesson)
}

// A Lesson that answers an Ask isn't what a Next asked for, and the chat takes them in their order. So
// of the two only the older is answered. One Lesson does for several Nexts.
private fun List<Awaited>.afterLesson(lesson: Long): List<Awaited> {
    val open = filter { it.waits && it.getsLesson && lesson > it.itemBefore }
    val oldest = open.minByOrNull { it.timestamp } ?: return this
    return mapNotNull { tap ->
        when {
            tap !in open -> tap
            tap == oldest || (oldest.goesOn && tap.goesOn) -> null
            else -> tap.copy(itemBefore = lesson)
        }
    }
}

/**
 * The receiver is handing over [replies], by Question, and says in the same answer how its [sends]
 * stand. Of several waiting on one Question, those it still calls received aren't answered by that Reply.
 */
internal fun List<Awaited>.notAnsweredBy(
    replies: Map<Int, Int>,
    sends: Map<TapKey, TapState>,
): List<Awaited> {
    val several = filter { it.waits && it.questionId in replies }.groupBy { it.questionId }.filterValues { it.size > 1 }
    return map { tap ->
        val reply = replies[tap.questionId]?.takeIf { tap.questionId in several }
        val staysOpen = reply != null && tap.waits && sends[tap.key] == TapState.RECEIVED
        if (staysOpen) tap.copy(replyBefore = maxOf(tap.replyBefore, checkNotNull(reply))) else tap
    }
}
