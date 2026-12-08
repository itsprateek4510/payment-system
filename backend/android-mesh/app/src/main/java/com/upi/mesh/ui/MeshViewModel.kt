package com.upi.mesh.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.upi.mesh.MeshApp
import com.upi.mesh.data.PacketEntity
import com.upi.mesh.mesh.MeshForegroundService
import com.upi.mesh.mesh.SyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UiState(
    val serverUrl: String = "",
    val deviceLabel: String = "",
    val ownerVpa: String = "",
    val bridgeKey: String = "",
    val senderVpa: String = "alice@demo",
    val receiverVpa: String = "bob@demo",
    val amount: String = "50",
    val packets: List<PacketEntity> = emptyList(),
    val busy: String? = null,
    val message: String? = null,
    val error: String? = null,
    val publicKeyCached: Boolean = false,
    val meshEnabled: Boolean = false
)

class MeshViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as MeshApp).container
    private val repo = container.repository
    private val settings = container.settings

    private val _state = MutableStateFlow(
        UiState(
            serverUrl = settings.serverBaseUrl,
            deviceLabel = settings.deviceLabel,
            ownerVpa = settings.ownerVpa,
            bridgeKey = settings.bridgeKey,
            senderVpa = settings.ownerVpa,
            publicKeyCached = !settings.cachedPublicKey.isNullOrBlank(),
            meshEnabled = settings.meshEnabled
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repo.observePackets().collect { packets ->
                _state.update { it.copy(packets = packets, publicKeyCached = !settings.cachedPublicKey.isNullOrBlank()) }
            }
        }
    }

    fun updateServerUrl(v: String) = _state.update { it.copy(serverUrl = v) }
    fun updateDeviceLabel(v: String) = _state.update { it.copy(deviceLabel = v) }
    fun updateOwnerVpa(v: String) = _state.update { it.copy(ownerVpa = v) }
    fun updateBridgeKey(v: String) = _state.update { it.copy(bridgeKey = v) }
    fun updateSender(v: String) = _state.update { it.copy(senderVpa = v) }
    fun updateReceiver(v: String) = _state.update { it.copy(receiverVpa = v) }
    fun updateAmount(v: String) = _state.update { it.copy(amount = v) }
    fun clearBanner() = _state.update { it.copy(message = null, error = null) }

    fun saveSettings() {
        settings.serverBaseUrl = _state.value.serverUrl
        settings.deviceLabel = _state.value.deviceLabel
        settings.ownerVpa = _state.value.ownerVpa
        settings.bridgeKey = _state.value.bridgeKey
        _state.update { it.copy(message = "Settings saved", error = null) }
    }

    fun fetchPublicKey() = viewModelScope.launch {
        saveSettings()
        _state.update { it.copy(busy = "key", error = null, message = null) }
        try {
            withContext(Dispatchers.IO) {
                repo.getServerPublicKey(forceRefresh = true)
                runCatching { repo.registerDeviceIfNeeded() }
            }
            _state.update { it.copy(busy = null, publicKeyCached = true, message = "Server public key cached. Offline packet creation is ready.") }
        } catch (e: Exception) {
            _state.update { it.copy(busy = null, error = "Key fetch failed: ${e.message}") }
        }
    }

    fun createPacket() = viewModelScope.launch {
        saveSettings()
        val s = _state.value
        val amount = s.amount.toDoubleOrNull()
        if (amount == null || amount <= 0) {
            _state.update { it.copy(error = "Enter a valid amount") }; return@launch
        }
        _state.update { it.copy(busy = "create", error = null, message = null) }
        try {
            val p = withContext(Dispatchers.IO) { repo.createLocalPacket(s.senderVpa, s.receiverVpa, amount) }
            SyncScheduler.enqueueUpload(getApplication())
            _state.update { it.copy(busy = null, message = "Encrypted packet created locally (${p.packetId}). It will auto-sync to nearby peers and auto-upload when internet is available.") }
        } catch (e: Exception) {
            _state.update { it.copy(busy = null, error = "Create failed: ${e.message}. Fetch/cache server key first (needs internet once).") }
        }
    }

    fun uploadPending() = viewModelScope.launch {
        saveSettings()
        _state.update { it.copy(busy = "upload", error = null, message = null) }
        try {
            SyncScheduler.enqueueUpload(getApplication())
            val (ok, total) = withContext(Dispatchers.IO) {
                val pending = repo.pendingForUpload()
                if (pending.isEmpty()) return@withContext 0 to 0
                var success = 0
                for (packet in pending) {
                    try {
                        repo.markUploading(packet.packetHash)
                        val res = container.api.ingest(packet.copy(status = "UPLOADING"), settings.deviceLabel)
                        repo.applyBridgeResult(packet.copy(status = "UPLOADING"), res)
                        success++
                    } catch (e: Exception) {
                        repo.markError(packet, e.message ?: "Upload failed")
                    }
                }
                success to pending.size
            }
            if (total == 0) {
                _state.update { it.copy(busy = null, message = "No pending packets to upload.") }
            } else {
                _state.update { it.copy(busy = null, message = "Bridge upload attempted for $ok/$total packets. Check statuses below.") }
            }
        } catch (e: Exception) {
            _state.update { it.copy(busy = null, error = "Upload failed: ${e.message}") }
        }
    }

    fun startMesh() {
        saveSettings()
        MeshForegroundService.start(getApplication())
        _state.update { it.copy(meshEnabled = true, message = "Mesh started. Nearby peers will auto-discover and exchange packets.") }
    }

    fun stopMesh() {
        MeshForegroundService.stop(getApplication())
        _state.update { it.copy(meshEnabled = false, message = "Mesh stopped.") }
    }

    fun deletePacket(hash: String) = viewModelScope.launch { repo.delete(hash) }

    companion object {
        fun factory(): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = (this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as Application)
                MeshViewModel(app)
            }
        }
    }
}
