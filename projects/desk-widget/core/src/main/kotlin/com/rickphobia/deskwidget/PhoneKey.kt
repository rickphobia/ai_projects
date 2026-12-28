package com.rickphobia.deskwidget

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

interface PhoneKey {
    val publicBytes: ByteArray

    fun sign(bytes: ByteArray): ByteArray
}

private const val ID_LENGTH = 32
private const val NONCE_BYTES = 16
private val random = SecureRandom()

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

/** 16 random bytes in hex: a nonce, or the ID of one press. */
fun randomId(): String = ByteArray(NONCE_BYTES).also(random::nextBytes).hex()

fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).hex()

fun phoneId(key: ByteArray): String = sha256(key).take(ID_LENGTH)

fun signedBytes(
    path: String,
    phone: String,
    seconds: Long,
    nonce: String,
    body: ByteArray,
): ByteArray =
    listOf("widget-door-v1", "POST", path, phone, seconds, nonce, sha256(body)).joinToString("\n").encodeToByteArray()

fun headers(
    path: String,
    body: ByteArray,
    key: PhoneKey,
    seconds: Long,
): Map<String, String> {
    val nonce = randomId()
    val phone = phoneId(key.publicBytes)
    val signature = key.sign(signedBytes(path, phone, seconds, nonce, body))
    return mapOf(
        "Content-Type" to "application/json",
        "X-Phone" to phone,
        "X-Time" to seconds.toString(),
        "X-Nonce" to nonce,
        "X-Sign" to Base64.getEncoder().encodeToString(signature),
    )
}
