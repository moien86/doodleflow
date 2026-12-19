package com.doodleflow.core.domain.engine

import com.doodleflow.core.model.OverlayCalibration

/**
 * Captures, stores, and re-validates the on-screen calibration, and invalidates it when the display
 * configuration changes. Implementations live in `:engine:drawing`; persistence goes through
 * [com.doodleflow.core.domain.repository.CalibrationRepository].
 */
interface OverlayCalibrationManager {
    /** Persists a calibration captured on the current display. */
    suspend fun saveCalibration(calibration: OverlayCalibration)

    /** The stored calibration, or null when nothing has been captured. */
    suspend fun getCalibration(): OverlayCalibration?

    suspend fun clearCalibration()

    /**
     * False when there is no calibration, when the current display no longer matches
     * `calibration.screen`, or when a stored point lies outside the recorded screen.
     * Must return false rather than throw, so a caller can branch on it before charging tokens.
     */
    suspend fun validateCalibration(): Boolean

    /**
     * [validateCalibration] plus the stored value in one step, for a caller that needs both.
     * Null means "not usable", with the reason left to [validateCalibration] or the logs.
     */
    suspend fun getValidCalibration(): OverlayCalibration?
}
