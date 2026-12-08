package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ui.UiRectF
import com.pafoid.skate.engine.ui.UiTree
import com.pafoid.skate.engine.ui.UiLayout
import com.pafoid.skate.engine.ui.UiCanvasScaler
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.audio.WaterAudio
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusTarget
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.StreamingFocus
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.terrain.BiomePresets
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import org.joml.Vector3f
import com.pafoid.skate.engine.physics3d.water.BuoyancyMode
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.ecs.components.WaterComponent
import org.joml.Vector4f
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.JointType
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UISliderComponent
import com.pafoid.skate.engine.ui.UITextComponent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.strings.StringTables
import java.io.File

class FeatureShowcaseTest {

    private val assetsManager = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
        every { it.loadAnimationSync(any()) } returns Animation("walking", emptyList(), 1f, "walking.fbx")
        every { it.getTexture(any()) } returns Texture()
    }
    private val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assetsManager }
    private val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" }
    private val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)

    private fun all(): List<GameObject> {
        fun walk(go: GameObject): List<GameObject> = listOf(go) + go.children.flatMap { walk(it) }
        return scene.children.flatMap { walk(it) }
    }

    private inline fun <reified T : com.pafoid.skate.engine.ecs.components.Component> withComponent() =
        all().filter { o -> o.components.any { it is T } }

    @Test
    fun FeatureShowcase_VehicleArea_CarRunsTheVehicleScriptBetweenTwoStaticBarriers() {
        val car = all().single { it.name == FeatureShowcase.VEHICLE_CAR }
        val script = car.getComponent<com.pafoid.skate.engine.ecs.components.ScriptComponent>()
        assertNotNull(script)
        assertTrue(script!!.path.endsWith("Scripts/" + FeatureShowcase.VEHICLE_SCRIPT), script.path)
        listOf(FeatureShowcase.VEHICLE_BARRIER_FRONT, FeatureShowcase.VEHICLE_BARRIER_BACK).forEach { name ->
            val barrier = all().single { it.name == name }
            assertEquals(BodyType.Static, barrier.getComponent<RigidBody3D>()?.bodyType, name)
        }
    }

    @Test
    fun `every demo area has a labelled ground pad and labelled objects`() {
        FeatureShowcase.AREAS.forEach { area ->
            assertNotNull(scene.children.firstOrNull { it.name == "[${area.label}] Area" }, "pad for ${area.key}")
            assertTrue(scene.children.count { it.name.startsWith("[${area.label}] ") } > 1, "objects in ${area.key}")
        }
        val unlabelled = scene.children.map { it.name }.filterNot { it.startsWith("[") || it == "Camera" || it == "Floor" || it == SceneSun.NAME }
        assertEquals(emptyList<String>(), unlabelled)
    }

    /** An 8 m streamed mound in 4 m chunks, one biome, rocks with the engine's grey rock material. */
    @Test
    fun `terrain area has a small streamed terrain with grey rock scatter and a streaming focus ball`() {
        val go = scene.children.single { it.name == FeatureShowcase.TERRAIN }
        val terrain = go.getComponent<TerrainComponent>()!!
        assertEquals(TerrainStreaming.ON, terrain.streaming)
        assertTrue(terrain.collider)
        val rule = terrain.biomes.single().scatter.single { it.id == FeatureShowcase.TERRAIN_ROCK_RULE }
        assertEquals(EngineDefaults.Materials.ROCK, rule.material)
        assertEquals(BiomePresets.ROCK_MODEL, rule.model)

        // Built in one go (not streamed) to check the ground and the scatter headless.
        val copy = FeatureShowcase.terrain().apply { streaming = TerrainStreaming.OFF }
        copy.runtime.ensureBuilt(copy.key(42L), parallel = false)
        assertEquals(4, copy.runtime.chunks.size)
        val field = copy.runtime.heightField!!
        assertTrue(field.heightAt(0f, 0f) > 1f, "mound centre: ${field.heightAt(0f, 0f)}")
        assertTrue(field.heightAt(3.9f, 3.9f) < field.heightAt(0f, 0f), "the mound falls toward its edge")
        assertTrue(copy.runtime.chunks.sumOf { it.scatter.size } > 0, "no rocks")

        val ball = scene.children.single { it.name == FeatureShowcase.TERRAIN_BALL }
        assertNotNull(ball.getComponent<StreamingFocus>(), "the ball streams the physics ring")
        assertNotNull(ball.getComponent<RigidBody3D>())
        val pad = scene.children.single { it.name == "[Terrain] Area" }.getComponent<Transform>()!!.translation
        assertEquals(pad.x, go.getComponent<Transform>()!!.translation.x, 1e-4f)
        assertEquals(pad.z, go.getComponent<Transform>()!!.translation.z, 1e-4f)
    }

    /** A secondary first-person camera on the walking character, not the default camera. */
    @Test
    fun `first person camera follows the animated character and is not the default camera`() {
        val go = scene.children.single { it.name == FeatureShowcase.FIRST_PERSON_CAMERA }
        assertEquals(FeatureShowcase.FIRST_PERSON_TARGET, go.getComponent<FirstPersonCameraComponent>()!!.targetName)
        assertNotNull(scene.children.single { it.name == FeatureShowcase.FIRST_PERSON_TARGET })
        assertEquals(false, go.getComponent<CameraComponent>()!!.isDefault)
        assertEquals(1, withComponent<CameraComponent>().count { it.getComponent<CameraComponent>()!!.isDefault })
    }

    @Test
    fun `scene has camera, sun, physics settings and no sprites`() {
        assertNotNull(SceneSun.of(scene), "a Sun entity")
        assertNotNull(scene.getComponent<EnvironmentComponent>(), "ambient light lives in the environment")
        assertNotNull(scene.getComponent<ScenePhysicsComponent>())
        assertEquals(listOf("Camera", FeatureShowcase.ITEMS_PLAYER_CAMERA, FeatureShowcase.SURFACES_CAMERA, FeatureShowcase.FIRST_PERSON_CAMERA, FeatureShowcase.WALKER_CAMERA), withComponent<CameraComponent>().map { it.name })
        assertTrue(withComponent<SpriteRenderer>().isEmpty())
    }

    @Test
    fun `lights and shadow areas have point and spot lights`() {
        assertTrue(withComponent<PointLightComponent>().any { it.name.startsWith("[Shadows]") })
        assertTrue(withComponent<SpotLightComponent>().any { it.name.startsWith("[Shadows]") })
        assertTrue(withComponent<PointLightComponent>().count { it.name.startsWith("[Lights]") } >= 2)
        val noCaster = all().single { it.name == "[Shadows] NoCaster" }.getComponent<RenderComponent>()!!
        assertEquals(false, noCaster.castShadow)
    }

    @Test
    fun `particles, joints, vehicle and audio demos are present`() {
        assertEquals(4, withComponent<ParticleEmitter>().size)
        assertTrue(withComponent<ParticleEmitter>().any { it.getComponent<ParticleEmitter>()!!.additive })
        val joints = withComponent<JointComponent>().map { it.getComponent<JointComponent>()!!.jointType }.toSet()
        assertEquals(setOf(JointType.HINGE, JointType.CONE_TWIST, JointType.SLIDER), joints)
        val car = withComponent<VehicleComponent>().single()
        assertNotNull(car.getComponent<RigidBody3D>())
        val audio = withComponent<AudioComponent>().single().getComponent<AudioComponent>()!!
        assertEquals(com.pafoid.skate.engine.assets.defaults.EngineDefaults.Sounds.MUSIC, audio.soundFilePath)
    }

    @Test
    fun `physics bodies and the animated character are top-level`() {
        val nested = scene.children.flatMap { it.children }
        assertTrue(nested.none { o -> o.components.any { it is RigidBody3D || it is Animator } })
        val character = scene.children.single { it.name == "[Animation] Character" }
        assertTrue(character.getComponent<Animator>()!!.isPlaying)
        // GPL-37: generated as a path reference; the skeleton is built when the scene opens and loads the model.
        assertEquals(EngineDefaults.Models.JAMES, character.getComponent<RenderComponent>()!!.model!!.path)
        assertNull(character.getComponent<SkeletonComponent>())
    }

    @Test
    fun `animation area has an IkSetup example with chains and targets`() {
        val ik = scene.children.single { it.name == FeatureShowcase.IK_CHARACTER }.getComponent<com.pafoid.skate.engine.ecs.components.IkSetup>()!!
        assertTrue(ik.chains.size >= 2)
        ik.chains.forEach { c -> assertTrue(scene.children.any { it.name == c.target && it.getComponent<com.pafoid.skate.engine.ecs.components.IkTarget>() != null }) }
    }

    @Test
    fun `animation area has a flight of stairs with two foot IK characters on it`() {
        val steps = (1..FeatureShowcase.STAIRS_STEPS).map { i -> scene.children.single { it.name == FeatureShowcase.STAIRS_STEP_PREFIX + i } }
        val tops = steps.map { s -> s.getComponent<Transform>()!!.let { it.translation.y + it.scale.y } }
        tops.forEachIndexed { i, top -> assertEquals((i + 1) * FeatureShowcase.STAIRS_RISER, top, 1e-4f, "step ${i + 1}") }
        assertTrue(steps.all { it.getComponent<RigidBody3D>()?.bodyType == BodyType.Static })

        listOf(FeatureShowcase.STAIRS_STANDING, FeatureShowcase.STAIRS_WALKING).forEach { name ->
            val character = scene.children.single { it.name == name }
            val ik = character.getComponent<com.pafoid.skate.engine.ecs.components.FootIkComponent>()!!
            assertTrue(ik.debugDraw && ik.swingLookahead > 0f && ik.maxHipDrop > 0f, name)
        }
        val standing = scene.children.single { it.name == FeatureShowcase.STAIRS_STANDING }.getComponent<Transform>()!!.translation
        assertEquals(2 * FeatureShowcase.STAIRS_RISER, standing.y, 1e-4f, "stands on the second step, one foot over the first")
    }

    @Test
    fun `the walker vaults the animation area's box, landing beyond it at its run-up speed`() {
        val walker = scene.children.single { it.name == FeatureShowcase.WALKER }
        val traversal = walker.getComponent<com.pafoid.skate.engine.ecs.components.TraversalComponent>()!!
        assertTrue(traversal.vault && traversal.autoVault)
        val boxObject = scene.children.single { it.name == FeatureShowcase.VAULT_BOX }
        assertEquals(BodyType.Static, boxObject.getComponent<RigidBody3D>()?.bodyType)
        val boxTransform = boxObject.getComponent<Transform>()!!
        val start = Vector3f(walker.getComponent<Transform>()!!.translation).also { it.y = 0f }

        // The scene's static boxes (unit colliders scaled by their transforms) on a floor at y = 0.
        val world = com.pafoid.skate.engine.gameplay.traversal.BoxWorld()
        world.box("Floor", Vector3f(start).sub(20f, 1f, 20f), Vector3f(start).add(20f, 0f, 20f))
        scene.children.filter { it.getComponent<RigidBody3D>()?.bodyType == BodyType.Static && it.getComponent<com.pafoid.skate.engine.ecs.components.BoxCollider3D>() != null }
            .forEach { go -> go.getComponent<Transform>()!!.let { world.add(go, it.translation, it.scale) } }

        val step = com.pafoid.skate.engine.gameplay.traversal.TraversalStep(world)
        val body = com.pafoid.skate.engine.gameplay.traversal.SlidingBody(start, Vector3f(0f, 0f, -6f))
        val toward = Vector3f(0f, 0f, -1f)
        var started = false
        var finished = false
        repeat(300) {
            if (finished) return@repeat
            val input = com.pafoid.skate.engine.gameplay.traversal.TraversalInput(toward, body.speed, grounded = !body.kinematic, jumpPressed = false)
            val event = step.update(traversal, body, input, 1f / 60f)
            started = started || event == com.pafoid.skate.engine.gameplay.traversal.TraversalEvent.STARTED
            finished = event == com.pafoid.skate.engine.gameplay.traversal.TraversalEvent.FINISHED
            body.integrate(1f / 60f)
        }
        assertTrue(started && finished, "runs into the box and vaults it (refusal: ${traversal.lastRefusal})")
        val farFace = boxTransform.translation.z - boxTransform.scale.z
        assertTrue(body.position.z < farFace, "lands beyond the box: ${body.position.z} vs far face $farFace")
        assertEquals(6f, body.speed, 1e-3f)
        assertTrue(boxTransform.translation.y + boxTransform.scale.y in 0.5f..1.2f, "waist high: a vault, not a step or a ledge")
    }

    @Test
    fun `the walker grabs the animation area's ledge wall, shimmies to its end, and climbs onto it`() {
        val walker = scene.children.single { it.name == FeatureShowcase.WALKER }
        val traversal = walker.getComponent<com.pafoid.skate.engine.ecs.components.TraversalComponent>()!!
        assertTrue(traversal.ledge)
        val wall = scene.children.single { it.name == FeatureShowcase.LEDGE_WALL }
        assertEquals(BodyType.Static, wall.getComponent<RigidBody3D>()?.bodyType)
        val wallTransform = wall.getComponent<Transform>()!!
        val face = wallTransform.translation.x + wallTransform.scale.x
        val top = wallTransform.translation.y + wallTransform.scale.y
        assertEquals(2f, top, 1e-4f, "a ledge: above the vault band, within reach")
        val start = Vector3f(walker.getComponent<Transform>()!!.translation).also { it.y = 0f }

        val world = com.pafoid.skate.engine.gameplay.traversal.BoxWorld()
        world.box("Floor", Vector3f(start).sub(20f, 1f, 20f), Vector3f(start).add(20f, 0f, 20f))
        scene.children.filter { it.getComponent<RigidBody3D>()?.bodyType == BodyType.Static && it.getComponent<com.pafoid.skate.engine.ecs.components.BoxCollider3D>() != null }
            .forEach { go -> go.getComponent<Transform>()!!.let { world.add(go, it.translation, it.scale) } }

        val step = com.pafoid.skate.engine.gameplay.traversal.TraversalStep(world)
        val dt = 1f / 60f
        // Turned left toward the wall and walked up to it, 0.4 m from its face.
        val body = com.pafoid.skate.engine.gameplay.traversal.SlidingBody(Vector3f(face + 0.4f, 0f, start.z), Vector3f())
        val toward = Vector3f(-1f, 0f, 0f)
        fun frame(jump: Boolean = false, move: Vector3f = Vector3f()) = step.update(
            traversal, body,
            com.pafoid.skate.engine.gameplay.traversal.TraversalInput(toward, body.speed, grounded = !body.kinematic, jumpPressed = jump, move = move), dt,
        )
        assertEquals(com.pafoid.skate.engine.gameplay.traversal.TraversalEvent.STARTED, frame(jump = true), "grabs (refusal: ${traversal.lastLedgeRefusal})")
        repeat(60) { frame() }
        assertEquals(com.pafoid.skate.engine.gameplay.traversal.TraversalState.HANG, traversal.state)

        // Facing -X, the right is -Z: shimmy right to the wall's end.
        repeat(400) { frame(move = Vector3f(0f, 0f, -1f)) }
        val end = wallTransform.translation.z - wallTransform.scale.z
        assertEquals(end + traversal.ledgeTuning.handSpread, body.position.z, 0.06f, "stops at the wall's end")

        frame(jump = true)
        var finished = false
        repeat(120) { if (!finished) finished = frame() == com.pafoid.skate.engine.gameplay.traversal.TraversalEvent.FINISHED }
        assertTrue(finished)
        assertEquals(top, body.position.y, 1e-4f, "stands on the top")
        assertTrue(body.position.x < face, "past the edge")
        assertFalse(body.kinematic)
        traversal.reset()

        // docs/testing/GPL-56.md step 9: the vault box moved onto the top (X 9.9, Y 2.55, the Walker's Z) leaves the
        // edge free to grab but no room to stand: the climb is refused.
        assertEquals(10.8f, face, 1e-4f)
        assertEquals(17f, start.z, 1e-4f)
        val vaultBox = scene.children.single { it.name == FeatureShowcase.VAULT_BOX }
        world.boxes.removeIf { it.go === vaultBox }
        world.add(vaultBox, Vector3f(9.9f, 2.55f, 17f), FeatureShowcase.VAULT_BOX_HALF)
        body.place(Vector3f(face + 0.4f, 0f, start.z), Vector3f())
        assertEquals(com.pafoid.skate.engine.gameplay.traversal.TraversalEvent.STARTED, frame(jump = true), "grabs (refusal: ${traversal.lastLedgeRefusal})")
        repeat(60) { frame() }
        assertEquals(com.pafoid.skate.engine.gameplay.traversal.TraversalEvent.REFUSED, frame(jump = true))
        assertEquals(com.pafoid.skate.engine.gameplay.traversal.LedgeRefusal.NO_ROOM, traversal.lastLedgeRefusal)
        assertEquals(com.pafoid.skate.engine.gameplay.traversal.TraversalState.HANG, traversal.state)
        traversal.reset()
    }

    /**
     * GPL-62 (docs/testing/GPL-62.md): T near the Walker takes control (Local source, its follow camera, the free
     * camera held); T again gives the free camera back. The Surfaces skater takes control with its own camera.
     */
    @Test
    fun `take control of the walker and the surfaces skater, then give the free camera back`() {
        val walker = scene.children.single { it.name == FeatureShowcase.WALKER }
        val skater = scene.findFirstByName(FeatureShowcase.SURFACES_SKATER)!!
        val free = scene.findFirstByName("Camera")!!
        val walkerCamera = scene.findFirstByName(FeatureShowcase.WALKER_CAMERA)!!
        assertEquals(FeatureShowcase.WALKER, walkerCamera.getComponent<com.pafoid.skate.engine.ecs.components.FollowCameraComponent>()!!.targetName)
        // The overview camera looks at the Animation area from in front of the Walker.
        free.getComponent<Transform>()!!.translation.set(walker.getComponent<Transform>()!!.translation).add(0f, 2f, 5f)
        var active = free.getComponent<CameraComponent>()
        var pressed = false
        val reader = io.mockk.mockk<com.pafoid.skate.engine.input.InputReader>()
        io.mockk.every { reader.wasActionPressed(any()) } answers { pressed && firstArg<String>() == com.pafoid.skate.engine.gameplay.camera.TakeControl.ACTION }
        val system = com.pafoid.skate.engine.ecs.systems.TakeControlSystem(reader, { active }) { camera, _ -> active = camera }
        system.init(scene)
        scene.isRunning = true
        fun press() { pressed = true; system.update(1f / 60f); pressed = false }
        fun source(go: GameObject) = go.getComponent<com.pafoid.skate.engine.ecs.components.InputStateComponent>()!!.source
        val fly = free.getComponent<com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent>()!!
        assertEquals(com.pafoid.skate.engine.ecs.components.InputSource.NONE, source(walker))

        press()
        assertEquals(com.pafoid.skate.engine.ecs.components.InputSource.LOCAL, source(walker))
        assertEquals(com.pafoid.skate.engine.ecs.components.InputSource.NONE, source(skater), "the far skater stays")
        assertSame(walkerCamera.getComponent<CameraComponent>(), active)
        assertFalse(fly.enabled)
        press()
        assertEquals(com.pafoid.skate.engine.ecs.components.InputSource.NONE, source(walker))
        assertSame(free.getComponent<CameraComponent>(), active)
        assertTrue(fly.enabled)

        skater.getComponent<com.pafoid.skate.engine.ecs.components.TakeControlComponent>()!!.take()
        system.update(1f / 60f)
        assertEquals(com.pafoid.skate.engine.ecs.components.InputSource.LOCAL, source(skater))
        assertSame(scene.findFirstByName(FeatureShowcase.SURFACES_CAMERA)!!.getComponent<CameraComponent>(), active)
        scene.isRunning = false
        system.update(1f / 60f)
        assertEquals(com.pafoid.skate.engine.ecs.components.InputSource.NONE, source(skater), "Stop gives it back")
    }

    /**
     * GPL-61 (docs/testing/GPL-61.md): behind the Walker, the course's step is stepped up onto, the climbing wall climbed
     * onto its top, the ladder climbed onto its platform; and running at the ledge wall runs up it. Built-in paths (no
     * clips load in this test).
     */
    @Test
    fun `the walker steps up the course's step, climbs its wall and ladder, and runs up the ledge wall`() {
        val walker = scene.children.single { it.name == FeatureShowcase.WALKER }
        val traversal = walker.getComponent<com.pafoid.skate.engine.ecs.components.TraversalComponent>()!!
        val start = Vector3f(walker.getComponent<Transform>()!!.translation).also { it.y = 0f }
        val world = com.pafoid.skate.engine.gameplay.traversal.BoxWorld()
        world.box("Floor", Vector3f(start).sub(20f, 1f, 20f), Vector3f(start).add(20f, 0f, 20f))
        scene.children.filter { it.getComponent<RigidBody3D>()?.bodyType == BodyType.Static && it.getComponent<com.pafoid.skate.engine.ecs.components.BoxCollider3D>() != null }
            .forEach { go -> go.getComponent<Transform>()!!.let { world.add(go, it.translation, it.scale) } }
        val step = com.pafoid.skate.engine.gameplay.traversal.TraversalStep(world)
        val dt = 1f / 60f
        fun box(name: String) = scene.children.single { it.name == name }.getComponent<Transform>()!!
        fun top(name: String) = box(name).let { it.translation.y + it.scale.y }
        fun face(name: String) = box(name).let { it.translation.z - it.scale.z }
        val north = Vector3f(0f, 0f, 1f)

        /** Walks [body] north (or runs at [speed]) with the stick held, jumping on the first frame if [jump], until the move ends. */
        fun run(body: com.pafoid.skate.engine.gameplay.traversal.SlidingBody, jump: Boolean, speed: Float, facing: Vector3f = north): List<com.pafoid.skate.engine.gameplay.traversal.TraversalState> {
            val states = ArrayList<com.pafoid.skate.engine.gameplay.traversal.TraversalState>()
            var first = true
            repeat(1200) {
                if (states.isNotEmpty() && traversal.state == com.pafoid.skate.engine.gameplay.traversal.TraversalState.NONE) return states
                step.update(traversal, body, com.pafoid.skate.engine.gameplay.traversal.TraversalInput(
                    facing, speed, grounded = !body.kinematic, jumpPressed = jump && first, move = facing,
                ), dt)
                first = false
                if (traversal.state != com.pafoid.skate.engine.gameplay.traversal.TraversalState.NONE) states += traversal.state
            }
            return states
        }

        // The step, 0.35 m, straight ahead of the Walker.
        assertEquals(start.x, box(FeatureShowcase.STEP_BOX).translation.x, 1e-4f, "on the Walker's line")
        val walkerBody = com.pafoid.skate.engine.gameplay.traversal.SlidingBody(Vector3f(start.x, 0f, face(FeatureShowcase.STEP_BOX) - 0.4f), Vector3f(0f, 0f, 1.5f))
        assertTrue(com.pafoid.skate.engine.gameplay.traversal.TraversalState.STEP_UP in run(walkerBody, jump = false, speed = 1.5f), "steps up (${traversal.lastReading})")
        assertEquals(top(FeatureShowcase.STEP_BOX), walkerBody.position.y, 1e-4f)
        assertEquals(0.35f, top(FeatureShowcase.STEP_BOX), 1e-4f)

        // The climbing wall: jump at it, climb to the top and onto it.
        val wall = scene.children.single { it.name == FeatureShowcase.CLIMB_WALL }
        assertEquals(com.pafoid.skate.engine.ecs.components.ClimbKind.WALL, wall.getComponent<com.pafoid.skate.engine.ecs.components.ClimbableComponent>()?.kind)
        val climber = com.pafoid.skate.engine.gameplay.traversal.SlidingBody(Vector3f(box(FeatureShowcase.CLIMB_WALL).translation.x, 0f, face(FeatureShowcase.CLIMB_WALL) - 0.5f), Vector3f())
        val climbed = run(climber, jump = true, speed = 0f)
        assertTrue(com.pafoid.skate.engine.gameplay.traversal.TraversalState.WALL_CLIMB in climbed && com.pafoid.skate.engine.gameplay.traversal.TraversalState.CLIMB_UP in climbed, "$climbed")
        assertEquals(top(FeatureShowcase.CLIMB_WALL), climber.position.y, 1e-4f, "on the top")
        assertTrue(top(FeatureShowcase.CLIMB_WALL) > traversal.bands.ledgeMaxHeight, "too high to grab: climbed")

        // The ladder: walk into it, climb onto the platform.
        assertEquals(com.pafoid.skate.engine.ecs.components.ClimbKind.LADDER,
            scene.children.single { it.name == FeatureShowcase.LADDER }.getComponent<com.pafoid.skate.engine.ecs.components.ClimbableComponent>()?.kind)
        val ladderer = com.pafoid.skate.engine.gameplay.traversal.SlidingBody(Vector3f(box(FeatureShowcase.LADDER).translation.x, 0f, face(FeatureShowcase.LADDER) - 0.5f), Vector3f())
        val laddered = run(ladderer, jump = false, speed = 0f)
        assertTrue(com.pafoid.skate.engine.gameplay.traversal.TraversalState.LADDER in laddered && com.pafoid.skate.engine.gameplay.traversal.TraversalState.CLIMB_UP in laddered, "$laddered")
        assertEquals(top(FeatureShowcase.LADDER_PLATFORM), ladderer.position.y, 1e-4f, "on the platform")
        assertTrue(ladderer.position.z > face(FeatureShowcase.LADDER_PLATFORM))

        // The ledge wall (its face toward +X): run at it from 2.5 m and jump.
        val ledge = box(FeatureShowcase.LEDGE_WALL)
        val ledgeFace = ledge.translation.x + ledge.scale.x
        val runner = com.pafoid.skate.engine.gameplay.traversal.SlidingBody(Vector3f(ledgeFace + 2.5f, 0f, start.z), Vector3f(-6f, 0f, 0f))
        val ran = run(runner, jump = true, speed = 6f, facing = Vector3f(-1f, 0f, 0f))
        assertTrue(com.pafoid.skate.engine.gameplay.traversal.TraversalState.WALL_RUN in ran, "runs up (${traversal.lastClimbRefusal})")
        assertEquals(ledge.translation.y + ledge.scale.y, runner.position.y, 1e-4f, "onto the top")
        assertTrue(runner.position.x < ledgeFace)
        traversal.reset()
    }

    @Test
    fun `items area writes the project's hat item for the item inspector, keeping later edits`() {
        val dir = kotlin.io.path.createTempDirectory("gpl36").toFile()
        try {
            FeatureShowcase.writeItems(dir)
            val file = File(dir, FeatureShowcase.ITEMS_HAT_FILE)
            val hat = com.pafoid.skate.engine.gameplay.items.ItemDatabase().load(file.path, file.readText())!!
            assertEquals(com.pafoid.skate.game.items.SkateItems.HAT, hat.id, "it overrides the bundled hat the mannequin wears")
            file.writeText(file.readText().replace("cosmetic", "edited"))
            FeatureShowcase.writeItems(dir)
            assertTrue("edited" in file.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `physics area has a destructible crate for the inspector`() {
        val crate = scene.children.single { it.name == FeatureShowcase.DESTRUCTIBLE }
        val d = crate.getComponent<com.pafoid.skate.engine.ecs.components.DestructibleComponent>()!!
        assertEquals(com.pafoid.skate.engine.ecs.components.DestructionMode.SHATTER, d.mode)
        assertTrue(d.maxRuntimePieces in 4..16 && d.integrity > 0f && !d.broken)
        assertNotNull(crate.getComponent<RigidBody3D>())
    }

    @Test
    fun `prefab library pieces come from the prefab catalog`() {
        val pieces = scene.children.filter {
            it.name.startsWith("[Prefabs] ") && it.name != "[Prefabs] Area" && it.name != FeatureShowcase.PREFAB_INSTANCE
        }
        assertEquals(FeatureShowcase.PREFAB_PIECES.size, pieces.size)
        assertTrue(pieces.all { it.getComponent<RigidBody3D>() != null })
    }

    @Test
    fun `UI overlay has a focus button per area plus overview, a slider and formatted text`() {
        val canvas = withComponent<UICanvasComponent>().single { it.name != FeatureShowcase.MAP_CANVAS }
        val buttons = canvas.getAllChildren().filter { it.getComponent<UIButtonComponent>() != null }.map { it.name }
        val expected = listOf(FeatureShowcase.OVERVIEW) + FeatureShowcase.AREAS.map { it.key }
        assertTrue(buttons.containsAll(expected.map { FeatureShowcase.focusButtonName(it) }), buttons.toString())
        val widgets = canvas.getAllChildren().flatMap { it.components }
        assertTrue(widgets.any { it is UISliderComponent })
        assertTrue(widgets.filterIsInstance<UITextComponent>().any { it.args.isNotEmpty() })
    }

    @Test
    fun `UI overlay is grouped by screen region, with the legend items under the legend panel`() {
        val canvas = withComponent<UICanvasComponent>().single { it.name != FeatureShowcase.MAP_CANVAS }
        assertEquals(
            listOf(FeatureShowcase.HEADER, com.pafoid.skate.game.ui.GameUi.PROMPT_NAME, com.pafoid.skate.game.ui.GameUi.BREATH_LABEL_NAME, com.pafoid.skate.game.ui.GameUi.BREATH_NAME, FeatureShowcase.LEGEND_PANEL, FeatureShowcase.TOOLBAR, FeatureShowcase.WIDGET_PANEL, FeatureShowcase.MAP_CORNER),
            canvas.children.map { it.name },
        )
        fun group(name: String) = canvas.children.single { it.name == name }.children.map { it.name }
        val legendButtons = (listOf(FeatureShowcase.OVERVIEW) + FeatureShowcase.AREAS.map { it.key }).map { FeatureShowcase.focusButtonName(it) }
        assertEquals(listOf("LegendTitle") + legendButtons, group(FeatureShowcase.LEGEND_PANEL))
        assertEquals(listOf("Title", "Hint"), group(FeatureShowcase.HEADER))
        assertEquals(listOf(FeatureShowcase.FOG_TOGGLE_BUTTON, FeatureShowcase.WIND_TOGGLE_BUTTON, FeatureShowcase.SEED_LABEL, FeatureShowcase.INPUT_LABEL, FeatureShowcase.REROLL_BUTTON), group(FeatureShowcase.TOOLBAR))
        assertEquals(listOf("List", "FormattedText", "FontSample", "Button", "Progress", "Slider"), group(FeatureShowcase.WIDGET_PANEL))
        assertEquals(listOf(FeatureShowcase.MINIMAP, FeatureShowcase.MAP_BUTTON), group(FeatureShowcase.MAP_CORNER))
        val map = withComponent<UICanvasComponent>().single { it.name == FeatureShowcase.MAP_CANVAS }
        assertEquals(listOf("Dim", FeatureShowcase.HEADER, "FullMap", FeatureShowcase.MAP_CLOSE), map.children.map { it.name })
    }

    /** Grouping only re-parents the items: on screen they stay where the flat overlay put them (canvas-anchored). */
    @Test
    fun `grouped UI items keep their screen positions`() {
        val canvas = withComponent<UICanvasComponent>().single { it.name != FeatureShowcase.MAP_CANVAS }
        val (w, h) = 1920f to 1080f
        val rects = UiLayout.resolve(UiTree.spec(canvas), w, h)
        fun rect(name: String) = rects.getValue(canvas.getAllChildren().single { it.name == name }.uId)
        // A flat item placed with placed(anchorX, anchorY, x, y, width, height) directly on the canvas.
        fun flat(ax: Float, ay: Float, x: Float, y: Float, rw: Float, rh: Float) = UiRectF(ax * w + x - ax * rw, ay * h + y - ay * rh, rw, rh)
        assertEquals(flat(0f, 0f, 40f, 150f, 520f, 44f), rect("LegendTitle"))
        val keys = listOf(FeatureShowcase.OVERVIEW) + FeatureShowcase.AREAS.map { it.key }
        keys.forEachIndexed { i, key ->
            val row = FeatureShowcase.LEGEND_ROW
            assertEquals(flat(0f, 0f, 30f, 200f + i * row, 540f, row - 6f), rect(FeatureShowcase.focusButtonName(key)), key)
        }
        assertEquals(flat(0.5f, 0f, 0f, 20f, 1000f, 60f), rect("Title"))
        assertEquals(flat(1f, 0f, -20f, 20f, 320f, 64f), rect(FeatureShowcase.FOG_TOGGLE_BUTTON))
        assertEquals(flat(1f, 0f, -20f, 96f, 320f, 64f), rect(FeatureShowcase.WIND_TOGGLE_BUTTON))
        assertEquals(flat(1f, 0f, -20f, 172f, 520f, 36f), rect(FeatureShowcase.SEED_LABEL))
        assertEquals(flat(1f, 0f, -20f, 216f, 520f, 36f), rect(FeatureShowcase.INPUT_LABEL))
        assertEquals(flat(1f, 0f, -20f, 260f, 320f, 64f), rect(FeatureShowcase.REROLL_BUTTON))
        assertEquals(flat(1f, 1f, -40f, -240f, 440f, 44f), rect("FormattedText"))
        assertEquals(flat(1f, 1f, -110f, -144f, 300f, 76f), rect("Button"))
        assertEquals(flat(1f, 1f, -60f, -94f, 400f, 30f), rect("Progress"))
        assertEquals(flat(1f, 1f, -60f, -44f, 400f, 30f), rect("Slider"))
        assertEquals(flat(0f, 1f, 20f, -20f, FeatureShowcase.MINIMAP_SIZE, FeatureShowcase.MINIMAP_SIZE), rect(FeatureShowcase.MINIMAP))
    }

    @Test
    fun `camera starts at the overview and has a focus target bound to every legend button`() {
        val camera = withComponent<CameraComponent>().single { it.getComponent<CameraComponent>()!!.isDefault }
        val focus = camera.getComponent<CameraFocusComponent>()!!
        val transform = camera.getComponent<Transform>()!!
        val overview = FeatureShowcase.overviewTarget()
        assertEquals(overview.position, transform.translation)
        assertEquals(overview.rotation, transform.rotation)
        assertTrue(transform.rotation.x > 0f, "camera must pitch down (+X), was ${transform.rotation}")
        val canvasButtons = withComponent<UIButtonComponent>().map { it.name }.toSet()
        assertEquals(FeatureShowcase.AREAS.size + 1, focus.targets.size)
        focus.targets.forEach { assertTrue(it.buttonName in canvasButtons, "no button ${it.buttonName}") }
    }

    /** Projects [point] with the engine camera at [pose] (16:9, default fov); x and y in -1..1 means on screen. */
    private fun ndc(pose: CameraFocusTarget, point: Vector3f): Vector3f {
        val manager = CameraManager(EventSystem())
        manager.camera = CameraComponent().apply { viewportWidth = 1920; viewportHeight = 1080 }
        manager.transform = Transform(Vector3f(pose.position), rotation = Vector3f(pose.rotation))
            .also { it.worldMatrix.translation(it.translation) }
        manager.update(0f)
        val clip = Vector4f(point, 1f).mul(manager.camera.view).mul(manager.camera.projection)
        assertTrue(clip.w > 0f, "$point is behind the camera")
        return Vector3f(clip.x / clip.w, clip.y / clip.w, clip.z / clip.w)
    }

    private fun corners(area: FeatureShowcase.Area) = listOf(-1f, 1f).flatMap { sx ->
        listOf(-1f, 1f).map { sz -> Vector3f(area.center).add(sx * area.size.x, 0f, sz * area.size.z) }
    }

    @Test
    fun `each focus view frames its whole pad, centred, from above`() {
        FeatureShowcase.AREAS.forEach { area ->
            val pose = FeatureShowcase.focusTarget(area)
            assertTrue(pose.position.y > area.center.y + 2f && pose.position.z > area.center.z, "${area.key} eye ${pose.position}")
            val centre = ndc(pose, Vector3f(area.center).add(0f, 1f, 0f))
            assertEquals(0f, centre.x, 1e-3f, area.key)
            assertEquals(0f, centre.y, 1e-3f, area.key)
            corners(area).forEach { c ->
                val p = ndc(pose, c)
                assertTrue(kotlin.math.abs(p.x) < 1f && kotlin.math.abs(p.y) < 1f, "${area.key} corner $c off screen: $p")
            }
        }
    }

    @Test
    fun `overview shows every pad`() {
        val pose = FeatureShowcase.overviewTarget()
        FeatureShowcase.AREAS.forEach { area ->
            corners(area).forEach { c ->
                val p = ndc(pose, c)
                assertTrue(kotlin.math.abs(p.x) < 1f && kotlin.math.abs(p.y) < 1f, "${area.key} corner $c off screen: $p")
            }
        }
    }

    @Test
    fun `overlay string keys resolve in the bundled game tables, English and French`() {
        // The editor merges the game tables too, so these keys also resolve in the editor viewport.
        val dir = File(Assets.Strings.GAME_STRINGS)
        val english = StringTables.merged(dir)
        val french = StringTables.baseTables(dir).map { StringTables.localized(it, "fr") }.filter { it.exists() }.map(StringTables::read)
        FeatureShowcase.STRING_KEYS.forEach { key ->
            assertTrue(english.containsKey(key), "$key missing from the game tables")
            assertTrue(french.any { it.containsKey(key) }, "$key has no French translation")
        }
    }

    @Test
    fun `shadows area has child models under a mesh-less parent (REN-20)`() {
        val group = scene.children.single { it.name == "[Shadows] Group" }
        assertTrue(group.components.none { it is RenderComponent })
        val child = group.children.single()
        val grandchild = child.children.single()
        assertTrue(listOf(child, grandchild).all { go -> go.components.any { it is RenderComponent && it.castShadow } })
    }

    private fun named(name: String) = scene.children.single { it.name == name }

    @Test
    fun `nature pool sets its own water sounds so they show in the inspector (AUD-15)`() {
        val water = named(FeatureShowcase.POOL).getComponent<WaterComponent>()!!
        assertEquals(WaterAudio.DEFAULT_AMBIENCE, water.ambienceClip)
        assertEquals(WaterAudioConfig().ambienceVolume, water.ambienceVolume)
        assertEquals(WaterAudio.DEFAULT_SPLASHES, water.splashClips)
    }

    @Test
    fun `nature pool is a 10 x 6 x 1,5 m pool of wind-driven pool water inside its walls (TLG-17)`() {
        val pool = named(FeatureShowcase.POOL)
        val water = pool.getComponent<WaterComponent>()!!
        assertEquals(10f, water.sizeX)
        assertEquals(6f, water.sizeZ)
        assertEquals(1.5f, water.depth)
        assertEquals(WaterMaterials.POOL, water.material)
        assertTrue(water.windDrivenWaves)
        val surface = pool.getComponent<Transform>()!!.translation
        assertEquals(water.depth, surface.y, 1e-5f, "the pool floor is the showcase floor (y = 0)")
        val walls = scene.children.filter { it.name.startsWith("[Nature] Wall") }
        assertEquals(4, walls.size)
        walls.forEach { wall ->
            val t = wall.getComponent<Transform>()!!
            assertTrue(t.translation.y + t.scale.y > surface.y, "${wall.name} top is below the water")
            assertEquals(BodyType.Static, wall.getComponent<RigidBody3D>()!!.bodyType)
            // The wall's inner face lines up with the water's edge.
            val inner = listOf(
                kotlin.math.abs(t.translation.x - surface.x) - t.scale.x to water.sizeX / 2f,
                kotlin.math.abs(t.translation.z - surface.z) - t.scale.z to water.sizeZ / 2f,
            )
            assertTrue(inner.any { (face, edge) -> kotlin.math.abs(face - edge) < 1e-4f }, "${wall.name} does not touch the water's edge")
        }
    }

    @Test
    fun `nature grass is a foliage strip on the floor between the pool's front wall and the pad's edge (TLG-48)`() {
        val grass = named(FeatureShowcase.NATURE_GRASS)
        val foliage = grass.getComponent<com.pafoid.skate.engine.ecs.components.FoliageComponent>()!!
        assertEquals(com.pafoid.skate.engine.ecs.components.FoliagePlacement.FLAT, foliage.placement)
        assertEquals(1, foliage.layers.size, "one layer of the built-in grass")
        assertEquals(com.pafoid.skate.engine.render.vegetation.FoliageType.DEFAULT_GRASS_ID, foliage.layers.single().foliageType)
        val p = grass.getComponent<Transform>()!!.translation
        assertEquals(0f, p.y, 1e-4f, "on the floor's top")
        val minX = p.x - foliage.areaSizeX / 2f; val maxX = p.x + foliage.areaSizeX / 2f
        val minZ = p.z - foliage.areaSizeZ / 2f; val maxZ = p.z + foliage.areaSizeZ / 2f
        val pad = FeatureShowcase.AREAS.single { it.key == "nature" }
        assertTrue(minX >= pad.center.x - pad.size.x && maxX <= pad.center.x + pad.size.x &&
            minZ >= pad.center.z - pad.size.z && maxZ <= pad.center.z + pad.size.z, "inside the Nature pad")
        // No plant grows inside a static box (the pool walls and steps) or the water.
        scene.children.filter { it.getComponent<RigidBody3D>()?.bodyType == BodyType.Static && it.name != "Floor" }.forEach { box ->
            val t = box.getComponent<Transform>()!!
            val overlaps = t.translation.x + t.scale.x > minX && t.translation.x - t.scale.x < maxX &&
                t.translation.z + t.scale.z > minZ && t.translation.z - t.scale.z < maxZ
            assertTrue(!overlaps, "the grass overlaps ${box.name}")
        }
        val pool = named(FeatureShowcase.POOL).getComponent<Transform>()!!.translation
        assertTrue(minZ > pool.z + FeatureShowcase.POOL_SIZE_Z / 2f, "in front of the water")
    }

    @Test
    fun `nature pool has steps up its outside wall and down into the water`() {
        val surface = named(FeatureShowcase.POOL).getComponent<Transform>()!!.translation
        val westEdge = surface.x - FeatureShowcase.POOL_SIZE_X / 2f
        fun tops(prefix: String) = scene.children.filter { it.name.startsWith(prefix) }.map {
            val t = it.getComponent<Transform>()!!
            assertEquals(BodyType.Static, it.getComponent<RigidBody3D>()!!.bodyType)
            Triple(t.translation.y + t.scale.y, t.translation.x - t.scale.x, t.translation.x + t.scale.x)
        }.sortedBy { it.first }
        val inside = tops("[Nature] StepIn_")
        val outside = tops("[Nature] StepOut_")
        assertEquals(3, inside.size)
        assertEquals(3, outside.size)
        assertEquals(listOf(0.4f, 0.8f, 1.2f), inside.map { it.first }.map { Math.round(it * 10f) / 10f })
        assertTrue(inside.all { it.first < surface.y && it.second >= westEdge - 1e-4f }, "inner steps must be under water, in the pool")
        assertTrue(outside.all { it.third <= westEdge + 1e-4f }, "outer steps must be outside the pool")
        // Higher steps are shorter, so they climb towards the wall.
        assertTrue(inside.zipWithNext().all { (low, high) -> high.third < low.third })
        assertTrue(outside.zipWithNext().all { (low, high) -> high.second > low.second })
    }

    @Test
    fun `nature floating props get their mass from density and start over the open water`() {
        val pool = named(FeatureShowcase.POOL)
        val water = pool.getComponent<WaterComponent>()!!
        val surface = pool.getComponent<Transform>()!!.translation
        val crates = FeatureShowcase.CRATE_DENSITIES.map { (suffix, density) -> named(FeatureShowcase.crateName(suffix)) to density }
        assertEquals(3, crates.map { it.second }.distinct().size)
        crates.forEach { (crate, density) ->
            val volume = 8f * FeatureShowcase.CRATE_HALF * FeatureShowcase.CRATE_HALF * FeatureShowcase.CRATE_HALF
            assertEquals(density * volume, crate.getComponent<RigidBody3D>()!!.mass, 1e-3f, crate.name)
            assertTrue(density < water.density, "${crate.name} would sink")
        }
        val props = crates.map { it.first } + named(FeatureShowcase.BALL) + named(FeatureShowcase.LOG)
        props.forEach { prop ->
            val body = prop.getComponent<RigidBody3D>()!!
            assertEquals(BodyType.Dynamic, body.bodyType, prop.name)
            assertEquals(BuoyancyMode.AUTO, body.buoyancy, prop.name)
            assertTrue(prop.components.any { it is com.pafoid.skate.engine.ecs.components.Collider3D }, "${prop.name} has no collider")
            val p = prop.getComponent<Transform>()!!.translation
            assertTrue(p.y > surface.y + 0.3f, "${prop.name} starts in the water")
            assertTrue(kotlin.math.abs(p.x - surface.x) < water.sizeX / 2f - 1f && kotlin.math.abs(p.z - surface.z) < water.sizeZ / 2f - 0.5f,
                "${prop.name} is not over the water")
        }
        assertEquals(FeatureShowcase.BALL_DENSITY, named(FeatureShowcase.BALL).getComponent<RigidBody3D>()!!.mass /
            (4f / 3f * kotlin.math.PI.toFloat() * 0.28f * 0.28f * 0.28f), 1f)
        val log = named(FeatureShowcase.LOG)
        assertTrue(log.getComponent<RigidBody3D>()!!.mass / (kotlin.math.PI.toFloat() * 0.22f * 0.22f * 2.85f * 0.7f) in 590f..610f)
    }

    @Test
    fun `wind cycle button is named in the environment and exists in the overlay`() {
        val env = scene.getComponent<EnvironmentComponent>()!!
        assertEquals(FeatureShowcase.WIND_TOGGLE_BUTTON, env.windCycleButton)
        val button = withComponent<UIButtonComponent>().single { it.name == env.windCycleButton }
        assertEquals("showcase.wind_toggle", button.getComponent<UIButtonComponent>()!!.labelKey)
    }

    /** The widget samples (Victor Mono line included) never overlap each other, stay inside their panel, and the panel clears the rest of the overlay. */
    @Test
    fun `widget panel items do not overlap at the reference resolution and others`() {
        val canvasGo = withComponent<UICanvasComponent>().single { it.name != FeatureShowcase.MAP_CANVAS }
        val canvas = canvasGo.getComponent<UICanvasComponent>()!!
        val panelGo = canvasGo.getAllChildren().single { it.name == FeatureShowcase.WIDGET_PANEL }
        val widgets = panelGo.children
        assertEquals(6, widgets.size)
        fun overlaps(a: UiRectF, b: UiRectF) = a.x < b.right && b.x < a.right && a.y < b.bottom && b.y < a.bottom
        val groups = setOf(FeatureShowcase.HEADER, FeatureShowcase.TOOLBAR, FeatureShowcase.MAP_CORNER, FeatureShowcase.WIDGET_PANEL)
        val others = canvasGo.getAllChildren().filter { it.name !in groups && it !in widgets }
        for ((sw, sh) in listOf(1920f to 1080f, 1280f to 720f, 2560f to 1440f, 1280f to 1024f, 1024f to 768f, 3440f to 1440f)) {
            val scale = UiCanvasScaler.scale(canvas.scaleMode, canvas.referenceWidth, canvas.referenceHeight, sw, sh, canvas.match)
            val rects = UiLayout.resolve(UiTree.spec(canvasGo), sw / scale, sh / scale)
            val panel = rects.getValue(panelGo.uId)
            widgets.forEachIndexed { i, a ->
                val ra = rects.getValue(a.uId)
                assertTrue(ra.x >= panel.x && ra.right <= panel.right && ra.y >= panel.y && ra.bottom <= panel.bottom,
                    "${sw}x$sh: ${a.name} $ra leaves the panel $panel")
                widgets.drop(i + 1).forEach { b ->
                    val rb = rects.getValue(b.uId)
                    assertFalse(overlaps(ra, rb), "${sw}x$sh: ${a.name} $ra overlaps ${b.name} $rb")
                }
            }
            others.forEach { o ->
                val ro = rects.getValue(o.uId)
                assertFalse(overlaps(panel, ro), "${sw}x$sh: widget panel $panel overlaps ${o.name} $ro")
            }
        }
    }

    @Test
    fun `floor and map cover every pad, and the legend stays above the minimap at 1080p`() {
        FeatureShowcase.AREAS.forEach { area ->
            corners(area).forEach { c ->
                assertTrue(kotlin.math.abs(c.x - FeatureShowcase.FLOOR_CENTER.x) <= FeatureShowcase.FLOOR_HALF.x &&
                    kotlin.math.abs(c.z - FeatureShowcase.FLOOR_CENTER.z) <= FeatureShowcase.FLOOR_HALF.z, "${area.key} corner $c is off the floor")
                val map = FeatureShowcase.MAP_WORLD
                assertTrue(c.x in map.minX..map.maxX && c.z in map.minZ..map.maxZ, "${area.key} corner $c is off the map")
            }
        }
        val canvas = withComponent<UICanvasComponent>().single { it.name != FeatureShowcase.MAP_CANVAS }
        val rects = UiLayout.resolve(UiTree.spec(canvas), 1920f, 1080f)
        fun rect(name: String) = rects.getValue(canvas.getAllChildren().single { it.name == name }.uId)
        val legend = rect(FeatureShowcase.LEGEND_PANEL)
        val minimap = rect(FeatureShowcase.MINIMAP)
        assertTrue(legend.y + legend.h <= minimap.y, "legend $legend overlaps the minimap $minimap")
    }
}
