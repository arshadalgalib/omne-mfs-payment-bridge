package com.omneverse.mfspaymentbridge.data.security

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Device credential storage, backed by Android Keystore.
 *
 * The device secret issued by WordPress at pairing time is stored ONLY in
 * EncryptedSharedPreferences (AES256-GCM, key in Android Keystore). It is
 * never written to plain SharedPreferences, Room, logs, or the UI.
 * Wiping it (unlink/revoke) removes the device's ability to authenticate.
 *
 * Non-secret settings (site URL, sender lists, toggles) live in plain
 * DataStore preferences — see [com.omneverse.mfspaymentbridge.data.SettingsStore].
 */
class CredentialStore(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        context,
        "omne_device_credentials",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    var deviceId: String?
        get() = prefs.getString(KEY_DEVICE_ID, null)
        set(v) { prefs.edit().putString(KEY_DEVICE_ID, v).apply() }

    var deviceSecret: String?
        get() = prefs.getString(KEY_DEVICE_SECRET, null)
        set(v) { prefs.edit().putString(KEY_DEVICE_SECRET, v).apply() }

    val isPaired: Boolean get() = !deviceId.isNullOrBlank() && !deviceSecret.isNullOrBlank()

    /** Unlink locally. Call the server /device/revoke first when online. */
    fun clear() = prefs.edit().clear().apply()

    companion object {
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_SECRET = "device_secret"
    }
}
