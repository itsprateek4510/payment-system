package com.upi.mesh.mesh

import android.content.Context
import android.util.Log
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import com.google.gson.Gson
import com.upi.mesh.data.PacketRepository
import com.upi.mesh.data.SettingsStore
import com.upi.mesh.data.WirePacket
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.nio.charset.StandardCharsets

/**
 * Offline store-and-forward mesh using Google Nearby Connections (P2P_CLUSTER).
 *
 * Why Nearby Connections: works without internet using Bluetooth/WiFi/Nearby radios,
 * handles discovery/connection/authentication callbacks, and supports byte payloads.
 * This is more practical for a demo than raw BLE (MTU/fragmentation) or WiFi Direct
 * (pairing/UX complexity). Tradeoff: requires Google Play services on devices.
 */
class NearbyMeshManager(
    private val context: Context,
    private val repo: PacketRepository,
    private val settings: SettingsStore
) {
    private val tag = "NearbyMeshManager"
    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client by lazy { Nearby.getConnectionsClient(context) }
    private val strategy = Strategy.P2P_CLUSTER
    private val serviceId = "com.upi.mesh.PACKET_MESH"

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log
    private val _connected = MutableStateFlow<Set<String>>(emptySet())
    val connected: StateFlow<Set<String>> = _connected
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    private val endpointNames = mutableMapOf<String, String>()

    fun start() {
        if (_running.value) return
        _running.value = true
        log("Mesh starting as ${settings.deviceLabel}")
        startAdvertising()
        startDiscovery()
    }

    fun stop() {
        _running.value = false
        runCatching { client.stopAdvertising() }
        runCatching { client.stopDiscovery() }
        runCatching { client.stopAllEndpoints() }
        endpointNames.clear()
        _connected.value = emptySet()
        log("Mesh stopped")
    }

    private fun startAdvertising() {
        val options = AdvertisingOptions.Builder().setStrategy(strategy).build()
        client.startAdvertising(settings.deviceLabel, serviceId, connectionLifecycle, options)
            .addOnSuccessListener { log("Advertising started") }
            .addOnFailureListener { log("Advertising failed: ${it.message}") }
    }

    private fun startDiscovery() {
        val options = DiscoveryOptions.Builder().setStrategy(strategy).build()
        client.startDiscovery(serviceId, endpointDiscovery, options)
            .addOnSuccessListener { log("Discovery started") }
            .addOnFailureListener { log("Discovery failed: ${it.message}") }
    }

    private val endpointDiscovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            log("Found ${info.endpointName} ($endpointId), requesting connection")
            client.requestConnection(settings.deviceLabel, endpointId, connectionLifecycle)
                .addOnFailureListener { log("Connection request failed: ${it.message}") }
        }
        override fun onEndpointLost(endpointId: String) {
            log("Lost endpoint $endpointId")
            endpointNames.remove(endpointId)
            _connected.value = _connected.value - endpointId
        }
    }

    private val connectionLifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            endpointNames[endpointId] = info.endpointName
            log("Connection initiated with ${info.endpointName}")
            // Auto-accept (demo). In production use authentication/token confirmation.
            client.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            when (result.status.statusCode) {
                ConnectionsStatusCodes.STATUS_OK -> {
                    _connected.value = _connected.value + endpointId
                    log("Connected to ${endpointNames[endpointId] ?: endpointId}")
                    // Push our store-and-forward packets to the newly connected peer.
                    scope.launch { syncToEndpoint(endpointId) }
                }
                ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED -> log("Connection rejected by ${endpointNames[endpointId]}")
                else -> log("Connection failed (${result.status.statusCode}) to ${endpointNames[endpointId]}")
            }
        }

        override fun onDisconnected(endpointId: String) {
            log("Disconnected from ${endpointNames[endpointId] ?: endpointId}")
            endpointNames.remove(endpointId)
            _connected.value = _connected.value - endpointId
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            val bytes = payload.asBytes() ?: return
            val text = String(bytes, StandardCharsets.UTF_8)
            scope.launch { handleIncoming(text, endpointNames[endpointId]) }
        }
        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) { /* bytes only */ }
    }

    private suspend fun handleIncoming(text: String, fromNode: String?) {
        try {
            // Support either a single packet or a batch envelope.
            if (text.trim().startsWith("[")) {
                val arr = gson.fromJson(text, Array<WirePacket>::class.java)
                var changed = 0
                arr.forEach { if (repo.mergeIncoming(it, fromNode)) changed++ }
                log("Received batch ${arr.size} packets from ${fromNode ?: "peer"} ($changed new/updated)")
                if (changed > 0) {
                    SyncScheduler.enqueueUpload(context)
                    // Forward newly learned packets to other peers (store-and-forward hop)
                    broadcastShareable()
                }
            } else {
                val wire = gson.fromJson(text, WirePacket::class.java)
                val changed = repo.mergeIncoming(wire, fromNode)
                log("Received packet ${wire.packetId} from ${fromNode ?: "peer"} changed=$changed")
                if (changed) {
                    SyncScheduler.enqueueUpload(context)
                    broadcastShareable(exceptEndpoint = null)
                }
            }
        } catch (e: Exception) {
            log("Bad payload from ${fromNode ?: "peer"}: ${e.message}")
        }
    }

    suspend fun syncToEndpoint(endpointId: String) {
        val packets = repo.shareable()
        if (packets.isEmpty()) return
        val wire = packets.map { repo.toWire(it) }
        val json = gson.toJson(wire)
        send(endpointId, json)
        log("Synced ${wire.size} packets to ${endpointNames[endpointId] ?: endpointId}")
    }

    suspend fun broadcastShareable(exceptEndpoint: String? = null) {
        val targets = _connected.value.filter { it != exceptEndpoint }
        if (targets.isEmpty()) return
        val packets = repo.shareable()
        if (packets.isEmpty()) return
        val json = gson.toJson(packets.map { repo.toWire(it) })
        targets.forEach { send(it, json) }
        log("Broadcast ${packets.size} packets to ${targets.size} peers")
    }

    suspend fun broadcastSingle(packetHash: String) {
        val p = repo.shareable().find { it.packetHash == packetHash } ?: return
        val json = gson.toJson(repo.toWire(p))
        _connected.value.forEach { send(it, json) }
        log("Sent packet ${p.packetId} to ${_connected.value.size} peers")
    }

    private fun send(endpointId: String, json: String) {
        val payload = Payload.fromBytes(json.toByteArray(StandardCharsets.UTF_8))
        client.sendPayload(endpointId, payload)
    }

    private fun log(msg: String) {
        Log.i(tag, msg)
        val next = (listOf("${timeNow()}  $msg") + _log.value).take(100)
        _log.value = next
    }

    private fun timeNow(): String = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())

    fun onCleared() { stop(); scope.cancel() }
}
