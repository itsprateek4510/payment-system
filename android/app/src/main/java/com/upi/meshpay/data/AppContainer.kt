package com.upi.meshpay.data

import android.content.Context
import com.upi.meshpay.data.cloud.AuthRepository
import com.upi.meshpay.BuildConfig
import com.upi.meshpay.data.cloud.RestLedgerRepository
import com.upi.meshpay.data.network.RetrofitClient
import com.upi.meshpay.data.db.MeshPayDatabase
import com.upi.meshpay.mesh.NearbyMeshManager

class AppContainer private constructor(context: Context) {
    private val appContext = context.applicationContext
    val database: MeshPayDatabase = MeshPayDatabase.getInstance(appContext)
    val settings: SettingsStore = SettingsStore(appContext)
    private val retrofitClient = RetrofitClient(
        baseUrlProvider = { settings.backendBaseUrl },
        tokenProvider = { settings.sessionToken },
        onUnauthorized = { settings.clearSession() },
        debugLogging = BuildConfig.DEBUG
    )
    val authRepository: AuthRepository = AuthRepository(appContext, settings, retrofitClient.api)
    val cloudLedgerRepository: RestLedgerRepository = RestLedgerRepository(settings, retrofitClient.api)
    val repository: MeshPayRepository = MeshPayRepository(database, settings, authRepository, cloudLedgerRepository)
    val nearbyMeshManager: NearbyMeshManager = NearbyMeshManager(appContext, repository, settings)

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun get(context: Context): AppContainer =
            instance ?: synchronized(this) {
                instance ?: AppContainer(context).also { instance = it }
            }
    }
}
