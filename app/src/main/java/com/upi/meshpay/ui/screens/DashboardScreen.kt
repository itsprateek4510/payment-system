package com.upi.meshpay.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.upi.meshpay.R
import com.upi.meshpay.data.NodeMode
import com.upi.meshpay.ui.MeshPayUiState
import com.upi.meshpay.ui.components.AddAccountDialog
import com.upi.meshpay.ui.components.AdminLoginDialog
import com.upi.meshpay.ui.components.FeedbackBanner
import com.upi.meshpay.ui.components.MetricTile
import com.upi.meshpay.ui.components.QrBitmapBox
import com.upi.meshpay.ui.components.SectionCard
import com.upi.meshpay.ui.components.StatusPill
import com.upi.meshpay.ui.components.formatInr
import com.upi.meshpay.ui.components.formatTime
import com.upi.meshpay.ui.theme.MonoFontFamily

@Composable
fun DashboardScreen(
    state: MeshPayUiState,
    onCreateQr: (receiverVpa: String, amount: String, note: String) -> Unit,
    onOpenPayer: (paymentId: String) -> Unit,
    onAddAccount: (vpa: String, name: String, balance: String) -> Unit,
    onLoginAdmin: (String, String) -> Unit,
    onLogoutAdmin: () -> Unit,
    onSyncRemote: () -> Unit,
    onDismissBanner: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var receiverVpa by remember { mutableStateOf("bob@demo") }
    var amount by remember { mutableStateOf("100") }
    var note by remember { mutableStateOf("Interview demo payment") }
    var showLoginDialog by remember { mutableStateOf(false) }
    var showAddAccountDialog by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }

    if (showLoginDialog) {
        AdminLoginDialog(
            defaultUsername = state.settings.adminUsername,
            onDismiss = { showLoginDialog = false },
            onLogin = { u, p ->
                onLoginAdmin(u, p)
                showLoginDialog = false
            }
        )
    }

    if (showAddAccountDialog) {
        AddAccountDialog(
            onDismiss = { showAddAccountDialog = false },
            onCreate = { v, n, b ->
                onAddAccount(v, n, b)
                showAddAccountDialog = false
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header + Mode / Auth bar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.dashboard_title),
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = stringResource(R.string.dashboard_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = {
                            if (state.settings.isAdminLoggedIn) onLogoutAdmin()
                            else showLoginDialog = true
                        },
                        modifier = Modifier.testTag("admin_auth_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (state.settings.isAdminLoggedIn) Icons.Default.LockOpen else Icons.Default.Lock,
                            contentDescription = if (state.settings.isAdminLoggedIn) "Admin unlocked" else "Admin locked",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        if (state.settings.nodeMode == NodeMode.LOCAL) "LOCAL ENGINE" else "REMOTE SERVER"
                    )
                    StatusPill(
                        if (state.settings.simulatedOffline) "SIMULATED OFFLINE" else "ONLINE"
                    )
                    if (state.settings.nodeMode == NodeMode.REMOTE) {
                        TextButton(
                            onClick = onSyncRemote,
                            modifier = Modifier.testTag("sync_remote_button")
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = "Sync remote", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sync")
                        }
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

        // KPI Metrics 2x2
        item {
            val totalBalance = state.accounts.sumOf { it.balance }
            val pendingPackets = state.packets.count { it.status == "PENDING" || it.status == "ERROR" }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricTile(
                        label = "Ledger Liquidity",
                        value = "₹${"%.0f".format(totalBalance)}",
                        icon = Icons.Default.AccountBalanceWallet,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Settled Txns",
                        value = state.transactions.count { it.status == "SETTLED" }.toString(),
                        icon = Icons.Default.ReceiptLong,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricTile(
                        label = "Active VPAs",
                        value = state.accounts.size.toString(),
                        icon = Icons.Default.QrCode2,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "Mesh Outbox",
                        value = "$pendingPackets pending",
                        icon = Icons.Default.Hub,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Create QR Section (gated by Admin session just like web dashboard)
        item {
            SectionCard {
                if (!state.settings.isAdminLoggedIn) {
                    Text("Admin Session Locked", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Sign in as demo admin (demo / demo123) to generate payment QRs and add accounts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { showLoginDialog = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open_login_button")
                    ) {
                        Text("Admin Login")
                    }
                } else {
                    Text("Create Payment QR", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Generate a single-settlement QR request for any active receiver VPA.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))

                    if (state.accounts.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            state.accounts.forEach { acc ->
                                FilterChip(
                                    selected = receiverVpa.equals(acc.vpa, ignoreCase = true),
                                    onClick = { receiverVpa = acc.vpa },
                                    label = { Text(acc.vpa, fontFamily = MonoFontFamily) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    OutlinedTextField(
                        value = receiverVpa,
                        onValueChange = { receiverVpa = it },
                        label = { Text("Receiver VPA") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("qr_receiver_vpa_input")
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = amount,
                            onValueChange = { amount = it },
                            label = { Text("Amount (INR)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("qr_amount_input")
                        )
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = { Text("Note") },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f).testTag("qr_note_input")
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { onCreateQr(receiverVpa, amount, note) },
                        enabled = state.busyTag != "qr",
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("create_qr_button")
                    ) {
                        Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (state.busyTag == "qr") "Creating QR..." else "Create Payment QR")
                    }
                }
            }
        }

        // Active QR Display Card
        item {
            val qr = state.activeQr
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Active Payment QR", style = MaterialTheme.typography.titleLarge)
                    if (qr != null) StatusPill(qr.status)
                }
                Spacer(Modifier.height(10.dp))

                if (qr == null) {
                    Text(
                        "No QR created yet. Create one above to display a scannable payment code.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        QrBitmapBox(
                            payload = qr.qrPayload,
                            contentDescription = "Payment QR for ${qr.receiverVpa}",
                            sizeDp = 196
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    KeyValueRow("Receiver", "${qr.receiverName} (${qr.receiverVpa})")
                    KeyValueRow("Amount", formatInr(qr.amount))
                    KeyValueRow("Payment ID", qr.paymentId, mono = true)
                    if (!qr.note.isNullOrBlank()) {
                        KeyValueRow("Note", qr.note)
                    }
                    KeyValueRow("Pay Link", qr.qrPayload, mono = true)
                    Spacer(Modifier.height(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(qr.qrPayload))
                                copiedNotice = true
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("copy_qr_link_button")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (copiedNotice) "Copied" else "Copy Link")
                        }
                        OutlinedButton(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "Pay ${formatInr(qr.amount)} to ${qr.receiverVpa}: ${qr.qrPayload}")
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share Pay Link"))
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("share_qr_link_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onOpenPayer(qr.paymentId) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open_payer_screen_button")
                    ) {
                        Text("Open Payer Checkout")
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Accounts Section
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Accounts & Balances", style = MaterialTheme.typography.titleLarge)
                    TextButton(
                        onClick = { showAddAccountDialog = true },
                        modifier = Modifier.testTag("add_account_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add VPA")
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (state.accounts.isEmpty()) {
                    Text("No accounts seeded yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    state.accounts.forEachIndexed { idx, acc ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outline)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { receiverVpa = acc.vpa }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(acc.vpa, fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold)
                                Text(acc.holderName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(formatInr(acc.balance), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(2.dp))
                                StatusPill(acc.status)
                            }
                        }
                    }
                }
            }
        }

        // Recent Transactions Header
        item {
            Text("Recent Transactions (${state.transactions.size})", style = MaterialTheme.typography.titleLarge)
        }

        if (state.transactions.isEmpty()) {
            item {
                SectionCard {
                    Text(
                        "No transactions settled yet. Create a QR or send an encrypted offline mesh packet to see settlements here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(state.transactions, key = { it.id }) { tx ->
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
                                text = "${tx.senderVpa} → ${tx.receiverVpa}",
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            StatusPill(tx.status)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatInr(tx.amount),
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = formatTime(tx.settledAt ?: tx.createdAt),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "hash: ${tx.packetHash.take(20)}...",
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun KeyValueRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(88.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (mono) MonoFontFamily else MaterialTheme.typography.bodySmall.fontFamily,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}
