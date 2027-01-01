package com.linknest.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.linknest.core.database.entity.IntegrityEventEntity

@Dao
interface IntegrityEventDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEvent(entity: IntegrityEventEntity): Long

    @Query("SELECT * FROM integrity_events ORDER BY created_at ASC, id ASC")
    suspend fun getAllEvents(): List<IntegrityEventEntity>

    @Query("DELETE FROM integrity_events")
    suspend fun deleteAllEvents()
}
