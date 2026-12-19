package com.doodleflow.feature.settings.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.doodleflow.core.domain.usecase.calibration.GetCalibrationUseCase
import com.doodleflow.core.domain.usecase.calibration.ValidateCalibrationUseCase
import com.doodleflow.core.domain.usecase.tokens.ObserveTokenBalanceUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import com.doodleflow.core.domain.access.GestureDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val observeTokenBalance: ObserveTokenBalanceUseCase,
    private val getCalibration: GetCalibrationUseCase,
    private val validateCalibration: ValidateCalibrationUseCase,
    /** Compatible default for existing callers; live service status when the owner supplies it. */
    private val gestureDispatcher: GestureDispatcher? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _effects = Channel<SettingsEffect>(Channel.BUFFERED)
    val effects: Flow<SettingsEffect> = _effects.receiveAsFlow()

    private var calibrationJob: Job? = null
    private var calibrationGeneration = 0
    private var balanceLoading = true
    private var calibrationLoading = true
    private var balanceError: String? = null
    private var calibrationError: String? = null
    private var accessibilityError: String? = null

    private fun publishStatus() {
        _uiState.update { it.copy(isLoading = balanceLoading || calibrationLoading,
            error = balanceError ?: calibrationError ?: accessibilityError) }
    }

    init {
        viewModelScope.launch {
            try {
                observeTokenBalance().collect { balance ->
                    _uiState.update { it.copy(balance = balance) }
                    balanceLoading = false
                    balanceError = null
                    publishStatus()
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                balanceLoading = false
                balanceError = error.message ?: "Could not load token balance"
                publishStatus()
            }
        }
        refreshCalibration()
        gestureDispatcher?.let { dispatcher ->
            viewModelScope.launch {
                try {
                    dispatcher.observeStatus().collect { status ->
                        _uiState.update { it.copy(accessibilityStatus = status) }
                        accessibilityError = null
                        publishStatus()
                    }
                } catch (cancelled: CancellationException) { throw cancelled
                } catch (error: Exception) {
                    accessibilityError = error.message ?: "Could not observe accessibility"
                    publishStatus()
                }
            }
        }
    }

    private fun refreshCalibration() {
        val generation = ++calibrationGeneration
        val previous = calibrationJob
        previous?.cancel()
        calibrationLoading = true
        calibrationError = null
        _uiState.update { it.copy(calibrationValid = null) }
        publishStatus()
        calibrationJob = viewModelScope.launch {
            previous?.join()
            try {
                getCalibration.observe().collectLatest { calibration ->
                    val valid = calibration != null && validateCalibration()
                    currentCoroutineContext().ensureActive()
                    if (generation != calibrationGeneration) return@collectLatest
                    _uiState.update { it.copy(calibration = calibration, calibrationValid = valid) }
                    calibrationLoading = false
                    calibrationError = null
                    publishStatus()
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                if (generation != calibrationGeneration) return@launch
                _uiState.update { it.copy(calibrationValid = false) }
                calibrationLoading = false
                calibrationError = error.message ?: "Could not check calibration"
                publishStatus()
            }
        }
    }

    fun onEvent(event: SettingsEvent) {
        when (event) {
            SettingsEvent.RefreshCalibration -> refreshCalibration()
            SettingsEvent.MessageShown -> {
                balanceError = null
                calibrationError = null
                accessibilityError = null
                publishStatus()
            }
        }
    }

    fun onOverlayPermissionClicked() {
        _effects.trySend(SettingsEffect.RequestOverlayPermission)
    }

    fun onAccessibilitySettingsClicked() {
        _effects.trySend(SettingsEffect.OpenAccessibilitySettings)
    }

    fun onNotificationPermissionClicked() {
        _effects.trySend(SettingsEffect.RequestNotificationPermission)
    }

    fun onCalibrateClicked() {
        _effects.trySend(SettingsEffect.OpenCalibrationFlow)
    }
}
