package com.rickphobia.deskwidget

private const val MAX_ANSWER_LENGTH = 2000
private const val MAX_ANSWER_JSON_CHARS = 6000
private const val MAX_CALL_BYTES = 8000
private const val ANSWER_LINES = 2
private const val GONE = "Nothing waits here any more."

internal fun needsBox(
    id: String,
    facts: Facts,
): Sheet {
    val need =
        facts.needs?.rows?.firstOrNull { it.id == id }
            ?: return Sheet("Needs you", listOf(Words(if (facts.needs != null) GONE else NOTHING, Tone.SOFT)))
    val target = jump(need, facts.tasks.cards)
    val title = need.title.ifBlank { need.card.ifBlank { "Needs you" } }
    val status = needStatus(need)
    val sending = need.state == "sending"
    val canAnswer = need.can == "answer" && need.questions.isNotEmpty()
    val tone = if (need.state == "failed" || need.state == "unsure") Tone.WARN else Tone.SOFT
    val items =
        buildList {
            said(need.error, Tone.WARN)?.let(::add)
            val meta = line(need.card, status, need.where)
            if (meta.isNotBlank()) add(Words(meta, tone))
            if (canAnswer) {
                addAll(answerItems(need, facts.draft, sending))
            } else {
                need.questions.forEach { q -> said(q.text, Tone.PLAIN)?.let(::add) }
            }
            if (target != null) {
                val label = if (target is Jump.Card) "Open card" else "Open the chat"
                add(Pick(label, Tap.Jump(target)))
            }
        }
    return Sheet(title, items)
}

private data class QuestionBlock(
    val items: List<Item>,
    val reply: NeedReply?,
    val tooLong: Boolean,
    val hasTyped: Boolean,
)

private data class AnswerScope(
    val need: Need,
    val draft: Draft,
    val current: NeedDraft,
    val sending: Boolean,
    val singleOnePick: Boolean,
)

private fun answerItems(
    need: Need,
    draft: Draft,
    sending: Boolean,
): List<Item> {
    val scope =
        AnswerScope(
            need = need,
            draft = draft,
            current = draft.answers[need.id] ?: NeedDraft(),
            sending = sending,
            singleOnePick = need.questions.size == 1 && !need.questions.single().many,
        )
    val blocks = need.questions.mapIndexed { qIndex, question -> questionBlock(scope, qIndex, question) }
    return blocks.flatMap { it.items } + answerWarningsAndSend(scope, blocks)
}

private fun answerWarningsAndSend(
    scope: AnswerScope,
    blocks: List<QuestionBlock>,
): List<Item> {
    val tooLong = blocks.any { it.tooLong }
    val replies = blocks.mapNotNull { it.reply }
    val candidate =
        if (!tooLong && replies.size == scope.need.questions.size) buildAnswer(scope.need, replies) else null
    val overSize = candidate != null && !answerFits(candidate)
    val warnings =
        listOfNotNull(
            Words("Too long: at most $MAX_ANSWER_LENGTH characters.", Tone.WARN).takeIf { tooLong },
            Words("Too long: shorten your answer.", Tone.WARN).takeIf { overSize },
        )
    val send =
        sendItem(
            scope = scope,
            hasTyped = blocks.any { it.hasTyped },
            hasWarning = warnings.isNotEmpty(),
            candidate = if (overSize) null else candidate,
        )
    return warnings + listOfNotNull(send)
}

private fun sendItem(
    scope: AnswerScope,
    hasTyped: Boolean,
    hasWarning: Boolean,
    candidate: Change.Answer?,
): Pick? {
    val showSend = !scope.singleOnePick || hasTyped || hasWarning
    val ready = if (scope.sending) null else candidate
    return if (showSend) Pick("Send", ready?.let(Tap::Send)) else null
}

private fun questionBlock(
    scope: AnswerScope,
    qIndex: Int,
    question: NeedQuestion,
): QuestionBlock {
    val picked = scope.current.picks[qIndex].orEmpty()
    val typed = scope.current.texts[qIndex].orEmpty()
    val cleanTyped = cleanAnswer(typed)
    val tooLong = cleanTyped.codePointCount(0, cleanTyped.length) > MAX_ANSWER_LENGTH
    val items =
        buildList {
            if (question.text.isNotBlank()) add(Header(question.text))
            question.options.forEachIndexed { oIndex, option ->
                val tap =
                    when {
                        scope.sending -> {
                            null
                        }

                        scope.singleOnePick -> {
                            Tap.Send(buildAnswer(scope.need, listOf(NeedReply.Picks(listOf(oIndex)))))
                        }

                        else -> {
                            Tap.Write(toggleOption(scope.draft, scope.need.id, qIndex, oIndex, question.many))
                        }
                    }
                add(
                    Pick(
                        name = option.label.ifBlank { UNKNOWN },
                        tap = tap,
                        on = oIndex in picked,
                        note = option.note.takeIf(String::isNotBlank),
                    ),
                )
            }
            add(Field("Type an answer", typed, ANSWER_LINES) { updateText(scope.draft, scope.need.id, qIndex, it) })
        }
    val reply =
        when {
            cleanTyped.isNotEmpty() && !tooLong -> NeedReply.Text(cleanTyped)
            cleanTyped.isEmpty() && picked.isNotEmpty() -> NeedReply.Picks(picked)
            else -> null
        }
    return QuestionBlock(items, reply, tooLong, cleanTyped.isNotEmpty())
}

private fun cleanAnswer(text: String): String = text.filterNot { it.isISOControl() && it !in "\n\r\t" }.trim()

private fun answerFits(change: Change.Answer): Boolean =
    change.answer.length <= MAX_ANSWER_JSON_CHARS && change.with(Choices()).body().size <= MAX_CALL_BYTES

private fun buildAnswer(
    need: Need,
    replies: List<NeedReply>,
): Change.Answer = Change.Answer(need.id, needAnswerJson(replies), need.ai, undoable = true)

private fun toggleOption(
    draft: Draft,
    needId: String,
    qIndex: Int,
    oIndex: Int,
    many: Boolean,
): Draft {
    val current = draft.answers[needId] ?: NeedDraft()
    val existing = current.picks[qIndex].orEmpty()
    val nextPicks =
        when {
            !many -> listOf(oIndex)
            oIndex in existing -> existing - oIndex
            else -> (existing + oIndex).sorted()
        }
    val next =
        current.copy(
            picks = current.picks + (qIndex to nextPicks),
            texts = current.texts - qIndex,
        )
    return draft.copy(answers = draft.answers + (needId to next))
}

private fun updateText(
    draft: Draft,
    needId: String,
    qIndex: Int,
    text: String,
): Draft {
    val current = draft.answers[needId] ?: NeedDraft()
    val nextTexts = if (text.isEmpty()) current.texts - qIndex else current.texts + (qIndex to text)
    val nextPicks = if (text.isNotBlank()) current.picks - qIndex else current.picks
    val next = current.copy(picks = nextPicks, texts = nextTexts)
    return draft.copy(answers = draft.answers + (needId to next))
}
