package com.pafoid.skate.editor.ui.windows.assetBrowser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

class ThumbnailModelsTest {
    private val events = mutableListOf<String>()
    private var loads = 0
    private val models = ThumbnailModels<String>({ "load${++loads}".also(events::add) }, { events += "release $it" })
    private val bench = File("bench.obj")

    @Test
    fun ChangedModel_IsLoadedAgain_SoTheNewKeyNeverGetsTheOldMesh() {
        assertEquals("load1", models.get(bench, File("a.png")))
        assertEquals("load1", models.get(bench, File("a.png")))
        assertEquals("load2", models.get(bench, File("b.png")))
        assertEquals(listOf("load1", "release load1", "load2"), events)
    }

    @Test
    fun ReopenedProject_LoadsTheModelsAgain() {
        models.get(bench, File("a.png"))
        models.clear()
        assertEquals("load2", models.get(bench, File("a.png")))
        assertEquals(listOf("load1", "release load1", "load2"), events)
    }
}
