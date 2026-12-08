package org.umn.ngantriin.work

import org.umn.ngantriin.core.AppError
import org.umn.ngantriin.core.ErrorMapper
import org.umn.ngantriin.data.local.NgantriinDatabase
import org.umn.ngantriin.data.mapper.toEntity
import org.umn.ngantriin.data.remote.datasource.AuthRemoteDataSource
import org.umn.ngantriin.data.remote.datasource.NotificationRemoteDataSource
import org.umn.ngantriin.data.remote.datasource.QueueRemoteDataSource
import org.umn.ngantriin.data.remote.datasource.RestaurantRemoteDataSource
import org.umn.ngantriin.data.remote.datasource.ReviewRemoteDataSource
import org.umn.ngantriin.domain.model.QueueEntry
import org.umn.ngantriin.domain.model.QueueStatus
import java.io.File
import java.time.Duration
import java.time.Instant

/**
 * Mengirim satu [PendingAction] ke backend dan menulis jawabannya ke Room.
 *
 * Memanggil remote data source langsung, bukan repository, supaya pemutaran
 * ulang tidak pernah mengantrekan dirinya sendiri. Tiap aksi aman diulang:
 * kalau server ternyata sudah menerapkannya (respons hilang di jalan), itu
 * dihitung sukses, bukan konflik.
 */
class SyncReplayer(
    private val queues: QueueRemoteDataSource,
    private val restaurants: RestaurantRemoteDataSource,
    private val reviews: ReviewRemoteDataSource,
    private val notifications: NotificationRemoteDataSource,
    private val auth: AuthRemoteDataSource,
    private val database: NgantriinDatabase
) {
    suspend fun replay(action: PendingAction, queuedAt: Instant) {
        when (action) {
            is PendingAction.JoinQueue -> join(action, queuedAt)

            is PendingAction.LeaveQueue -> ticket(action.queueId, { it.status == QueueStatus.CANCELLED }) {
                queues.leaveQueue(action.queueId)
            }

            is PendingAction.DeferQueue -> ticket(action.queueId, { it.deferredAt != null }) {
                queues.deferQueue(action.queueId)
            }

            is PendingAction.CheckIn -> {
                val photo = File(action.photoPath)
                if (!photo.exists()) error("PHOTO_REQUIRED")
                ticket(action.queueId, { it.status == QueueStatus.CHECKED_IN }) {
                    queues.checkIn(action.queueId, action.restaurantId, photo.readBytes())
                }
                photo.delete()
            }

            is PendingAction.UpdateStatus -> {
                val target = QueueStatus.fromWire(action.status)
                ticket(action.queueId, { it.status == target }) {
                    queues.updateStatus(action.queueId, target)
                }
            }

            is PendingAction.AddWalkIn -> {
                val entry = queues.addWalkIn(action.restaurantId, action.partySize, action.clientRef)
                database.queueDao().deleteById(localId(action.clientRef))
                database.queueDao().upsert(entry.toEntity())
            }

            is PendingAction.SubmitReview -> {
                val existing = reviews.fetchReviewForQueue(action.queueId)
                val saved = if (existing != null) {
                    reviews.updateReview(existing.id, action.rating, action.comment)
                } else {
                    reviews.submitReview(
                        action.queueId, action.restaurantId, action.userId, action.rating, action.comment
                    )
                }
                database.reviewDao().replace(saved.toEntity())
            }

            is PendingAction.DeleteReview -> reviews.deleteReview(action.queueId)

            is PendingAction.UpdateProfile -> {
                auth.updateProfile(action.userId, action.name, action.phone)
            }

            is PendingAction.MarkNotificationRead -> notifications.markRead(action.notificationId)

            is PendingAction.MarkAllNotificationsRead -> notifications.markAllRead(action.userId)

            is PendingAction.SetRestaurantActive -> database.restaurantDao().upsertRestaurants(
                listOf(restaurants.setRestaurantActive(action.restaurantId, action.active).toEntity())
            )
        }
    }

    /** Server menolak: buang perubahan lokal dan ambil kembali versi server. */
    suspend fun discard(action: PendingAction) {
        val queueId = when (action) {
            is PendingAction.JoinQueue -> return database.queueDao().deleteById(action.localId)
            is PendingAction.AddWalkIn -> return database.queueDao().deleteById(localId(action.clientRef))
            is PendingAction.SubmitReview -> return database.reviewDao().deleteByQueue(action.queueId)
            is PendingAction.LeaveQueue -> action.queueId
            is PendingAction.DeferQueue -> action.queueId
            is PendingAction.UpdateStatus -> action.queueId
            is PendingAction.CheckIn -> action.queueId.also { File(action.photoPath).delete() }
            else -> return
        }
        database.queueDao().upsert(queues.fetchQueue(queueId).toEntity())
    }

    private suspend fun join(action: PendingAction.JoinQueue, queuedAt: Instant) {
        // Tiket yang terbit jauh setelah diminta lebih buruk daripada tidak ada tiket.
        if (Duration.between(queuedAt, Instant.now()) > JOIN_VALID_FOR) error("JOIN_EXPIRED")
        val entry = try {
            queues.joinQueue(action.restaurantId, action.partySize, action.note)
        } catch (failure: Exception) {
            if (ErrorMapper.map(failure) != AppError.AlreadyInQueue) throw failure
            val userId = auth.currentUserId() ?: throw failure
            queues.fetchActiveQueue(userId)?.takeIf { it.restaurantId == action.restaurantId }
                ?: throw failure
        }
        database.queueDao().deleteById(action.localId)
        database.queueDao().upsert(entry.toEntity())
    }

    private suspend fun ticket(
        queueId: String,
        alreadyDone: (QueueEntry) -> Boolean,
        send: suspend () -> QueueEntry
    ) {
        val entry = try {
            send()
        } catch (failure: Exception) {
            if (ErrorMapper.map(failure) == AppError.Network) throw failure
            runCatching { queues.fetchQueue(queueId) }.getOrNull()?.takeIf(alreadyDone) ?: throw failure
        }
        database.queueDao().upsert(entry.toEntity())
    }

    companion object {
        val JOIN_VALID_FOR: Duration = Duration.ofMinutes(30)
        fun localId(ref: String) = QueueEntry.LOCAL_PREFIX + ref
    }
}
