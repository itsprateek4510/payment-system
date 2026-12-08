package com.upi.meshpay.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.upi.meshpay.data.cloud.SessionUser
import com.upi.meshpay.MeshPayApp
import com.upi.meshpay.data.NodeSettingsSnapshot
import com.upi.meshpay.data.cloud.AuthSignInResult
import com.upi.meshpay.data.db.AccountEntity
import com.upi.meshpay.data.db.BridgeUploadEntity
import com.upi.meshpay.data.db.LedgerEntryEntity
import com.upi.meshpay.data.db.MeshPacketEntity
import com.upi.meshpay.data.db.PaymentRequestEntity
import com.upi.meshpay.data.db.TransactionEntity
import com.upi.meshpay.mesh.MeshForegroundService
import com.upi.meshpay.mesh.SyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MeshPayUiState(
    val user: SessionUser? = null,
    val isSigningIn: Boolean = false,
    val isBootstrapping: Boolean = false,
    val authError: String? = null,
    val signingSha1: String? = null,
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

    val primaryVpa: String
        get() = accounts.firstOrNull { it.vpa.equals(settings.ownerVpa, true) }?.vpa
            ?: accounts.firstOrNull()?.vpa
            ?: settings.ownerVpa
}

@OptIn(ExperimentalCoroutinesApi::class)
class MeshPayViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as MeshPayApp).container
    private val authRepo = container.authRepository
    private val repo = container.repository
    private val settings = container.settings
    private val nearby = container.nearbyMeshManager

    private val _state = MutableStateFlow(
        MeshPayUiState(
            user = authRepo.currentUser,
            signingSha1 = authRepo.getAppSigningSha1(),
            settings = settings.snapshot.value
        )
    )
    val state: StateFlow<MeshPayUiState> = _state.asStateFlow()

    private var silentSignInAttempted = false

    init {
        viewModelScope.launch {
            authRepo.authStateFlow.collect { user ->
                _state.update {
                    it.copy(
                        user = user,
                        authError = null,
                        activeQr = if (user == null) null else it.activeQr,
                        activePayRequest = if (user == null) null else it.activePayRequest
                    )
                }
                if (user != null) {
                    bootstrapCurrentUser(user)
                }
            }
        }

        viewModelScope.launch {
            authRepo.authStateFlow
                .flatMapLatest { user ->
                    if (user == null) {
                        flowOf(CloudCollectionsBundle())
                    } else {
                        combine(
                            repo.observeAccounts(user.uid),
                            repo.observePaymentRequests(user.uid),
                            repo.observeTransactions(user.uid),
                            repo.observeLedgerEntries(user.uid),
                            repo.observeBridgeUploads(user.uid)
                        ) { accounts, qrs, txs, ledger, uploads ->
                            CloudCollectionsBundle(accounts, qrs, txs, ledger, uploads)
                        }
                    }
                }
                .collect { cloud ->
                    _state.update { current ->
                        val updatedQr = current.activeQr?.let { cur ->
                            cloud.qrs.firstOrNull { it.paymentId == cur.paymentId } ?: cur
                        } ?: cloud.qrs.firstOrNull { it.status == "PENDING" } ?: cloud.qrs.firstOrNull()

                        val updatedPay = current.activePayRequest?.let { cur ->
                            cloud.qrs.firstOrNull { it.paymentId == cur.paymentId } ?: cur
                        }

                        current.copy(
                            accounts = cloud.accounts,
                            paymentRequests = cloud.qrs,
                            activeQr = updatedQr,
                            activePayRequest = updatedPay,
                            transactions = cloud.txs,
                            ledgerEntries = cloud.ledger,
                            bridgeUploads = cloud.uploads
                        )
                    }
                }
        }

        viewModelScope.launch {
            combine(
                settings.snapshot,
                repo.observePackets(),
                nearby.running,
                nearby.connectedPeers,
                nearby.log
            ) { snap, packets, running, peers, logs ->
                DeviceMeshBundle(snap, packets, running, peers, logs)
            }.collect { local ->
                _state.update {
                    it.copy(
                        settings = local.settings,
                        packets = local.packets,
                        meshRunning = local.running,
                        connectedPeers = local.peers,
                        radioLogs = local.logs
                    )
                }
            }
        }
    }

    fun setBackendUrl(url: String) {
        settings.backendBaseUrl = url
    }

    private fun bootstrapCurrentUser(user: SessionUser) = viewModelScope.launch {
        _state.update { it.copy(isBootstrapping = true) }
        try {
            withContext(Dispatchers.IO) { repo.bootstrapUser(user) }
            _state.update { it.copy(isBootstrapping = false) }
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isBootstrapping = false,
                    bannerMessage = e.message ?: "Unable to sync wallet. Offline Mesh remains available if key was cached.",
                    isBannerError = true
                )
            }
        }
    }

    // ---- Auth ----

    fun trySilentAutoSignIn(activityContext: Context) {
        if (silentSignInAttempted || authRepo.currentUser != null) return
        silentSignInAttempted = true
        viewModelScope.launch {
            _state.update { it.copy(isSigningIn = true) }
            val result = authRepo.trySilentAutoSignIn(activityContext)
            _state.update {
                when (result) {
                    is AuthSignInResult.Success -> it.copy(isSigningIn = false, authError = null)
                    is AuthSignInResult.Error -> it.copy(isSigningIn = false, authError = result.message)
                    else -> it.copy(isSigningIn = false)
                }
            }
        }
    }

    fun signInWithGoogle(activityContext: Context) = viewModelScope.launch {
        _state.update { it.copy(isSigningIn = true, authError = null) }
        when (val result = authRepo.signInWithGoogle(activityContext)) {
            is AuthSignInResult.Success -> _state.update { it.copy(isSigningIn = false, authError = null) }
            is AuthSignInResult.Cancelled -> _state.update {
                it.copy(
                    isSigningIn = false,
                    authError = "Google Sign-In did not complete. If no account chooser appeared, register this APK's SHA-1 fingerprint below in Google Cloud Console (Android OAuth client) and check the backend URL."
                )
            }
            is AuthSignInResult.NoCredential -> _state.update {
                it.copy(
                    isSigningIn = false,
                    authError = "No Google credential returned. Confirm a Google account is signed in on this phone and add this APK's SHA-1 fingerprint below in Google Cloud Console (Android OAuth client) and check the backend URL."
                )
            }
            is AuthSignInResult.Error -> _state.update { it.copy(isSigningIn = false, authError = result.message) }
        }
    }

    fun signOut() = viewModelScope.launch {
        nearby.stop()
        authRepo.signOut()
        _state.update {
            MeshPayUiState(
                user = null,
                signingSha1 = authRepo.getAppSigningSha1(),
                settings = settings.snapshot.value
            )
        }
    }

    fun clearAuthError() = _state.update { it.copy(authError = null) }

    fun clearBanner() = _state.update { it.copy(bannerMessage = null, isBannerError = false) }

    private fun showInfo(msg: String) = _state.update {
        it.copy(busyTag = null, bannerMessage = msg, isBannerError = false)
    }

    private fun showError(msg: String) = _state.update {
        it.copy(busyTag = null, bannerMessage = msg, isBannerError = true)
    }

    // ---- Accounts & Receive QR ----

    fun addAccount(vpa: String, holderName: String, balanceText: String) = viewModelScope.launch {
        val uid = authRepo.currentUser?.uid ?: return@launch showError("Sign in first")
        val bal = balanceText.toDoubleOrNull()
        if (bal == null || bal < 0 || bal > 50000) {
            showError("Enter a valid starting balance between 0 and 50,000")
            return@launch
        }
        _state.update { it.copy(busyTag = "account") }
        try {
            val acc = withContext(Dispatchers.IO) { repo.addAccount(uid, vpa, holderName, bal) }
            showInfo("Created VPA ${acc.vpa} with INR ${"%.2f".format(acc.balance)}")
        } catch (e: Exception) {
            showError(e.message ?: "Failed to create VPA")
        }
    }

    fun setPrimaryVpa(vpa: String) {
        settings.ownerVpa = vpa
        showInfo("Active VPA set to $vpa")
    }

    fun createQr(receiverVpa: String, amountText: String, note: String) = viewModelScope.launch {
        val uid = authRepo.currentUser?.uid ?: return@launch showError("Sign in first")
        val amount = amountText.toDoubleOrNull()
        if (amount == null || amount <= 0) {
            showError("Enter a valid amount > 0")
            return@launch
        }
        _state.update { it.copy(busyTag = "qr") }
        try {
            val qr = withContext(Dispatchers.IO) { repo.createQr(uid, receiverVpa, amount, note) }
            _state.update { it.copy(activeQr = qr) }
            showInfo("Payment QR ready for ${qr.receiverVpa} (INR ${"%.2f".format(qr.amount)})")
        } catch (e: Exception) {
            showError(e.message ?: "Failed to create Payment QR")
        }
    }

    // ---- Scan & Pay ----

    fun loadPaymentForPay(rawInput: String) = viewModelScope.launch {
        val paymentId = extractPaymentId(rawInput)
        if (paymentId.isBlank()) {
            showError("Scan or enter a valid MeshPay QR / Payment ID")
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

    fun confirmQrPayment(paymentId: String, senderVpa: String) = viewModelScope.launch {
        val uid = authRepo.currentUser?.uid ?: return@launch showError("Sign in first")
        _state.update { it.copy(busyTag = "confirm_pay") }
        try {
            val settled = withContext(Dispatchers.IO) { repo.confirmQrPayment(uid, paymentId, senderVpa) }
            _state.update { it.copy(activePayRequest = settled) }
            showInfo("Paid INR ${"%.2f".format(settled.amount)} to ${settled.receiverVpa}")
        } catch (e: Exception) {
            showError(e.message ?: "Payment failed")
        }
    }

    fun createOfflineMeshFromPay(senderVpa: String, receiverVpa: String, amount: Double) = viewModelScope.launch {
        _state.update { it.copy(busyTag = "encrypt") }
        try {
            val pkt = withContext(Dispatchers.IO) { repo.createLocalMeshPacket(senderVpa, receiverVpa, amount) }
            _state.update { it.copy(selectedPacketHash = pkt.packetHash) }
            showInfo("Encrypted offline packet ${pkt.packetId} ready in Mesh Relay")
        } catch (e: Exception) {
            showError(e.message ?: "Packet encryption failed")
        }
    }

    // ---- Mesh Relay Flow ----

    fun syncNetworkKey() = viewModelScope.launch {
        val uid = authRepo.currentUser?.uid ?: return@launch showError("Sign in first")
        _state.update { it.copy(busyTag = "key") }
        try {
            withContext(Dispatchers.IO) { repo.refreshNetworkKeys(uid) }
            showInfo("Network encryption key synced & cached for offline use")
        } catch (e: Exception) {
            showError("Key sync failed: ${e.message}")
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
            showInfo("Encrypted packet ${pkt.packetId} created offline")
        } catch (e: Exception) {
            showError(e.message ?: "Failed to encrypt packet")
        }
    }

    fun selectPacket(packetHash: String) {
        _state.update { it.copy(selectedPacketHash = packetHash) }
    }

    fun importPacket(rawText: String) = viewModelScope.launch {
        if (rawText.isBlank()) {
            showError("Scan a Hop QR or paste an upimesh://mesh?import=... packet")
            return@launch
        }
        _state.update { it.copy(busyTag = "import") }
        try {
            val pkt = withContext(Dispatchers.IO) { repo.importPacketFromText(rawText) }
            _state.update { it.copy(selectedPacketHash = pkt.packetHash) }
            if (!settings.simulatedOffline) {
                SyncScheduler.enqueueUpload(getApplication())
            }
            showInfo("Imported ${pkt.packetId} onto ${settings.deviceLabel} (hops: ${pkt.hopCount})")
        } catch (e: Exception) {
            showError("Import failed: ${e.message}")
        }
    }

    fun uploadPacketAsBridge(packetHash: String) = viewModelScope.launch {
        _state.update { it.copy(busyTag = packetHash) }
        try {
            val res = withContext(Dispatchers.IO) { repo.uploadPacketAsBridge(packetHash) }
            showInfo("Bridge ${res.result}: ${res.message}")
        } catch (e: Exception) {
            showError(e.message ?: "Bridge upload failed")
        }
    }

    fun uploadAllPending() = viewModelScope.launch {
        if (settings.simulatedOffline) {
            showError("Offline Test Mode is ON. Turn it off before uploading via Bridge.")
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
        showInfo("Removed packet from local outbox")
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
        showInfo("Synced packets to ${_state.value.connectedPeers.size} nearby peer(s)")
    }

    // ---- Node Config ----

    fun saveDeviceLabel(label: String) {
        settings.deviceLabel = label
        showInfo("Device hop name updated to ${settings.deviceLabel}")
    }

    fun toggleSimulatedOffline(offline: Boolean) {
        settings.simulatedOffline = offline
        if (!offline) {
            SyncScheduler.enqueueUpload(getApplication())
        }
        showInfo(
            if (offline) "Offline Test Mode ON — auto cloud bridge paused"
            else "Online Mode — queued mesh packets ready for bridge settlement"
        )
    }

    fun extractPaymentId(raw: String): String {
        val t = raw.trim()
        return when {
            t.contains("/pay/") -> t.substringAfterLast("/pay/").substringBefore("?").trim()
            t.startsWith("upimesh://pay/") -> t.removePrefix("upimesh://pay/").substringBefore("?").trim()
            else -> t
        }
    }

    private data class CloudCollectionsBundle(
        val accounts: List<AccountEntity> = emptyList(),
        val qrs: List<PaymentRequestEntity> = emptyList(),
        val txs: List<TransactionEntity> = emptyList(),
        val ledger: List<LedgerEntryEntity> = emptyList(),
        val uploads: List<BridgeUploadEntity> = emptyList()
    )

    private data class DeviceMeshBundle(
        val settings: NodeSettingsSnapshot,
        val packets: List<MeshPacketEntity>,
        val running: Boolean,
        val peers: Map<String, String>,
        val logs: List<String>
    )

    companion object {
        fun factory(): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as Application
                MeshPayViewModel(app)
            }
        }
    }
}
