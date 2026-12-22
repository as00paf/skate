package com.pafoid.skate.editor.terrain

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.events.SceneAction
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class TerrainServiceTest {
    private val events = EventSystem()

    @Test
    fun theBrushEditing_IsActiveFromStartToClose() {
        val engine = mockk<Engine>(relaxed = true) { every { eventSystem } returns events }
        val service = TerrainService(EditorSession(engine, mockk(relaxed = true), mockk(relaxed = true)))
        service.start()
        assertSame(service.editing, TerrainEditing.active)
        events.publish(SceneAction.Saved(Scene("Main")))

        service.close()
        assertNull(TerrainEditing.active)
    }
}
