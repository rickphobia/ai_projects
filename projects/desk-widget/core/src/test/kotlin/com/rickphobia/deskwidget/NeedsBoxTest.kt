package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeedsBoxTest {
    private val oneQuestion =
        json.decodeFromString<Need>(
            """{"id":"1111111111111111","ai":"Claude","title":"Deploy now?","card":"OR-10","since":100,""" +
                """"questions":[{"text":"Ship version 2?","options":[""" +
                """{"label":"Yes","note":"goes live"},{"label":"No","note":"wait"}],"many":false}],""" +
                """"can":"answer","chat":"session_AbCdEf123456","where":"main","state":"","error":"","ring":true}""",
        )

    private val multiQuestion =
        json.decodeFromString<Need>(
            """{"id":"2222222222222222","ai":"Gemini","title":"Two checks","card":"","since":100,""" +
                """"questions":[""" +
                """{"text":"Choose targets","options":[{"label":"A"},{"label":"B"}],"many":true},""" +
                """{"text":"When?","options":[{"label":"Now"},{"label":"Later"}],"many":false}],""" +
                """"can":"answer","chat":"","where":"second account","state":"","error":"","ring":true}""",
        )

    private val openOnly =
        oneQuestion.copy(
            id = "3333333333333333",
            can = "open",
            error = "Needs your keyboard.",
        )

    @Test
    fun singleQuestionSinglePickTapsSendImmediately() {
        val box = sheet(Box(Kind.NEEDS, oneQuestion.id), Facts(needs = Answer(rows = listOf(oneQuestion)), now = noon))
        assertEquals("Deploy now?", box.title)
        val yes = box.pick("Yes")
        assertEquals("goes live", yes.note)
        assertEquals(
            Change.Answer(oneQuestion.id, """[{"pick":[0]}]""", "Claude", undoable = true),
            (yes.tap as Tap.Send).change,
        )
        assertEquals(
            Tap.Jump(Jump.Web("https://claude.ai/code/session_AbCdEf123456")),
            box.pick("Open the chat").tap,
        )
        assertNull("no Send until typed", box.picks().firstOrNull { it.name == "Send" })
    }

    @Test
    fun singleQuestionTypedAnswerUsesSendAndValidatesLength() {
        val draft = Draft(answers = mapOf(oneQuestion.id to NeedDraft(texts = mapOf(0 to "wait until Friday"))))
        val box =
            sheet(
                Box(Kind.NEEDS, oneQuestion.id),
                Facts(needs = Answer(rows = listOf(oneQuestion)), draft = draft, now = noon),
            )
        assertEquals(
            Change.Answer(oneQuestion.id, """[{"text":"wait until Friday"}]""", "Claude", undoable = true),
            box.sends("Send"),
        )
        val tooLong = Draft(answers = mapOf(oneQuestion.id to NeedDraft(texts = mapOf(0 to "x".repeat(2001)))))
        val badBox =
            sheet(
                Box(Kind.NEEDS, oneQuestion.id),
                Facts(needs = Answer(rows = listOf(oneQuestion)), draft = tooLong, now = noon),
            )
        assertNull(badBox.pick("Send").tap)
        assertTrue(badBox.words().any { "2000" in it })
    }

    @Test
    fun multiQuestionAndManyRequireAllAnsweredThenSend() {
        val baseFacts = Facts(needs = Answer(rows = listOf(multiQuestion)), now = noon)
        val initial = sheet(Box(Kind.NEEDS, multiQuestion.id), baseFacts)
        assertTrue(initial.words().any { "second account" in it })
        assertNull("incomplete", initial.pick("Send").tap)

        val pickedA = (initial.pick("A").tap as Tap.Write).draft
        val pickedAB =
            (sheet(Box(Kind.NEEDS, multiQuestion.id), baseFacts.copy(draft = pickedA)).pick("B").tap as Tap.Write).draft
        val partial = sheet(Box(Kind.NEEDS, multiQuestion.id), baseFacts.copy(draft = pickedAB))
        assertNull("second question unanswered", partial.pick("Send").tap)

        val pickedBoth = (partial.pick("Later").tap as Tap.Write).draft
        val ready = sheet(Box(Kind.NEEDS, multiQuestion.id), baseFacts.copy(draft = pickedBoth))
        assertEquals(
            Change.Answer(multiQuestion.id, """[{"pick":[0,1]},{"pick":[1]}]""", "Gemini", undoable = true),
            ready.sends("Send"),
        )
        assertEquals(Tap.Jump(Jump.Web("https://antigravity.google.com")), ready.pick("Open the chat").tap)
    }

    @Test
    fun openOnlyAndErrorOnTopAndDraftKept() {
        val box = sheet(Box(Kind.NEEDS, openOnly.id), Facts(needs = Answer(rows = listOf(openOnly)), now = noon))
        assertEquals("Needs your keyboard.", box.words().first())
        assertEquals(listOf("Open the chat"), box.picks().map { it.name })

        val draft = Draft(answers = mapOf(oneQuestion.id to NeedDraft(texts = mapOf(0 to "draft text"))))
        assertEquals(draft, draft.sent(Change.Answer("other-id", """[{"text":"x"}]""")))
        assertEquals(draft, draft.sent(Change.Answer(oneQuestion.id, """[{"text":"draft text"}]""")))
    }

    @Test
    fun typedDraftStaysThroughSendingAndCanBeResentAfterFailure() {
        val text = "wait until Friday"
        val draft = Draft(answers = mapOf(oneQuestion.id to NeedDraft(texts = mapOf(0 to text))))
        val open =
            sheet(
                Box(Kind.NEEDS, oneQuestion.id),
                Facts(needs = Answer(rows = listOf(oneQuestion)), draft = draft, now = noon),
            )
        val expected = Change.Answer(oneQuestion.id, """[{"text":"wait until Friday"}]""", "Claude", undoable = true)
        assertEquals(expected, open.sends("Send"))
        assertEquals(
            text,
            open.items
                .filterIsInstance<Field>()
                .single()
                .value,
        )

        val accepted = draft.sent(expected)
        val sending = oneQuestion.copy(state = "sending")
        val sendingBox =
            sheet(
                Box(Kind.NEEDS, sending.id),
                Facts(needs = Answer(rows = listOf(sending)), draft = accepted, now = noon),
            )
        assertEquals(
            text,
            sendingBox.items
                .filterIsInstance<Field>()
                .single()
                .value,
        )
        assertNull(sendingBox.pick("Send").tap)
        assertNull(sendingBox.pick("Yes").tap)
        assertNull(sendingBox.pick("No").tap)

        val failed = oneQuestion.copy(state = "failed", error = "Delivery failed.")
        val failedBox =
            sheet(
                Box(Kind.NEEDS, failed.id),
                Facts(needs = Answer(rows = listOf(failed)), draft = accepted, now = noon),
            )
        assertEquals(
            text,
            failedBox.items
                .filterIsInstance<Field>()
                .single()
                .value,
        )
        assertEquals(expected, failedBox.sends("Send"))
    }

    @Test
    fun missingOrSendingRowBehavesSafely() {
        val gone = sheet(Box(Kind.NEEDS, "0000000000000000"), Facts(needs = Answer(), now = noon))
        assertEquals(listOf("Nothing waits here any more."), gone.words())

        val neverLoaded = sheet(Box(Kind.NEEDS, "0000000000000000"), Facts(needs = null, now = noon))
        assertEquals(listOf(NOTHING), neverLoaded.words())

        val sending = oneQuestion.copy(state = "sending")
        val box = sheet(Box(Kind.NEEDS, sending.id), Facts(needs = Answer(rows = listOf(sending)), now = noon))
        assertTrue(box.words().any { "sending" in it.lowercase() })
        assertNull(box.pick("Yes").tap)
        assertEquals(
            Tap.Jump(Jump.Web("https://claude.ai/code/session_AbCdEf123456")),
            box.pick("Open the chat").tap,
        )
    }

    @Test
    fun answerOverJsonCharsOrUtf8BytesIsRefusedWithShortenMessage() {
        // 2000 emojis pass per-question limit (2000 code points) but exceed 8000 UTF-8 call bytes with JSON wrapper.
        val emojis = "\uD83D\uDE00".repeat(2000)
        val emojiDraft = Draft(answers = mapOf(oneQuestion.id to NeedDraft(texts = mapOf(0 to emojis))))
        val emojiBox =
            sheet(
                Box(Kind.NEEDS, oneQuestion.id),
                Facts(needs = Answer(rows = listOf(oneQuestion)), draft = emojiDraft, now = noon),
            )
        assertNull(emojiBox.pick("Send").tap)
        assertTrue(emojiBox.words().any { it == "Too long: shorten your answer." })

        // Four questions each under 2000 chars, together over 6000 JSON chars.
        val fourQ =
            oneQuestion.copy(
                id = "4444444444444444",
                questions = List(4) { i -> NeedQuestion("Q$i", emptyList(), many = false) },
            )
        val bigText = "a".repeat(1600)
        val multiDraft =
            Draft(
                answers = mapOf(fourQ.id to NeedDraft(texts = (0..3).associateWith { bigText })),
            )
        val multiBox =
            sheet(
                Box(Kind.NEEDS, fourQ.id),
                Facts(needs = Answer(rows = listOf(fourQ)), draft = multiDraft, now = noon),
            )
        assertNull(multiBox.pick("Send").tap)
        assertTrue(multiBox.words().any { it == "Too long: shorten your answer." })
    }
}
