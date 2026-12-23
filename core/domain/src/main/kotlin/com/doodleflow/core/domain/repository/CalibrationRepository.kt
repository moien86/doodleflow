package com.doodleflow.core.domain.repository

import com.doodleflow.core.model.OverlayCalibration
import kotlinx.coroutines.flow.Flow

/** Storage for the last canvas placement. Validity is never stored; check [OverlayCalibration.isUsableOn]. */
interface CalibrationRepository {
    fun observeCalibration(): Flow<OverlayCalibration?>
    suspend fun getCalibration(): OverlayCalibration?
    suspend fun saveCalibration(calibration: OverlayCalibration)
    suspend fun clearCalibration()
}
