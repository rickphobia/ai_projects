package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JumpTest {
    private val base =
        Need(
            id = "0123456789abcdef",
            ai = "Codex",
            title = "Pick a path",
            card = "OR-24",
            can = "answer",
            where = "account two",
            ring = true,
        )

    @Test
    fun jumpHandlesClaudeChatAndBadChatIds() {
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
    }

    @Test
    fun jumpHandlesCodex() {
        assertEquals(
            Jump.App("com.openai.chatgpt", "https://chatgpt.com/codex"),
            jump(base.copy(ai = "Codex")),
        )
    }

    @Test
    fun jumpHandlesGeminiAndBadChatIds() {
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
    }

    @Test
    fun jumpHandlesCards() {
        val cards = listOf(Card(id = "C24", name = "OR-24"))
        assertEquals(Jump.Card("C24"), jump(base.copy(ai = "", card = "OR-24"), cards))
        assertEquals(Jump.Card("OR-99"), jump(base.copy(ai = "", card = "OR-99"), cards))
        assertNull(jump(base.copy(ai = "", card = ""), cards))
    }
}
