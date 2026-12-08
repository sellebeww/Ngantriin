package org.umn.ngantriin.data.repository

import android.util.Log
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.umn.ngantriin.core.AppError
import org.umn.ngantriin.core.Outcome
import org.umn.ngantriin.core.runCatchingOutcome
import org.umn.ngantriin.data.local.dao.QueueDao
import org.umn.ngantriin.data.local.dao.RestaurantDao
import org.umn.ngantriin.data.mapper.toDomain
import org.umn.ngantriin.data.mapper.toEntity
import org.umn.ngantriin.data.remote.datasource.QueueRemoteDataSource
import org.umn.ngantriin.data.remote.datasource.RestaurantRemoteDataSource
import org.umn.ngantriin.domain.model.ActiveQueue
import org.umn.ngantriin.domain.model.QueueEntry
import org.umn.ngantriin.domain.model.QueueHistoryItem
import org.umn.ngantriin.domain.model.QueueMath
import org.umn.ngantriin.domain.model.QueuePosition
import org.umn.ngantriin.domain.model.QueueStats
import org.umn.ngantriin.domain.model.QueueStatus
import org.umn.ngantriin.domain.model.Restaurant
import org.umn.ngantriin.domain.repository.QueueRepository
import org.umn.ngantriin.core.Constants
import org.umn.ngantriin.work.Outbox
import org.umn.ngantriin.work.PendingAction
import org.umn.ngantriin.work.SyncReplayer
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * Room jadi sumber tampilan dan Supabase Realtime yang menjaganya tetap
 * mutakhir, jadi UI sudah punya data di frame pertama dan ikut berubah
 * tanpa perlu tarik untuk refresh.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class QueueRepositoryImpl(
    private val remote: QueueRemoteDataSource,
    private val restaurantRemote: RestaurantRemoteDataSource,
    private val queueDao: QueueDao,
    private val restaurantDao: RestaurantDao,
    private val outbox: Outbox,
    private val photoDir: File,
    private val currentUserId: () -> String?
) : QueueRepository {

    /**
     * Posisi hitungan server, dengan key id antrean. Disimpan di memori, bukan
     * Room, karena datanya turunan dan cepat basi. Kalau tidak ada, kita
     * jatuh ke counter yang di-cache.
     */
    private val positions = MutableStateFlow<Map<String, QueuePosition>>(emptyMap())

    /** Tiket yang dibatalkan dari perangkat ini, lihat [wasLeftByCustomer]. */
    private val leftByCustomer = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    override fun observeActiveQueue(userId: String): Flow<ActiveQueue?> = channelFlow {
        val entryFlow = queueDao.observeActive(userId)
            .map { it?.toDomain() }
            .distinctUntilChanged()

        // 1. Baris tiket itu sendiri, dijaga sinkron dengan backend.
        launch {
            remote.observeUserQueueChanges(userId)
                .onStart { emit(Unit) }
                .collect { syncUserQueues(userId) }
        }

        // 2. Antrean di depan tiket. Baris pelanggan lain tidak bisa dibaca, jadi
        // counter dan posisi sama-sama dari server, dibaca ulang tiap counter
        // restoran ini berubah.
        launch {
            entryFlow
                .flatMapLatest { entry ->
                    if (entry == null) {
                        emptyFlow()
                    } else {
                        restaurantRemote.observeQueueStatsChanges(entry.restaurantId)
                            .onStart { emit(Unit) }
                            .map { entry }
                    }
                }
                .collect { entry ->
                    syncRestaurant(entry.restaurantId)
                    syncPosition(entry.id)
                }
        }

        // 3. Tampilan, murni dari cache.
        launch {
            entryFlow
                .flatMapLatest { entry ->
                    if (entry == null) {
                        flowOf(null)
                    } else {
                        combine(
                            restaurantDao.observeById(entry.restaurantId),
                            restaurantDao.observeStats(entry.restaurantId),
                            queueDao.observeLiveForRestaurant(entry.restaurantId),
                            positions
                        ) { restaurantEntity, statsEntity, liveEntities, positionsById ->
                            val restaurant = restaurantEntity?.toDomain() ?: return@combine null
                            val stats = statsEntity?.toDomain() ?: QueueStats.empty(restaurant.id)
                            buildActiveQueue(
                                entry = entry,
                                restaurant = restaurant,
                                stats = stats,
                                liveEntries = liveEntities.map { it.toDomain() },
                                serverPosition = positionsById[entry.id]
                            )
                        }
                    }
                }
                .distinctUntilChanged()
                .collect { send(it) }
        }
    }

    override fun observeRestaurantQueue(restaurantId: String): Flow<List<QueueEntry>> =
        channelFlow {
            launch {
                queueDao.observeLiveForRestaurant(restaurantId)
                    .map { entities -> entities.map { it.toDomain() } }
                    .distinctUntilChanged()
                    .collect { send(it) }
            }
            launch {
                remote.observeRestaurantQueueChanges(restaurantId)
                    .onStart { emit(Unit) }
                    .collect { syncRestaurantQueue(restaurantId) }
            }
        }

    override fun observeLatestTicket(userId: String): Flow<QueueEntry?> =
        queueDao.observeLatest(userId)
            .map { it?.toDomain() }
            .distinctUntilChanged()

    override fun observeHistory(userId: String): Flow<List<QueueHistoryItem>> =
        queueDao.observeHistory(userId)
            .map { rows -> rows.map { it.toDomain() } }
            .distinctUntilChanged()

    override fun observeHistoryItem(queueId: String): Flow<QueueHistoryItem?> =
        queueDao.observeHistoryItem(queueId)
            .map { it?.toDomain() }
            .distinctUntilChanged()

    override suspend fun refreshHistory(userId: String): Outcome<Unit> = runCatchingOutcome {
        syncUserQueues(userId)
    }

    override suspend fun getQueue(queueId: String): Outcome<QueueEntry> = runCatchingOutcome {
        // Offline (atau tiket yang belum terkirim): pakai yang ada di Room.
        outbox.flush()
        try {
            remote.fetchQueue(queueId).also { queueDao.upsert(it.toEntity()) }
        } catch (failure: Exception) {
            queueDao.findById(queueId)?.toDomain() ?: throw failure
        }
    }

    override suspend fun joinQueue(
        restaurantId: String,
        partySize: Int,
        note: String?
    ): Outcome<QueueEntry> {
        val localId = SyncReplayer.localId(UUID.randomUUID().toString())
        return outbox.write(
            action = PendingAction.JoinQueue(localId, restaurantId, partySize, note),
            online = {
                // Nomornya datang dari backend, tidak ada yang dibuat di sini.
                val entry = remote.joinQueue(restaurantId, partySize, note)
                queueDao.upsert(entry.toEntity())
                syncPosition(entry.id)
                syncRestaurant(restaurantId)
                entry
            },
            offline = {
                val userId = currentUserId() ?: error("NOT_AUTHENTICATED")
                if (queueDao.observeActive(userId).first() != null) error("ALREADY_IN_QUEUE")
                val restaurant = restaurantDao.findById(restaurantId)?.toDomain()
                    ?: error("RESTAURANT_NOT_FOUND")
                if (!restaurant.isAcceptingQueue()) error("RESTAURANT_CLOSED")
                placeholder(localId, restaurantId, userId, partySize, QueueStatus.WAITING, note)
            }
        )
    }

    override suspend fun deferQueue(queueId: String): Outcome<QueueEntry> {
        if (isLocal(queueId)) return Outcome.Failure(AppError.WaitingForNumber)
        return outbox.write(
            action = PendingAction.DeferQueue(queueId),
            online = {
                val entry = remote.deferQueue(queueId)
                queueDao.upsert(entry.toEntity())
                syncPosition(entry.id)
                syncRestaurant(entry.restaurantId)
                entry
            },
            offline = { editCached(queueId) { it.copy(deferredAt = Instant.now()) } }
        )
    }

    override suspend fun addWalkIn(restaurantId: String, partySize: Int): Outcome<QueueEntry> {
        val ref = UUID.randomUUID().toString()
        return outbox.write(
            action = PendingAction.AddWalkIn(ref, restaurantId, partySize),
            online = {
                val entry = remote.addWalkIn(restaurantId, partySize, ref)
                queueDao.upsert(entry.toEntity())
                syncRestaurantQueue(restaurantId)
                entry
            },
            offline = {
                if (partySize !in 1..Constants.MAX_PARTY_SIZE) error("INVALID_PARTY_SIZE")
                placeholder(
                    SyncReplayer.localId(ref), restaurantId, "", partySize, QueueStatus.CHECKED_IN, null
                )
            }
        )
    }

    override fun observeTicketsSince(restaurantId: String, since: java.time.Instant): Flow<List<QueueEntry>> =
        queueDao.observeSince(restaurantId, since)
            .map { entities -> entities.map { it.toDomain() } }
            .distinctUntilChanged()

    override fun wasLeftByCustomer(queueId: String): Boolean = queueId in leftByCustomer

    override suspend fun leaveQueue(queueId: String): Outcome<QueueEntry> {
        leftByCustomer += queueId
        if (isLocal(queueId)) return cancelLocal(queueId)
        return outbox.write(
            action = PendingAction.LeaveQueue(queueId),
            online = {
                val entry = remote.leaveQueue(queueId)
                queueDao.upsert(entry.toEntity())
                positions.update { it - queueId }
                syncRestaurant(entry.restaurantId)
                entry
            },
            offline = {
                editCached(queueId) { it.copy(status = QueueStatus.CANCELLED, cancelledAt = Instant.now()) }
            }
        )
    }

    override suspend fun checkIn(
        queueId: String,
        restaurantId: String,
        photo: ByteArray
    ): Outcome<QueueEntry> {
        if (isLocal(queueId)) return Outcome.Failure(AppError.WaitingForNumber)
        val file = File(photoDir, "$queueId.jpg")
        return outbox.write(
            action = PendingAction.CheckIn(queueId, restaurantId, file.absolutePath),
            online = {
                val entry = remote.checkIn(queueId, restaurantId, photo)
                queueDao.upsert(entry.toEntity())
                syncRestaurant(entry.restaurantId)
                entry
            },
            offline = {
                photoDir.mkdirs()
                file.writeBytes(photo)
                editCached(queueId) { it.copy(status = QueueStatus.CHECKED_IN, checkedInAt = Instant.now()) }
            }
        )
    }

    override suspend fun resolveCheckInPhotoUrl(photoUrl: String): Outcome<String> =
        runCatchingOutcome { remote.resolveCheckInPhotoUrl(photoUrl) }

    override suspend fun callNext(restaurantId: String): Outcome<QueueEntry> {
        if (outbox.flush()) {
            val outcome = runCatchingOutcome {
                val entry = remote.callNext(restaurantId)
                queueDao.upsert(entry.toEntity())
                syncRestaurantQueue(restaurantId)
                entry
            }
            if (!(outcome is Outcome.Failure && outcome.error == AppError.Network)) return outcome
        }
        // Offline: pilih tiketnya dari cache, lalu antrekan perpindahan untuk
        // tiket itu secara spesifik supaya pengulangan tidak memanggil orang lain.
        val next = QueueMath.nextToCall(
            queueDao.findAllForRestaurant(restaurantId).map { it.toDomain() }.filter { !it.isPendingSync }
        ) ?: return Outcome.Failure(AppError.QueueEmpty)
        val target = if (next.status == QueueStatus.CHECKED_IN) QueueStatus.TABLE_READY else QueueStatus.CALLED
        return updateStatus(next.id, target)
    }

    override suspend fun updateStatus(queueId: String, status: QueueStatus): Outcome<QueueEntry> {
        if (isLocal(queueId)) {
            return if (status == QueueStatus.CANCELLED) cancelLocal(queueId)
            else Outcome.Failure(AppError.WaitingForNumber)
        }
        return outbox.write(
            action = PendingAction.UpdateStatus(queueId, status.wireValue),
            online = {
                val entry = remote.updateStatus(queueId, status)
                queueDao.upsert(entry.toEntity())
                syncRestaurantQueue(entry.restaurantId)
                entry
            },
            offline = {
                editCached(queueId) {
                    if (!it.status.canTransitionTo(status)) error("ILLEGAL_TRANSITION")
                    val now = Instant.now()
                    it.copy(
                        status = status,
                        calledAt = if (status == QueueStatus.CALLED) now else it.calledAt,
                        tableReadyAt = if (status == QueueStatus.TABLE_READY) now else it.tableReadyAt,
                        completedAt = if (status == QueueStatus.COMPLETED) now else it.completedAt,
                        cancelledAt = if (status == QueueStatus.CANCELLED) now else it.cancelledAt
                    )
                }
            }
        )
    }

    override suspend fun expireOverdue(restaurantId: String): Outcome<Unit> = runCatchingOutcome {
        remote.expireOverdue(restaurantId)
        // Realtime juga mengirim perubahannya. Membaca ulang tiket CALLED yang
        // dipegang membuat layar stabil tanpa menunggu itu. RLS yang menentukan
        // mana yang boleh dilihat akun ini.
        queueDao.findAllForRestaurant(restaurantId)
            .filter { it.status == QueueStatus.CALLED.wireValue }
            .forEach { cached ->
                runCatching { remote.fetchQueue(cached.id) }
                    .onSuccess { queueDao.upsert(it.toEntity()) }
            }
        syncRestaurant(restaurantId)
    }

    // -------------------------------------------------------------------------

    /**
     * Menggabungkan tiket dengan semua yang ada di sekitarnya. [serverPosition]
     * menjadi acuan kalau ada, kalau tidak pakai yang di-cache supaya layar
     * tetap masuk akal saat offline.
     */
    private fun buildActiveQueue(
        entry: QueueEntry,
        restaurant: Restaurant,
        stats: QueueStats,
        liveEntries: List<QueueEntry>,
        serverPosition: QueuePosition?
    ): ActiveQueue {
        val peopleAhead = serverPosition?.peopleAhead
            ?: fallbackPeopleAhead(entry, stats, liveEntries)

        val estimate = serverPosition?.estimatedWaitMinutes
            ?: QueueMath.estimatedWaitMinutes(peopleAhead, restaurant.averageServiceMinutes)

        return ActiveQueue(
            entry = entry,
            restaurant = restaurant,
            stats = serverPosition?.let {
                stats.copy(
                    currentServingNumber = it.currentServingNumber ?: stats.currentServingNumber,
                    waitingCount = it.waitingCount
                )
            } ?: stats,
            peopleAhead = peopleAhead,
            estimatedWaitMinutes = estimate,
            isPositionConfirmed = serverPosition != null
        )
    }

    /**
     * Dua cadangan, urut dari yang paling bisa dipercaya:
     * 1. Hitung tiket di cache yang ada di depan. Tepat kalau kita bisa
     * melihatnya, yaitu untuk staf dan di mode demo.
     * 2. Kalau tidak, turunkan dari counter: seberapa jauh tiket ini dari yang
     * sedang dilayani, tidak pernah lebih dari jumlah yang masih menunggu.
     */
    private fun fallbackPeopleAhead(
        entry: QueueEntry,
        stats: QueueStats,
        liveEntries: List<QueueEntry>
    ): Int {
        val visibleOthers = liveEntries.count { it.id != entry.id }
        if (visibleOthers > 0) return QueueMath.peopleAhead(liveEntries, entry.ticketSequence)

        val fromCounters = entry.ticketSequence - stats.currentServingSequence - 1
        return fromCounters.coerceIn(0, stats.waitingCount.coerceAtLeast(0))
    }

    private fun isLocal(queueId: String) = queueId.startsWith(QueueEntry.LOCAL_PREFIX)

    private suspend fun editCached(queueId: String, change: (QueueEntry) -> QueueEntry): QueueEntry {
        val current = queueDao.findById(queueId)?.toDomain() ?: error("QUEUE_NOT_FOUND")
        return change(current).also { queueDao.upsert(it.toEntity()) }
    }

    /** Tiket yang belum pernah sampai ke server cukup dihapus dari antrean kirim. */
    private suspend fun cancelLocal(queueId: String): Outcome<QueueEntry> = runCatchingOutcome {
        val entry = queueDao.findById(queueId)?.toDomain() ?: error("QUEUE_NOT_FOUND")
        outbox.cancel {
            (it is PendingAction.JoinQueue && it.localId == queueId) ||
                (it is PendingAction.AddWalkIn && SyncReplayer.localId(it.clientRef) == queueId)
        }
        queueDao.deleteById(queueId)
        entry.copy(status = QueueStatus.CANCELLED, cancelledAt = Instant.now())
    }

    private suspend fun placeholder(
        id: String,
        restaurantId: String,
        userId: String,
        partySize: Int,
        status: QueueStatus,
        note: String?
    ): QueueEntry = QueueEntry(
        id = id,
        restaurantId = restaurantId,
        userId = userId,
        queueNumber = QueueEntry.PENDING_NUMBER,
        // Paling belakang sampai server memberi urutan aslinya.
        ticketSequence = Int.MAX_VALUE,
        partySize = partySize,
        status = status,
        note = note,
        joinedAt = Instant.now()
    ).also { queueDao.upsert(it.toEntity()) }

    private suspend fun syncUserQueues(userId: String) {
        // Kirim dulu yang antre, supaya data server tidak menimpa perubahan lokal.
        if (!outbox.flush()) return
        runCatching {
            val history = remote.fetchHistory(userId)
            if (history.isNotEmpty()) queueDao.upsert(history.map { it.toEntity() })
            remote.fetchActiveQueue(userId)?.let { active ->
                queueDao.upsert(active.toEntity())
                syncPosition(active.id)
            }
        }.onFailure { Log.i(TAG, "Queue sync failed, serving cache", it) }
    }

    private suspend fun syncRestaurantQueue(restaurantId: String) {
        if (!outbox.flush()) return
        runCatching {
            val entries = remote.fetchRestaurantQueue(restaurantId)
            queueDao.replaceRestaurantQueue(restaurantId, entries.map { it.toEntity() })
        }.onFailure { Log.i(TAG, "Restaurant queue sync failed", it) }
        syncRestaurant(restaurantId)
    }

    /**
     * Mengambil counter, dan restorannya kalau belum di-cache. Tiket bisa
     * hidup lebih lama dari katalog yang memperkenalkannya, dan layar antrean
     * aktif tidak bisa tampil tanpa baris restoran.
     */
    private suspend fun syncRestaurant(restaurantId: String) {
        runCatching {
            if (restaurantDao.findById(restaurantId) == null) {
                restaurantDao.upsertRestaurants(
                    listOf(restaurantRemote.fetchRestaurant(restaurantId).toEntity())
                )
            }
            restaurantRemote.fetchQueueStats(restaurantId)
                ?.let { restaurantDao.upsertStats(it.toEntity()) }
        }.onFailure { Log.i(TAG, "Stats sync failed", it) }
    }

    private suspend fun syncPosition(queueId: String) {
        runCatching { remote.fetchPosition(queueId) }
            .onSuccess { position -> positions.update { it + (queueId to position) } }
            .onFailure { Log.i(TAG, "Position sync failed", it) }
    }

    private companion object {
        const val TAG = "Ngantriin"
    }
}
