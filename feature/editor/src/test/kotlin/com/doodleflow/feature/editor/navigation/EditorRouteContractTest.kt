package com.doodleflow.feature.editor.navigation

import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import org.junit.Test
import kotlin.test.assertEquals

class EditorRouteContractTest {
    @Test
    fun bareEditorHasNoQuery() {
        assertEquals("editor", DoodleFlowRoutes.editor())
    }

    @Test
    fun templateOnlyUsesTemplateArgument() {
        assertEquals("editor?templateId=template", DoodleFlowRoutes.editor(templateId = "template"))
    }

    @Test
    fun projectOnlyUsesProjectArgument() {
        assertEquals("editor?projectId=project", DoodleFlowRoutes.editor(projectId = "project"))
    }

    @Test
    fun combinedArgumentsUseAmpersand() {
        assertEquals("editor?templateId=template&projectId=project", DoodleFlowRoutes.editor("template", "project"))
        assertEquals("editor?templateId={templateId}&projectId={projectId}", DoodleFlowRoutes.EDITOR_PATTERN)
    }

    @Test
    fun reservedCharactersCannotBecomeQueryDelimiters() {
        assertEquals(
            "editor?templateId=a%2Fb%20%3F%26%3D%23%25%2B",
            DoodleFlowRoutes.editor(templateId = "a/b ?&=#%+"),
        )
    }

    @Test
    fun unicodeIdsUseUtf8Encoding() {
        assertEquals("editor?projectId=caf%C3%A9%20%E6%9D%B1%E4%BA%AC", DoodleFlowRoutes.editor(projectId = "café 東京"))
    }
}
