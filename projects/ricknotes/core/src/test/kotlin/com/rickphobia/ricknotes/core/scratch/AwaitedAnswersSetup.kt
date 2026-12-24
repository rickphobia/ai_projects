package com.rickphobia.ricknotes.core.scratch

import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File

internal const val TAP_MS = 1_766_400_000_000

/** One Document's taps, with the study chat, the receiver and the clock played by the test. */
abstract class AwaitedAnswersSetup {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Week 1.pdf").toPath() }
    internal val received by lazy { ReceivedItems(temp.root.toPath().resolve("private"), pdf) }
    internal val troubles = mutableListOf<Exception>()
    internal var nowMs = TAP_MS
    internal lateinit var answers: AwaitedAnswers

    @Before
    fun open() {
        answers = start()
    }

    private fun start() = AwaitedAnswers(pdf, received, { nowMs }, troubles::add)

    internal fun restart() {
        answers = start()
        answers.look()
    }

    internal fun tap(
        kind: String,
        questionId: Int? = null,
        way: SendWay = SendWay.SENT,
        pageNumber: Int? = null,
    ): TapKey {
        nowMs++
        val tap = Awaited(kind, nowMs, questionId, pageNumber, SendWay.SENDING)
        answers.tapped(tap)
        if (way != SendWay.SENDING) answers.went(tap.key, way)
        return tap.key
    }

    internal fun arrive(
        folder: String,
        name: String,
        direct: Boolean = false,
    ) {
        val root = if (direct) received.replies.parent.toFile() else File(temp.root, "Week 1.pdf.scratch")
        File(root, folder).run {
            mkdirs()
            File(this, "$name.md").writeText("words")
        }
    }

    internal fun says(): Waiting? {
        answers.look()
        return answers.line()?.says
    }

    internal fun shown(): TapKey? {
        answers.look()
        return answers.line()?.tap
    }

    internal fun tell(
        vararg states: Pair<TapKey, TapState>,
        replies: Map<Int, Int> = emptyMap(),
    ) {
        answers.coming(replies, states.toMap())
        replies.forEach { (question, number) -> arrive("replies", "$question-$number", direct = true) }
        answers.answered(states.toMap())
    }
}
