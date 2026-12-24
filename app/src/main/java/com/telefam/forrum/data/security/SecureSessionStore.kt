package com.telefam.forrum.data.security

import android.content.Context
import android.content.SharedPreferences
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

@JsonClass(generateAdapter = true)
data class StoredSession(
    val userId: String,
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAtEpochSec: Long,
    val authProvider: String,
    val maskedIdentifier: String,
    val profileCompleted: Boolean = false
)

/**
 * Persists session tokens encrypted via Android Keystore inside backup-excluded private storage.
 */
class SecureSessionStore(
    context: Context,
    private val cipher: TelefamKeystoreCipher = TelefamKeystoreCipher(),
    moshi: Moshi = Moshi.Builder().build()
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val adapter = moshi.adapter(StoredSession::class.java)

    private val _session = MutableStateFlow(readSessionInternal())
    val session: StateFlow<StoredSession?> = _session.asStateFlow()

    @Volatile
    private var cachedDeviceId: String? = null

    @Synchronized
    fun getOrCreateDeviceId(): String {
        cachedDeviceId?.let { return it }
        val existingEncrypted = prefs.getString(KEY_DEVICE_ID, null)
        if (existingEncrypted != null) {
            val decrypted = cipher.decrypt(existingEncrypted)
            if (!decrypted.isNullOrBlank()) {
                cachedDeviceId = decrypted
                return decrypted
            }
        }
        val newId = UUID.randomUUID().toString()
        val encrypted = runCatching { cipher.encrypt(newId) }.getOrNull()
        if (encrypted != null) {
            prefs.edit().putString(KEY_DEVICE_ID, encrypted).apply()
        }
        cachedDeviceId = newId
        return newId
    }

    @Synchronized
    fun saveSession(session: StoredSession) {
        val json = adapter.toJson(session)
        val encrypted = runCatching { cipher.encrypt(json) }.getOrElse {
            cipher.deleteKey()
            runCatching { cipher.encrypt(json) }.getOrNull()
        }
        if (encrypted != null) {
            prefs.edit().putString(KEY_SESSION, encrypted).apply()
        }
        _session.value = session
    }

    @Synchronized
    fun currentSession(): StoredSession? = _session.value

    @Synchronized
    fun reloadFromDisk(): StoredSession? {
        val latest = readSessionInternal()
        if (_session.value != latest) {
            _session.value = latest
        }
        return latest
    }

    @Synchronized
    fun updateProfileCompleted(completed: Boolean) {
        val current = _session.value ?: return
        if (current.profileCompleted == completed) return
        saveSession(current.copy(profileCompleted = completed))
    }

    @Synchronized
    fun clearSession() {
        prefs.edit().remove(KEY_SESSION).apply()
        _session.value = null
    }

    /**
     * Rotates the opaque device identifier after server logout so a subsequent login
     * on the same device registers a fresh E2EE PQXDH device bundle with zero cross-account linkage.
     */
    @Synchronized
    fun rotateDeviceId(): String {
        val newId = UUID.randomUUID().toString()
        val encrypted = runCatching { cipher.encrypt(newId) }.getOrNull()
        if (encrypted != null) {
            prefs.edit().putString(KEY_DEVICE_ID, encrypted).apply()
        } else {
            prefs.edit().remove(KEY_DEVICE_ID).apply()
        }
        cachedDeviceId = newId
        return newId
    }

    private fun readSessionInternal(): StoredSession? {
        val encrypted = prefs.getString(KEY_SESSION, null) ?: return null
        val json = runCatching { cipher.decrypt(encrypted) }.getOrNull() ?: run {
            prefs.edit().remove(KEY_SESSION).apply()
            return null
        }
        return runCatching { adapter.fromJson(json) }.getOrNull()
    }

    companion object {
        const val PREFS_NAME = "telefam_secure_session"
        private const val KEY_SESSION = "enc_session_v1"
        private const val KEY_DEVICE_ID = "enc_device_id_v1"

        @Volatile
        private var instance: SecureSessionStore? = null

        fun getInstance(context: Context): SecureSessionStore {
            return instance ?: synchronized(this) {
                instance ?: SecureSessionStore(context.applicationContext).also { instance = it }
            }
        }
    }
}
