package com.rickphobia.ricknotes.core.scratch

/** What the line under the writing says about a tap. Only the [isMoving] ones show the moving sign. */
enum class Waiting(
    val isMoving: Boolean = false,
) {
    NOT_SENT,
    SENDING(isMoving = true),
    UNREACHABLE,
    NO_CHAT,
    NO_REPLY,
    WORKING(isMoving = true),
    BY_SYNC(isMoving = true),
    TOO_BIG(isMoving = true),
    SAVED(isMoving = true),
    SENT(isMoving = true),
}

/** The line about [tap], [minutes] after it, with [more] others waiting behind it. */
data class WaitingLine(
    val tap: TapKey,
    val questionId: Int?,
    val pageNumber: Int?,
    val says: Waiting,
    val minutes: Long,
    val more: Int,
    val about: ItemAbout? = null,
)

/** What to say about this tap, [ageMs] old. The receiver last told its [state], and has been silent for [silentMs]. */
internal fun Awaited.says(
    state: TapState?,
    ageMs: Long,
    silentMs: Long,
): Waiting =
    when {
        way == SendWay.FAILED -> Waiting.NOT_SENT

        way == SendWay.SENDING -> Waiting.SENDING

        way == SendWay.SENT && silentMs >= SILENT_MS -> Waiting.UNREACHABLE

        state == TapState.NO_CHAT -> Waiting.NO_CHAT

        // Also while a chat works on it: one that runs may have forgotten it.
        ageMs >= NO_REPLY_MS -> Waiting.NO_REPLY

        state == TapState.WORKING -> Waiting.WORKING

        way == SendWay.BY_SYNC -> Waiting.BY_SYNC

        way == SendWay.TOO_BIG -> Waiting.TOO_BIG

        way == SendWay.SAVED -> Waiting.SAVED

        else -> Waiting.SENT
    }

private const val SILENT_MS = 60_000L
private const val NO_REPLY_MS = 10 * 60_000L
