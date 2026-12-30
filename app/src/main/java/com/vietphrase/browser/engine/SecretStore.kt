package com.vietphrase.browser.engine

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-GCM secrets (AI API key, WebDAV password) encrypted with a key held in
 * the Android Keystore. Stored form: "ks1:<base64(iv)>.<base64(ciphertext)>".
 * Values without the prefix are legacy plaintext and are migrated on next save.
 * Pure helpers ([isEncrypted], [parseStored]) are JVM-testable.
 */
object SecretStore {
    private const val PREFIX = "ks1:"
    private const val ALIAS = "vietphrase_secrets"
    private const val GCM_TAG_BITS = 128

    fun isEncrypted(value: String): Boolean = value.startsWith(PREFIX)

    fun parseStored(value: String): Pair<ByteArray, ByteArray>? {
        if (!isEncrypted(value)) return null
        val parts = value.removePrefix(PREFIX).split(".", limit = 2)
        if (parts.size != 2) return null
        return runCatching {
            Base64.getDecoder().decode(parts[0]) to Base64.getDecoder().decode(parts[1])
        }.getOrNull()
    }

    fun encrypt(context: Context, plaintext: String): String {
        if (plaintext.isBlank()) return plaintext
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = Base64.getEncoder().encodeToString(cipher.iv)
            val ct = Base64.getEncoder().encodeToString(cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8)))
            "$PREFIX$iv.$ct"
        }.getOrDefault(plaintext) // Keystore unavailable: keep usable rather than losing the secret
    }

    fun decrypt(context: Context, stored: String): String {
        if (!isEncrypted(stored)) return stored
        val (iv, ct) = parseStored(stored) ?: return ""
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
