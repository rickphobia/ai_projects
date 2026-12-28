package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

class DoorTest {
    @Test
    fun serverVector() {
        val decoder = Base64.getDecoder()
        val publicBytes =
            decoder.decode(
                "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEbApCHST4pO19d8pFWnA0trDOwjFzk+" +
                    "kmfYhAFA9ai9LYSf8jfRAB8f8DKzRgx3Fa8FwWNA9GXH5/N5kou2gGDw==",
            )
        val signature =
            decoder.decode(
                "MEUCIQC3aO01IG2NUf43SIaKE9t6VPGtRGReJ7+i4c+z9e43lQIgVcBDfx9XDQ3zdwTZJaKA+CbncwFqxoqSO4EqsRvoZOs=",
            )
        val phone = phoneId(publicBytes)
        assertEquals("b8de95b12af11a6b9dc0610f0ae4f6be", phone)
        val body = """{"call":"label","args":{"id":"C24","label":"important"}}""".toByteArray()
        assertEquals("bf0815ef137e233967e3bdac44628afd120f34129a306de03b38d829f1da39d7", sha256(body))
        val bytes = signedBytes("/door/v1/label", phone, 1798344000, "000102030405060708090a0b0c0d0e0f", body)
        assertEquals("9ff297e5a5ad10120ada9e7eacaace933d1f99767f01d44c4ea0891654bca430", sha256(bytes))
        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(publicBytes)))
        verifier.update(bytes)
        assertTrue(verifier.verify(signature))
    }

    @Test
    fun headersCarryASignatureOverTheSentBody() {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        val key =
            object : PhoneKey {
                override val publicBytes = pair.public.encoded

                override fun sign(bytes: ByteArray): ByteArray =
                    Signature.getInstance("SHA256withECDSA").run {
                        initSign(pair.private)
                        update(bytes)
                        sign()
                    }
            }
        val call = pairCall(" abcd1 23456", key)
        assertEquals("ABCD123456", call.args["code"])
        assertEquals(Base64.getEncoder().encodeToString(key.publicBytes), call.args["key"])

        val path = "/door/v1/pair"
        val first = headers(path, call.body(), key, 1798344000)
        assertEquals("application/json", first["Content-Type"])
        assertEquals(phoneId(key.publicBytes), first["X-Phone"])
        assertEquals("1798344000", first["X-Time"])
        val nonce = first.getValue("X-Nonce")
        assertTrue(nonce.matches(Regex("[0-9a-f]{32}")))
        assertNotEquals(nonce, headers(path, call.body(), key, 1798344000)["X-Nonce"])

        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(pair.public)
        verifier.update(signedBytes(path, phoneId(key.publicBytes), 1798344000, nonce, call.body()))
        assertTrue(verifier.verify(Base64.getDecoder().decode(first["X-Sign"])))
    }

    @Test
    fun responseKinds() {
        for (code in listOf(400, 404, 409)) assertEquals(Failure.VALUE, failure(code, 10, 10))
        assertEquals(Failure.REFUSED, failure(403, 120, 0))
        assertEquals(Failure.REFUSED, failure(403, null, 10))
        assertEquals(Failure.CLOCK, failure(403, 0, 121))
        assertEquals(Failure.CLOCK, failure(403, 121, 0))
        assertEquals(Failure.LIMIT, failure(429, 10, 10))
        assertEquals(Failure.UNCLEAR, failure(500, 10, 10))
        assertEquals(Failure.AWAY, failure(503, 10, 10))
        assertEquals(Failure.NETWORK, failure(502, null, 10))
    }

    @Test
    fun requestsUseStrings() {
        assertEquals("ABCD123456", cleanCode(" abcd1 23456 "))
        assertEquals("""{"call":"desk","args":{"fresh":"1"}}""", deskCall(true).body().decodeToString())
        assertEquals("""{"call":"desk","args":{}}""", deskCall(false).body().decodeToString())
        val choices = Choices(project = "test", sort = "date", top = "7")
        assertEquals(mapOf("project" to "test", "sort" to "date", "top" to "7"), queueCall(choices).args)
    }
}
