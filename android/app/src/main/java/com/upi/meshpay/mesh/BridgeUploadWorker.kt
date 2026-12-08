package com.upi.meshpay.mesh

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.upi.meshpay.data.AppContainer

class BridgeUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = AppContainer.get(applicationContext)
        if (container.settings.simulatedOffline || container.authRepository.currentUser == null) {
            return Result.success()
        }
        val (handled, total) = container.repository.uploadAllPending()
        return if (handled < total) Result.retry() else Result.success()
    }
}
