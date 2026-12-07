package com.upi.meshpay.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.upi.meshpay.MeshPayApp
import com.upi.meshpay.data.NodeMode
import com.upi.meshpay.data.NodeSettingsSnapshot
import com.upi.meshpay.data.db.AccountEntity
import com.upi.meshpay.data.db.BridgeUploadEntity
import com.upi.meshpay.data.db.LedgerEntryEntity
import com.upi.meshpay.data.db.MeshPacketEntity
import com.upi.meshpay.data.db.PaymentRequestEntity
import com.upi.meshpay.data.db.TransactionEntity
import com.upi.meshpay.mesh.MeshForegroundService
import com.upi.meshpay.mesh.SyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MeshPayUiState(
    val settings: NodeSettingsSnapshot,
    val accounts: List<AccountEntity> = emptyList(),
    val paymentRequests: List<PaymentRequestEntity> = emptyList(),
    val activeQr: PaymentRequestEntity? = null,
    val activePayRequest: PaymentRequestEntity? = null,
    val transactions: List<TransactionEntity> = emptyList(),
    val ledgerEntries: List<LedgerEntryEntity> = emptyList(),
    val packets: List<MeshPacketEntity> = emptyList(),
    val selectedPacketHash: String? = null,
    val bridgeUploads: List<BridgeUploadEntity> = emptyList(),
    val meshRunning: Boolean = false,
    val connectedPeers: Map<String, String> = emptyMap(),
    val radioLogs: List<String> = emptyList(),
    val busyTag: String? = null,
    val bannerMessage: String? = null,
    val isBannerError: Boolean = false
) {
    val selectedPacket: MeshPacketEntity?
        get() = packets.firstOrNull { it.packetHash == selectedPacketHash } ?: packets.firstOrNull()
}

class MeshPayViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as MeshPayApp).container
    private val repo = container.repository
    private val settings = container.settings
    private val nearby = container.nearbyMeshManager

    private val _state = MutableStateFlow(MeshPayUiState(settings = settings.snapshot.value))
    val state: StateFlow<MeshPayUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                settings.snapshot,
                repo.observeAccounts(),
                repo.observePaymentRequests(),
                repo.observeTransactions(),
                repo.observePackets()
            ) { snap, accounts, qrs, txs, packets ->
                Triple(snap, accounts to qrs, txs to packets)
            }.collect { (snap, accAndQr, txAndPkt) ->
                val (accounts, qrs) = accAndQr
                val (txs, packets) = txAndPkt
                _state.update { current ->
                    val updatedQr = current.activeQr?.let { cur ->
                        qrs.firstOrNull { it.paymentId == cur.paymentId } ?: cur
                    } ?: qrs.firstOrNull()
                    val updatedPay = current.activePayRequest?.let { cur ->
                        qrs.firstOrNull { it.paymentId == cur.paymentId } ?: cur
                    }
                    current.copy(
                        settings = snap,
                        accounts = accounts,
                        paymentRequests = qrs,
                        activeQr = updatedQr,
                        activePayRequest = updatedPay,
                        transactions = txs,
                        packets = packets
                    )
                }
            }
        }

        viewModelScope.launch {
            combine(
                repo.observeLedgerEntries(),
                repo.observeBridgeUploads(),
                nearby.running,
                nearby.connectedPeers,
                nearby.log
            ) { ledger, uploads, running, peers, logs ->
                Triple(ledger to uploads, running to peers, logs)
            }.collect { (ledgerAndUploads, radioState, logs) ->
                _state.update {
                    it.copy(
                        ledgerEntries = ledgerAndUploads.first,
                        bridgeUploads = ledgerAndUploads.second,
                        meshRunning = radioState.first,
                        connectedPeers = radioState.second,
                        radioLogs = logs
                    )
                }
            }
        }
    }

    fun clearBanner() = _state.update { it.copy(bannerMessage = null, isBannerError = false) }

    private fun showInfo(msg: String) = _state.update {
        it.copy(busyTag = null, bannerMessage = msg, isBannerError = false)
    }

    private fun showError(msg: String) = _state.update {
        it.copy(busyTag = null, bannerMessage = msg, isBannerError = true)
    }

    // ---- Admin Auth & Accounts ----

    fun loginAdmin(username: String, password: String) {
        if (username.trim() == settings.adminUsername && password == settings.adminPassword) {
            settings.isAdminLoggedIn = true
            showInfo("Signed in as $username")
        } else {
            showError("Invalid credentials (demo default: demo / demo123)")
        }
    }

    fun logoutAdmin() {
        settings.isAdminLoggedIn = false
        showInfo("Signed out of Admin Dashboard")
    }

    fun addAccount(vpa: String, holderName: String, balanceText: String) = viewModelScope.launch {
        val bal = balanceText.toDoubleOrNull()
        if (bal == null || bal < 0) {
            showError("Enter a valid non-negative starting balance")
            return@launch
        }
        _state.update { it.copy(busyTag = "account") }
        try {
            val acc = withContext(Dispatchers.IO) { repo.addAccount(vpa, holderName, bal) }
            showInfo("Created account ${acc.vpa} with INR ${"%.2f".format(acc.balance)}")
        } catch (e: Exception) {
            showError(e.message ?: "Failed to create account")
        }
    }

    // ---- Receiver QR Flow ----

    fun createQr(receiverVpa: String, amountText: String, note: String) = viewModelScope.launch {
        val amount = amountText.toDoubleOrNull()
        if (amount == null || amount <= 0) {
            showError("Enter a valid payment amount > 0")
            return@launch
        }
        _state.update { it.copy(busyTag = "qr") }
        try {
            val qr = withContext(Dispatchers.IO) { repo.createQr(receiverVpa, amount, note) }
            _state.update { it.copy(activeQr = qr) }
            showInfo("QR payment request created for ${qr.receiverVpa} (INR ${"%.2f".format(qr.amount)})")
        } catch (e: Exception) {
            showError(e.message ?: "Failed to create QR")
        }
    }

    fun selectQr(req: PaymentRequestEntity) {
        _state.update { it.copy(activeQr = req) }
    }

    // ---- Payer Flow ----

    fun loadPaymentForPay(rawInput: String) = viewModelScope.launch {
        val paymentId = extractPaymentId(rawInput)
        if (paymentId.isBlank()) {
            showError("Enter a valid Payment ID or pay link")
            return@launch
        }
        _state.update { it.copy(busyTag = "load_pay") }
        try {
            val req = withContext(Dispatchers.IO) { repo.getPaymentRequest(paymentId) }
            if (req == null) {
                showError("Payment request not found: $paymentId")
            } else {
                _state.update { it.copy(activePayRequest = req, busyTag = null, bannerMessage = null) }
            }
        } catch (e: Exception) {
            showError(e.message ?: "Unable to load payment request")
        }
    }

    fun confirmQrPayment(paymentId: String, senderVpa: String, amount: Double) = viewModelScope.launch {
        _state.update { it.copy(busyTag = "confirm_pay") }
        try {
            val settled = withContext(Dispatchers.IO) { repo.confirmQrPayment(paymentId, senderVpa, amount) }
            _state.update { it.copy(activePayRequest = settled) }
            showInfo("Payment settled once (${settled.receiverVpa} received INR ${"%.2f".format(settled.amount)})")
        } catch (e: Exception) {
            showError(e.message ?: "Payment confirmation failed")
        }
    }

    fun createOfflineMeshFromPay(senderVpa: String, receiverVpa: String, amount: Double) = viewModelScope.launch {
        _state.update { it.copy(busyTag = "encrypt") }
        try {
            val pkt = withContext(Dispatchers.IO) { repo.createLocalMeshPacket(senderVpa, receiverVpa, amount) }
            _state.update { it.copy(selectedPacketHash = pkt.packetHash) }
            showInfo("Encrypted packet ${pkt.packetId} saved to Mesh Outbox for offline relay")
        } catch (e: Exception) {
            showError(e.message ?: "Packet encryption failed")
        }
    }

    // ---- Mesh Relay Flow ----

    fun fetchPublicKey() = viewModelScope.launch {
        _state.update { it.copy(busyTag = "key") }
        try {
            withContext(Dispatchers.IO) { repo.fetchOrRefreshPublicKey() }
            showInfo("Server RSA public key cached. Offline packet encryption is ready.")
        } catch (e: Exception) {
            showError("Key fetch failed: ${e.message}")
        }
    }

    fun createMeshPacket(senderVpa: String, receiverVpa: String, amountText: String) = viewModelScope.launch {
        val amount = amountText.toDoubleOrNull()
        if (amount == null || amount <= 0) {
            showError("Enter a valid amount > 0")
            return@launch
        }
        _state.update { it.copy(busyTag = "encrypt") }
        try {
            val pkt = withContext(Dispatchers.IO) {
                repo.createLocalMeshPacket(senderVpa, receiverVpa, amount)
            }
            _state.update { it.copy(selectedPacketHash = pkt.packetHash) }
            if (!settings.simulatedOffline) {
                SyncScheduler.enqueueUpload(getApplication())
            }
            if (_state.value.meshRunning && _state.value.connectedPeers.isNotEmpty()) {
                withContext(Dispatchers.IO) { nearby.broadcastShareable() }
            }
            showInfo("Encrypted offline packet ${pkt.packetId} created (hash ${pkt.packetHash.take(10)}...)")
        } catch (e: Exception) {
            showError(e.message ?: "Failed to encrypt packet")
        }
    }

    fun selectPacket(packetHash: String) {
        _state.update { it.copy(selectedPacketHash = packetHash) }
    }

    fun importPacket(rawText: String) = viewModelScope.launch {
        if (rawText.isBlank()) {
            showError("Paste packet JSON or an upimesh://mesh?import=... link")
            return@launch
        }
        _state.update { it.copy(busyTag = "import") }
        try {
            val pkt = withContext(Dispatchers.IO) { repo.importPacketFromText(rawText) }
            _state.update { it.copy(selectedPacketHash = pkt.packetHash) }
            showInfo("Imported ${pkt.packetId} onto ${settings.deviceLabel} (hops: ${pkt.hopCount})")
        } catch (e: Exception) {
            showError("Import failed: ${e.message}")
        }
    }

    fun simulateRelayHop(packetHash: String, relayNodeName: String) = viewModelScope.launch {
        _state.update { it.copy(busyTag = "hop") }
        try {
            val pkt = withContext(Dispatchers.IO) { repo.simulateLocalHop(packetHash, relayNodeName) }
            showInfo("Relayed ${pkt.packetId} through $relayNodeName (total hops: ${pkt.hopCount})")
        } catch (e: Exception) {
            showError(e.message ?: "Hop simulation failed")
        }
    }

    fun uploadPacketAsBridge(packetHash: String) = viewModelScope.launch {
        _state.update { it.copy(busyTag = packetHash) }
        try {
            val res = withContext(Dispatchers.IO) {
                repo.uploadPacketAsBridge(packetHash, forceDuplicateTest = true)
            }
            showInfo("Bridge result: ${res.result} — ${res.message}")
        } catch (e: Exception) {
            showError(e.message ?: "Bridge upload failed")
        }
    }

    fun uploadAllPending() = viewModelScope.launch {
        if (settings.simulatedOffline) {
            showError("Simulated Offline Mode is ON. Turn it off before uploading via Bridge.")
            return@launch
        }
        _state.update { it.copy(busyTag = "upload_all") }
        try {
            val (handled, total) = withContext(Dispatchers.IO) { repo.uploadAllPending() }
            if (total == 0) {
                showInfo("No pending packets in outbox.")
            } else {
                showInfo("Bridge processed $handled/$total pending packet(s).")
            }
        } catch (e: Exception) {
            showError(e.message ?: "Batch upload failed")
        }
    }

    fun deletePacket(packetHash: String) = viewModelScope.launch {
        withContext(Dispatchers.IO) { repo.deletePacket(packetHash) }
        showInfo("Removed packet from local device store")
    }

    fun encodeShareUrl(packet: MeshPacketEntity): String = repo.encodeShareUrl(packet)
    fun encodePacketJson(packet: MeshPacketEntity): String = repo.encodePacketJson(packet)

    // ---- Nearby Radio Mesh ----

    fun startMeshRadio() {
        MeshForegroundService.start(getApplication())
        showInfo("Nearby P2P Mesh Radio started as ${settings.deviceLabel}")
    }

    fun stopMeshRadio() {
        MeshForegroundService.stop(getApplication())
        showInfo("Nearby P2P Mesh Radio stopped")
    }

    fun broadcastNow() = viewModelScope.launch {
        withContext(Dispatchers.IO) { nearby.broadcastShareable() }
        showInfo("Broadcasted shareable packets to ${_state.value.connectedPeers.size} peer(s)")
    }

    // ---- Settings & Node Config ----

    fun setNodeMode(mode: NodeMode) {
        settings.nodeMode = mode
        showInfo(
            if (mode == NodeMode.LOCAL) "Switched to On-Device Settlement Engine"
            else "Switched to Remote Spring Boot Server (${settings.serverBaseUrl})"
        )
    }

    fun saveNodeConfig(
        deviceLabel: String,
        ownerVpa: String,
        serverUrl: String,
        bridgeKey: String,
        adminUser: String,
        adminPass: String
    ) {
        settings.deviceLabel = deviceLabel
        settings.ownerVpa = ownerVpa
        settings.serverBaseUrl = serverUrl
        settings.bridgeKey = bridgeKey
        if (adminUser.isNotBlank()) settings.adminUsername = adminUser
        if (adminPass.isNotBlank()) settings.adminPassword = adminPass
        showInfo("Node configuration saved")
    }

    fun toggleSimulatedOffline(offline: Boolean) {
        settings.simulatedOffline = offline
        if (!offline) {
            SyncScheduler.enqueueUpload(getApplication())
        }
        showInfo(
            if (offline) "Simulated Offline Mode ON — bridge uploads paused"
            else "Device Online — queued mesh packets ready for bridge settlement"
        )
    }

    fun syncRemoteDashboard() = viewModelScope.launch {
        _state.update { it.copy(busyTag = "sync_remote") }
        try {
            withContext(Dispatchers.IO) { repo.syncRemoteDashboardData() }
            showInfo("Synced accounts and transactions from ${settings.serverBaseUrl}")
        } catch (e: Exception) {
            showError("Remote sync failed: ${e.message}")
        }
    }

    fun regenerateLocalKeys() {
        settings.regenerateLocalKeyPair()
        showInfo("Generated fresh RSA-2048 server keypair")
    }

    fun resetDemoData() = viewModelScope.launch {
        _state.update { it.copy(busyTag = "reset") }
        try {
            withContext(Dispatchers.IO) { repo.resetDemoData() }
            _state.update { it.copy(activeQr = null, activePayRequest = null, selectedPacketHash = null) }
            showInfo("Reset demo accounts (alice@demo ₹10,000, bob@demo ₹5,000) and cleared logs")
        } catch (e: Exception) {
            showError(e.message ?: "Reset failed")
        }
    }

    private fun extractPaymentId(raw: String): String {
        val t = raw.trim()
        return when {
            t.contains("/pay/") -> t.substringAfterLast("/pay/").substringBefore("?").trim()
            t.startsWith("upimesh://pay/") -> t.removePrefix("upimesh://pay/").substringBefore("?").trim()
            else -> t
        }
    }

    companion object {
        fun factory(): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as Application
                MeshPayViewModel(app)
            }
        }
    }
}
