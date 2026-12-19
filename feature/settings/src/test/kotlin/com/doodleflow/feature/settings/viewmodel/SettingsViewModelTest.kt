package com.doodleflow.feature.settings.viewmodel

import com.doodleflow.core.domain.engine.OverlayCalibrationManager
import com.doodleflow.core.domain.repository.CalibrationRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.domain.usecase.calibration.GetCalibrationUseCase
import com.doodleflow.core.domain.usecase.calibration.ValidateCalibrationUseCase
import com.doodleflow.core.domain.usecase.tokens.ObserveTokenBalanceUseCase
import com.doodleflow.core.model.BrushConfiguration
import com.doodleflow.core.model.CanvasBounds
import com.doodleflow.core.model.CanvasConfiguration
import com.doodleflow.core.model.ColorPaletteConfiguration
import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.ScreenMetrics
import com.doodleflow.core.model.ScreenPoint
import com.doodleflow.core.model.TokenBalance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private class Store(var calibration: OverlayCalibration?, var valid: Boolean) : CalibrationRepository, OverlayCalibrationManager {
        override suspend fun saveCalibration(calibration: OverlayCalibration) { this.calibration = calibration }
        override suspend fun getCalibration(): OverlayCalibration? = calibration
        override suspend fun validateCalibration(): Boolean = valid
    }

    private val tokens = object : TokenRepository {
        val balance = MutableStateFlow(TokenBalance(50))
        override fun observeBalance(): Flow<TokenBalance> = balance
        override suspend fun consumeTokens(amount: Int, referenceId: String): Boolean = true
    }

    private fun calibration() = OverlayCalibration(
        ScreenMetrics(1080, 1920, 420),
        CanvasConfiguration(CanvasBounds(0, 0, 10, 10)),
        ColorPaletteConfiguration(listOf(ScreenPoint(1f, 1f))),
        BrushConfiguration(ScreenPoint(2f, 2f)),
        1L,
    )

    @Test
    fun showsBalanceAndCalibrationValidity() = runTest(dispatcher) {
        val store = Store(calibration(), valid = true)
        val vm = SettingsViewModel(
            ObserveTokenBalanceUseCase(tokens),
            GetCalibrationUseCase(store),
            ValidateCalibrationUseCase(store, store),
        )
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(50, vm.uiState.value.balance?.available)
        assertTrue(vm.uiState.value.calibrationValid == true)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun missingCalibrationIsInvalidNotAnError() = runTest(dispatcher) {
        val store = Store(null, valid = false)
        val vm = SettingsViewModel(
            ObserveTokenBalanceUseCase(tokens),
            GetCalibrationUseCase(store),
            ValidateCalibrationUseCase(store, store),
        )
        dispatcher.scheduler.advanceUntilIdle()
        assertNull(vm.uiState.value.calibration)
        assertEquals(false, vm.uiState.value.calibrationValid)
        assertNull(vm.uiState.value.error)
    }
}
