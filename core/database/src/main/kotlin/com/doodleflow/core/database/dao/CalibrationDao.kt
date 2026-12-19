package com.doodleflow.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.doodleflow.core.database.entity.CalibrationEntity
import kotlinx.coroutines.flow.Flow

/**
 * Storage for the single active calibration (the row with id [CalibrationEntity.CALIBRATION_ID]). Saving a
 * new calibration replaces the old one; there is at most one row, so [observe] emits that row or null.
 */
@Dao
interface CalibrationDao {
    @Query("SELECT * FROM calibration WHERE id = 0")
    fun observe(): Flow<CalibrationEntity?>

    @Query("SELECT * FROM calibration WHERE id = 0")
    suspend fun find(): CalibrationEntity?

    @Upsert
    suspend fun upsert(entity: CalibrationEntity)

    @Query("DELETE FROM calibration")
    suspend fun clear()
}
