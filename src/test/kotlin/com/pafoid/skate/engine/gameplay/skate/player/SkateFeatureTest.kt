package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.GameComponents
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkateTrickInputComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SkateBailCraterSystem
import com.pafoid.skate.engine.ecs.systems.SkateIntentSystem
import com.pafoid.skate.engine.ecs.systems.SkateStateSystem
import com.pafoid.skate.engine.ecs.systems.SkateSurfaceSystem
import com.pafoid.skate.engine.ecs.systems.SpotCameraSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.BuiltInFeatures
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.gameplay.skate.net.SKATER_PREDICTION_MODEL_ID
import com.pafoid.skate.engine.net.PredictionModels
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import io.mockk.mockk
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Skate is built into the engine: found as a service, registered and installed with no entry-point call. */
class SkateFeatureTest {

    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }
    private val engine = Engine(referenceOnlyAssets = true)

    @AfterEach
    fun cleanup() {
        engine.destroy()
        world.destroy()
    }

    /** The skate systems on a headless engine with physics, as `Engine.initializeSystems` installs them. */
    private fun installSkate(): List<System> {
        val systems = engine.systemManager
        systems.addSystem(PhysicsSystem(debug, physics3d = world))
        val before = systems.systems.toSet()
        BuiltInFeatures.install(engine)
        systems.start()
        return systems.systems.filterNot { it in before }
    }

    @Test
    fun SkateComponents_AreEngineTypesLikeSwim_SavedUnderTheirClassName() {
        val expected = mapOf<Component, ComponentType>(
            SkateStateComponent() to ComponentType.SKATE_STATE,
            SkateComboComponent() to ComponentType.SKATE_COMBO,
            SkateTrickInputComponent() to ComponentType.SKATE_TRICK_INPUT,
        )
        val serializer = Serializer()
        for ((component, type) in expected) {
            val name = component::class.qualifiedName
            assertEquals(type, component.type, "$name")
            assertEquals(component::class, type.instantiate()!!::class, "$name")
            assertTrue(type.addable, "$name is offered in Add Component")
            assertFalse(
                GameComponents.isRegistered(component::class),
                "$name goes through the Serializer module, not GameComponents",
            )
            // Scenes saved before the move name the class the same way: they load unchanged.
            val text = serializer.encode<Component>(component)
            assertEquals(name, serializer.json.parseToJsonElement(text).jsonObject["type"]!!.jsonPrimitive.content)
            assertEquals(component::class, serializer.decode<Component>(text)::class, "$name")
        }
    }

    @Test
    fun BuiltInFeatures_FindTheSkateFeature_AsAnEngineRuntimeService() {
        assertEquals(1, BuiltInFeatures.all.count { it is SkateFeature }, "${BuiltInFeatures.all}")
    }

    @Test
    fun Registries_HoldSkate_WithNoCallFromAnEntryPoint() {
        assertTrue(SkateActions.CATEGORY in ActionPresets.ids)
        assertTrue(SkateItems.SET_ID in ItemSets.ids)
        assertNotNull(PredictionModels[SKATER_PREDICTION_MODEL_ID])
    }

    @Test
    fun Install_AddsEverySkateSystemOnce_EvenWhenCalledAgain() {
        val installed = installSkate()
        BuiltInFeatures.install(engine)

        val expected = listOf(
            SkateIntentSystem::class, SkateStateSystem::class, SkateLandingLookSystem::class, SkateSurfaceAudioSystem::class,
            SkateSurfaceSystem::class, SkateSurfaceParticlesSystem::class, SkateBailCraterSystem::class, SpotCameraSystem::class,
        )
        expected.forEach { type -> assertEquals(1, engine.systemManager.systems.count { type.isInstance(it) }, "$type") }
        assertTrue(installed.size >= expected.size, "$installed")
    }

    @Test
    fun SceneWithoutASkater_RunsNoSkateWork() {
        val installed = installSkate()
        val scene = Scene("NoSkate")
        // A walking player: every component a skater has except the skate ones.
        scene.addChild(GameObject("Walker").apply {
            addComponent(Transform())
            addComponent(PlayerController())
            addComponent(InputStateComponent())
            addComponent(GroundStateComponent())
        })
        scene.addChild(GameObject("Prop").apply { addComponent(Transform()) })
        engine.systemManager.loadScene(scene)
        scene.isRunning = true
        repeat(10) { engine.systemManager.update(1f / 60f) }

        installed.forEach { assertEquals(0, it.matchedEntities(), "${it.displayName} matched an entity in a scene without a skater") }
        assertEquals(listOf("Walker", "Prop"), scene.children.map { it.name }, "nothing spawned")

        // The measure is not vacuous: a skate component wakes the skate camera and HUD queries.
        scene.addChild(GameObject("Skater").apply {
            addComponent(Transform())
            addComponent(SkateStateComponent())
        })
        assertTrue(installed.single { it is SpotCameraSystem }.matchedEntities() == 1)
    }
}
