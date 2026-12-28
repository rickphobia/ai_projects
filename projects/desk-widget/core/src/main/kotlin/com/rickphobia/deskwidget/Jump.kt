package com.rickphobia.deskwidget

const val CHATGPT_PACKAGE = "com.openai.chatgpt"
private const val CLAUDE_CODE_URL = "https://claude.ai/code"
private const val CODEX_WEB_URL = "https://chatgpt.com/codex"
private const val GEMINI_WEB_URL = "https://antigravity.google.com"
private val claudeSession = Regex("""session_[A-Za-z0-9]{10,60}""")
private val geminiChat =
    Regex(
        """([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}-v[0-9]{1,2})/""" +
            """([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})""",
    )

/** Where the jump button or "Open the chat" takes the owner. */
sealed interface Jump {
    data class Web(
        val url: String,
    ) : Jump

    data class App(
        val pkg: String,
        val fallbackUrl: String,
    ) : Jump

    data class Card(
        val id: String,
    ) : Jump
}

fun jump(
    need: Need,
    cards: List<Card> = emptyList(),
): Jump? =
    when {
        need.ai == "Claude" -> {
            val url =
                if (claudeSession.matches(need.chat)) "$CLAUDE_CODE_URL/${need.chat}" else CLAUDE_CODE_URL
            Jump.Web(url)
        }

        need.ai == "Codex" -> {
            Jump.App(CHATGPT_PACKAGE, CODEX_WEB_URL)
        }

        need.ai == "Gemini" -> {
            val url =
                geminiChat.matchEntire(need.chat)?.let { match ->
                    val (instance, conv) = match.destructured
                    "$GEMINI_WEB_URL/remote/r/$instance/c/$conv"
                } ?: GEMINI_WEB_URL
            Jump.Web(url)
        }

        need.ai.isBlank() && need.card.isNotBlank() -> {
            val match = cards.firstOrNull { it.name == need.card || it.id == need.card }?.id
            Jump.Card(match ?: need.card)
        }

        else -> {
            null
        }
    }
