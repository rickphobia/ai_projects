package com.rickphobia.ricknotes.core.settings

import java.net.URI
import java.net.URISyntaxException

/**
 * Where a receiver the owner runs takes Sends directly: an `https` address, checked and without a
 * slash at its end. It is private, so its text never shows in a log line or an error.
 */
class ReceiverAddress private constructor(
    val text: String,
) {
    val sendUrl: String get() = "$text/send"

    override fun equals(other: Any?): Boolean = other is ReceiverAddress && other.text == text

    override fun hashCode(): Int = text.hashCode()

    override fun toString(): String = HIDDEN

    companion object {
        private const val KEY = "receiver_address"
        private const val HIDDEN = "(receiver address hidden)"
        private const val HTTPS = "https"
        private const val MAX_PORT = 65_535

        /** The saved address, or null when there is none, which means off. @throws InvalidSettingException */
        fun load(source: SettingsSource): ReceiverAddress? = source.read(KEY)?.let(::parse)

        fun save(
            store: SettingsStore,
            address: ReceiverAddress?,
        ) = store.write(KEY, address?.text.orEmpty())

        /** The address in [typed], or null when it is blank. @throws InvalidSettingException, never quoting it. */
        fun parse(typed: String): ReceiverAddress? {
            val text = typed.trim().trimEnd('/')
            if (text.isEmpty()) return null
            val uri =
                try {
                    URI(text)
                } catch (_: URISyntaxException) {
                    // Its message quotes the address, so it isn't kept as the cause.
                    throw invalid("isn't a web address")
                }
            problem(uri)?.let { throw invalid(it) }
            return ReceiverAddress(text)
        }

        private fun problem(uri: URI): String? =
            when {
                !uri.scheme.equals(HTTPS, ignoreCase = true) -> "doesn't start with https://"
                uri.rawUserInfo != null -> "has a user name or password in it"
                uri.host == null -> "has no valid computer name after https://"
                uri.port == 0 || uri.port > MAX_PORT -> "has a port that isn't between 1 and $MAX_PORT"
                uri.rawQuery != null || uri.rawFragment != null -> "has a ? or # part"
                else -> null
            }

        private fun invalid(reason: String) = InvalidSettingException(KEY, HIDDEN, reason)
    }
}
