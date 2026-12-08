package org.umn.ngantriin

import android.app.Application
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import org.umn.ngantriin.di.AppContainer
import org.umn.ngantriin.work.SyncScheduler

/**
 * Composition root. Menyimpan satu [AppContainer] dan menjalankan beberapa
 * job yang hidup selama proses aplikasi.
 */
class NgantriinApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)

        container.notificationHelper.createChannels()
        container.pushTokenSync.syncIn(container.applicationScope)
        container.queueNotificationScheduler.start(container.applicationScope)

        // Menyusul aksi yang tertahan saat perangkat offline.
        SyncScheduler.schedulePeriodic(this)

        // Selama proses hidup, kirim begitu jaringan kembali tanpa menunggu backoff WorkManager.
        container.applicationScope.launch {
            container.connectivityObserver.online.filter { it }.collect { container.outbox.flush() }
        }
    }
}
