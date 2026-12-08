package com.upi.mesh

import android.app.Application
import com.upi.mesh.data.AppContainer
import com.upi.mesh.mesh.SyncScheduler

class MeshApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer.get(this)
        SyncScheduler.enqueuePeriodic(this)
    }
}
