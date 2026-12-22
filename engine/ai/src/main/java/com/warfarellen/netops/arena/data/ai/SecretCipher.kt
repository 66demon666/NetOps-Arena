package com.warfarellen.netops.arena.data.ai

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts small secrets (the user's API key) before they are written to disk. */
interface SecretCipher {
    fun encrypt(plain: String): String
    fun decrypt(encoded: String): String?
}

/**
 * Stores secrets as `enc1:` + Base64(iv || ciphertext) using an AES-256-GCM key that lives in the
 * Android Keystore and never leaves the device. Values without the prefix are treated as legacy
 * plaintext and are returned as is (they get re-encrypted the next time the config is saved).
 */
class SecretBox(private val cipher: SecretCipher) {

    fun seal(plain: String): String {
        if (plain.isEmpty()) return ""
        return try {
            PREFIX + cipher.encrypt(plain)
        } catch (_: Exception) {
            // Keystore unavailable: refuse to write the secret rather than store it unprotected.
            ""
        }
    }

    fun open(stored: String?): String {
        if (stored.isNullOrEmpty()) return ""
        if (!stored.startsWith(PREFIX)) return stored // legacy plaintext, migrated on next save
        return try {
            cipher.decrypt(stored.removePrefix(PREFIX)).orEmpty()
        } catch (_: Exception) {
            "" // key invalidated (e.g. restored on another device): user re-enters the key
        }
    }

    companion object {
        const val PREFIX = "enc1:"
    }
}

class AndroidKeystoreCipher(private val alias: String = "netops_ai_key_v1") : SecretCipher {

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    override fun encrypt(plain: String): String {
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.ENCRYPT_MODE, key())
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(c.iv + ct, Base64.NO_WRAP)
    }

    override fun decrypt(encoded: String): String? {
        val raw = Base64.decode(encoded, Base64.NO_WRAP)
        if (raw.size <= IV_BYTES) return null
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, IV_BYTES))
        return String(c.doFinal(raw, IV_BYTES, raw.size - IV_BYTES), Charsets.UTF_8)
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
