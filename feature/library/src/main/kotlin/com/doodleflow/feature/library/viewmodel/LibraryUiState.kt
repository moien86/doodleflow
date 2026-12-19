package com.doodleflow.feature.library.viewmodel

import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingTemplate

data class LibraryUiState(
    val query: String = "",
    val category: DrawingCategory? = null,
    val templates: List<DrawingTemplate> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
) {
    /** No templates exist for the current filter at all. */
    val isEmpty: Boolean get() = !isLoading && error == null && templates.isEmpty() && query.isBlank()

    /** Templates exist for the filter, but none match the search query. */
    val isEmptySearch: Boolean get() = !isLoading && error == null && templates.isEmpty() && query.isNotBlank()
}

sealed interface LibraryEvent {
    data class QueryChanged(val query: String) : LibraryEvent
    data class CategorySelected(val category: DrawingCategory?) : LibraryEvent
    data object Retry : LibraryEvent
    data class TemplateSelected(val templateId: String) : LibraryEvent
}

sealed interface LibraryEffect {
    data class OpenTemplate(val templateId: String) : LibraryEffect
}
