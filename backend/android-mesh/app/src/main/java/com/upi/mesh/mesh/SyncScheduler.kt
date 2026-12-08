package com.upi.mesh.mesh

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

object SyncScheduler {
    private const val UNIQUE_WORK = "bridge-upload"

    fun enqueueUpload(context: Context) {
        val req = OneTimeWorkRequestBuilder<BridgeUploadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 20, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_WORK, ExistingWorkPolicy.KEEP, req)
    }

    fun enqueuePeriodic(context: Context) {
        val req = PeriodicWorkRequestBuilder<BridgeUploadWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("bridge-upload-periodic", ExistingPeriodicWorkPolicy.KEEP, req)
    }
}
