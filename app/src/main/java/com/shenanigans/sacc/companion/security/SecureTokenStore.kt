package com.shenanigans.sacc.companion.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Hardware-backed Android Keystore storage for scoped device credentials.
 * Never logs token values; supports instant wipe on kill-switch (403 gateway.revoked) or user panic revoke.
 */
class SecureTokenStore(context: Context) {

    private val prefs: SharedPreferences = run {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun saveSession(hostUrl: String, deviceId: String, bearerToken: String, csrfToken: String) {
        prefs.edit()
            .putString(KEY_HOST_URL, hostUrl)
            .putString(KEY_DEVICE_ID, deviceId)
            .putString(KEY_BEARER_TOKEN, bearerToken)
            .putString(KEY_CSRF_TOKEN, csrfToken)
            .putBoolean(KEY_STANDBY_REVOKED, false)
            .apply()
    }

    fun getHostUrl(): String? = prefs.getString(KEY_HOST_URL, null)
    fun getDeviceId(): String? = prefs.getString(KEY_DEVICE_ID, null)
    fun getBearerToken(): String? = prefs.getString(KEY_BEARER_TOKEN, null)
    fun getCsrfToken(): String? = prefs.getString(KEY_CSRF_TOKEN, null)
    fun isPaired(): Boolean = !getHostUrl().isNullOrBlank() && !getBearerToken().isNullOrBlank()
    fun isStandbyRevoked(): Boolean = prefs.getBoolean(KEY_STANDBY_REVOKED, false)

    /**
     * Triggered immediately when the host returns 403 (gateway.revoked) or user taps Panic Kill Switch.
     * Wipes active bearer/CSRF tokens and locks the app into read-only Standby Mode.
     */
    fun triggerKillSwitchStandby() {
        prefs.edit()
            .remove(KEY_BEARER_TOKEN)
            .remove(KEY_CSRF_TOKEN)
            .putBoolean(KEY_STANDBY_REVOKED, true)
            .commit()
    }

    fun clearAll() {
        prefs.edit().clear().commit()
    }

    companion object {
        private const val PREFS_NAME = "sacc_companion_keystore_v1"
        private const val KEY_HOST_URL = "host_url"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_BEARER_TOKEN = "device_bearer_token"
        private const val KEY_CSRF_TOKEN = "csrf_token"
        private const val KEY_STANDBY_REVOKED = "standby_revoked"
    }
}
