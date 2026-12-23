package com.pafoid.skate.editor.terrain

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.engine.core.Engine
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class TerrainServiceTest {
    @Test
    fun theBrushEditing_IsActiveFromStartToClose() {
        val engine = mockk<Engine>(relaxed = true)
        val service = TerrainService(EditorSession(engine, mockk(relaxed = true), mockk(relaxed = true)))
        service.start()
        assertSame(service.editing, TerrainEditing.active)

        service.close()
        assertNull(TerrainEditing.active)
    }
}
