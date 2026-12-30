package com.titlani.mesh.data

import android.content.Context
import com.titlani.mesh.crypto.CryptoEngine
import com.titlani.mesh.crypto.CryptoEngine.toHex
import com.titlani.mesh.model.AppLanguage
import com.titlani.mesh.model.AppSettings
import com.titlani.mesh.model.LocalIdentity
import java.security.SecureRandom

/**
 * Helper puro para hashear y verificar el PIN del App Lock (4 a 8 digitos)
 * sin guardar nunca el PIN en texto plano.
 */
object AppLockHelper {
    private val random = SecureRandom()

    fun isValidPinFormat(pin: String): Boolean =
        pin.length in 4..8 && pin.all { it in '0'..'9' }

    fun generateSaltHex(): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return bytes.toHex()
    }

    fun hashPin(pin: String, saltHex: String): String =
        CryptoEngine.sha256Hex("titlani-applock-v1|$saltHex|$pin")

    fun verifyPin(pin: String, saltHex: String, expectedHash: String): Boolean {
        if (saltHex.isEmpty() || expectedHash.isEmpty()) return false
        return hashPin(pin, saltHex) == expectedHash
    }
}

/**
 * Almacena la identidad criptografica local, preferencias de usuario, PIN hasheado
 * de App Lock y llaves efimeras en SharedPreferences privadas (allowBackup="false").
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
            classicBridgeEnabled = prefs.getBoolean(KEY_CLASSIC_BRIDGE, true),
            maxHops = prefs.getInt(KEY_MAX_HOPS, 25).coerceIn(5, 100),
            relayStorageMb = prefs.getInt(KEY_RELAY_MB, 50).coerceIn(10, 250),
            soundEnabled = prefs.getBoolean(KEY_SOUND, true),
            notificationPreview = prefs.getBoolean(KEY_NOTIF_PREVIEW, true),
            largeText = prefs.getBoolean(KEY_LARGE_TEXT, false),
            appLockEnabled = prefs.getBoolean(KEY_APP_LOCK_ENABLED, false) && hasAppLockPin(),
            appLockTimeoutSec = prefs.getInt(KEY_APP_LOCK_TIMEOUT, 0)
        )
    }

    @Synchronized
    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_LANGUAGE, settings.language.code)
            .putBoolean(KEY_REPEATER, settings.repeaterEnabled)
            .putBoolean(KEY_WIFI_DIRECT, settings.wifiDirectEnabled)
            .putBoolean(KEY_CLASSIC_BRIDGE, settings.classicBridgeEnabled)
            .putInt(KEY_MAX_HOPS, settings.maxHops)
            .putInt(KEY_RELAY_MB, settings.relayStorageMb)
            .putBoolean(KEY_SOUND, settings.soundEnabled)
            .putBoolean(KEY_NOTIF_PREVIEW, settings.notificationPreview)
            .putBoolean(KEY_LARGE_TEXT, settings.largeText)
            .putBoolean(KEY_APP_LOCK_ENABLED, settings.appLockEnabled)
            .putInt(KEY_APP_LOCK_TIMEOUT, settings.appLockTimeoutSec)
            .apply()
    }

    @Synchronized
    fun setAppLockPin(pin: String): Boolean {
        if (!AppLockHelper.isValidPinFormat(pin)) return false
        val salt = AppLockHelper.generateSaltHex()
        val hash = AppLockHelper.hashPin(pin, salt)
        prefs.edit()
            .putString(KEY_APP_LOCK_SALT, salt)
            .putString(KEY_APP_LOCK_HASH, hash)
            .putInt(KEY_APP_LOCK_LEN, pin.length)
            .putBoolean(KEY_APP_LOCK_ENABLED, true)
            .apply()
        return true
    }

    @Synchronized
    fun verifyAppLockPin(pin: String): Boolean {
        val salt = prefs.getString(KEY_APP_LOCK_SALT, "") ?: ""
        val hash = prefs.getString(KEY_APP_LOCK_HASH, "") ?: ""
        return AppLockHelper.verifyPin(pin, salt, hash)
    }

    @Synchronized
    fun hasAppLockPin(): Boolean {
        val hash = prefs.getString(KEY_APP_LOCK_HASH, null)
        return !hash.isNullOrEmpty()
    }

    @Synchronized
    fun getAppLockPinLength(): Int =
        prefs.getInt(KEY_APP_LOCK_LEN, 4).coerceIn(4, 8)

    @Synchronized
    fun disableAppLock() {
        prefs.edit()
            .putBoolean(KEY_APP_LOCK_ENABLED, false)
            .remove(KEY_APP_LOCK_SALT)
            .remove(KEY_APP_LOCK_HASH)
            .remove(KEY_APP_LOCK_LEN)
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
        private const val KEY_CLASSIC_BRIDGE = "classic_bridge_enabled"
        private const val KEY_MAX_HOPS = "max_hops"
        private const val KEY_RELAY_MB = "relay_storage_mb"
        private const val KEY_SOUND = "sound_enabled"
        private const val KEY_NOTIF_PREVIEW = "notification_preview"
        private const val KEY_LARGE_TEXT = "large_text"
        private const val KEY_APP_LOCK_ENABLED = "app_lock_enabled"
        private const val KEY_APP_LOCK_TIMEOUT = "app_lock_timeout_sec"
        private const val KEY_APP_LOCK_SALT = "app_lock_salt"
        private const val KEY_APP_LOCK_HASH = "app_lock_hash"
        private const val KEY_APP_LOCK_LEN = "app_lock_len"
    }
}
