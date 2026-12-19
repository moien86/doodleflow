package com.doodleflow.core.domain.engine

import com.doodleflow.core.model.OverlayCalibration

interface OverlayCalibrationManager {
    suspend fun saveCalibration(calibration: OverlayCalibration)
    suspend fun getCalibration(): OverlayCalibration?
    suspend fun validateCalibration(): Boolean
}
