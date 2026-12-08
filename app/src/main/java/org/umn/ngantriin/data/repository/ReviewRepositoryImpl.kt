package org.umn.ngantriin.data.repository

import android.util.Log
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.umn.ngantriin.core.AppError
import org.umn.ngantriin.core.Outcome
import org.umn.ngantriin.core.runCatchingOutcome
import org.umn.ngantriin.data.local.dao.QueueDao
import org.umn.ngantriin.data.local.dao.ReviewDao
import org.umn.ngantriin.data.mapper.toDomain
import org.umn.ngantriin.data.mapper.toEntity
import org.umn.ngantriin.data.remote.datasource.ReviewRemoteDataSource
import org.umn.ngantriin.domain.model.QueueStatus
import org.umn.ngantriin.domain.model.Review
import org.umn.ngantriin.domain.repository.ReviewRepository
import org.umn.ngantriin.work.Outbox
import org.umn.ngantriin.domain.model.QueueEntry
import java.io.IOException
import java.time.Instant
import org.umn.ngantriin.work.PendingAction

class ReviewRepositoryImpl(
    private val remote: ReviewRemoteDataSource,
    private val reviewDao: ReviewDao,
    private val queueDao: QueueDao,
    private val outbox: Outbox,
    private val currentUserId: () -> String?
) : ReviewRepository {

    override fun observeReviews(restaurantId: String): Flow<List<Review>> = channelFlow {
        launch {
            reviewDao.observeForRestaurant(restaurantId)
                .map { entities -> entities.map { it.toDomain() } }
                .distinctUntilChanged()
                .collect { send(it) }
        }
        launch { refreshReviews(restaurantId) }
    }

    override suspend fun refreshReviews(restaurantId: String): Outcome<Unit> =
        runCatchingOutcome {
            if (!outbox.flush()) throw IOException()
            remote.fetchReviews(restaurantId).forEach { reviewDao.replace(it.toEntity()) }
        }

    override suspend fun submitReview(
        queueId: String,
        restaurantId: String,
        rating: Int,
        comment: String
    ): Outcome<Review> {
        // Pemilik tiket di cache tetap diketahui walau sesi tidak bisa diperbarui offline.
        val ticket = queueDao.findById(queueId)?.toDomain()
        val userId = currentUserId() ?: ticket?.userId
            ?: return Outcome.Failure(AppError.SessionExpired)

        // Backend juga menegakkan ini. Mengecek di sini supaya pengguna
        // mendapat pesan yang jelas, bukan pelanggaran policy.
        if (ticket != null && ticket.status != QueueStatus.COMPLETED) {
            return Outcome.Failure(AppError.ReviewNotAllowed)
        }

        return outbox.write(
            action = PendingAction.SubmitReview(queueId, restaurantId, userId, rating, comment),
            online = {
                // Satu ulasan per kunjungan (reviews.queue_id unik): submit kedua
                // mengedit yang pertama, bukan gagal karena constraint.
                val existing = remote.fetchReviewForQueue(queueId)
                val saved = if (existing != null) {
                    remote.updateReview(existing.id, rating, comment)
                } else {
                    remote.submitReview(queueId, restaurantId, userId, rating, comment)
                }
                saved.also { reviewDao.replace(it.toEntity()) }
            },
            offline = {
                val old = reviewDao.findByQueue(queueId)?.toDomain()
                Review(
                    id = old?.id ?: (QueueEntry.LOCAL_PREFIX + queueId),
                    restaurantId = restaurantId,
                    userId = userId,
                    queueId = queueId,
                    rating = rating.coerceIn(1, 5),
                    comment = comment.trim(),
                    createdAt = old?.createdAt ?: Instant.now(),
                    authorName = old?.authorName
                ).also { reviewDao.replace(it.toEntity()) }
            }
        )
    }

    override suspend fun deleteReview(queueId: String): Outcome<Unit> = outbox.write(
        action = PendingAction.DeleteReview(queueId),
        online = {
            remote.deleteReview(queueId)
            reviewDao.deleteByQueue(queueId)
        },
        offline = { reviewDao.deleteByQueue(queueId) }
    )

    override fun observeReviewForQueue(queueId: String): Flow<Review?> =
        reviewDao.observeByQueue(queueId)
            .map { it?.toDomain() }
            .distinctUntilChanged()

    override suspend fun refreshUserReviews(userId: String): Outcome<Unit> = runCatchingOutcome {
        if (!outbox.flush()) throw IOException()
        remote.fetchUserReviews(userId).forEach { reviewDao.replace(it.toEntity()) }
    }

    override suspend fun reviewForQueue(queueId: String): Outcome<Review?> = runCatchingOutcome {
        reviewDao.findByQueue(queueId)?.toDomain()
            ?: runCatching { remote.fetchReviewForQueue(queueId) }
                .onFailure { Log.i("Ngantriin", "Review lookup failed", it) }
                .getOrNull()
                ?.also { reviewDao.replace(it.toEntity()) }
    }
}
