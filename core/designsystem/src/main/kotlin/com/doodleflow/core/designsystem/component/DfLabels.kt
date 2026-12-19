package com.doodleflow.core.designsystem.component

/**
 * Enum-name to display-label formatting. Lives here as a pure string helper so that `:core:model`
 * stays free of presentation text (and `:core:designsystem` of model types): callers pass
 * `SomeEnum.VALUE.name`, this turns it into "Value".
 *
 * Deliberately derived from the enum name rather than a fixed table, so adding a category or
 * complexity to the model surfaces in the UI automatically instead of showing a blank label.
 */
object DfLabels {
    /** `CUTE_DOODLES` to "Cute Doodles". */
    fun enumName(name: String): String =
        name.lowercase().split('_').joinToString(" ") { part ->
            part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }

    /** Same as [enumName] but keeps a single word lowercase for use inside a sentence. */
    fun enumNameInSentence(name: String): String = enumName(name).lowercase()

    /** "1 project" / "3 projects" — the plural is decided from the count, never stored. */
    fun plural(count: Int, one: String, many: String = one + "s"): String =
        "$count ${if (count == 1) one else many}"
}
