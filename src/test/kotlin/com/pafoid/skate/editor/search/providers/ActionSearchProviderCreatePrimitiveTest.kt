package com.pafoid.skate.editor.search.providers

import com.pafoid.skate.editor.data.PrimitiveType
import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.SceneManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ActionSearchProviderCreatePrimitiveTest {

    @Test
    fun CreatePrimitiveAction_PublishesAUnitCube() = runBlocking {
        val eventSystem = EventSystem()
        val logger = mockk<LoggerService>(relaxed = true)
        val engine = mockk<Engine>()
        every { engine.sceneManager } returns mockk<SceneManager>(relaxed = true)
        every { engine.logger } returns logger
        every { engine.eventSystem } returns eventSystem
        every { engine.stringManager } returns StringManager(logger, "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        val received = mutableListOf<ViewportAction.CreatePrimitive>()
        eventSystem.subscribe<ViewportAction.CreatePrimitive> { received += it }
        val provider = ActionSearchProvider(engine)

        provider.navigate(provider.search("primitive").first { it.metadata["actionId"] == "create_primitive" })

        assertEquals(listOf(ViewportAction.CreatePrimitive("Cube", PrimitiveType.CUBE, Vector3f(0.5f, 0.5f, 0.5f))), received)
    }
}
