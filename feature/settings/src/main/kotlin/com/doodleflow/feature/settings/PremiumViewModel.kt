package com.doodleflow.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.doodleflow.core.common.DoodleFlowException
import com.doodleflow.core.domain.access.PlanOffer
import com.doodleflow.core.domain.access.Premium
import com.doodleflow.core.domain.access.PremiumPlan
import com.doodleflow.core.domain.repository.PremiumRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PremiumUiState(
    val premium: Premium = Premium(),
    /** Null while the store is asked. */
    val offers: List<PlanOffer>? = null,
    val selected: PremiumPlan = PremiumPlan.MONTHLY,
    val isBuying: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class PremiumViewModel @Inject constructor(private val repository: PremiumRepository) : ViewModel() {
    private val local = MutableStateFlow(PremiumUiState())
    val state: StateFlow<PremiumUiState> = combine(local, repository.premium) { state, premium -> state.copy(premium = premium) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PremiumUiState(repository.premium.value))

    init {
        load()
    }

    fun load() {
        if (!repository.premium.value.isSold) return
        local.update { it.copy(offers = null, error = null) }
        viewModelScope.launch {
            repository.refresh()
            try {
                val offers = repository.offers()
                if (offers.isEmpty()) throw DoodleFlowException.Store("There is no Premium plan in the store at the moment.")
                local.update { state ->
                    state.copy(offers = offers, selected = offers.firstOrNull { it.plan == state.selected }?.plan ?: offers.first().plan)
                }
            } catch (error: DoodleFlowException.Store) {
                local.update { it.copy(offers = emptyList(), error = error.message) }
            }
        }
    }

    fun select(plan: PremiumPlan) = local.update { it.copy(selected = plan) }

    fun buy() {
        if (local.value.isBuying) return
        local.update { it.copy(isBuying = true, error = null) }
        viewModelScope.launch {
            try {
                repository.buy(local.value.selected)
            } catch (error: DoodleFlowException.Store) {
                local.update { it.copy(error = error.message) }
            } finally {
                local.update { it.copy(isBuying = false) }
            }
        }
    }
}
