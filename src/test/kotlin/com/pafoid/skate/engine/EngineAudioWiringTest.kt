package com.pafoid.skate.engine

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** AUD-20: the engine's AudioSystem reads surfaces from the physics system's SurfaceQueries (AUD-19, REN-44 §6). */
class EngineAudioWiringTest {

    @Test
    fun AudioSystem_GetsThePhysicsSurfaceQueries() {
        val engine = Engine()
        // A mock: the real PhysicsSystem loads the Bullet natives, and only its queries matter here
        val queries = SurfaceQueries()
        val physics = mockk<PhysicsSystem> { every { surfaceQueries } returns queries }
        val audio = engine.createAudioSystem(physics)
        assertSame(queries, audio.surfaceQueries)
    }
}
