package com.titlani.mesh.data

import android.content.Context
import com.titlani.mesh.crypto.CryptoEngine
import com.titlani.mesh.model.AppLanguage
import com.titlani.mesh.model.AppSettings
import com.titlani.mesh.model.LocalIdentity

/**
 * Almacena la identidad criptografica local, preferencias de usuario y llaves efimeras
 * pendientes en SharedPreferences privadas de la aplicacion (allowBackup="false").
 */
class PreferencesStore(context: Context) {

    private val prefs = context.getSharedPreferences("titlani_prefs", Context.MODE_PRIVATE)
    private val ephemeralPrefs = context.getSharedPreferences("titlani_ephemeral", Context.MODE_PRIVATE)

    @Synchronized
    fun getOrCreateIdentity(): LocalIdentity {
        val edPriv = prefs.getString(KEY_ED_PRIV, null)
        val edPub = prefs.getString(KEY_ED_PUB, null)
        val xPriv = prefs.getString(KEY_X_PRIV, null)
        val xPub = prefs.getString(KEY_X_PUB, null)
        val name = prefs.getString(KEY_DISPLAY_NAME, null)

        if (edPriv != null && edPub != null && xPriv != null && xPub != null) {
            return LocalIdentity(
                ed25519PrivateHex = edPriv,
                ed25519PublicHex = edPub,
                x25519PrivateHex = xPriv,
                x25519PublicHex = xPub,
                displayName = name ?: "Titlani"
            )
        }

        val fresh = CryptoEngine.generateLocalIdentity(displayName = "Titlani")
        saveIdentity(fresh)
        return fresh
    }

    @Synchronized
    fun saveIdentity(identity: LocalIdentity) {
        prefs.edit()
            .putString(KEY_ED_PRIV, identity.ed25519PrivateHex)
            .putString(KEY_ED_PUB, identity.ed25519PublicHex)
            .putString(KEY_X_PRIV, identity.x25519PrivateHex)
            .putString(KEY_X_PUB, identity.x25519PublicHex)
            .putString(KEY_DISPLAY_NAME, identity.displayName)
            .apply()
    }

    @Synchronized
    fun updateDisplayName(newName: String): LocalIdentity {
        val clean = newName.trim().take(32).ifEmpty { "Titlani" }
        val current = getOrCreateIdentity().copy(displayName = clean)
        prefs.edit().putString(KEY_DISPLAY_NAME, clean).apply()
        return current
    }

    @Synchronized
    fun loadSettings(): AppSettings {
        return AppSettings(
            language = AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, "es")),
            repeaterEnabled = prefs.getBoolean(KEY_REPEATER, true),
            wifiDirectEnabled = prefs.getBoolean(KEY_WIFI_DIRECT, true),
            maxHops = prefs.getInt(KEY_MAX_HOPS, 25).coerceIn(5, 100),
            relayStorageMb = prefs.getInt(KEY_RELAY_MB, 50).coerceIn(10, 250),
            soundEnabled = prefs.getBoolean(KEY_SOUND, true),
            notificationPreview = prefs.getBoolean(KEY_NOTIF_PREVIEW, true),
            largeText = prefs.getBoolean(KEY_LARGE_TEXT, false)
        )
    }

    @Synchronized
    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_LANGUAGE, settings.language.code)
            .putBoolean(KEY_REPEATER, settings.repeaterEnabled)
            .putBoolean(KEY_WIFI_DIRECT, settings.wifiDirectEnabled)
            .putInt(KEY_MAX_HOPS, settings.maxHops)
            .putInt(KEY_RELAY_MB, settings.relayStorageMb)
            .putBoolean(KEY_SOUND, settings.soundEnabled)
            .putBoolean(KEY_NOTIF_PREVIEW, settings.notificationPreview)
            .putBoolean(KEY_LARGE_TEXT, settings.largeText)
            .apply()
    }

    @Synchronized
    fun saveOutgoingContactRequestEphemeral(requestId: String, ephemeralPrivHex: String) {
        ephemeralPrefs.edit().putString(requestId, ephemeralPrivHex).apply()
    }

    @Synchronized
    fun consumeOutgoingContactRequestEphemeral(requestId: String): String? {
        val value = ephemeralPrefs.getString(requestId, null)
        if (value != null) {
            ephemeralPrefs.edit().remove(requestId).apply()
        }
        return value
    }

    @Synchronized
    fun resetAllAndRegenerateIdentity(): LocalIdentity {
        val currentLang = prefs.getString(KEY_LANGUAGE, "es") ?: "es"
        prefs.edit().clear().apply()
        ephemeralPrefs.edit().clear().apply()
        prefs.edit().putString(KEY_LANGUAGE, currentLang).apply()
        return getOrCreateIdentity()
    }

    companion object {
        private const val KEY_ED_PRIV = "ed25519_priv"
        private const val KEY_ED_PUB = "ed25519_pub"
        private const val KEY_X_PRIV = "x25519_priv"
        private const val KEY_X_PUB = "x25519_pub"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_LANGUAGE = "app_language"
        private const val KEY_REPEATER = "repeater_enabled"
        private const val KEY_WIFI_DIRECT = "wifi_direct_enabled"
        private const val KEY_MAX_HOPS = "max_hops"
        private const val KEY_RELAY_MB = "relay_storage_mb"
        private const val KEY_SOUND = "sound_enabled"
        private const val KEY_NOTIF_PREVIEW = "notification_preview"
        private const val KEY_LARGE_TEXT = "large_text"
    }
}
