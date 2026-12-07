package com.upi.mesh.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.upi.mesh.data.PacketEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeshScreen(vm: MeshViewModel) {
    val s by vm.state.collectAsState()

    Scaffold(topBar = { TopAppBar(title = { Text("UPI Offline Mesh (Android)") }) }) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Setup", fontWeight = FontWeight.Bold)
                    OutlinedTextField(s.serverUrl, vm::updateServerUrl, label = { Text("Backend base URL (ngrok/LAN for real phones)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(s.deviceLabel, vm::updateDeviceLabel, label = { Text("Device label") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(s.ownerVpa, vm::updateOwnerVpa, label = { Text("Owner VPA") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(s.bridgeKey, vm::updateBridgeKey, label = { Text("Bridge key (optional, X-Bridge-Key)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = vm::fetchPublicKey, enabled = s.busy == null) { Text(if (s.busy == "key") "Fetching..." else "Fetch/cache server key") }
                        AssistChip(onClick = {}, label = { Text(if (s.publicKeyCached) "Key cached" else "Key missing") })
                    }
                    Text("Fetch key once with internet. Packet creation works offline after key is cached.", style = MaterialTheme.typography.bodySmall)
                } }
            }

            item {
                Card { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Create encrypted payment packet (offline-capable)", fontWeight = FontWeight.Bold)
                    OutlinedTextField(s.senderVpa, vm::updateSender, label = { Text("Sender VPA") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(s.receiverVpa, vm::updateReceiver, label = { Text("Receiver VPA") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(s.amount, vm::updateAmount, label = { Text("Amount (INR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = vm::createPacket, enabled = s.busy == null) { Text(if (s.busy == "create") "Encrypting..." else "Create packet") }
                        OutlinedButton(onClick = vm::uploadPending, enabled = s.busy == null) { Text(if (s.busy == "upload") "Uploading..." else "Upload pending now") }
                    }
                } }
            }

            item {
                Card { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Automatic offline mesh (Nearby Connections)", fontWeight = FontWeight.Bold)
                    Text("Uses Bluetooth/WiFi/Nearby radios for local discovery + payload exchange (no internet). Packets are store-and-forwarded automatically to connected peers.", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = vm::startMesh, enabled = !s.meshEnabled) { Text("Start mesh") }
                        OutlinedButton(onClick = vm::stopMesh, enabled = s.meshEnabled) { Text("Stop mesh") }
                        AssistChip(onClick = {}, label = { Text(if (s.meshEnabled) "Mesh ON" else "Mesh OFF") })
                    }
                } }
            }

            if (s.message != null) item { Banner(s.message!!, isError = false, onDismiss = vm::clearBanner) }
            if (s.error != null) item { Banner(s.error!!, isError = true, onDismiss = vm::clearBanner) }

            item { Text("Packet inbox/outbox (${s.packets.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            if (s.packets.isEmpty()) {
                item { Text("No packets yet. Create one or receive via mesh.", style = MaterialTheme.typography.bodySmall) }
            } else {
                items(s.packets, key = { it.packetHash }) { p -> PacketCard(p, onDelete = { vm.deletePacket(p.packetHash) }) }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun Banner(text: String, isError: Boolean, onDismiss: () -> Unit) {
    val colors = if (isError) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    else CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    Card(colors = colors) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

@Composable
private fun PacketCard(p: PacketEntity, onDelete: () -> Unit) {
    Card { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.packetId, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            AssistChip(onClick = {}, label = { Text(p.status) })
        }
        Text("${p.amount} INR  ${p.senderVpa} -> ${p.receiverVpa}", style = MaterialTheme.typography.bodyMedium)
        Text("hash: ${p.packetHash.take(18)}...", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        Text("hops: ${p.hopCount}  [${p.hops().joinToString(" -> ")}]", style = MaterialTheme.typography.bodySmall)
        if (!p.lastMessage.isNullOrBlank()) Text(p.lastMessage!!, style = MaterialTheme.typography.bodySmall)
        if (!p.txId.isNullOrBlank()) Text("tx: ${p.txId}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        Row { TextButton(onClick = onDelete) { Text("Delete local") } }
    } }
}
