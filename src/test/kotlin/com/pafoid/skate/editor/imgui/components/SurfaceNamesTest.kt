package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.surface.ProjectSurfaces
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SurfaceNamesTest {
    @AfterEach fun tearDown() = ProjectSurfaces.reset()

    @Test
    fun ProjectSurface_ShowsItsName_InEnglishAndFrench() {
        ProjectSurfaces.load(
            listOf(
                "sand.sksurface" to """{ "id": "sand", "friction": 0.4 }""",
                "wet_clay.sksurface" to """{ "id": "wet_clay", "base": "mud" }""",
            ),
        )
        val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        fun names() = listOf("sand", "wet_clay").map { surfaceName(strings, SurfaceTypes[it]) }

        assertEquals(listOf("Sand", "Wet clay"), names())
        strings.setLocale("fr")
        assertEquals(listOf("Sable", "Wet clay"), names())
    }
}
