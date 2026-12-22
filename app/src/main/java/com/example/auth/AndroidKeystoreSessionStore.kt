package com.example.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores only ciphertext in SharedPreferences. The AES-256 key is non-exportable and
 * protected by Android Keystore. If decryption fails, the stored session is discarded.
 */
interface SecureSessionStore {
    fun readCookie(): String?
    fun readCsrfToken(): String?
    fun writeSession(cookie: String?, csrfToken: String?)
    fun clear()
}

class AndroidKeystoreSessionStore(context: Context) : SecureSessionStore {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    @Synchronized
    override fun readCookie(): String? = readPayload()?.optString(KEY_COOKIE)?.takeIf { it.isNotBlank() }

    @Synchronized
    override fun readCsrfToken(): String? = readPayload()?.optString(KEY_CSRF)?.takeIf { it.isNotBlank() }

    @Synchronized
    override fun writeSession(cookie: String?, csrfToken: String?) {
        if (cookie.isNullOrBlank() && csrfToken.isNullOrBlank()) {
            clear()
            return
        }
        runCatching {
            val payload = JSONObject().apply {
                if (!cookie.isNullOrBlank()) put(KEY_COOKIE, cookie)
                if (!csrfToken.isNullOrBlank()) put(KEY_CSRF, csrfToken)
            }.toString().toByteArray(Charsets.UTF_8)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = cipher.doFinal(payload)
            val packed = cipher.iv + encrypted
            preferences.edit().putString(STORAGE_KEY, Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
        }.onFailure {
            clear()
        }
    }

    @Synchronized
    override fun clear() {
        preferences.edit().remove(STORAGE_KEY).apply()
    }

    private fun readPayload(): JSONObject? {
        val encoded = preferences.getString(STORAGE_KEY, null) ?: return null
        return runCatching {
            val packed = Base64.decode(encoded, Base64.NO_WRAP)
            require(packed.size > GCM_IV_BYTES)
            val iv = packed.copyOfRange(0, GCM_IV_BYTES)
            val ciphertext = packed.copyOfRange(GCM_IV_BYTES, packed.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            JSONObject(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
        }.getOrElse {
            clear()
            null
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val PREFS_NAME = "acoport_secure_session"
        const val STORAGE_KEY = "encrypted_session_v1"
        const val KEY_ALIAS = "acoport_backend_session_v1"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
        const val KEY_COOKIE = "cookie"
        const val KEY_CSRF = "csrf"
    }
}
