package com.upi.meshpay

import android.app.Application
import com.upi.meshpay.data.AppContainer
import com.upi.meshpay.mesh.SyncScheduler

class MeshPayApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer.get(this)
        SyncScheduler.enqueuePeriodic(this)
    }
}
