package com.doodleflow.core.data.repository

import com.doodleflow.core.database.dao.CalibrationDao
import com.doodleflow.core.database.mapper.toDomain
import com.doodleflow.core.database.mapper.toEntity
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.model.OverlayCalibration
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Room-backed [CalibrationRepository] for the single active calibration. Stores screen geometry only; it
 * never persists validity — [getCalibration] returns whatever was captured, and callers revalidate against
 * the live `ScreenMetrics` via `OverlayCalibration.isValidFor`/`OverlayCalibrationManager`. A changed display
 * configuration therefore invalidates the stored calibration without any extra write.
 */
@Singleton
class CalibrationRepositoryImpl @Inject constructor(
    private val dao: CalibrationDao,
) : CalibrationRepository {
    override suspend fun saveCalibration(calibration: OverlayCalibration) {
        dao.upsert(calibration.toEntity())
    }

    override suspend fun getCalibration(): OverlayCalibration? = dao.find()?.toDomain()

    override suspend fun clearCalibration() {
        dao.clear()
    }

    override fun observeCalibration(): Flow<OverlayCalibration?> = dao.observe().map { it?.toDomain() }
}
