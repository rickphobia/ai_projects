package com.rickphobia.deskwidget

import android.os.SystemClock
import android.util.Log
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.time.Instant

const val TAG = "DeskWidget"
private const val CONNECT = 10_000
private const val READ = 50_000
private const val MAX_BODY = 8192

object Config {
    val door =
        address("DESK_WIDGET_DOOR_URL", BuildConfig.DOOR_URL).also {
            require(it.path.endsWith("/")) { "DESK_WIDGET_DOOR_URL must end in /" }
        }

    init {
        address("DESK_WIDGET_PAGE_URL", BuildConfig.PAGE_URL)
    }

    private fun address(
        name: String,
        value: String,
    ): URI =
        URI(value).also {
            val plain = it.host != null && it.userInfo == null && it.fragment == null && it.query == null
            require(plain) { "$name must be a plain address with a host" }
            val local = BuildConfig.DEBUG && it.scheme == "http" && it.host == "10.0.2.2"
            require(it.scheme == "https" || local) { "$name must be https" }
        }
}

data class Reply(
    val answer: Answer? = null,
    val error: Failure? = null,
)

class Door(
    private val root: URI,
) {
    fun pair(code: String): Reply =
        request("pair") {
            val key = Keys.open(true)
            val reply = post(pairCall(code, key), key)
            // The door knows this phone by the ID of its key, whatever the desk calls it in its answer.
            reply.copy(answer = reply.answer?.copy(phone = phoneId(key.publicBytes)))
        }

    fun read(
        call: Call,
        phone: String,
    ): Reply =
        request(call.call) {
            val key = Keys.open(false)
            if (phone == phoneId(key.publicBytes)) post(call, key) else Reply(error = Failure.KEY)
        }

    private fun request(
        name: String,
        send: () -> Reply,
    ): Reply {
        val start = SystemClock.elapsedRealtime()
        val result =
            try {
                send()
            } catch (error: GeneralSecurityException) {
                failed(name, error, Failure.KEY)
            } catch (error: ProviderException) {
                failed(name, error, Failure.KEY)
            } catch (error: IOException) {
                failed(name, error, Failure.NETWORK)
            } catch (error: SerializationException) {
                failed(name, error, Failure.NETWORK)
            }
        Log.i(TAG, "$name ${result.error ?: "ok"} ${SystemClock.elapsedRealtime() - start}ms")
        return result
    }

    /** Logs only the kind of exception: its message can hold part of an answer. */
    private fun failed(
        name: String,
        error: Exception,
        failure: Failure,
    ): Reply {
        Log.w(TAG, "$name ${error.javaClass.simpleName}")
        return Reply(error = failure)
    }

    private fun post(
        call: Call,
        key: PhoneKey,
    ): Reply {
        val url = root.resolve("v1/${call.call}").toURL()
        val body = call.body()
        if (body.size > MAX_BODY) return Reply(error = Failure.VALUE)
        val connection = url.openConnection() as HttpURLConnection
        return try {
            connection.apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT
                readTimeout = READ
                requestMethod = "POST"
                doOutput = true
                setFixedLengthStreamingMode(body.size)
                headers(url.path, body, key, Instant.now().epochSecond).forEach { (k, v) -> setRequestProperty(k, v) }
                outputStream.use { it.write(body) }
            }
            response(connection)
        } finally {
            connection.disconnect()
        }
    }

    private fun response(connection: HttpURLConnection): Reply {
        val status = connection.responseCode
        val ok = status == HttpURLConnection.HTTP_OK
        val stream = if (ok) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: return Reply(error = Failure.NETWORK)
        val envelope = json.decodeFromString<Envelope>(text)
        return if (ok && envelope.answer != null) {
            Reply(envelope.answer)
        } else {
            Reply(error = failure(status, envelope.time, Instant.now().epochSecond))
        }
    }
}
