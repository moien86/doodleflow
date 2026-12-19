package com.doodleflow.feature.settings.viewmodel

import com.doodleflow.core.model.OverlayCalibration
import com.doodleflow.core.model.TokenBalance
import com.doodleflow.core.domain.access.AccessibilityStatus

data class SettingsUiState(
    val balance: TokenBalance? = null,
    val calibration: OverlayCalibration? = null,
    /** Result of the last calibration validation; null while unknown/not yet checked. */
    val calibrationValid: Boolean? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
    val accessibilityStatus: AccessibilityStatus? = null,
    /** Unknown: the frozen domain contract cannot observe overlay permission. */
    val overlayReady: Boolean? = null,
)

sealed interface SettingsEvent {
    data object RefreshCalibration : SettingsEvent
    data object MessageShown : SettingsEvent
}

/** Things the settings screen asks the host UI to do (it needs a Context/permissions). */
sealed interface SettingsEffect {
    data object RequestOverlayPermission : SettingsEffect
    data object OpenAccessibilitySettings : SettingsEffect
    data object RequestNotificationPermission : SettingsEffect
    data object OpenCalibrationFlow : SettingsEffect
}
