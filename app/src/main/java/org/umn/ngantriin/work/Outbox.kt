package org.umn.ngantriin.work

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import org.umn.ngantriin.core.AppError
import org.umn.ngantriin.core.Outcome
import org.umn.ngantriin.core.runCatchingOutcome
import org.umn.ngantriin.data.local.dao.PendingActionDao
import org.umn.ngantriin.data.local.entity.PendingActionEntity
import java.time.Instant

/**
 * Antrean tulis offline-first.
 *
 * Aturannya: urutan dipertahankan (FIFO), kegagalan jaringan tidak pernah
 * membuang aksi, dan penolakan server berarti server yang menang: aksinya
 * dibuang, perubahan lokal dikembalikan, dan pengguna diberi tahu.
 */
class Outbox(
    private val dao: PendingActionDao,
    private val replay: suspend (PendingAction, queuedAt: Instant) -> Unit,
    private val discard: suspend (PendingAction) -> Unit,
    private val schedule: () -> Unit
) {
    private val json = Json { classDiscriminator = "action" }
    private val lock = Mutex()

    val pendingCount: Flow<Int> = dao.observeCount()
    val isSyncing = MutableStateFlow(false)

    /** Penolakan terakhir dari server yang belum dilihat pengguna. */
    val rejected = MutableStateFlow<AppError?>(null)

    /**
     * Mencoba [online] dulu. Kalau jaringan tidak ada, atau masih ada aksi lama
     * yang antre di depannya, [offline] menerapkan perubahan ke Room dan
     * [action] diantrekan.
     */
    suspend fun <T> write(
        action: PendingAction,
        online: suspend () -> T,
        offline: suspend () -> T
    ): Outcome<T> {
        if (flush()) {
            val outcome = runCatchingOutcome { online() }
            if (!(outcome is Outcome.Failure && outcome.error == AppError.Network)) return outcome
        }
        return runCatchingOutcome { offline().also { park(action) } }
    }

    private suspend fun park(action: PendingAction) {
        dao.insert(
            PendingActionEntity(
                type = action::class.simpleName.orEmpty(),
                payload = json.encodeToString(PendingAction.serializer(), action),
                createdAt = Instant.now()
            )
        )
        schedule()
    }

    /** Membatalkan aksi yang belum sempat terkirim. */
    suspend fun cancel(matches: (PendingAction) -> Boolean) = lock.withLock {
        dao.all().forEach { row -> if (decode(row)?.let(matches) == true) dao.delete(row) }
    }

    /** Mengirim semua yang antre. True kalau antreannya sudah kosong. */
    suspend fun flush(): Boolean = lock.withLock {
        val rows = dao.all()
        if (rows.isEmpty()) return@withLock true
        isSyncing.value = true
        try {
            for (row in rows) {
                val action = decode(row)
                if (action != null) {
                    val outcome = runCatchingOutcome { replay(action, row.createdAt) }
                    if (outcome is Outcome.Failure) {
                        // Berhenti di sini supaya urutan tetap terjaga.
                        if (outcome.error == AppError.Network || outcome.error == AppError.SessionExpired) {
                            return@withLock false
                        }
                        rejected.value = outcome.error
                        runCatchingOutcome { discard(action) }
                    }
                }
                dao.delete(row)
            }
            true
        } finally {
            isSyncing.value = false
        }
    }

    private fun decode(row: PendingActionEntity): PendingAction? =
        runCatching { json.decodeFromString(PendingAction.serializer(), row.payload) }.getOrNull()
}
