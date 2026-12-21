package com.doodleflow.core.common.navigation

/**
 * The cross-feature address book. Features cannot depend on each other, so a screen that wants to open
 * another feature's screen with an id needs these names to live below the features.
 *
 * Base route strings are defined here once; each feature's `<NAME>_ROUTE` constant must be assigned from
 * this object rather than repeating the literal. The optional query arguments let a blank new-project
 * entry and a template- or project-scoped entry share one destination, so the existing no-argument
 * `EDITOR_ROUTE` string keeps working as a navigation target.
 */
object DoodleFlowRoutes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val EDITOR = "editor"
    const val OVERLAY = "overlay"
    const val SETTINGS = "settings"

    const val ARG_TEMPLATE_ID = "templateId"
    const val ARG_PROJECT_ID = "projectId"

    /**
     * Pattern to register in `NavGraphBuilder.editorScreen()`, with both arguments nullable so the
     * bare `editor` route still matches.
     */
    const val EDITOR_PATTERN = "editor?templateId={templateId}&projectId={projectId}"

    /** Builds an editor destination; omitting both ids yields the plain new-project route. */
    fun editor(templateId: String? = null, projectId: String? = null): String = buildString {
        append(EDITOR)
        templateId?.let { append("?templateId=").append(encode(it)) }
        projectId?.let {
            append(if (templateId == null) "?projectId=" else "&projectId=").append(encode(it))
        }
    }

    private const val UNRESERVED =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

    /** Percent-encodes the characters that would otherwise break a route query. */
    private fun encode(value: String): String = buildString {
        for (byte in value.toByteArray()) {
            val ch = byte.toInt().toChar()
            if (ch in UNRESERVED) append(ch) else {
                val v = byte.toInt() and 0xFF
                append('%').append(v.toString(16).padStart(2, '0').uppercase())
            }
        }
    }
}
