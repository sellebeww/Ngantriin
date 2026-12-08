package org.umn.ngantriin.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import org.umn.ngantriin.data.local.entity.ReviewEntity

@Dao
interface ReviewDao {

    @Upsert
    suspend fun upsert(reviews: List<ReviewEntity>)

    @Upsert
    suspend fun upsert(review: ReviewEntity)

    /** Mode contoh memuat ulang ulasannya dari sini. */
    @Query("SELECT * FROM reviews")
    suspend fun all(): List<ReviewEntity>

    @Query("SELECT * FROM reviews WHERE restaurantId = :restaurantId ORDER BY createdAt DESC")
    fun observeForRestaurant(restaurantId: String): Flow<List<ReviewEntity>>

    @Query("SELECT * FROM reviews WHERE queueId = :queueId LIMIT 1")
    suspend fun findByQueue(queueId: String): ReviewEntity?

    @Query("SELECT * FROM reviews WHERE queueId = :queueId LIMIT 1")
    fun observeByQueue(queueId: String): Flow<ReviewEntity?>

    @Query("DELETE FROM reviews WHERE queueId = :queueId")
    suspend fun deleteByQueue(queueId: String)

    /** queueId unik, jadi baris sementara harus dibuang dulu sebelum baris server masuk. */
    @androidx.room.Transaction
    suspend fun replace(review: ReviewEntity) {
        deleteByQueue(review.queueId)
        upsert(review)
    }

    @Query("DELETE FROM reviews")
    suspend fun clear()
}
