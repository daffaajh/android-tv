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
 * Keys are classified with [isSensitive]. Sensitive values found in the plain
 * legacy file (written before encryption was available) are migrated into the
 * encrypted file and removed from plaintext: all at once when the encrypted
 * store is opened, and lazily on read as a safety net. The encrypted prefs file
 * and the Android Keystore master key are excluded from backup by the app's
 * allowBackup=false + data extraction rules. If the Keystore-backed store
 * cannot be opened, the app falls back to plain SharedPreferences so login
 * keeps working.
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
        val encrypted = EncryptedSharedPreferences.create(
            context,
            SECURE_PREFS,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
        migrateLegacySecrets(encrypted)
        encrypted
    }.onFailure { error ->
        Log.w("AppStorage", "EncryptedSharedPreferences unavailable: ${error.message}")
    }.getOrNull()

    /**
     * One-time sweep: move every plaintext secret left by an older build into
     * the encrypted file, then delete the plaintext copy. A value is only
     * removed once the encrypted commit succeeded, so a failed commit never
     * loses data.
     */
    private fun migrateLegacySecrets(encrypted: SharedPreferences) {
        val legacySecrets = runCatching { plain.all }.getOrNull() ?: return
        for ((key, value) in legacySecrets) {
            if (!isSensitive(key) || value !is String) continue
            val copied = runCatching { encrypted.edit().putString(key, value).commit() }.getOrDefault(false)
            if (copied) runCatching { plain.edit().remove(key).apply() }
        }
    }

    actual fun getString(key: String): String? {
        if (!isSensitive(key)) return plain.getString(key, null)
        // A broken/invalidated Keystore key must never crash reads; fall back
        // to any legacy plaintext value instead.
        val secureValue = secure?.let { encrypted ->
            runCatching { encrypted.getString(key, null) }.getOrNull()
        }
        if (secureValue != null) return secureValue
        // Legacy plaintext value written before encryption was available.
        val legacy = runCatching { plain.getString(key, null) }.getOrNull() ?: return null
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
