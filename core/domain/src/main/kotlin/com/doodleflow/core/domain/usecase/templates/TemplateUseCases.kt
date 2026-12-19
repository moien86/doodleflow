package com.doodleflow.core.domain.usecase.templates

import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.model.DrawingCategory
import com.doodleflow.core.model.DrawingTemplate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Observes the template catalogue, optionally narrowed to one [DrawingCategory].
 * Emits the current list on collection and re-emits on change (contract section 3).
 */
class ObserveTemplatesUseCase(private val repository: DrawingRepository) {
    operator fun invoke(category: DrawingCategory? = null, query: String = ""): Flow<List<DrawingTemplate>> =
        repository.observeTemplates(category)
            .map { FilterTemplatesUseCase()(it, query, category) }
            .distinctUntilChanged()
}

/** Loads one template, or `null` when it does not exist (contract section 4). */
class GetTemplateUseCase(private val repository: DrawingRepository) {
    suspend operator fun invoke(templateId: String): DrawingTemplate? {
        require(templateId.isNotBlank()) { "Template id must not be blank" }
        return repository.getTemplate(templateId)
    }
}

/**
 * Search over an already-observed template list. The repository contract has no search or
 * text-query parameter, so filtering is done here, in memory, over the list it emits.
 * A blank query and a `null` category return the list unchanged.
 */
class FilterTemplatesUseCase {
    operator fun invoke(
        templates: List<DrawingTemplate>,
        query: String = "",
        category: DrawingCategory? = null,
    ): List<DrawingTemplate> {
        val needle = query.trim()
        return templates.filter { template ->
            (category == null || template.category == category) &&
                (needle.isEmpty() || template.name.contains(needle, ignoreCase = true))
        }
    }
}
