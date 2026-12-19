package com.doodleflow.core.model

/** Platform-neutral image reference; [uri] is a content/file URI string. */
data class ImageInput(
    val uri: String,
    val widthPx: Int,
    val heightPx: Int,
)
