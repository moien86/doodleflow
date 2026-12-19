package com.doodleflow.core.model

/** Platform-neutral image reference; [uri] is a content/file URI string. */
data class ImageInput(
    val uri: String,
    val widthPx: Int,
    val heightPx: Int,
) {
    init {
        require(uri.isNotBlank()) { "image input needs a uri" }
        require(widthPx > 0 && heightPx > 0) { "image size must be positive, got ${widthPx}x$heightPx" }
    }

    val aspectRatio: Float get() = widthPx.toFloat() / heightPx.toFloat()
}
