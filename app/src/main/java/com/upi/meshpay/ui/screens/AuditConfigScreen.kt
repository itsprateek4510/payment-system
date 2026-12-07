package com.upi.meshpay.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.upi.meshpay.R
import com.upi.meshpay.data.NodeMode
import com.upi.meshpay.ui.MeshPayUiState
import com.upi.meshpay.ui.components.FeedbackBanner
import com.upi.meshpay.ui.components.SectionCard
import com.upi.meshpay.ui.components.StatusPill
import com.upi.meshpay.ui.components.formatInr
import com.upi.meshpay.ui.components.formatTime
import com.upi.meshpay.ui.theme.MonoFontFamily

@Composable
fun AuditConfigScreen(
    state: MeshPayUiState,
    onSetNodeMode: (NodeMode) -> Unit,
    onSaveConfig: (
        deviceLabel: String,
        ownerVpa: String,
        serverUrl: String,
        bridgeKey: String,
        adminUser: String,
        adminPass: String
    ) -> Unit,
    onFetchPublicKey: () -> Unit,
    onRegenerateLocalKeys: () -> Unit,
    onResetDemoData: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var deviceLabel by remember(state.settings.deviceLabel) { mutableStateOf(state.settings.deviceLabel) }
    var ownerVpa by remember(state.settings.ownerVpa) { mutableStateOf(state.settings.ownerVpa) }
    var serverUrl by remember(state.settings.serverBaseUrl) { mutableStateOf(state.settings.serverBaseUrl) }
    var bridgeKey by remember(state.settings.bridgeKey) { mutableStateOf(state.settings.bridgeKey) }
    var adminUser by remember(state.settings.adminUsername) { mutableStateOf(state.settings.adminUsername) }
    var adminPass by remember { mutableStateOf("demo123") }
    var auditTab by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.ledger_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Configure settlement mode (On-Device vs Remote Spring Boot), node identity, and inspect double-entry audit trails.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            FeedbackBanner(
                message = state.bannerMessage,
                isError = state.isBannerError,
                onDismiss = onDismissBanner
            )
        }

        // Settlement Mode Card
        item {
            SectionCard {
                Text("Settlement Mode", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Use On-Device Engine for standalone offline/interview demos, or connect to a live Spring Boot backend URL.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(
                        selected = state.settings.nodeMode == NodeMode.LOCAL,
                        onClick = { onSetNodeMode(NodeMode.LOCAL) },
                        leadingIcon = { Icon(Icons.Default.PhoneAndroid, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Local Engine") },
                        modifier = Modifier.weight(1f).testTag("mode_local_chip")
                    )
                    FilterChip(
                        selected = state.settings.nodeMode == NodeMode.REMOTE,
                        onClick = { onSetNodeMode(NodeMode.REMOTE) },
                        leadingIcon = { Icon(Icons.Default.Cloud, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Remote Server") },
                        modifier = Modifier.weight(1f).testTag("mode_remote_chip")
                    )
                }
            }
        }

        // Device & Backend Config Card
        item {
            SectionCard {
                Text("Node Identity & Bridge Endpoint", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = deviceLabel,
                        onValueChange = { deviceLabel = it },
                        label = { Text("Device Hop Label") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("config_device_label_input")
                    )
                    OutlinedTextField(
                        value = ownerVpa,
                        onValueChange = { ownerVpa = it },
                        label = { Text("Default Owner VPA") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("config_owner_vpa_input")
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Remote Backend URL (for Remote mode)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("config_server_url_input")
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = bridgeKey,
                    onValueChange = { bridgeKey = it },
                    label = { Text("X-Bridge-Key (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("config_bridge_key_input")
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = adminUser,
                        onValueChange = { adminUser = it },
                        label = { Text("Admin User") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = adminPass,
                        onValueChange = { adminPass = it },
                        label = { Text("Admin Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onSaveConfig(deviceLabel, ownerVpa, serverUrl, bridgeKey, adminUser, adminPass) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("save_config_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Config")
                    }
                    OutlinedButton(
                        onClick = {
                            if (state.settings.nodeMode == NodeMode.REMOTE) onFetchPublicKey()
                            else onRegenerateLocalKeys()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("rotate_or_fetch_key_button")
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.settings.nodeMode == NodeMode.REMOTE) "Fetch Key" else "Rotate RSA Key")
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onResetDemoData,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("reset_demo_data_button")
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset Demo Data (Re-seed Alice & Bob)")
                }
            }
        }

        // Audit Tabs
        item {
            TabRow(selectedTabIndex = auditTab) {
                Tab(
                    selected = auditTab == 0,
                    onClick = { auditTab = 0 },
                    text = { Text("Ledger (${state.ledgerEntries.size})") },
                    modifier = Modifier.testTag("tab_ledger_entries")
                )
                Tab(
                    selected = auditTab == 1,
                    onClick = { auditTab = 1 },
                    text = { Text("Bridge Uploads (${state.bridgeUploads.size})") },
                    modifier = Modifier.testTag("tab_bridge_uploads")
                )
            }
        }

        if (auditTab == 0) {
            if (state.ledgerEntries.isEmpty()) {
                item {
                    SectionCard {
                        Text(
                            "No double-entry ledger rows recorded yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(state.ledgerEntries, key = { it.id }) { entry ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.accountVpa, fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${entry.direction} • bal after: ${formatInr(entry.balanceAfter)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    formatTime(entry.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = (if (entry.direction == "CREDIT") "+" else "-") + formatInr(entry.amount),
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(2.dp))
                                StatusPill(if (entry.direction == "CREDIT") "SETTLED" else "VALID")
                            }
                        }
                    }
                }
            }
        } else {
            if (state.bridgeUploads.isEmpty()) {
                item {
                    SectionCard {
                        Text(
                            "No bridge upload attempts recorded yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(state.bridgeUploads, key = { it.id }) { upload ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Bridge: ${upload.bridgeNodeLabel} (hops: ${upload.hopCount ?: 0})",
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                StatusPill(upload.result)
                            }
                            Text(
                                "hash: ${upload.packetHash.take(24)}...",
                                fontFamily = MonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!upload.errorReason.isNullOrBlank()) {
                                Text(
                                    upload.errorReason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                formatTime(upload.receivedAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
