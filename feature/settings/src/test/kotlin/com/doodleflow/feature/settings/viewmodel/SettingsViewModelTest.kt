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
import com.doodleflow.core.model.*
import com.doodleflow.core.domain.access.*
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.test.assertNotNull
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

    private class Store(calibration: OverlayCalibration?, var valid: Boolean) : CalibrationRepository, OverlayCalibrationManager {
        val data = MutableStateFlow(calibration)
        var validation: suspend () -> Boolean = { valid }
        var observationFailure: Exception? = null
        var active = 0; var maximum = 0
        override suspend fun saveCalibration(calibration: OverlayCalibration) { data.value = calibration }
        override suspend fun getCalibration(): OverlayCalibration? = data.value
        override suspend fun validateCalibration(): Boolean = validation()
        override suspend fun clearCalibration() { data.value = null }
        override fun observeCalibration(): Flow<OverlayCalibration?> = flow {
            observationFailure?.let { throw it }
            data.collect { emit(it) }
        }.onStart { active++; maximum = maxOf(maximum, active) }.onCompletion { active-- }
        override suspend fun getValidCalibration() = if (validateCalibration()) data.value else null
    }

    private val tokens = object : TokenRepository {
        val balance = MutableStateFlow(TokenBalance(50))
        override fun observeBalance(): Flow<TokenBalance> = balance
        override suspend fun getBalance() = balance.value
        override suspend fun reserveTokens(amount: Int, referenceId: String, ttlMillis: Long): ReservationOutcome = error("No token movement")
        override suspend fun commitReservation(reservationId: String): Boolean = error("No token movement")
        override suspend fun releaseReservation(reservationId: String): Boolean = error("No token movement")
        override suspend fun releasePendingReservations(): Int = error("No startup sweep")
        override suspend fun expireStaleReservations(nowMillis: Long): Int = error("No sweep")
        override suspend fun findReservationByReference(referenceId: String): TokenReservation? = null
        override suspend fun getReservation(reservationId: String): TokenReservation? = null
        override suspend fun getPendingReservations(): List<TokenReservation> = emptyList()
        override suspend fun grantInitialBalance(): Boolean = error("No grant in VM")
        override fun observeTransactions(limit: Int): Flow<List<TokenTransaction>> = MutableStateFlow(emptyList())
    }

    private fun calibration() = OverlayCalibration(
        ScreenMetrics(1080, 1920, 420),
        CanvasConfiguration(CanvasBounds(0, 0, 10, 10)),
        ColorPaletteConfiguration(listOf(ScreenPoint(1f, 1f))),
        BrushConfiguration(BrushTrack(ScreenPoint(2f, 2f), ScreenPoint(3f, 2f)), 0, 3),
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

    @Test fun balanceUpdatesCannotEraseCalibrationErrorAndRefreshReplacesCollector() = runTest(dispatcher) {
        val store = Store(calibration(), true).apply { observationFailure = IllegalStateException("calibration storage") }
        val vm = SettingsViewModel(ObserveTokenBalanceUseCase(tokens), GetCalibrationUseCase(store), ValidateCalibrationUseCase(store, store))
        dispatcher.scheduler.advanceUntilIdle()
        tokens.balance.value = TokenBalance(20)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals("calibration storage", vm.uiState.value.error)
        store.observationFailure = null
        repeat(3) { vm.onEvent(SettingsEvent.RefreshCalibration); dispatcher.scheduler.advanceUntilIdle() }
        assertEquals(null, vm.uiState.value.error)
        assertEquals(1, store.active); assertEquals(1, store.maximum)
        store.clearCalibration(); dispatcher.scheduler.advanceUntilIdle()
        assertEquals(false, vm.uiState.value.calibrationValid)
        assertNull(vm.uiState.value.calibration)
    }

    @Test fun supersededValidationCannotPublishStaleSuccess() = runTest(dispatcher) {
        val store = Store(calibration(), false)
        val release = CompletableDeferred<Unit>()
        var checks = 0
        store.validation = {
            if (++checks == 1) withContext(NonCancellable) { release.await(); true } else false
        }
        val vm = SettingsViewModel(ObserveTokenBalanceUseCase(tokens), GetCalibrationUseCase(store), ValidateCalibrationUseCase(store, store))
        dispatcher.scheduler.runCurrent()
        vm.onEvent(SettingsEvent.RefreshCalibration)
        dispatcher.scheduler.runCurrent()
        release.complete(Unit)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(false, vm.uiState.value.calibrationValid)
        assertEquals(1, store.maximum)
    }

    @Test fun observesAccessibilityAndEmitsPermissionEffectsWithoutAndroidMechanics() = runTest(dispatcher) {
        val status = MutableStateFlow(AccessibilityStatus.NOT_ENABLED)
        val service = object : GestureDispatcher {
            override fun observeStatus(): Flow<AccessibilityStatus> = status
            override fun currentStatus() = status.value
            override fun isReady() = currentStatus() == AccessibilityStatus.CONNECTED
            override suspend fun dispatch(stroke: GestureStroke): DispatchOutcome = error("No gestures")
            override fun cancelActiveStroke() {}
        }
        val store = Store(null, false)
        val vm = SettingsViewModel(ObserveTokenBalanceUseCase(tokens), GetCalibrationUseCase(store), ValidateCalibrationUseCase(store, store), service)
        dispatcher.scheduler.advanceUntilIdle()
        status.value = AccessibilityStatus.CONNECTED
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(AccessibilityStatus.CONNECTED, vm.uiState.value.accessibilityStatus)
        assertNull(vm.uiState.value.overlayReady)
        vm.onOverlayPermissionClicked()
        assertEquals(SettingsEffect.RequestOverlayPermission, vm.effects.first())
    }
}
