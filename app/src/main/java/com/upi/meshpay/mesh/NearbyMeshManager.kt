package com.upi.meshpay.mesh

import android.content.Context
import android.util.Log
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.upi.meshpay.data.MeshPayRepository
import com.upi.meshpay.data.SettingsStore
import com.upi.meshpay.data.db.WirePacket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NearbyMeshManager(
    private val context: Context,
    private val repo: MeshPayRepository,
    private val settings: SettingsStore
) {
    private val tag = "NearbyMeshManager"
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client by lazy { Nearby.getConnectionsClient(context) }
    private val strategy = Strategy.P2P_CLUSTER
    private val serviceId = "com.upi.meshpay.PACKET_MESH"

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    private val _connectedPeers = MutableStateFlow<Map<String, String>>(emptyMap())
    val connectedPeers: StateFlow<Map<String, String>> = _connectedPeers.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val endpointNames = mutableMapOf<String, String>()

    fun start() {
        if (_running.value) return
        _running.value = true
        appendLog("Mesh radio starting as ${settings.deviceLabel}")
        startAdvertising()
        startDiscovery()
    }

    fun stop() {
        if (!_running.value) return
        _running.value = false
        runCatching { client.stopAdvertising() }
        runCatching { client.stopDiscovery() }
        runCatching { client.stopAllEndpoints() }
        endpointNames.clear()
        _connectedPeers.value = emptyMap()
        appendLog("Mesh radio stopped")
    }

    private fun startAdvertising() {
        val options = AdvertisingOptions.Builder().setStrategy(strategy).build()
        client.startAdvertising(settings.deviceLabel, serviceId, connectionLifecycle, options)
            .addOnSuccessListener { appendLog("Advertising started (${settings.deviceLabel})") }
            .addOnFailureListener { appendLog("Advertising unavailable: ${it.localizedMessage ?: "check permissions/radios"}") }
    }

    private fun startDiscovery() {
        val options = DiscoveryOptions.Builder().setStrategy(strategy).build()
        client.startDiscovery(serviceId, endpointDiscovery, options)
            .addOnSuccessListener { appendLog("Peer discovery started") }
            .addOnFailureListener { appendLog("Discovery unavailable: ${it.localizedMessage ?: "check permissions/radios"}") }
    }

    private val endpointDiscovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            appendLog("Discovered peer ${info.endpointName} ($endpointId)")
            client.requestConnection(settings.deviceLabel, endpointId, connectionLifecycle)
                .addOnFailureListener { appendLog("Connect failed: ${it.localizedMessage}") }
        }

        override fun onEndpointLost(endpointId: String) {
            val name = endpointNames.remove(endpointId) ?: endpointId
            _connectedPeers.value = _connectedPeers.value - endpointId
            appendLog("Peer lost: $name")
        }
    }

    private val connectionLifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            endpointNames[endpointId] = info.endpointName
            appendLog("Handshake initiated with ${info.endpointName}")
            client.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            val name = endpointNames[endpointId] ?: endpointId
            when (result.status.statusCode) {
                ConnectionsStatusCodes.STATUS_OK -> {
                    _connectedPeers.value = _connectedPeers.value + (endpointId to name)
                    appendLog("Connected to $name")
                    scope.launch { syncToEndpoint(endpointId) }
                }
                ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED -> {
                    appendLog("Connection rejected by $name")
                }
                else -> {
                    appendLog("Connection failed (${result.status.statusCode}) with $name")
                }
            }
        }

        override fun onDisconnected(endpointId: String) {
            val name = endpointNames.remove(endpointId) ?: endpointId
            _connectedPeers.value = _connectedPeers.value - endpointId
            appendLog("Disconnected from $name")
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            val bytes = payload.asBytes() ?: return
            val text = String(bytes, StandardCharsets.UTF_8)
            scope.launch { handleIncoming(text, endpointNames[endpointId]) }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }

    private suspend fun handleIncoming(text: String, fromNode: String?) {
        try {
            val trimmed = text.trim()
            if (trimmed.startsWith("[")) {
                val list = json.decodeFromString<List<WirePacket>>(trimmed)
                var changed = 0
                list.forEach { if (repo.mergeIncomingFromNearby(it, fromNode)) changed++ }
                appendLog("Synced batch (${list.size} pkts) from ${fromNode ?: "peer"}; $changed new")
                if (changed > 0) {
                    SyncScheduler.enqueueUpload(context)
                    broadcastShareable()
                }
            } else {
                val wire = json.decodeFromString<WirePacket>(trimmed)
                val changed = repo.mergeIncomingFromNearby(wire, fromNode)
                appendLog("Received ${wire.packetId} from ${fromNode ?: "peer"} (new=$changed)")
                if (changed) {
                    SyncScheduler.enqueueUpload(context)
                    broadcastShareable()
                }
            }
        } catch (e: Exception) {
            appendLog("Ignored malformed payload from ${fromNode ?: "peer"}: ${e.message}")
        }
    }

    suspend fun syncToEndpoint(endpointId: String) {
        val packets = repo.getShareableWirePackets()
        if (packets.isEmpty()) return
        send(endpointId, json.encodeToString(packets))
        appendLog("Pushed ${packets.size} packet(s) to ${endpointNames[endpointId] ?: endpointId}")
    }

    suspend fun broadcastShareable() {
        val targets = _connectedPeers.value.keys
        if (targets.isEmpty()) return
        val packets = repo.getShareableWirePackets()
        if (packets.isEmpty()) return
        val payloadJson = json.encodeToString(packets)
        targets.forEach { send(it, payloadJson) }
        appendLog("Broadcast ${packets.size} packet(s) to ${targets.size} peer(s)")
    }

    private fun send(endpointId: String, text: String) {
        client.sendPayload(endpointId, Payload.fromBytes(text.toByteArray(StandardCharsets.UTF_8)))
    }

    private fun appendLog(msg: String) {
        Log.i(tag, msg)
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        _log.value = (listOf("$ts  $msg") + _log.value).take(60)
    }

    fun onCleared() {
        stop()
        scope.cancel()
    }
}
