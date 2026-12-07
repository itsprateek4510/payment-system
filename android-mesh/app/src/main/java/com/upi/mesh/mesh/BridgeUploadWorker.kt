package com.upi.mesh.mesh

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.upi.mesh.data.AppContainer

class BridgeUploadWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = AppContainer.get(applicationContext)
        val repo = container.repository
        val settings = container.settings
        val api = container.api

        val pending = repo.pendingForUpload()
        if (pending.isEmpty()) return Result.success()

        var hadError = false
        for (packet in pending) {
            try {
                repo.markUploading(packet.packetHash)
                val res = api.ingest(packet.copy(status = com.upi.mesh.data.PacketStatus.UPLOADING.name), settings.deviceLabel)
                repo.applyBridgeResult(packet.copy(status = com.upi.mesh.data.PacketStatus.UPLOADING.name), res)
            } catch (e: Exception) {
                hadError = true
                repo.markError(packet, e.message ?: "Upload failed")
            }
        }
        return if (hadError) Result.retry() else Result.success()
    }
}
