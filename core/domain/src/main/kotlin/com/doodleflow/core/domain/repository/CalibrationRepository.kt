package com.doodleflow.core.domain.repository

import com.doodleflow.core.model.OverlayCalibration
import kotlinx.coroutines.flow.Flow

/** Storage for the single active overlay calibration. Implementation lives in `:core:data`. */
interface CalibrationRepository {
    suspend fun saveCalibration(calibration: OverlayCalibration)

    suspend fun getCalibration(): OverlayCalibration?

    suspend fun clearCalibration()

    /** Emits the stored calibration, and null after it is cleared. Never completes. */
    fun observeCalibration(): Flow<OverlayCalibration?>
}
