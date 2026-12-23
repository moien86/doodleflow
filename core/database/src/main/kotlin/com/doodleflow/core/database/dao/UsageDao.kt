package com.doodleflow.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.doodleflow.core.database.entity.UsageEventEntity

@Dao
interface UsageDao {
    @Insert
    suspend fun insert(event: UsageEventEntity)

    @Query("SELECT * FROM usage_events ORDER BY created_at_millis LIMIT :limit")
    suspend fun oldest(limit: Int): List<UsageEventEntity>

    @Query("DELETE FROM usage_events WHERE id IN (:ids)")
    suspend fun delete(ids: List<String>)

    @Query("DELETE FROM usage_events")
    suspend fun deleteAll()

    /** Keeps the [keep] newest events, for a phone that stays offline for a very long time. */
    @Query("DELETE FROM usage_events WHERE id NOT IN (SELECT id FROM usage_events ORDER BY created_at_millis DESC LIMIT :keep)")
    suspend fun trim(keep: Int)
}
