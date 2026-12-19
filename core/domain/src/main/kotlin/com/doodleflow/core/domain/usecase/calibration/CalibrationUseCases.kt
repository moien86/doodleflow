package com.doodleflow.core.domain.usecase.calibration

import com.doodleflow.core.domain.engine.OverlayCalibrationManager
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.model.OverlayCalibration

/** Reads the stored calibration, or `null` when the user has not calibrated yet. */
class GetCalibrationUseCase(private val repository: CalibrationRepository) {
    suspend operator fun invoke(): OverlayCalibration? = repository.getCalibration()

    /** Stored data is observed live; it is not proof of current execution validity. */
    fun observe() = repository.observeCalibration()
}

/** Persists a calibration captured by the overlay calibration flow. */
class SaveCalibrationUseCase(private val repository: CalibrationRepository) {
    suspend operator fun invoke(calibration: OverlayCalibration) = repository.saveCalibration(calibration)
}

/**
 * Asks the [OverlayCalibrationManager] whether the stored calibration is still valid for the
 * current display (contract section 1: matching metrics and all points on screen).
 * A missing calibration is reported as invalid rather than as an exception.
 */
class ValidateCalibrationUseCase(
    private val manager: OverlayCalibrationManager,
    private val repository: CalibrationRepository,
) {
    suspend operator fun invoke(): Boolean {
        if (repository.getCalibration() == null) return false
        return manager.validateCalibration()
    }
}
