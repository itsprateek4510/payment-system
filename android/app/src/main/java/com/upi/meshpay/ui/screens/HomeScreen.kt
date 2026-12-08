package com.upi.meshpay.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.upi.meshpay.ui.MeshPayUiState
import com.upi.meshpay.ui.components.AddAccountDialog
import com.upi.meshpay.ui.components.FeedbackBanner
import com.upi.meshpay.ui.components.MetricTile
import com.upi.meshpay.ui.components.QrBitmapBox
import com.upi.meshpay.ui.components.SectionCard
import com.upi.meshpay.ui.components.StatusPill
import com.upi.meshpay.ui.components.formatInr
import com.upi.meshpay.ui.components.formatTime
import com.upi.meshpay.ui.theme.EmeraldDark
import com.upi.meshpay.ui.theme.EmeraldPrimary
import com.upi.meshpay.ui.theme.MonoFontFamily

@Composable
fun HomeScreen(
    state: MeshPayUiState,
    onCreateQr: (receiverVpa: String, amount: String, note: String) -> Unit,
    onOpenScanPay: () -> Unit,
    onOpenMeshRelay: () -> Unit,
    onAddAccount: (vpa: String, name: String, balance: String) -> Unit,
    onSelectPrimaryVpa: (String) -> Unit,
    onSignOut: () -> Unit,
    onDismissBanner: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var receiverVpa by remember(state.primaryVpa) { mutableStateOf(state.primaryVpa) }
    var amount by remember { mutableStateOf("100") }
    var note by remember { mutableStateOf("Coffee") }
    var showAddAccountDialog by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }
    var copiedVpa by remember { mutableStateOf(false) }

    if (showAddAccountDialog) {
        AddAccountDialog(
            onDismiss = { showAddAccountDialog = false },
            onCreate = { v, n, b ->
                onAddAccount(v, n, b)
                showAddAccountDialog = false
            }
        )
    }

    val activeAccount = state.accounts.firstOrNull { it.vpa.equals(state.primaryVpa, true) }
        ?: state.accounts.firstOrNull()
    val pendingPackets = state.packets.count { it.status == "PENDING" || it.status == "ERROR" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hi, ${state.user?.displayName?.substringBefore(" ") ?: "MeshPay"}",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(if (state.settings.simulatedOffline) "OFFLINE TEST" else "CLOUD SYNCED")
                        if (state.settings.isKeyCached) {
                            StatusPill("MESH READY")
                        }
                    }
                }
                IconButton(
                    onClick = onSignOut,
                    modifier = Modifier.testTag("sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = "Sign out",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (state.isBootstrapping) {
            item {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        item {
            FeedbackBanner(
                message = state.bannerMessage,
                isError = state.isBannerError,
                onDismiss = onDismissBanner
            )
        }

        // Primary Wallet Hero Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(listOf(EmeraldDark, EmeraldPrimary))
                    )
                    .padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Wallet Balance",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                            Text(
                                text = formatInr(activeAccount?.balance ?: 0.0),
                                style = MaterialTheme.typography.headlineLarge,
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        Surface(
                            color = Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = "Wallet",
                                tint = Color.White,
                                modifier = Modifier.padding(10.dp).size(24.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeAccount?.vpa ?: "Setting up VPA...",
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                        if (activeAccount != null) {
                            TextButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(activeAccount.vpa))
                                    copiedVpa = true
                                },
                                colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (copiedVpa) "Copied" else "Copy VPA")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onOpenScanPay,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = EmeraldDark
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("home_scan_pay_button")
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan & Pay", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onOpenMeshRelay,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("home_mesh_relay_button")
                        ) {
                            Icon(Icons.Default.Hub, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Mesh ($pendingPackets)")
                        }
                    }
                }
            }
        }

        // Quick Metrics
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile(
                    label = "My VPAs",
                    value = state.accounts.size.toString(),
                    icon = Icons.Default.AccountBalanceWallet,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Settled Txns",
                    value = state.transactions.count { it.status == "SETTLED" }.toString(),
                    icon = Icons.Default.QrCode2,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Receive Money (Generate QR)
        item {
            SectionCard {
                Text("Receive Payment (QR)", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Show a Payment QR on this phone so another phone can scan & pay instantly or via offline mesh.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))

                if (state.accounts.size > 1) {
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
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { onCreateQr(receiverVpa, amount, note) },
                    enabled = state.busyTag != "qr" && receiverVpa.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("create_qr_button")
                ) {
                    Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.busyTag == "qr") "Generating QR..." else "Generate Receive QR")
                }
            }
        }

        // Active QR Display Card
        val qr = state.activeQr
        if (qr != null) {
            item {
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Your Payment QR", style = MaterialTheme.typography.titleLarge)
                        StatusPill(qr.status)
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        QrBitmapBox(
                            payload = qr.qrPayload,
                            contentDescription = "Payment QR for ${qr.receiverVpa}",
                            sizeDp = 200
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    KeyValueRow("Receive To", "${qr.receiverName} (${qr.receiverVpa})")
                    KeyValueRow("Amount", formatInr(qr.amount))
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
                }
            }
        }

        // My VPAs Section
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("My Wallets", style = MaterialTheme.typography.titleLarge)
                    TextButton(
                        onClick = { showAddAccountDialog = true },
                        modifier = Modifier.testTag("add_account_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add VPA")
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (state.accounts.isEmpty()) {
                    Text(
                        "Setting up your wallet...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.accounts.forEachIndexed { idx, acc ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outline)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    receiverVpa = acc.vpa
                                    onSelectPrimaryVpa(acc.vpa)
                                }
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
                                StatusPill(if (acc.vpa.equals(state.primaryVpa, true)) "PRIMARY" else acc.status)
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
                        "No transactions yet. Scan a Receive QR or send an encrypted offline Mesh packet to see live cloud settlements.",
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
