package com.upi.meshpay.data

import android.content.Context
import com.upi.meshpay.data.cloud.AuthRepository
import com.upi.meshpay.data.cloud.FirestoreLedgerRepository
import com.upi.meshpay.data.db.MeshPayDatabase
import com.upi.meshpay.mesh.NearbyMeshManager

class AppContainer private constructor(context: Context) {
    private val appContext = context.applicationContext
    val database: MeshPayDatabase = MeshPayDatabase.getInstance(appContext)
    val settings: SettingsStore = SettingsStore(appContext)
    val authRepository: AuthRepository = AuthRepository(appContext)
    val cloudLedgerRepository: FirestoreLedgerRepository = FirestoreLedgerRepository(appContext, settings)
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
