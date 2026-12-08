package com.upi.meshpay.data

import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class NodeSettingsSnapshot(
    val deviceLabel: String,
    val ownerVpa: String,
    val simulatedOffline: Boolean,
    val networkPublicKey: String,
    val networkPrivateKey: String,
    val meshEnabled: Boolean,
    val backendBaseUrl: String = "",
    val bridgeKey: String = "",
    val sessionToken: String = "",
    val sessionVpa: String = "",
    val sessionName: String = "",
    val sessionEmail: String = ""
) {
    // Only the server PUBLIC key is cached on the phone; the private key never leaves the backend.
    val isKeyCached: Boolean
        get() = networkPublicKey.isNotBlank()
    val isSignedIn: Boolean
        get() = sessionToken.isNotBlank() && sessionVpa.isNotBlank()
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("meshpay_settings", Context.MODE_PRIVATE)

    init {
        if (prefs.getString(KEY_DEVICE_LABEL, null).isNullOrBlank()) {
            val cleanModel = Build.MODEL.replace(Regex("[^a-zA-Z0-9-]"), "-").take(12).ifBlank { "Node" }
            val defaultLabel = "$cleanModel-${UUID.randomUUID().toString().take(4)}"
            prefs.edit().putString(KEY_DEVICE_LABEL, defaultLabel).apply()
        }
    }

    private val _snapshot = MutableStateFlow(readSnapshot())
    val snapshot: StateFlow<NodeSettingsSnapshot> = _snapshot.asStateFlow()

    private fun readSnapshot(): NodeSettingsSnapshot = NodeSettingsSnapshot(
        deviceLabel = prefs.getString(KEY_DEVICE_LABEL, "android-node") ?: "android-node",
        ownerVpa = prefs.getString(KEY_OWNER_VPA, "") ?: "",
        simulatedOffline = prefs.getBoolean(KEY_SIM_OFFLINE, false),
        networkPublicKey = prefs.getString(KEY_NET_PUB, "") ?: "",
        networkPrivateKey = prefs.getString(KEY_NET_PRIV, "") ?: "",
        meshEnabled = prefs.getBoolean(KEY_MESH_ENABLED, false),
        backendBaseUrl = prefs.getString(KEY_BACKEND, null) ?: com.upi.meshpay.BuildConfig.DEFAULT_BACKEND_URL,
        bridgeKey = prefs.getString(KEY_BRIDGE_KEY, "") ?: "",
        sessionToken = prefs.getString(KEY_TOKEN, "") ?: "",
        sessionVpa = prefs.getString(KEY_S_VPA, "") ?: "",
        sessionName = prefs.getString(KEY_S_NAME, "") ?: "",
        sessionEmail = prefs.getString(KEY_S_EMAIL, "") ?: ""
    )

    private fun publish() {
        _snapshot.value = readSnapshot()
    }

    var deviceLabel: String
        get() = _snapshot.value.deviceLabel
        set(value) {
            prefs.edit().putString(KEY_DEVICE_LABEL, value.trim().ifEmpty { "android-node" }).apply()
            publish()
        }

    var ownerVpa: String
        get() = _snapshot.value.ownerVpa
        set(value) {
            prefs.edit().putString(KEY_OWNER_VPA, value.trim().lowercase()).apply()
            publish()
        }

    var simulatedOffline: Boolean
        get() = _snapshot.value.simulatedOffline
        set(value) {
            prefs.edit().putBoolean(KEY_SIM_OFFLINE, value).apply()
            publish()
        }

    var meshEnabled: Boolean
        get() = _snapshot.value.meshEnabled
        set(value) {
            prefs.edit().putBoolean(KEY_MESH_ENABLED, value).apply()
            publish()
        }

    var backendBaseUrl: String
        get() = _snapshot.value.backendBaseUrl
        set(value) {
            prefs.edit().putString(KEY_BACKEND, value.trim()).apply()
            publish()
        }

    var bridgeKey: String
        get() = _snapshot.value.bridgeKey
        set(value) {
            prefs.edit().putString(KEY_BRIDGE_KEY, value.trim()).apply()
            publish()
        }

    val sessionToken: String
        get() = _snapshot.value.sessionToken

    fun saveSession(token: String, vpa: String, name: String, email: String) {
        prefs.edit().putString(KEY_TOKEN, token).putString(KEY_S_VPA, vpa).putString(KEY_S_NAME, name)
            .putString(KEY_S_EMAIL, email).putString(KEY_OWNER_VPA, vpa.lowercase()).apply()
        publish()
    }

    fun clearSession() {
        prefs.edit().remove(KEY_TOKEN).remove(KEY_S_VPA).remove(KEY_S_NAME).remove(KEY_S_EMAIL).apply()
        publish()
    }

    val networkPublicKey: String
        get() = _snapshot.value.networkPublicKey

    val networkPrivateKey: String
        get() = _snapshot.value.networkPrivateKey

    fun cacheNetworkKeys(publicKey: String, privateKey: String) {
        prefs.edit()
            .putString(KEY_NET_PUB, publicKey.trim())
            .putString(KEY_NET_PRIV, privateKey.trim())
            .apply()
        publish()
    }

    companion object {
        private const val KEY_DEVICE_LABEL = "device_label"
        private const val KEY_OWNER_VPA = "owner_vpa"
        private const val KEY_SIM_OFFLINE = "sim_offline"
        private const val KEY_NET_PUB = "network_pub_key"
        private const val KEY_NET_PRIV = "network_priv_key"
        private const val KEY_MESH_ENABLED = "mesh_enabled"
        private const val KEY_BACKEND = "backend_url"
        private const val KEY_BRIDGE_KEY = "bridge_key"
        private const val KEY_TOKEN = "session_token"
        private const val KEY_S_VPA = "session_vpa"
        private const val KEY_S_NAME = "session_name"
        private const val KEY_S_EMAIL = "session_email"
    }
}
