package org.umn.ngantriin.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import org.umn.ngantriin.data.local.entity.PendingActionEntity

@Dao
interface PendingActionDao {

    @Insert
    suspend fun insert(action: PendingActionEntity): Long

    @Query("SELECT * FROM pending_actions ORDER BY id")
    suspend fun all(): List<PendingActionEntity>

    @Delete
    suspend fun delete(action: PendingActionEntity)

    @Query("SELECT COUNT(*) FROM pending_actions")
    fun observeCount(): kotlinx.coroutines.flow.Flow<Int>

    @Query("DELETE FROM pending_actions")
    suspend fun clear()
}
