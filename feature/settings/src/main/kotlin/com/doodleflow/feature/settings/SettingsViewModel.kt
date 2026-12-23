package com.doodleflow.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.doodleflow.core.domain.access.GestureDispatcher
import com.doodleflow.core.domain.access.Premium
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.repository.PremiumRepository
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.domain.repository.TokenRepository
import com.doodleflow.core.domain.repository.UsageRepository
import com.doodleflow.core.model.AppSettings
import com.doodleflow.core.model.ThemeMode
import com.doodleflow.core.model.TokenTransaction
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val balance: Int? = null,
    val storage: StorageUsage? = null,
    /** Whether this build has a server that statistics could go to. */
    val canShareUsage: Boolean = false,
    val premium: Premium = Premium(),
)

data class StorageUsage(val drawings: Int, val bytes: Long)

/** Shared by the settings, tokens and permissions screens. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val drawings: DrawingRepository,
    tokens: TokenRepository,
    private val usage: UsageRepository,
    premium: PremiumRepository,
    dispatcher: GestureDispatcher,
) : ViewModel() {
    val state: StateFlow<SettingsUiState> = combine(
        settings.settings,
        tokens.observeBalance(),
        // Recomputed whenever a drawing is added or removed.
        drawings.observeProjects().map { StorageUsage(it.size, drawings.storageUsedBytes()) },
        premium.premium,
    ) { preferences, balance, storage, access ->
        SettingsUiState(preferences, balance.available, storage, usage.isAvailable, access)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState(settings.settings.value))

    /** Null while loading. */
    val transactions: StateFlow<List<TokenTransaction>?> = tokens.observeTransactions(HISTORY_LENGTH)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val isAccessibilityConnected: StateFlow<Boolean> = dispatcher.isConnected

    fun setTheme(mode: ThemeMode) = settings.update { it.copy(themeMode = mode) }

    fun setShareUsage(share: Boolean) {
        settings.update { it.copy(shareUsage = share) }
        viewModelScope.launch { usage.sync() }
    }

    fun setDisplayName(name: String) = settings.update { it.copy(displayName = name) }

    fun deleteAllDrawings() {
        viewModelScope.launch { drawings.deleteAllProjects() }
    }

    private companion object {
        const val HISTORY_LENGTH = 50
    }
}
