package com.rickphobia.deskwidget

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.ECGenParameterSpec

private const val PROVIDER = "AndroidKeyStore"
private const val ALIAS = "desk-phone"

object Keys {
    private fun store() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    @Synchronized
    fun forget() = store().deleteEntry(ALIAS)

    @Synchronized
    fun open(create: Boolean): PhoneKey {
        val store = store()
        if (create && !store.containsAlias(ALIAS)) {
            val spec =
                KeyGenParameterSpec
                    .Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setUserAuthenticationRequired(false)
                    .build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER).apply {
                initialize(spec)
                generateKeyPair()
            }
        }
        val entry =
            store.getEntry(ALIAS, null) as? KeyStore.PrivateKeyEntry
                ?: throw java.security.KeyStoreException("Missing phone key")
        return object : PhoneKey {
            override val publicBytes = entry.certificate.publicKey.encoded

            override fun sign(bytes: ByteArray): ByteArray =
                Signature.getInstance("SHA256withECDSA").run {
                    initSign(entry.privateKey)
                    update(bytes)
                    sign()
                }
        }
    }
}
