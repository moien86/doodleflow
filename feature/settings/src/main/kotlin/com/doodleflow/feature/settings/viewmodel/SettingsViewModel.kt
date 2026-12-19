package com.doodleflow.feature.settings.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.doodleflow.core.domain.usecase.calibration.GetCalibrationUseCase
import com.doodleflow.core.domain.usecase.calibration.ValidateCalibrationUseCase
import com.doodleflow.core.domain.usecase.tokens.ObserveTokenBalanceUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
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
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _effects = Channel<SettingsEffect>(Channel.BUFFERED)
    val effects: Flow<SettingsEffect> = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            try {
                observeTokenBalance().collect { balance ->
                    _uiState.value = _uiState.value.copy(balance = balance, isLoading = false, error = null)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = error.message ?: "Could not load token balance",
                )
            }
        }
        refreshCalibration()
    }

    private fun refreshCalibration() {
        viewModelScope.launch {
            try {
                val calibration = getCalibration()
                val valid = if (calibration == null) false else validateCalibration()
                _uiState.value = _uiState.value.copy(calibration = calibration, calibrationValid = valid)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    calibrationValid = false,
                    error = error.message ?: "Could not check calibration",
                )
            }
        }
    }

    fun onEvent(event: SettingsEvent) {
        when (event) {
            SettingsEvent.RefreshCalibration -> refreshCalibration()
            SettingsEvent.MessageShown -> _uiState.value = _uiState.value.copy(error = null)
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
