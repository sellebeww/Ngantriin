package org.umn.ngantriin.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import org.umn.ngantriin.NgantriinApplication
import org.umn.ngantriin.core.AppError
import org.umn.ngantriin.core.Outcome

/**
 * Jalan saat perangkat kembali online: memutar ulang penulisan yang tertahan,
 * lalu me-refresh cache yang dibaca UI.
 */
class SyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? NgantriinApplication)?.container
            ?: return Result.success()

        var networkFailure = !container.outbox.flush()

        val refresh = container.restaurantRepository.refreshRestaurants()
        if (refresh is Outcome.Failure && refresh.error is AppError.Network) networkFailure = true

        container.authRepository.currentUserOrNull()?.let { user ->
            val history = container.queueRepository.refreshHistory(user.id)
            if (history is Outcome.Failure && history.error is AppError.Network) {
                networkFailure = true
            }
            container.notificationRepository.refresh(user.id)
        }

        return if (networkFailure) Result.retry() else Result.success()
    }

    companion object {
        const val NAME = "SyncWorker"
        private const val TAG = "Ngantriin"
    }
}
