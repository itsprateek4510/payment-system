package com.upi.meshpay

import android.app.Application
import com.upi.meshpay.data.AppContainer
import com.upi.meshpay.mesh.SyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MeshPayApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer.get(this)
        appScope.launch {
            container.repository.initDemoData()
        }
        SyncScheduler.enqueuePeriodic(this)
    }
}
