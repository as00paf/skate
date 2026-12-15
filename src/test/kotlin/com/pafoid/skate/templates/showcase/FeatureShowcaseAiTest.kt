package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.animation.graph.HUMANOID_CONTROLLER
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AppearanceComponent
import com.pafoid.skate.engine.ecs.components.AttackComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.NavAgentMode
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AiSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterMotionSystem
import com.pafoid.skate.engine.ecs.systems.CombatSystem
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.HealthSystem
import com.pafoid.skate.engine.ecs.systems.LocomotionSystem
import com.pafoid.skate.engine.ecs.systems.NavAgentSystem
import com.pafoid.skate.engine.ecs.systems.NavigationSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.ai.AiState
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.navigation.NavPathStatus
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.templates.createDefaultScenes
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import java.util.Properties
import kotlin.math.abs

/** The [AI] area: built from the saved scene, then a headless Play with Bullet and the AI systems. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FeatureShowcaseAiTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("showcase-ai").toFile()
    private val serializer = Serializer()
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
        every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
        every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
    }
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.assetsManager } returns assets
        every { it.logger } returns LoggerService()
    }
    private var world: IPhysics3D? = null

    /** The showcase as a new project saves it, read back from disk. */
    private val saved: Scene by lazy {
        val scenesDir = File(dir, "Scenes")
        PrefabsGenerator(engine).apply { projectAssetsDir = File(dir, "Assets").path + File.separator }
            .createDefaultScenes(serializer, scenesDir)
        serializer.decodeFile<Scene?>(FileKind.SCENE, File(scenesDir, "${FeatureShowcase.SCENE_NAME}.scene").readText())!!
            .also { TransformSystem().apply { init(it) }.update(0f) }
    }

    @AfterAll
    fun cleanup() {
        world?.destroy()
        runCatching { dir.deleteRecursively() }
    }

    private fun obj(scene: Scene, name: String): GameObject = scene.findFirstByName(name) ?: error("no '$name' in the showcase")
    private val area = FeatureShowcase.AREAS.single { it.key == "ai" }
    private fun local(x: Float, y: Float, z: Float) = Vector3f(area.center).add(x, y, z)
    private val WALKER_SPOT = Vector3f(-7.5f, 0f, -2.8f)

    @Test
    fun `the AI area has its pad, a Navigation over a wall and a pen, two enemies and a follower`() {
        val scene = saved
        assertNotNull(scene.findFirstByName("[AI] Area"), "the pad")
        FeatureShowcase.AREAS.filter { it !== area }.forEach { other ->
            val apart = abs(other.center.x - area.center.x) >= other.size.x + area.size.x ||
                abs(other.center.z - area.center.z) >= other.size.z + area.size.z
            assertTrue(apart, "the AI pad overlaps ${other.key}")
        }
        val floorHalf = FeatureShowcase.FLOOR_HALF
        assertTrue(area.center.x + area.size.x <= FeatureShowcase.FLOOR_CENTER.x + floorHalf.x, "on the floor")

        val navigation = obj(scene, FeatureShowcase.AI_NAVIGATION).getComponent<NavigationComponent>()!!
        assertTrue(navigation.debugDraw, "the grid shows in Play")
        assertNotNull(obj(scene, FeatureShowcase.AI_WALL))
        listOf("west", "east", "north", "south").forEach { assertNotNull(obj(scene, FeatureShowcase.AI_PEN_PREFIX + it)) }
        assertEquals(FeatureShowcase.AI_ROUTE.size, obj(scene, FeatureShowcase.AI_GUARD_ROUTE).children.size, "the route's points are its children")

        val guard = obj(scene, FeatureShowcase.AI_GUARD)
        val rusher = obj(scene, FeatureShowcase.AI_RUSHER)
        listOf(guard, rusher, obj(scene, FeatureShowcase.AI_FOLLOWER)).forEach { go ->
            assertEquals(InputSource.AI, go.getComponent<InputStateComponent>()!!.source, go.name)
            assertEquals(NavAgentMode.CHARACTER, go.getComponent<NavAgentComponent>()!!.mode, go.name)
            assertNotNull(go.getComponent<CharacterBody3D>(), go.name)
            assertNotNull(go.getComponent<LocomotionComponent>(), go.name)
            assertNotEquals(Vector4f(1f), go.getComponent<AppearanceComponent>()!!.skinTint, "${go.name} is tinted")
        }
        val guardAi = guard.getComponent<AiComponent>()!!
        assertEquals(FeatureShowcase.AI_GUARD_ROUTE, guardAi.tuning.patrolRoute)
        assertTrue(guardAi.tuning.strafe && guardAi.tuning.preferredRange > 0f, "a Shooter keeps its distance")
        val gun = guard.children.single { it.name == FeatureShowcase.AI_GUARD_GUN }.getComponent<AttackComponent>()!!
        assertEquals(AttackKind.RANGED, gun.kind)
        assertTrue(gun.damage <= 2f && gun.cooldown >= 1.5f, "slow fire, low damage")
        assertEquals(AttackKind.MELEE, rusher.children.single { it.name == FeatureShowcase.AI_RUSHER_FISTS }.getComponent<AttackComponent>()!!.kind)
        assertEquals(0f, rusher.getComponent<AiComponent>()!!.tuning.fleeHealth, "a Rusher never flees")
        listOf(guard, rusher).forEach { go ->
            assertEquals(HUMANOID_CONTROLLER, go.getComponent<Animator>()!!.controllerPath, "${go.name} plays the combat layers")
        }
        assertEquals(FeatureShowcase.WALKER, obj(scene, FeatureShowcase.AI_FOLLOWER).getComponent<NavAgentComponent>()!!.targetName)
        assertEquals(null, obj(scene, FeatureShowcase.AI_FOLLOWER).getComponent<AiComponent>(), "a plain agent")
        assertEquals(FeatureShowcase.WALKER_HEALTH, obj(scene, FeatureShowcase.WALKER).getComponent<HealthComponent>()!!.max, "a target needs health")
    }

    @Test
    fun `the legend and map name the AI area in English and French`() {
        listOf("showcase.properties", "showcase_fr.properties").forEach { table ->
            val strings = Properties().apply { File("assets/Data/strings/game/$table").reader(Charsets.UTF_8).use { load(it) } }
            assertNotNull(strings.getProperty("showcase.area.ai"), "$table has the AI legend")
            assertNotNull(strings.getProperty("showcase.map.ai"), "$table has the AI map label")
        }
    }

    /**
     * The floor, the AI area and the Walker from the saved scene, on Bullet with the engine's navigation, AI, combat
     * and character systems. The Walker stands just west of the area, behind the guard's back at the start, where
     * walking in from the Animation area takes it; its source stays None, as before Take Control.
     */
    @Test
    fun `in Play the area is baked, the guard moves and spots the Walker, and the Rusher stays in its pen`() {
        val loaded = saved
        val walker = obj(loaded, FeatureShowcase.WALKER)
        walker.getComponent<Transform>()!!.translation.set(local(WALKER_SPOT.x, 0.05f, WALKER_SPOT.z))
        val play = Scene("ai-play").apply { addComponent(ScenePhysicsComponent()) }
        (listOf(obj(loaded, "Floor"), walker) + loaded.children.filter { it.name.startsWith("[AI] ") }.toList()).forEach { play.addChild(it) }

        val events = EventSystem()
        val physicsWorld = PhysicsBackends.create(PhysicsBackend.BULLET).also { world = it }
        val physics = PhysicsSystem(mockk(relaxed = true), null, physicsWorld)
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val navigation = NavigationSystem { physics.queries }
        val combat = CombatSystem(events) { physics.queries }
        val manager = SystemManager().apply {
            addSystem(TransformSystem())
            addSystem(physics)
            addSystem(PhysicsFrameSystem(physics))
            addSystem(GroundProbeSystem(physics.groundQueries))
            addSystem(combat)
            addSystem(HealthSystem(events))
            addSystem(navigation)
            addSystem(AiSystem(events, navigation, combat, { physics.queries }))
            addSystem(NavAgentSystem(navigation))
            addSystem(LocomotionSystem(cameras, null, events))
            addSystem(CharacterMotionSystem())
            start()
        }
        manager.loadScene(play)
        play.isRunning = true

        val guard = obj(play, FeatureShowcase.AI_GUARD)
        val guardAi = guard.getComponent<AiComponent>()!!
        val rusher = obj(play, FeatureShowcase.AI_RUSHER)
        val rusherBody = rusher.getComponent<CharacterBody3D>()!!
        val guardBody = guard.getComponent<CharacterBody3D>()!!
        val guardStart = Vector3f(guardBody.getWorldPosition())
        val states = LinkedHashSet<AiState>()
        var spotted = false
        var guardWalked = 0f
        var steps = 0
        val dt = 1f / 60f
        while (!spotted && steps++ < (20f / dt).toInt()) {
            manager.update(dt)
            states += guardAi.state
            spotted = guardAi.target === walker && guardAi.seesTarget
            guardWalked = maxOf(guardWalked, guardBody.getWorldPosition().distance(guardStart))
            val p = rusherBody.getWorldPosition()
            val inside = p.x in area.center.x + FeatureShowcase.AI_PEN_MIN_X..area.center.x + FeatureShowcase.AI_PEN_MAX_X &&
                abs(p.z - area.center.z) <= FeatureShowcase.AI_PEN_HALF_Z
            assertTrue(inside, "the Rusher left its pen at step $steps: $p")
        }

        val nav = obj(play, FeatureShowcase.AI_NAVIGATION).getComponent<NavigationComponent>()!!
        val grid = nav.grid ?: error("Play baked no grid")
        assertTrue(nav.bakedCells > 0, "walkable cells")
        assertTrue(grid.isWalkable(local(-3.5f, 0f, 0f)), "west of the wall")
        assertTrue(grid.isWalkable(local(0.6f, 0f, 0f)), "east of the wall")
        assertFalse(grid.isWalkable(local(FeatureShowcase.AI_WALL_CENTER.x, 0f, 0f)), "the wall blocks")
        val penMid = local((FeatureShowcase.AI_PEN_MIN_X + FeatureShowcase.AI_PEN_MAX_X) / 2f, 0f, 0f)
        assertTrue(grid.isWalkable(penMid), "inside the pen")
        val round = grid.findPath(local(-3.5f, 0f, 0f), local(0.6f, 0f, 0f))
        assertEquals(NavPathStatus.COMPLETE, round.status, "round the wall")
        assertTrue(round.length > 4.1f + 0.5f, "the path goes round the wall's end: ${round.length} m")
        assertNotEquals(NavPathStatus.COMPLETE, grid.findPath(penMid, local(-3.5f, 0f, 0f)).status, "the pen is closed")

        assertTrue(spotted, "the guard spots the Walker within 20 s: states $states, target ${guardAi.targetName}, sees ${guardAi.seesTarget}")
        // The Walker's landing at its spawn is a noise within earshot here: the guard may investigate before it patrols.
        assertTrue(states.any { it == AiState.PATROL || it == AiState.INVESTIGATE }, "it moved on its own before it saw the Walker: $states")
        assertTrue(guardWalked > 0.5f, "it walked: $guardWalked m")
        assertSame(walker, guardAi.target)
    }
}
