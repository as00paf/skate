package com.pafoid.skate.engine.assets.serialization

import com.pafoid.skate.architecture.MainSources
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.post.PostProcessProfile
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.io.path.readText

class PostProcessComponentSerializationTest {
    private val serializer = Serializer()

    private fun roundTrip(scene: Scene): Scene =
        serializer.decodeFile(FileKind.SCENE, serializer.encodeFile(FileKind.SCENE, scene))

    @Test
    fun SceneWithPerFieldOverrides_RoundTrips() {
        val values = PostProcessProfile(ssaoEnabled = true, ssaoRadius = 3.25f, bloomIntensity = 0.4f, fxaaStrength = 0.1f)
        val scene = Scene("Night").apply {
            addComponent(PostProcessComponent(setOf(PostProcessParam.SSAO_ENABLED, PostProcessParam.BLOOM_INTENSITY), values))
        }

        val loaded = roundTrip(scene).getComponent<PostProcessComponent>()

        assertNotNull(loaded)
        assertEquals(setOf(PostProcessParam.SSAO_ENABLED, PostProcessParam.BLOOM_INTENSITY), loaded.orFail().overrides)
        assertEquals(values, loaded.values)
        assertTrue(loaded.overrides(PostProcessParam.BLOOM_INTENSITY))
        assertFalse(loaded.overrides(PostProcessParam.FXAA_STRENGTH))
    }

    @Test
    fun DisabledComponent_StaysDisabledAndOverridesNothing() {
        val scene = Scene("S").apply {
            addComponent(PostProcessComponent(setOf(PostProcessParam.GAMMA_VALUE)).apply { enabled = false })
        }

        val loaded = roundTrip(scene).requireComponent<PostProcessComponent>()

        assertFalse(loaded.enabled)
        assertEquals(setOf(PostProcessParam.GAMMA_VALUE), loaded.overrides)
        assertFalse(loaded.overrides(PostProcessParam.GAMMA_VALUE))
    }

    @Test
    fun EverySerializableSceneComponent_IsRegistered() {
        val registered = ComponentRegistry.builtIn.map { it.type.java.simpleName }.toSet()
        val declaration = Regex("""@Serializable\s+(?:data\s+)?class\s+(\w+)[^{@]*?\)\s*:\s*SceneComponent\(\)""")
        val sceneComponents = MainSources.paths("engine")
            .flatMap { declaration.findAll(it.readText()).map { m -> m.groupValues[1] }.toList() }

        assertTrue("PostProcessComponent" in sceneComponents, "scan found $sceneComponents")
        assertEquals(emptyList<String>(), sceneComponents.filter { it !in registered })
    }
}
