package com.anyfilm.app.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.anyfilm.app.AnyFilmApp

/**
 * SharedPreferences for ordinary settings and AES-encrypted
 * EncryptedSharedPreferences for sensitive values (auth tokens, credentials,
 * ...), mirroring the iOS Keychain split.
 *
 * Keys are classified with [isSensitive]; a plaintext legacy value written
 * before encryption was available is migrated on first read. If the Android
 * Keystore-backed store cannot be opened the app falls back to plain
 * SharedPreferences so login keeps working.
 */
actual object AppStorage {
    private const val PLAIN_PREFS = "anyfilm_prefs"
    private const val SECURE_PREFS = "anyfilm_secure"

    private val SENSITIVE_MARKERS = listOf(
        "token", "secret", "password", "passwd", "credential", "cookie", "session", "auth",
    )

    private fun isSensitive(key: String): Boolean {
        val lower = key.lowercase()
        return SENSITIVE_MARKERS.any { lower.contains(it) }
    }

    private val plain: SharedPreferences by lazy {
        AnyFilmApp.app.getSharedPreferences(PLAIN_PREFS, Context.MODE_PRIVATE)
    }

    private val secure: SharedPreferences? by lazy { openSecurePrefs() }

    private fun openSecurePrefs(): SharedPreferences? = runCatching {
        val context = AnyFilmApp.app
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            SECURE_PREFS,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.onFailure { error ->
        Log.w("AppStorage", "EncryptedSharedPreferences unavailable: ${error.message}")
    }.getOrNull()

    actual fun getString(key: String): String? {
        if (!isSensitive(key)) return plain.getString(key, null)
        secure?.let { encrypted ->
            encrypted.getString(key, null)?.let { return it }
        }
        // Legacy plaintext value written before encryption was available.
        val legacy = plain.getString(key, null) ?: return null
        val encrypted = secure
        val migrated = encrypted != null && runCatching {
            encrypted.edit().putString(key, legacy).commit()
        }.getOrDefault(false)
        if (migrated) plain.edit().remove(key).apply()
        return legacy
    }

    actual fun putString(key: String, value: String) {
        if (!isSensitive(key)) {
            plain.edit().putString(key, value).apply()
            return
        }
        val encrypted = secure
        if (encrypted != null && runCatching { encrypted.edit().putString(key, value).commit() }.getOrDefault(false)) {
            // Never keep a plaintext copy of a secret around.
            plain.edit().remove(key).apply()
        } else {
            plain.edit().putString(key, value).apply()
        }
    }

    actual fun remove(key: String) {
        runCatching { secure?.edit()?.remove(key)?.apply() }
        plain.edit().remove(key).apply()
    }
}
