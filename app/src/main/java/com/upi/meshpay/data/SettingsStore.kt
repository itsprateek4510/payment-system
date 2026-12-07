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
    val meshEnabled: Boolean
) {
    val isKeyCached: Boolean
        get() = networkPublicKey.isNotBlank() && networkPrivateKey.isNotBlank()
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
        meshEnabled = prefs.getBoolean(KEY_MESH_ENABLED, false)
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
    }
}
