package com.example.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.timbreDataStore by preferencesDataStore(name = "timbreqr_prefs")

data class SessionConfig(
    val accessToken: String? = null,
    val userId: Long = 0L,
    val userName: String = "",
    val userEmail: String = "",
    val deviceId: String = "",
    val fcmToken: String = "",
    val apiBaseUrl: String = BuildConfig.DEFAULT_API_BASE_URL,
    val reverbWsUrl: String = BuildConfig.DEFAULT_REVERB_WS_URL,
    val ringtoneUri: String? = null,
    val ringtoneTitle: String = "Tono predeterminado del sistema",
    val vibrateOnCall: Boolean = true,
    val autoDownloadSnapshots: Boolean = true
) {
    val isAuthenticated: Boolean get() = !accessToken.isNullOrBlank()
}

class SessionStore(private val context: Context) {

    private object Keys {
        val ENCRYPTED_TOKEN = stringPreferencesKey("enc_sanctum_token")
        val USER_ID = longPreferencesKey("user_id")
        val USER_NAME = stringPreferencesKey("user_name")
        val USER_EMAIL = stringPreferencesKey("user_email")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val FCM_TOKEN = stringPreferencesKey("fcm_token")
        val API_BASE_URL = stringPreferencesKey("api_base_url")
        val REVERB_WS_URL = stringPreferencesKey("reverb_ws_url")
        val RINGTONE_URI = stringPreferencesKey("ringtone_uri")
        val RINGTONE_TITLE = stringPreferencesKey("ringtone_title")
        val VIBRATE_ON_CALL = booleanPreferencesKey("vibrate_on_call")
        val AUTO_DOWNLOAD_SNAPSHOTS = booleanPreferencesKey("auto_download_snapshots")
    }

    private val cipher = TokenCipher()

    @Volatile
    var cachedToken: String? = null
        private set

    @Volatile
    var cachedBaseUrl: String = BuildConfig.DEFAULT_API_BASE_URL
        private set

    val sessionFlow: Flow<SessionConfig> = context.timbreDataStore.data.map { prefs ->
        val rawEnc = prefs[Keys.ENCRYPTED_TOKEN]
        val decrypted = rawEnc?.let { cipher.decrypt(it) }
        val apiBase = prefs[Keys.API_BASE_URL].takeUnless { it.isNullOrBlank() }
            ?: BuildConfig.DEFAULT_API_BASE_URL
        cachedToken = decrypted
        cachedBaseUrl = apiBase
        SessionConfig(
            accessToken = decrypted,
            userId = prefs[Keys.USER_ID] ?: 0L,
            userName = prefs[Keys.USER_NAME] ?: "",
            userEmail = prefs[Keys.USER_EMAIL] ?: "",
            deviceId = prefs[Keys.DEVICE_ID] ?: "",
            fcmToken = prefs[Keys.FCM_TOKEN] ?: "",
            apiBaseUrl = apiBase,
            reverbWsUrl = prefs[Keys.REVERB_WS_URL].takeUnless { it.isNullOrBlank() }
                ?: BuildConfig.DEFAULT_REVERB_WS_URL,
            ringtoneUri = prefs[Keys.RINGTONE_URI],
            ringtoneTitle = prefs[Keys.RINGTONE_TITLE] ?: "Tono predeterminado del sistema",
            vibrateOnCall = prefs[Keys.VIBRATE_ON_CALL] ?: true,
            autoDownloadSnapshots = prefs[Keys.AUTO_DOWNLOAD_SNAPSHOTS] ?: true
        )
    }

    suspend fun ensureDeviceId(): String {
        val current = context.timbreDataStore.data.first()[Keys.DEVICE_ID]
        if (!current.isNullOrBlank()) return current
        val generated = "android-${UUID.randomUUID()}"
        context.timbreDataStore.edit { it[Keys.DEVICE_ID] = generated }
        return generated
    }

    suspend fun saveSession(token: String, userId: Long, name: String, email: String) {
        val encrypted = cipher.encrypt(token)
        cachedToken = token
        context.timbreDataStore.edit { prefs ->
            prefs[Keys.ENCRYPTED_TOKEN] = encrypted
            prefs[Keys.USER_ID] = userId
            prefs[Keys.USER_NAME] = name
            prefs[Keys.USER_EMAIL] = email
        }
    }

    suspend fun updateUserProfile(userId: Long, name: String, email: String) {
        context.timbreDataStore.edit { prefs ->
            prefs[Keys.USER_ID] = userId
            prefs[Keys.USER_NAME] = name
            prefs[Keys.USER_EMAIL] = email
        }
    }

    suspend fun clearSession() {
        cachedToken = null
        context.timbreDataStore.edit { prefs ->
            prefs.remove(Keys.ENCRYPTED_TOKEN)
            prefs.remove(Keys.USER_ID)
            prefs.remove(Keys.USER_NAME)
            prefs.remove(Keys.USER_EMAIL)
        }
    }

    suspend fun saveFcmToken(fcmToken: String) {
        context.timbreDataStore.edit { prefs ->
            prefs[Keys.FCM_TOKEN] = fcmToken.trim()
        }
    }

    suspend fun saveServerConfig(apiBaseUrl: String, reverbWsUrl: String): Result<Unit> {
        val normalizedApi = normalizeHttpUrl(apiBaseUrl)
            ?: return Result.failure(IllegalArgumentException("La URL de la API debe iniciar con https:// o http://"))
        val normalizedWs = normalizeWsUrl(reverbWsUrl)
            ?: return Result.failure(IllegalArgumentException("La URL de Reverb debe iniciar con wss:// o ws://"))
        cachedBaseUrl = normalizedApi
        context.timbreDataStore.edit { prefs ->
            prefs[Keys.API_BASE_URL] = normalizedApi
            prefs[Keys.REVERB_WS_URL] = normalizedWs
        }
        return Result.success(Unit)
    }

    suspend fun saveRingtone(uri: String?, title: String) {
        context.timbreDataStore.edit { prefs ->
            if (uri.isNullOrBlank()) prefs.remove(Keys.RINGTONE_URI) else prefs[Keys.RINGTONE_URI] = uri
            prefs[Keys.RINGTONE_TITLE] = title
        }
    }

    suspend fun saveAlertPreferences(vibrate: Boolean, autoDownloadSnapshots: Boolean) {
        context.timbreDataStore.edit { prefs ->
            prefs[Keys.VIBRATE_ON_CALL] = vibrate
            prefs[Keys.AUTO_DOWNLOAD_SNAPSHOTS] = autoDownloadSnapshots
        }
    }

    companion object {
        private fun sanitizeUrlInput(raw: String): String =
            raw.trim()
                .trim('"', '\'', '“', '”', '‘', '’')
                .replace(Regex("[\\s\\u200B-\\u200D\\uFEFF]+"), "")

        fun normalizeHttpUrl(raw: String): String? {
            val cleaned = sanitizeUrlInput(raw)
            if (cleaned.isBlank()) return null
            val lowerPrefix = when {
                cleaned.startsWith("https://", ignoreCase = true) -> "https://" + cleaned.substring(8)
                cleaned.startsWith("http://", ignoreCase = true) -> "http://" + cleaned.substring(7)
                else -> return null
            }
            val httpUrl = lowerPrefix.toHttpUrlOrNull() ?: return null
            val formatted = httpUrl.toString()
            return if (formatted.endsWith("/")) formatted else "$formatted/"
        }

        fun normalizeWsUrl(raw: String): String? {
            val cleaned = sanitizeUrlInput(raw)
            if (cleaned.isBlank()) return null
            val (wsScheme, httpEquivalent) = when {
                cleaned.startsWith("wss://", ignoreCase = true) -> "wss" to ("https://" + cleaned.substring(6))
                cleaned.startsWith("ws://", ignoreCase = true) -> "ws" to ("http://" + cleaned.substring(5))
                else -> return null
            }
            val parsed = httpEquivalent.toHttpUrlOrNull() ?: return null
            val cleanedPath = parsed.encodedPath.replace(Regex("^/api/v\\d+(?=/app/)"), "")
            val rebuilt = parsed.newBuilder()
                .encodedPath(cleanedPath)
                .build()
                .toString()
            return when (wsScheme) {
                "wss" -> "wss://" + rebuilt.removePrefix("https://")
                else -> "ws://" + rebuilt.removePrefix("http://")
            }.removeSuffix("/")
        }

        fun deriveBroadcastingAuthUrl(apiBaseUrl: String): String {
            val parsed = apiBaseUrl.toHttpUrlOrNull() ?: return "${apiBaseUrl}broadcasting/auth"
            return parsed.newBuilder()
                .encodedPath("/broadcasting/auth")
                .query(null)
                .fragment(null)
                .build()
                .toString()
        }
    }
}

private class TokenCipher {
    private val keyAlias = "timbreqr_sanctum_token_key"

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    fun encrypt(plainText: String): String {
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrElse {
            Base64.encodeToString(plainText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    fun decrypt(encoded: String): String? {
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 13) return null
            val iv = combined.copyOfRange(0, 12)
            val cipherBytes = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
    }
}
