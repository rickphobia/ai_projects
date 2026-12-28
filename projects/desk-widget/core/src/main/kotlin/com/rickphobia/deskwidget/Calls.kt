package com.rickphobia.deskwidget

import kotlinx.serialization.Serializable
import java.util.Base64

@Serializable
data class Choices(
    val done: Boolean = false,
    val project: String = "",
    val importance: String = "",
    val date: String = "",
    val sort: String = "",
    val top: String = "",
)

@Serializable
data class Call(
    val call: String,
    val args: Map<String, String>,
) {
    fun body(): ByteArray = json.encodeToString(this).encodeToByteArray()
}

fun queueCall(choices: Choices): Call =
    Call(
        "queue",
        mapOf(
            "project" to choices.project,
            "importance" to choices.importance,
            "date" to choices.date,
            "sort" to choices.sort,
            "top" to choices.top,
        ).filterValues { it.isNotEmpty() },
    )

fun deskCall(fresh: Boolean): Call = Call("desk", if (fresh) mapOf("fresh" to "1") else emptyMap())

const val CODE_LENGTH = 10

fun cleanCode(code: String): String = code.filterNot(Char::isWhitespace).uppercase()

fun pairCall(
    code: String,
    key: PhoneKey,
): Call =
    Call(
        "pair",
        mapOf(
            "code" to cleanCode(code),
            "key" to Base64.getEncoder().encodeToString(key.publicBytes),
            "name" to "Android",
        ),
    )

enum class Failure(
    val words: String,
) {
    REFUSED("This phone isn't let in. Check the door. If removed, forget this phone and pair again."),
    CLOCK("The phone clock is wrong. Turn on automatic date and time, then try again."),
    VALUE("The desk refused a value."),
    LIMIT("Too many requests. Wait a minute."),
    UNCLEAR("No clear answer. Check the desk before trying again."),
    AWAY("The desk is unavailable. Try later."),
    NETWORK("Couldn't reach the door. Check the connection and address."),
    KEY("The phone key is unavailable. Forget this phone and pair again."),
}

private const val CLOCK_LIMIT = 120L

@Suppress("MagicNumber") // HTTP status codes from the door protocol.
fun failure(
    status: Int,
    server: Long?,
    now: Long,
): Failure =
    when (status) {
        400, 404, 409 -> Failure.VALUE
        403 -> if (server != null && server !in now - CLOCK_LIMIT..now + CLOCK_LIMIT) Failure.CLOCK else Failure.REFUSED
        429 -> Failure.LIMIT
        500 -> Failure.UNCLEAR
        503 -> Failure.AWAY
        else -> Failure.NETWORK
    }
