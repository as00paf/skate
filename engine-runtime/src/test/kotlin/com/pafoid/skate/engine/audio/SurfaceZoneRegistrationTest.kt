package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SurfaceZoneRegistrationTest {

    private val serializer = Serializer()
    private val custom =
        SurfaceZone("glass_shards", SurfaceZoneMode.REPLACE, SurfaceZoneShape.SPHERE, falloff = 0.75f, priority = 3)

    @Test
    fun SurfaceZone_DefaultsToALayeredPuddleBox() {
        val zone = ComponentType.SURFACE_ZONE.instantiate()

        assertEquals(SurfaceZone("puddle", SurfaceZoneMode.LAYER, SurfaceZoneShape.BOX, 0.25f, 0), zone)
        assertEquals(ComponentType.SURFACE_ZONE, zone?.type)
    }

    @Test
    fun SurfaceZone_RoundTripsThroughPolymorphicComponentJson() {
        assertEquals(custom, serializer.decode<Component>(serializer.encode<Component>(custom)))
    }

    @Test
    fun SurfaceZone_SurvivesSceneSaveAndReload() {
        val scene = Scene("Zones")
        scene.addChild(GameObject("Puddle").addComponent(Transform()).addComponent(custom.copy()))

        val reloaded = serializer.decodeFile<Scene>(FileKind.SCENE, serializer.encodeFile(FileKind.SCENE, scene))

        assertEquals(custom, reloaded.children.single { it.name == "Puddle" }.getComponent<SurfaceZone>())
    }
}
