package com.fadfada.telegram

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Stores Telegram app credentials locally using an AES-GCM key held by Android Keystore. */
internal object TelegramCredentialsStore {
    private const val PREFS = "telegram_credentials_secure"
    private const val KEY_ALIAS = "fadfada.telegram.credentials.v1"
    private const val API_ID = "api_id"
    private const val API_HASH_CIPHER = "api_hash_cipher"
    private const val API_HASH_IV = "api_hash_iv"

    fun hasCredentials(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return !prefs.getString(API_ID, null).isNullOrBlank() &&
            !prefs.getString(API_HASH_CIPHER, null).isNullOrBlank() &&
            !prefs.getString(API_HASH_IV, null).isNullOrBlank()
    }

    fun readApiId(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(API_ID, "") ?: ""

    fun readApiHash(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cipherText = prefs.getString(API_HASH_CIPHER, null) ?: return null
        val iv = prefs.getString(API_HASH_IV, null) ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        val plain = cipher.doFinal(Base64.decode(cipherText, Base64.NO_WRAP))
        return String(plain, StandardCharsets.UTF_8)
    }

    fun save(context: Context, apiId: String, apiHash: String?) {
        require(apiId.toIntOrNull()?.let { it > 0 } == true) { "Invalid API ID" }
        require(apiHash.isNullOrBlank() || apiHash.matches(Regex("[0-9a-fA-F]{32}"))) { "Invalid API HASH" }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit().putString(API_ID, apiId)
        if (!apiHash.isNullOrBlank()) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = cipher.doFinal(apiHash.toByteArray(StandardCharsets.UTF_8))
            editor.putString(API_HASH_CIPHER, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            editor.putString(API_HASH_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
        }
        check(editor.commit()) { "Could not persist credentials" }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
