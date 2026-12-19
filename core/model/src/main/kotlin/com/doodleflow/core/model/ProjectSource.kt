package com.doodleflow.core.model

/** Where a project's artwork came from. Exactly one origin is representable by construction. */
sealed interface ProjectSource {
    /** Derived from a library template; [templateId] is a [DrawingTemplate.id]. */
    data class Template(val templateId: String) : ProjectSource {
        init { require(templateId.isNotBlank()) { "template source needs a template id" } }
    }

    /** Derived from a user-picked image; [imageUri] is a `content://` or `file://` URI. */
    data class Image(val imageUri: String) : ProjectSource {
        init { require(imageUri.isNotBlank()) { "image source needs a uri" } }
    }
}
