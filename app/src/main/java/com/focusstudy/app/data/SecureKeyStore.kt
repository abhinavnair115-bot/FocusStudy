package com.focusstudy.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts sensitive strings (such as the user's Gemini API key) using a hardware-backed
 * Android Keystore AES-256-GCM key before persisting to app-private SharedPreferences.
 */
object SecureKeyStore {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "focusstudy_api_key_master"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    private const val SECURE_PREFS = "focusstudy_secure_prefs"
    private const val FIELD_CIPHERTEXT = "gemini_api_key_ct"
    private const val FIELD_IV = "gemini_api_key_iv"
    private val SAFE_API_KEY_REGEX = Regex("^[A-Za-z0-9_\\-:.]{10,256}$")

    fun sanitizeApiKey(raw: String): String {
        val cleaned = raw.replace(Regex("[\\r\\n\\t\\p{Cntrl}\\s]+"), "")
        return cleaned
    }

    fun isValidApiKeyFormat(raw: String): Boolean {
        val cleaned = sanitizeApiKey(raw)
        return cleaned.isEmpty() || SAFE_API_KEY_REGEX.matches(cleaned)
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun saveApiKey(context: Context, rawKey: String) {
        val prefs = context.getSharedPreferences(SECURE_PREFS, Context.MODE_PRIVATE)
        val cleaned = sanitizeApiKey(rawKey)
        if (cleaned.isEmpty()) {
            prefs.edit().remove(FIELD_CIPHERTEXT).remove(FIELD_IV).apply()
            return
        }
        require(SAFE_API_KEY_REGEX.matches(cleaned)) { "Invalid API key format" }

        val plainBytes = cleaned.toByteArray(Charsets.UTF_8)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val ct = cipher.doFinal(plainBytes)
            val iv = cipher.iv
            prefs.edit()
                .putString(FIELD_CIPHERTEXT, Base64.encodeToString(ct, Base64.NO_WRAP))
                .putString(FIELD_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .apply()
        } finally {
            Arrays.fill(plainBytes, 0.toByte())
        }
    }

    fun clearApiKey(context: Context) {
        val prefs = context.getSharedPreferences(SECURE_PREFS, Context.MODE_PRIVATE)
        prefs.edit().remove(FIELD_CIPHERTEXT).remove(FIELD_IV).apply()
    }

    fun loadApiKey(context: Context): String {
        val prefs = context.getSharedPreferences(SECURE_PREFS, Context.MODE_PRIVATE)
        val ctB64 = prefs.getString(FIELD_CIPHERTEXT, null) ?: return ""
        val ivB64 = prefs.getString(FIELD_IV, null) ?: return ""
        return runCatching {
            val ct = Base64.decode(ctB64, Base64.NO_WRAP)
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(ct)
            try {
                sanitizeApiKey(String(plainBytes, Charsets.UTF_8))
            } finally {
                Arrays.fill(plainBytes, 0.toByte())
            }
        }.getOrDefault("")
    }

    fun hasApiKey(context: Context): Boolean {
        val prefs = context.getSharedPreferences(SECURE_PREFS, Context.MODE_PRIVATE)
        return !prefs.getString(FIELD_CIPHERTEXT, null).isNullOrBlank()
    }
}
