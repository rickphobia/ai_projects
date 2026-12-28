package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeedsTest {
    private val sampleNeed =
        """{"id":"0123456789abcdef","ai":"Codex","title":"Pick a path","card":"OR-24","since":1798380000.5,""" +
            """"questions":[{"text":"Which way?","options":[{"label":"Left","note":"fast"},""" +
            """{"label":"Right","note":"safe"}],"many":false}],""" +
            """"can":"answer","chat":"","where":"account two","state":"","error":"","ring":true}"""

    private val oldQueueJson =
        """{"total":"3 tasks","cards":[{"id":"C1","name":"OR-1","title":"One","part":0,"busy":"a chat is on it"}]}"""

    @Test
    fun oldDeskWithoutNewFieldsFallsBackCleanly() {
        val oldQueue = json.decodeFromString<Answer>(oldQueueJson)
        val view = tasks(oldQueue, done = false, needs = null)
        assertEquals(listOf("Working"), view.rows.filterIsInstance<Heading>().map { it.name })
        assertEquals(
            "",
            view.rows
                .filterIsInstance<Task>()
                .single()
                .detail,
        )
        val oldDesk =
            json.decodeFromString<Answer>(
                """{"load":{"texts":["2 of 4 builders · CPU 23% · memory 2.4 of 8.0 GB"]}}""",
            )
        val machine = load(oldDesk.load)
        assertEquals("2 of 4", machine.builders)
        assertEquals(23, machine.cpu)
        assertEquals("2.4 of 8.0 GB", machine.memory)
        assertFalse(machine.hot)
        assertTrue(machine.top.isEmpty())
        assertNull(oldDesk.load.busy)
    }

    @Test
    fun workingRowShowsWhoInsteadOfGenericText() {
        val queue =
            json.decodeFromString<Answer>(
                """{"cards":[""" +
                    """{"id":"C1","meta":"OR-1","part":0,"busy":"a chat is on it","who":"Claude"},""" +
                    """{"id":"C2","meta":"OR-2","part":0,"busy":"a chat is on it","who":"Codex"},""" +
                    """{"id":"C3","meta":"OR-3","part":0,"busy":"a chat is on it","who":"Gemini"},""" +
                    """{"id":"C4","meta":"OR-4","part":0,"busy":"a chat is on it","who":""},""" +
                    """{"id":"C5","meta":"OR-5","part":0,"who":"Claude"},""" +
                    """{"id":"C6","meta":"OR-6","part":1,"busy":"blocked","who":""}]}""",
            )
        val details = tasks(queue, done = false).rows.filterIsInstance<Task>().map { it.detail }
        assertEquals(
            listOf("OR-1 · Claude", "OR-2 · Codex", "OR-3 · Gemini", "OR-4", "OR-5 · Claude", "OR-6 · blocked"),
            details,
        )
    }

    @Test
    fun newLoadFieldsOverrideTextsAndFormatCpuBox() {
        val desk =
            json.decodeFromString<Answer>(
                """{"load":{"texts":["1 of 4 builders · CPU 10% · memory 1.0 of 8.0 GB"],""" +
                    """"cpu":88,"used":5.25,"total":8.0,"builders":6,"most":6,"busy":true,""" +
                    """"top":[{"name":"gradle","cores":3.5},{"name":"kotlin","cores":1.0}]}}""",
            )
        val machine = load(desk.load)
        assertEquals(88, machine.cpu)
        assertEquals("5.3 of 8.0 GB", machine.memory)
        assertEquals("6 of 6", machine.builders)
        assertTrue(machine.hot)
        assertEquals(2, machine.top.size)
        val busyBox = sheet(Box(Kind.CPU), Facts(desk = desk, now = noon))
        assertEquals("The server is busy", busyBox.title)
        assertTrue(busyBox.items.filterIsInstance<Header>().any { it.text == "Most of it:" })
        assertTrue(busyBox.words().any { it == "gradle · 3.5 cores" })
        assertTrue(busyBox.words().any { it == "kotlin · 1 core" })
        assertEquals(Change.Calm, busyBox.sends("Calm it down"))
        assertEquals(Pick("Calm it down", Tap.Send(Change.Calm)), busyBox.items.last())
        assertEquals(1, busyBox.picks().count { (it.tap as? Tap.Send)?.change == Change.Calm })
        assertFalse(Change.Calm.sure)
        val calm = desk.copy(load = desk.load.copy(busy = false))
        val calmBox = sheet(Box(Kind.CPU), Facts(desk = calm, now = noon))
        assertEquals("All calm", calmBox.title)
        assertFalse(calmBox.picks().any { it.name == "Calm it down" })
        assertEquals(Change.Calm, calmBox.sends("Look into it anyway"))
        assertEquals(Pick("Look into it anyway", Tap.Send(Change.Calm)), calmBox.items.last())
        assertEquals(1, calmBox.picks().count { (it.tap as? Tap.Send)?.change == Change.Calm })
        val hotFallback = Answer(load = Load(texts = listOf("6 of 6 builders · CPU 80% · memory 4.2 of 16.0 GB")))
        val hotBox = sheet(Box(Kind.CPU), Facts(desk = hotFallback, now = noon))
        assertEquals("Server", hotBox.title)
        assertEquals(Change.Calm, hotBox.sends("Calm it down"))
        assertEquals(Pick("Calm it down", Tap.Send(Change.Calm)), hotBox.items.last())
        assertEquals(1, hotBox.picks().count { (it.tap as? Tap.Send)?.change == Change.Calm })
        val quietFallback = Answer(load = Load(texts = listOf("1 of 4 builders · CPU 10% · memory 1.0 of 8.0 GB")))
        val quietBox = sheet(Box(Kind.CPU), Facts(desk = quietFallback, now = noon))
        assertEquals("Server", quietBox.title)
        assertEquals(Change.Calm, quietBox.sends("Look into it anyway"))
        assertEquals(Pick("Look into it anyway", Tap.Send(Change.Calm)), quietBox.items.last())
        assertEquals(1, quietBox.picks().count { (it.tap as? Tap.Send)?.change == Change.Calm })
    }

    @Test
    fun needsGroupShowsOnlyOnUnfilteredTodoTab() {
        val needs =
            json.decodeFromString<Answer>(
                """{"at":1798380000,"stale":false,"asleep":false,"rows":[$sampleNeed]}""",
            )
        val queue = json.decodeFromString<Answer>("""{"cards":[{"id":"C1","meta":"OR-1","part":1}]}""")
        val todo = tasks(queue, done = false, needs = needs)
        assertEquals(Heading("Needs you", "1"), todo.rows.first())
        val row = todo.rows[1] as NeedRow
        assertEquals("OR-24 · Codex waits", row.detail)
        assertFalse(row.warn)
        assertTrue(tasks(queue, done = true, needs = needs).rows.none { it is NeedRow })
        val filtered = queue.copy(filter = Option(on = true))
        assertTrue(tasks(filtered, done = false, needs = needs).rows.none { it is NeedRow })
        val sorted = queue.copy(sort = Sort(on = true))
        assertTrue(tasks(sorted, done = false, needs = needs).rows.none { it is NeedRow })
        assertTrue(tasks(queue, done = false, needs = Answer()).rows.none { it is NeedRow })
        assertTrue(tasks(queue, done = false, needs = null).rows.none { it is NeedRow })
    }

    @Test
    fun eachRowStateHasItsWordsAndTone() {
        val base = json.decodeFromString<Need>(sampleNeed)
        assertEquals("OR-24 · Codex waits", NeedRow(base).detail)
        assertFalse(NeedRow(base).warn)
        assertEquals("waits for you", NeedRow(base.copy(ai = "", card = "")).detail)
        assertEquals("OR-24 · waits for you", NeedRow(base.copy(ai = "")).detail)
        assertEquals("OR-24 · sending your answer", NeedRow(base.copy(state = "sending")).detail)
        assertFalse(NeedRow(base.copy(state = "sending")).warn)
        val failed = NeedRow(base.copy(state = "failed", error = "Chat closed."))
        assertEquals("OR-24 · failed", failed.detail)
        assertTrue(failed.warn)
        assertEquals("failed", failed.highlight)
        val unsure = NeedRow(base.copy(state = "unsure"))
        assertEquals("OR-24 · unsure", unsure.detail)
        assertTrue(unsure.warn)
        assertEquals("unsure", unsure.highlight)
    }

    @Test
    fun newCallsAndAnswerBodyMatchDoorProtocol() {
        val jsonList = needAnswerJson(listOf(NeedReply.Picks(listOf(2, 0)), NeedReply.Text("go ahead")))
        assertEquals("""[{"pick":[0,2]},{"text":"go ahead"}]""", jsonList)
        val change = Change.Answer("0123456789abcdef", jsonList, "Codex")
        assertEquals(
            """{"call":"answer","args":{"id":"0123456789abcdef",""" +
                """"answer":"[{\"pick\":[0,2]},{\"text\":\"go ahead\"}]"}}""",
            change.with(Choices(project = "ignored")).body().decodeToString(),
        )
        assertEquals("""{"call":"needs","args":{}}""", needsCall().body().decodeToString())
        assertEquals("""{"call":"calm","args":{}}""", calmCall().body().decodeToString())
        assertEquals(
            """{"call":"wake","args":{"endpoint":"https://push.invalid/t"}}""",
            wakeCall("https://push.invalid/t").body().decodeToString(),
        )
        assertEquals("""{"call":"wake","args":{"endpoint":""}}""", wakeCall("").body().decodeToString())
        assertEquals("""{"call":"test","args":{}}""", testCall().body().decodeToString())
        assertEquals(listOf(Feed.NEEDS), change.feeds)
        assertEquals(listOf(Feed.DESK), Change.Calm.feeds)
        assertTrue(Change.Calm.altersDesk)
        assertFalse(change.lists)
        assertFalse(Change.Calm.lists)
    }

    @Test
    fun jumpHandlesAllAisBadChatIdAndCards() {
        val base = json.decodeFromString<Need>(sampleNeed)
        assertEquals(
            Jump.Web("https://claude.ai/code/session_AbCdEf123456"),
            jump(base.copy(ai = "Claude", chat = "session_AbCdEf123456")),
        )
        assertEquals(
            Jump.Web("https://claude.ai/code"),
            jump(base.copy(ai = "Claude", chat = "session_short")),
        )
        assertEquals(
            Jump.Web("https://claude.ai/code"),
            jump(base.copy(ai = "Claude", chat = "session_AbCdEf123456/evil")),
        )
        assertEquals(
            Jump.Web("https://claude.ai/code"),
            jump(base.copy(ai = "Claude", chat = "other_AbCdEf123456")),
        )
        assertEquals(
            Jump.Web("https://claude.ai/code"),
            jump(base.copy(ai = "Claude", chat = "session_" + "a".repeat(61))),
        )
        assertEquals(
            Jump.App("com.openai.chatgpt", "https://chatgpt.com/codex"),
            jump(base.copy(ai = "Codex")),
        )
        assertEquals(
            Jump.Web("https://antigravity.google.com"),
            jump(base.copy(ai = "Gemini", where = "work account")),
        )
        val geminiInstance = "fb4ff9f2-2aaf-412c-86c0-c9c4279558e3-v2"
        val geminiConv = "ea7e4a9c-ee81-44fa-b5bb-fb86bb1c9a97"
        val geminiChat = "$geminiInstance/$geminiConv"
        assertEquals(
            Jump.Web("https://antigravity.google.com/remote/r/$geminiInstance/c/$geminiConv"),
            jump(base.copy(ai = "Gemini", chat = geminiChat)),
        )
        for (bad in listOf(
            "",
            "fb4ff9f2-2aaf-412c-86c0-c9c4279558e3/$geminiConv",
            "$geminiInstance/",
            geminiInstance,
            "$geminiChat/evil",
            "../$geminiChat",
            "$geminiInstance/../$geminiConv",
            "FB4FF9F2-2aaf-412c-86c0-c9c4279558e3-v2/$geminiConv",
            "$geminiInstance/ga7e4a9c-ee81-44fa-b5bb-fb86bb1c9a97",
            "$geminiChat?x=1",
        )) {
            assertEquals(
                "bad chat: $bad",
                Jump.Web("https://antigravity.google.com"),
                jump(base.copy(ai = "Gemini", chat = bad)),
            )
        }
        val cards = listOf(Card(id = "C24", name = "OR-24"))
        assertEquals(Jump.Card("C24"), jump(base.copy(ai = "", card = "OR-24"), cards))
        assertEquals(Jump.Card("OR-99"), jump(base.copy(ai = "", card = "OR-99"), cards))
        assertNull(jump(base.copy(ai = "", card = ""), cards))
    }

    @Test
    fun needsAnswerGuessMarksMatchingRowSending() {
        val row = json.decodeFromString<Need>(sampleNeed)
        val answer = Answer(rows = listOf(row))
        val guessed = answer.guess(Change.Answer(row.id, """[{"pick":[0]}]""", "Codex"))
        assertEquals("sending", guessed.rows.single().state)
        val other = answer.guess(Change.Answer("fedcba9876543210", """[{"pick":[0]}]""", "Codex"))
        assertEquals("", other.rows.single().state)
    }

    @Test
    fun stateHandlesNeedsFeedSeparatelyFromTasks() {
        val tasksSnap = Snapshot(Answer(total = "2 tasks"), loaded = 10)
        val needsAnswer =
            json.decodeFromString<Answer>("""{"at":20,"stale":false,"asleep":false,"rows":[$sampleNeed]}""")
        val state = State(tasks = tasksSnap)
        val afterLoad = checkNotNull(state.read(Feed.NEEDS, state, Reply(needsAnswer), 20))
        assertEquals(needsAnswer, afterLoad.needs.answer)
        assertNull(afterLoad.tasks.error)
        val updated = afterLoad.changed(Change.Answer("0123456789abcdef", """[{"pick":[0]}]"""), needsAnswer, 25)
        assertEquals(needsAnswer, updated.needs.answer)
        assertEquals(tasksSnap.answer, updated.tasks.answer)
        val refused = outcome(reply(409, """{"time":30,"error":"Already answered elsewhere."}""", 30))
        assertEquals(Outcome.Back("Already answered elsewhere.", true), refused)
    }

    @Test
    fun undoWorksInTimeTooLateAndWhenAppStopped() {
        val base = json.decodeFromString<Need>(sampleNeed)
        val answer = Change.Answer(base.id, """[{"pick":[0]}]""", "Codex", undoable = true)
        val label = undoLabel(base, listOf(NeedReply.Picks(listOf(0))))
        assertEquals("Sending to Codex: Left", label)
        assertEquals("Sending to Codex: Left", undoLabel(base, answer.answer))
        assertEquals("Sending: Left", undoLabel(base.copy(ai = ""), listOf(NeedReply.Picks(listOf(0)))))
        val longText = "a".repeat(45)
        assertEquals(
            "Sending to Codex: ${"a".repeat(39)}…",
            undoLabel(base, listOf(NeedReply.Text(longText))),
        )
        assertEquals(
            "Sending to Codex: Left, wait here",
            undoLabel(base, listOf(NeedReply.Picks(listOf(0)), NeedReply.Text("wait here"))),
        )
        val started = checkNotNull(Guesses().start(answer, sendAt = 6_000L, label = label))
        assertTrue(checkNotNull(started.pending).waiting)
        assertEquals(answer, started.shown)
        assertEquals(5_000L, started.waitMs(1_000L))
        assertNull("must wait for undo window", started.sending(now = 5_999L))
        val undone = checkNotNull(started.undo(checkNotNull(started.pending).number))
        assertNull(undone.pending)
        assertNull(undone.shown)

        val sending = checkNotNull(started.sending(now = 6_000L))
        assertFalse(checkNotNull(sending.pending).waiting)
        assertNull("too late once marked sent", sending.undo(checkNotNull(sending.pending).number))
        assertNull("never sends twice", sending.sending(now = 9_000L))

        val stoppedBeforeSend = json.decodeFromString<Guesses>(json.encodeToString(started)).unsure()
        assertFalse(checkNotNull(stoppedBeforeSend.pending).waiting)
        assertNull(stoppedBeforeSend.shown)
        assertNull(stoppedBeforeSend.sending(now = 10_000L))
        assertTrue(checkNotNull(stoppedBeforeSend.pending).cancelled)
        assertTrue(checkNotNull(stoppedBeforeSend.pending).unsure)

        val stoppedAfterSend = json.decodeFromString<Guesses>(json.encodeToString(sending)).unsure()
        assertFalse(checkNotNull(stoppedAfterSend.pending).waiting)
        assertNull(stoppedAfterSend.shown)
        assertNull(stoppedAfterSend.sending(now = 10_000L))
        assertFalse(checkNotNull(stoppedAfterSend.pending).cancelled)
    }
}
