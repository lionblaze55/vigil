/*
 * Encrypted storage for camera passwords.
 */
package io.github.lionblaze55.vigil.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import io.github.lionblaze55.vigil.log.AppLog
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where passwords are kept. [Secrets] in the app, a plain map in tests. */
interface SecretStore {
    /** Saves [value] under [name], replacing what was there. */
    fun put(name: String, value: String)

    /** The saved value, or null if there is none or it can't be read. */
    fun get(name: String): String?

    /** Forgets [name]. */
    fun remove(name: String)
}

/**
 * Small encrypted key-value store for passwords. Each value is encrypted with AES-GCM using a key
 * generated inside the Android Keystore, so the key itself can't be copied off the phone.
 * Stored as base64(iv + ciphertext) in the "secrets" preferences file.
 */
class Secrets(ctx: Context) : SecretStore {
    private val prefs = ctx.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    override fun put(name: String, value: String) {
        val enc = runCatching {
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
            Base64.encodeToString(c.iv + c.doFinal(value.toByteArray()), Base64.NO_WRAP)
        }.onFailure { AppLog.w("Secrets", "couldn't encrypt a password", it) }.getOrNull() ?: return
        prefs.edit().putString(name, enc).apply()
    }

    override fun get(name: String): String? = runCatching {
        val raw = Base64.decode(prefs.getString(name, null) ?: return null, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
        String(c.doFinal(raw, 12, raw.size - 12))
    }.onFailure { AppLog.w("Secrets", "couldn't read a saved password", it) }.getOrNull()

    override fun remove(name: String) = prefs.edit().remove(name).apply()

    /** The keystore key, created the first time it's needed. */
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    private companion object {
        const val ALIAS = "vigil_secrets"
    }
}
