package com.doodleflow.core.model

/**
 * A curated, library-shipped artwork entry.
 * This is metadata for grid rendering only: the strokes themselves are addressed by [id] and loaded
 * through `DrawingRepository.loadTemplateDrawing`, so listing a category never deserialises path blobs.
 * [thumbnailUri] is a display reference (`android.resource://`, `file://` or `content://`).
 * Premium templates are gated by [isPremium]; the token cost still comes only from
 * `TokenPricing.costFor(complexity)` and premium status never changes a price.
 */
data class DrawingTemplate(
    val id: String,
    val name: String,
    val category: DrawingCategory,
    val style: DrawingStyle,
    val complexity: DrawingComplexity,
    val thumbnailUri: String,
    val isPremium: Boolean = false,
) {
    init {
        require(id.isNotBlank()) { "template id must not be blank" }
        require(name.isNotBlank()) { "template name must not be blank" }
        require(thumbnailUri.isNotBlank()) { "template must reference a thumbnail" }
    }
}
