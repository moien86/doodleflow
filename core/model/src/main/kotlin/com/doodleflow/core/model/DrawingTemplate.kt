package com.doodleflow.core.model

/** A bundled artwork. [isPremium] ones are locked without Premium in builds that sell it. */
data class DrawingTemplate(
    val id: String,
    val name: String,
    val category: DrawingCategory,
    val complexity: DrawingComplexity,
    val drawing: ProcessedDrawing,
    val isPremium: Boolean = false,
) {
    init {
        require(id.isNotBlank()) { "template id must not be blank" }
        require(name.isNotBlank()) { "template name must not be blank" }
    }
}
