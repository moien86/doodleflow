package com.doodleflow.core.common.navigation

/** Every route in the app. Features never import each other; they navigate through these strings. */
object DoodleFlowRoutes {
    const val HOME = "home"
    const val EXPLORE = "explore"
    const val CREATIONS = "creations"
    const val SETTINGS = "settings"
    const val IMPORT = "import"
    const val TOKENS = "tokens"
    const val PREMIUM = "premium"
    const val PERMISSIONS = "permissions"

    const val ARG_CATEGORY = "category"
    const val ARG_TEMPLATE_ID = "templateId"
    const val ARG_IMAGE_URI = "imageUri"
    const val ARG_PROJECT_ID = "projectId"

    const val EXPLORE_PATTERN = "$EXPLORE?$ARG_CATEGORY={$ARG_CATEGORY}"
    const val EDITOR_PATTERN = "editor?$ARG_TEMPLATE_ID={$ARG_TEMPLATE_ID}&$ARG_IMAGE_URI={$ARG_IMAGE_URI}"
    const val CREATION_PATTERN = "creation/{$ARG_PROJECT_ID}"
    const val CANVAS_PATTERN = "canvas/{$ARG_PROJECT_ID}"

    /** Destinations shown in the bottom bar. */
    val TOP_LEVEL = listOf(HOME, EXPLORE, CREATIONS, SETTINGS)

    fun explore(category: String) = "$EXPLORE?$ARG_CATEGORY=${encode(category)}"
    fun editorForTemplate(templateId: String) = "editor?$ARG_TEMPLATE_ID=${encode(templateId)}"
    fun editorForImage(imageUri: String) = "editor?$ARG_IMAGE_URI=${encode(imageUri)}"
    fun creation(projectId: String) = "creation/${encode(projectId)}"
    fun canvas(projectId: String) = "canvas/${encode(projectId)}"

    private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

    /** Percent-encoding without android.net.Uri, so routes can be tested on the JVM. */
    private fun encode(value: String): String = buildString {
        for (byte in value.toByteArray()) {
            val ch = byte.toInt().toChar()
            if (ch in UNRESERVED) append(ch)
            else append('%').append((byte.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase())
        }
    }
}
