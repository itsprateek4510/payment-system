package com.upi.meshpay.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.upi.meshpay.R
import com.upi.meshpay.ui.screens.ActivityScreen
import com.upi.meshpay.ui.screens.HomeScreen
import com.upi.meshpay.ui.screens.MeshRelayScreen
import com.upi.meshpay.ui.screens.PayScreen
import com.upi.meshpay.ui.screens.SignInScreen
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data class PayRoute(val paymentId: String? = null)

@Serializable
data class MeshRoute(val importPayload: String? = null)

@Serializable
data object ActivityRoute

private data class NavTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
    val route: Any
)

@Composable
fun MeshPayAppRoot(
    vm: MeshPayViewModel,
    deepLinkPayId: String?,
    deepLinkMeshImport: String?,
    onDeepLinkConsumed: () -> Unit
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentUser = state.user

    if (currentUser == null) {
        LaunchedEffect(Unit) {
            vm.trySilentAutoSignIn(context)
        }
        SignInScreen(
            isSigningIn = state.isSigningIn,
            errorMessage = state.authError,
            signingSha1 = state.signingSha1,
            backendUrl = state.settings.backendBaseUrl,
            onBackendUrlChange = vm::setBackendUrl,
            onSignInClick = { vm.signInWithGoogle(context) },
            onDismissError = vm::clearAuthError
        )
        return
    }

    key(currentUser.uid) {
        AuthenticatedAppScaffold(
            state = state,
            vm = vm,
            deepLinkPayId = deepLinkPayId,
            deepLinkMeshImport = deepLinkMeshImport,
            onDeepLinkConsumed = onDeepLinkConsumed
        )
    }
}

@Composable
private fun AuthenticatedAppScaffold(
    state: MeshPayUiState,
    vm: MeshPayViewModel,
    deepLinkPayId: String?,
    deepLinkMeshImport: String?,
    onDeepLinkConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    LaunchedEffect(deepLinkPayId, deepLinkMeshImport) {
        if (!deepLinkPayId.isNullOrBlank()) {
            navController.navigate(PayRoute(paymentId = deepLinkPayId)) {
                launchSingleTop = true
            }
            onDeepLinkConsumed()
        } else if (!deepLinkMeshImport.isNullOrBlank()) {
            navController.navigate(MeshRoute(importPayload = deepLinkMeshImport)) {
                launchSingleTop = true
            }
            onDeepLinkConsumed()
        }
    }

    val tabs = listOf(
        NavTab(R.string.nav_dashboard, Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, "nav_home", HomeRoute),
        NavTab(R.string.nav_pay, Icons.Filled.QrCodeScanner, Icons.Outlined.QrCodeScanner, "nav_pay", PayRoute()),
        NavTab(R.string.nav_mesh, Icons.Filled.Hub, Icons.Outlined.Hub, "nav_mesh", MeshRoute()),
        NavTab(R.string.nav_ledger, Icons.AutoMirrored.Filled.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong, "nav_activity", ActivityRoute)
    )

    fun navigateToTab(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun isSelected(route: Any): Boolean = when (route) {
        is HomeRoute -> currentDest?.hasRoute<HomeRoute>() == true
        is PayRoute -> currentDest?.hasRoute<PayRoute>() == true
        is MeshRoute -> currentDest?.hasRoute<MeshRoute>() == true
        is ActivityRoute -> currentDest?.hasRoute<ActivityRoute>() == true
        else -> false
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        tabs.forEach { tab ->
                            val selected = isSelected(tab.route)
                            val label = stringResource(tab.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        tabs.forEach { tab ->
                            val selected = isSelected(tab.route)
                            val label = stringResource(tab.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = HomeRoute,
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 840.dp)
                        .align(Alignment.Top)
                ) {
                    composable<HomeRoute> {
                        HomeScreen(
                            state = state,
                            onCreateQr = vm::createQr,
                            onOpenScanPay = { navigateToTab(PayRoute()) },
                            onOpenMeshRelay = { navigateToTab(MeshRoute()) },
                            onAddAccount = vm::addAccount,
                            onSelectPrimaryVpa = vm::setPrimaryVpa,
                            onSignOut = vm::signOut,
                            onDismissBanner = vm::clearBanner
                        )
                    }

                    composable<PayRoute> { entry ->
                        val args = entry.toRoute<PayRoute>()
                        PayScreen(
                            state = state,
                            initialPaymentId = args.paymentId,
                            onLoadPayment = vm::loadPaymentForPay,
                            onImportMeshQr = vm::importPacket,
                            onConfirmPayment = vm::confirmQrPayment,
                            onPayViaMesh = vm::createOfflineMeshFromPay,
                            onNavigateToMesh = { navigateToTab(MeshRoute()) },
                            onDismissBanner = vm::clearBanner
                        )
                    }

                    composable<MeshRoute> { entry ->
                        val args = entry.toRoute<MeshRoute>()
                        MeshRelayScreen(
                            state = state,
                            initialImportUrl = args.importPayload,
                            onSyncNetworkKey = vm::syncNetworkKey,
                            onCreatePacket = vm::createMeshPacket,
                            onSelectPacket = vm::selectPacket,
                            onImportPacket = vm::importPacket,
                            onUploadPacket = vm::uploadPacketAsBridge,
                            onUploadAllPending = vm::uploadAllPending,
                            onDeletePacket = vm::deletePacket,
                            onStartMesh = vm::startMeshRadio,
                            onStopMesh = vm::stopMeshRadio,
                            onBroadcastNow = vm::broadcastNow,
                            onToggleSimulatedOffline = vm::toggleSimulatedOffline,
                            encodeShareUrl = vm::encodeShareUrl,
                            encodePacketJson = vm::encodePacketJson,
                            onDismissBanner = vm::clearBanner
                        )
                    }

                    composable<ActivityRoute> {
                        ActivityScreen(
                            state = state,
                            onSaveDeviceLabel = vm::saveDeviceLabel,
                            onSyncNetworkKey = vm::syncNetworkKey,
                            onSignOut = vm::signOut,
                            onDismissBanner = vm::clearBanner
                        )
                    }
                }
            }
        }
    }
}
