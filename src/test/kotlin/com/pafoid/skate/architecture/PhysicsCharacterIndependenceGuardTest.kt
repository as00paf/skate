package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Paths
import kotlin.io.path.readText

/** Ground probing belongs to `GroundProbeSystem`; the physics system knows nothing about characters. */
class PhysicsCharacterIndependenceGuardTest {

    @Test
    fun PhysicsSystem_DoesNotKnowPlayerController() {
        val source = MainSources.path("engine/ecs/systems/PhysicsSystem.kt").readText()
        assertTrue(!source.contains("PlayerController"), "PhysicsSystem must not reference PlayerController")
        assertTrue(!source.contains("GroundDetector"), "Ground probing lives in GroundProbeSystem")
    }
}
