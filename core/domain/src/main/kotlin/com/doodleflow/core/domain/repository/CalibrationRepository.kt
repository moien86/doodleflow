package com.doodleflow.core.domain.repository

import com.doodleflow.core.model.OverlayCalibration

/** Persistence for overlay calibration. Method set was not specified in the brief; kept minimal. */
interface CalibrationRepository {
    suspend fun saveCalibration(calibration: OverlayCalibration)
    suspend fun getCalibration(): OverlayCalibration?
}
