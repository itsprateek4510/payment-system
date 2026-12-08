package com.upi.meshpay.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.upi.meshpay.R
import com.upi.meshpay.ui.MeshPayUiState
import com.upi.meshpay.ui.components.FeedbackBanner
import com.upi.meshpay.ui.components.QrScannerDialog
import com.upi.meshpay.ui.components.SectionCard
import com.upi.meshpay.ui.components.StatusPill
import com.upi.meshpay.ui.components.formatInr
import com.upi.meshpay.ui.components.formatTime
import com.upi.meshpay.ui.theme.MonoFontFamily
import com.upi.meshpay.ui.theme.StatusOkBg
import com.upi.meshpay.ui.theme.StatusOkText

@Composable
fun PayScreen(
    state: MeshPayUiState,
    initialPaymentId: String?,
    onLoadPayment: (String) -> Unit,
    onImportMeshQr: (String) -> Unit,
    onConfirmPayment: (paymentId: String, senderVpa: String) -> Unit,
    onPayViaMesh: (senderVpa: String, receiverVpa: String, amount: Double) -> Unit,
    onNavigateToMesh: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var lookupInput by remember(initialPaymentId) { mutableStateOf(initialPaymentId.orEmpty()) }
    var senderVpa by remember(state.primaryVpa) { mutableStateOf(state.primaryVpa) }
    var showScanner by remember { mutableStateOf(false) }

    LaunchedEffect(initialPaymentId) {
        if (!initialPaymentId.isNullOrBlank()) {
            onLoadPayment(initialPaymentId)
        }
    }

    if (showScanner) {
        QrScannerDialog(
            title = "Scan Payment QR",
            subtitle = "Point camera at a MeshPay Receive QR or Hop QR",
            onDismiss = { showScanner = false },
            onScanned = { scanned ->
                showScanner = false
                if (scanned.contains("import=")) {
                    onImportMeshQr(scanned)
                    onNavigateToMesh()
                } else {
                    lookupInput = scanned
                    onLoadPayment(scanned)
                }
            }
        )
    }

    val activeReq = state.activePayRequest
    val isSettled = activeReq?.status == "SETTLED"
    val isExpired = activeReq?.status == "EXPIRED"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.pay_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Scan any receiver's QR code with your camera to pay online or dispatch offline via Mesh.",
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

        // Camera Scan & Manual Lookup Card
        item {
            SectionCard {
                Button(
                    onClick = { showScanner = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("open_qr_scanner_button")
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Scan QR with Camera", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = lookupInput,
                    onValueChange = { lookupInput = it },
                    label = { Text("Or paste Payment ID / upimesh://pay/... link") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("pay_lookup_input")
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { onLoadPayment(lookupInput) },
                    enabled = state.busyTag != "load_pay" && lookupInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("load_payment_button")
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.busyTag == "load_pay") "Loading..." else "Load Payment Request")
                }
            }
        }

        // Active Payment Checkout Card
        if (activeReq != null) {
            item {
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill("CHECKOUT")
                        StatusPill(activeReq.status)
                    }
                    Spacer(Modifier.height(14.dp))

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                "Amount Due",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatInr(activeReq.amount),
                                style = MaterialTheme.typography.headlineLarge,
                                fontFamily = MonoFontFamily,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "To: ${activeReq.receiverName} (${activeReq.receiverVpa})",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (!activeReq.note.isNullOrBlank()) {
                                Text(
                                    "Note: ${activeReq.note}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                "ID: ${activeReq.paymentId}",
                                fontFamily = MonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    if (isSettled) {
                        Surface(
                            color = StatusOkBg,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, StatusOkText.copy(alpha = 0.25f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Settled", tint = StatusOkText)
                                Column {
                                    Text("Payment Settled Once", color = StatusOkText, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Settled at ${formatTime(activeReq.settledAt)}. Duplicate confirmations are blocked.",
                                        color = StatusOkText,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    } else if (isExpired) {
                        Text(
                            "This payment request has expired. Ask the receiver to create a new QR.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Text("Pay from Your Wallet", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(6.dp))
                        if (state.accounts.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                state.accounts.filter { !it.vpa.equals(activeReq.receiverVpa, true) }.forEach { acc ->
                                    FilterChip(
                                        selected = senderVpa.equals(acc.vpa, true),
                                        onClick = { senderVpa = acc.vpa },
                                        label = { Text("${acc.vpa} (₹${"%.0f".format(acc.balance)})", fontFamily = MonoFontFamily) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                        OutlinedTextField(
                            value = senderVpa,
                            onValueChange = { senderVpa = it },
                            label = { Text("Your Sender VPA") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("pay_sender_vpa_input")
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { onConfirmPayment(activeReq.paymentId, senderVpa) },
                            enabled = state.busyTag != "confirm_pay" && senderVpa.isNotBlank() && !state.settings.simulatedOffline,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("confirm_pay_button")
                        ) {
                            Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (state.busyTag == "confirm_pay") "Settling..."
                                else if (state.settings.simulatedOffline) "Online Pay Paused (Offline Mode)"
                                else "Pay ${formatInr(activeReq.amount)} Now"
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                onPayViaMesh(senderVpa, activeReq.receiverVpa, activeReq.amount)
                                onNavigateToMesh()
                            },
                            enabled = senderVpa.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pay_via_mesh_button")
                        ) {
                            Icon(Icons.Default.Hub, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("No Internet? Send via Offline Mesh")
                        }
                    }
                }
            }
        }

        // Quick pick from recent QR requests
        if (state.paymentRequests.isNotEmpty()) {
            item {
                Text("Recent Payment Requests", style = MaterialTheme.typography.titleMedium)
            }
            items(state.paymentRequests, key = { it.paymentId }) { req ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            lookupInput = req.paymentId
                            onLoadPayment(req.paymentId)
                        }
                        .testTag("payment_request_item_${req.paymentId.take(8)}")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("To ${req.receiverVpa}", fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold)
                            Text(
                                req.note ?: req.paymentId.take(16),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(formatInr(req.amount), fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            StatusPill(req.status)
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
