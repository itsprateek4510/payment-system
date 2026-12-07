package com.upi.meshpay.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.upi.meshpay.R
import com.upi.meshpay.data.db.MeshPacketEntity
import com.upi.meshpay.ui.MeshPayUiState
import com.upi.meshpay.ui.components.FeedbackBanner
import com.upi.meshpay.ui.components.QrBitmapBox
import com.upi.meshpay.ui.components.SectionCard
import com.upi.meshpay.ui.components.StatusPill
import com.upi.meshpay.ui.components.formatInr
import com.upi.meshpay.ui.theme.MonoFontFamily

@Composable
fun MeshRelayScreen(
    state: MeshPayUiState,
    initialImportUrl: String?,
    onFetchPublicKey: () -> Unit,
    onCreatePacket: (senderVpa: String, receiverVpa: String, amount: String) -> Unit,
    onSelectPacket: (packetHash: String) -> Unit,
    onImportPacket: (rawText: String) -> Unit,
    onSimulateHop: (packetHash: String, relayLabel: String) -> Unit,
    onUploadPacket: (packetHash: String) -> Unit,
    onUploadAllPending: () -> Unit,
    onDeletePacket: (packetHash: String) -> Unit,
    onStartMesh: () -> Unit,
    onStopMesh: () -> Unit,
    onBroadcastNow: () -> Unit,
    onToggleSimulatedOffline: (Boolean) -> Unit,
    encodeShareUrl: (MeshPacketEntity) -> String,
    encodePacketJson: (MeshPacketEntity) -> String,
    onDismissBanner: () -> Unit
) {
    val clipboard = LocalClipboardManager.current

    var senderVpa by remember { mutableStateOf(state.settings.ownerVpa.ifBlank { "alice@demo" }) }
    var receiverVpa by remember { mutableStateOf("bob@demo") }
    var amount by remember { mutableStateOf("50") }
    var relayLabel by remember { mutableStateOf("relay-phone-2") }
    var importText by remember { mutableStateOf("") }
    var showRadioLog by remember { mutableStateOf(false) }

    LaunchedEffect(initialImportUrl) {
        if (!initialImportUrl.isNullOrBlank()) {
            onImportPacket(initialImportUrl)
        }
    }

    val meshPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        // Even if some optional permissions are declined, start Nearby service and surface radio log if blocked
        if (results.values.any { it } || results.isEmpty()) {
            onStartMesh()
        }
    }

    fun requestPermissionsAndStartMesh() {
        val perms = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }
        meshPermissionLauncher.launch(perms.toTypedArray())
    }

    val selected = state.selectedPacket

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
                    .clip(MaterialTheme.shapes.large)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_mesh_hero),
                    contentDescription = "Offline mesh packet relay illustration",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.25f),
                                    Color.Black.copy(alpha = 0.78f)
                                )
                            )
                        )
                        .padding(16.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.mesh_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White
                        )
                        Text(
                            text = "Node: ${state.settings.deviceLabel} • RSA-OAEP + AES-256-GCM",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f),
                            fontFamily = MonoFontFamily
                        )
                    }
                }
            }
        }

        item {
            FeedbackBanner(
                message = state.bannerMessage,
                isError = state.isBannerError,
                onDismiss = onDismissBanner
            )
        }

        // Offline Mode + Key Cache Status
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Default.WifiOff,
                            contentDescription = "Offline toggle",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text("Simulate Offline Mode", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Pause bridge uploads to test store-and-forward",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = state.settings.simulatedOffline,
                        onCheckedChange = onToggleSimulatedOffline,
                        modifier = Modifier.testTag("simulated_offline_switch")
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusPill(if (state.settings.isKeyCached) "CACHED" else "MISSING")
                        StatusPill(if (state.settings.simulatedOffline) "OFFLINE" else "ONLINE")
                    }
                    OutlinedButton(
                        onClick = onFetchPublicKey,
                        enabled = state.busyTag != "key",
                        modifier = Modifier.heightIn(min = 48.dp).testTag("fetch_server_key_button")
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.busyTag == "key") "Fetching..." else "Cache Key")
                    }
                }
            }
        }

        // Nearby Connections Radio Card
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Podcasts, contentDescription = "Nearby mesh radio", tint = MaterialTheme.colorScheme.primary)
                        Text("Nearby P2P Radio", style = MaterialTheme.typography.titleMedium)
                    }
                    StatusPill(if (state.meshRunning) "MESH ON" else "OFFLINE")
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Auto-discovers nearby phones over Bluetooth & Wi-Fi Direct (P2P_CLUSTER) with zero internet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { requestPermissionsAndStartMesh() },
                        enabled = !state.meshRunning,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("start_mesh_button")
                    ) {
                        Text("Start Mesh")
                    }
                    OutlinedButton(
                        onClick = onStopMesh,
                        enabled = state.meshRunning,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("stop_mesh_button")
                    ) {
                        Text("Stop Mesh")
                    }
                }
                if (state.meshRunning) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Connected peers: ${state.connectedPeers.size}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = onBroadcastNow, modifier = Modifier.testTag("broadcast_mesh_button")) {
                                Text("Sync Peers")
                            }
                            TextButton(onClick = { showRadioLog = !showRadioLog }) {
                                Text(if (showRadioLog) "Hide Log" else "Radio Log")
                            }
                        }
                    }
                    if (showRadioLog && state.radioLogs.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                state.radioLogs.take(6).forEach { line ->
                                    Text(line, fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Create Encrypted Offline Packet
        item {
            SectionCard {
                Text("Create Encrypted Packet (Offline)", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Encrypts {senderVpa, receiverVpa, amount, nonce, signedAt} locally with cached RSA-2048 public key.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = senderVpa,
                    onValueChange = { senderVpa = it },
                    label = { Text("Sender VPA") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("mesh_sender_vpa_input")
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = receiverVpa,
                        onValueChange = { receiverVpa = it },
                        label = { Text("Receiver VPA") },
                        singleLine = true,
                        modifier = Modifier.weight(1.3f).testTag("mesh_receiver_vpa_input")
                    )
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Amount (INR)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("mesh_amount_input")
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onCreatePacket(senderVpa, receiverVpa, amount) },
                        enabled = state.busyTag != "encrypt",
                        modifier = Modifier.weight(1.3f).heightIn(min = 48.dp).testTag("create_mesh_packet_button")
                    ) {
                        Icon(Icons.Default.EnhancedEncryption, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.busyTag == "encrypt") "Encrypting..." else "Encrypt Packet")
                    }
                    OutlinedButton(
                        onClick = onUploadAllPending,
                        enabled = state.busyTag != "upload_all",
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("upload_all_pending_button")
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Upload All")
                    }
                }
            }
        }

        // Selected Packet Hop & Transfer Card
        if (selected != null) {
            item {
                val shareUrl = remember(selected.packetHash, selected.hopCount, selected.hopsJson) {
                    encodeShareUrl(selected)
                }
                val packetJson = remember(selected.packetHash, selected.hopCount, selected.hopsJson) {
                    encodePacketJson(selected)
                }
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Packet Hop & Bridge", style = MaterialTheme.typography.titleLarge)
                        StatusPill(selected.status)
                    }
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        QrBitmapBox(
                            payload = shareUrl,
                            contentDescription = "Mesh packet hop QR for ${selected.packetId}",
                            sizeDp = 180
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "${selected.packetId} • ${formatInr(selected.amount)}",
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${selected.senderVpa} → ${selected.receiverVpa}",
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Hops (${selected.hopCount}): ${selected.hops().joinToString(" → ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "SHA-256: ${selected.packetHash.take(28)}...",
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))

                    // Simulate Hop row
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = relayLabel,
                            onValueChange = { relayLabel = it },
                            label = { Text("Relay Node Label") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("relay_node_input")
                        )
                        OutlinedButton(
                            onClick = { onSimulateHop(selected.packetHash, relayLabel) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("simulate_hop_button")
                        ) {
                            Icon(Icons.Default.Hub, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("+Hop")
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(packetJson)) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("copy_packet_json_button")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy JSON")
                        }
                        Button(
                            onClick = { onUploadPacket(selected.packetHash) },
                            enabled = state.busyTag != selected.packetHash,
                            modifier = Modifier.weight(1.2f).heightIn(min = 48.dp).testTag("upload_bridge_button")
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (selected.status == "SETTLED") "Re-upload (Test Dup)"
                                else "Bridge Upload"
                            )
                        }
                    }
                }
            }
        }

        // Import Packet Hop Card
        item {
            SectionCard {
                Text("Import Hop Packet", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    label = { Text("Paste Packet JSON or upimesh://mesh?import=... link") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("import_packet_input")
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        onImportPacket(importText)
                        importText = ""
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("import_packet_button")
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Import Packet onto This Device")
                }
            }
        }

        // Store-and-forward Inbox/Outbox
        item {
            Text(
                "Local Packet Inbox/Outbox (${state.packets.size})",
                style = MaterialTheme.typography.titleLarge
            )
        }

        if (state.packets.isEmpty()) {
            item {
                SectionCard {
                    Text(
                        "No packets stored locally yet. Encrypt a packet above or receive one from a nearby peer.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(state.packets, key = { it.packetHash }) { pkt ->
                val isSelected = selected?.packetHash == pkt.packetHash
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectPacket(pkt.packetHash) }
                        .testTag("packet_card_${pkt.packetId}")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(pkt.packetId, fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
                            StatusPill(pkt.status)
                        }
                        Text(
                            "${formatInr(pkt.amount)}  •  ${pkt.senderVpa} → ${pkt.receiverVpa}",
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "Hops (${pkt.hopCount}): ${pkt.hops().joinToString(" → ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!pkt.lastMessage.isNullOrBlank()) {
                            Text(
                                pkt.lastMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = { onUploadPacket(pkt.packetHash) },
                                modifier = Modifier.testTag("packet_upload_${pkt.packetId}")
                            ) {
                                Text(if (pkt.status == "SETTLED") "Test Duplicate" else "Upload")
                            }
                            IconButton(
                                onClick = { onDeletePacket(pkt.packetHash) },
                                modifier = Modifier.testTag("packet_delete_${pkt.packetId}")
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Delete packet",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
