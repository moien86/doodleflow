package com.doodleflow.feature.home.viewmodel

import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.DrawingTemplate
import com.doodleflow.core.model.TokenBalance

/** A token balance with the affordability of one known cost, for display only. */
data class BalanceUiModel(
    val balance: TokenBalance? = null,
    /** Cost of the next likely action (e.g. a medium drawing) from TokenPricing, or null if unknown. */
    val referenceCost: Int? = null,
) {
    val isSufficientForReference: Boolean
        get() = balance != null && referenceCost != null && balance.available >= referenceCost
}

sealed interface HomeUiState {
    /** First load: nothing observed yet. */
    data object Loading : HomeUiState

    data class Content(
        val recentProjects: List<DrawingProject> = emptyList(),
        val featuredTemplates: List<DrawingTemplate> = emptyList(),
        val balance: BalanceUiModel = BalanceUiModel(),
        /** Non-fatal error message (e.g. balance could not be read); content still shown. */
        val message: String? = null,
    ) : HomeUiState {
        val isEmpty: Boolean get() = recentProjects.isEmpty() && featuredTemplates.isEmpty()
    }

    data class Error(val message: String) : HomeUiState
}

sealed interface HomeEvent {
    data object Retry : HomeEvent
    data object MessageShown : HomeEvent
    data class ProjectSelected(val projectId: String) : HomeEvent
    data class TemplateSelected(val templateId: String) : HomeEvent
    data object NewDrawing : HomeEvent
    data object OpenLibrary : HomeEvent
}

sealed interface HomeEffect {
    data class OpenEditor(val projectId: String? = null, val templateId: String? = null) : HomeEffect
    data object OpenLibrary : HomeEffect
}
