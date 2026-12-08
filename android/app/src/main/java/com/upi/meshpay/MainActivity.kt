package com.upi.meshpay

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.upi.meshpay.ui.MeshPayAppRoot
import com.upi.meshpay.ui.MeshPayViewModel
import com.upi.meshpay.ui.theme.MeshPayTheme

class MainActivity : ComponentActivity() {
    private val vm: MeshPayViewModel by viewModels { MeshPayViewModel.factory() }

    private var deepLinkPayId by mutableStateOf<String?>(null)
    private var deepLinkMeshImport by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDeepLink(intent)

        setContent {
            MeshPayTheme {
                MeshPayAppRoot(
                    vm = vm,
                    deepLinkPayId = deepLinkPayId,
                    deepLinkMeshImport = deepLinkMeshImport,
                    onDeepLinkConsumed = {
                        deepLinkPayId = null
                        deepLinkMeshImport = null
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "upimesh") return
        when (data.host) {
            "pay" -> {
                val id = data.pathSegments.firstOrNull()
                if (!id.isNullOrBlank()) {
                    deepLinkPayId = id
                }
            }
            "mesh" -> {
                val imp = data.getQueryParameter("import")
                if (!imp.isNullOrBlank()) {
                    deepLinkMeshImport = data.toString()
                }
            }
        }
    }
}
