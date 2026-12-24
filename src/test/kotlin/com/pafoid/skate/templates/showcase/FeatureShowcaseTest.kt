package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.audio.WaterAudio
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusTarget
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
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
import com.pafoid.skate.engine.ecs.components.StreamingFocus
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.water.BuoyancyMode
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.terrain.BiomePresets
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIMapMarkerComponent
import com.pafoid.skate.engine.ui.UISliderComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiCanvasScaler
import com.pafoid.skate.engine.ui.UiLayout
import com.pafoid.skate.engine.ui.UiRectF
import com.pafoid.skate.engine.ui.UiTree
import com.pafoid.skate.templates.blankAssets
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

private const val MINIMAP_REACH = 15f

class FeatureShowcaseTest {

    private val assetsManager = blankAssets()
    private val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assetsManager }
    private val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" }
    private val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)

    /** The showcase as one flat list, as before SMP-31 grouped it under its areas. */
    private fun demo() = scene.demoObjects()

    private fun staticBoxes() = demo().filter {
        it.getComponent<RigidBody3D>()?.bodyType == BodyType.Static &&
            it.getComponent<com.pafoid.skate.engine.ecs.components.BoxCollider3D>() != null
    }

    private fun all(): List<GameObject> {
        fun walk(go: GameObject): List<GameObject> = listOf(go) + go.children.flatMap { walk(it) }
        return scene.children.flatMap { walk(it) }
    }

    /** The showcase's own overlay canvas: not the map's, not a game screen. */
    private fun overlay() =
        withComponent<UICanvasComponent>().single { it.name == FeatureShowcase.OVERLAY_CANVAS }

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
            val group = scene.children.single { it.name == FeatureShowcase.areaName(area) }
            assertEquals(FeatureShowcase.padName(area), group.children.first().name, "pad for ${area.key}")
            assertTrue(group.children.size > 1, "objects in ${area.key}")
        }
        val roots = setOf("Camera", SceneSun.NAME) +
            FeatureShowcase.ZONE_FLOORS.map { FeatureShowcase.zoneFloorName(it.first) }
        val unlabelled = scene.children.map { it.name }.filterNot { it.startsWith("[") || it in roots }
        assertEquals(emptyList<String>(), unlabelled)
    }

    /** SMP-31: Collapse All folds the hierarchy to one row per area, plus the objects the engine needs at the root. */
    @Test
    fun `demo objects sit under their area group, which keeps their world positions`() {
        FeatureShowcase.AREAS.forEach { area ->
            val group = scene.children.single { it.name == FeatureShowcase.areaName(area) }
            val t = group.getComponent<Transform>()!!
            assertEquals(Vector3f(), t.translation, area.key)
            assertEquals(Vector3f(), t.rotation, area.key)
            assertEquals(Vector3f(1f), t.scale, area.key)
            group.children.forEach {
                assertEquals(area.label, FeatureShowcase.areaLabelOf(it.name), "${it.name} under ${area.key}")
            }
        }
        val groups = FeatureShowcase.AREAS.map(FeatureShowcase::areaName)
        val nested = scene.children.filter { it.name in groups }.flatMap { it.children }
        val rows = scene.children.map { it.name }
        assertTrue(rows.size < 60, "top-level rows: ${rows.size} $rows")
        listOf(
            FeatureShowcase.REVERB_ZONE, FeatureShowcase.POOL, FeatureShowcase.SWIM_WATER,
            FeatureShowcase.SURFACES_BOARD, FeatureShowcase.WALKER, FeatureShowcase.VEHICLE_CAR,
        ).forEach { assertTrue(it in nested.map { go -> go.name }, it) }
        val strays = scene.children.filter { go -> FeatureShowcase.areaLabelOf(go.name) != null && go.name !in groups }
        assertEquals(emptyList<String>(), strays.map { it.name })
    }

    @Test
    fun `areaLabelOf maps a name prefix to its area, aliases included`() {
        assertEquals("Lights", FeatureShowcase.areaLabelOf("[Lights] Sphere"))
        assertEquals("Items", FeatureShowcase.areaLabelOf(FeatureShowcase.COMBAT_TURRET))
        assertEquals("Animation", FeatureShowcase.areaLabelOf(FeatureShowcase.WALKER))
        assertEquals("Animation", FeatureShowcase.areaLabelOf(FeatureShowcase.FIRST_PERSON_CAMERA))
        assertEquals("Audio", FeatureShowcase.areaLabelOf(FeatureShowcase.INPUT_CONTEXT))
        assertEquals("Co-op", FeatureShowcase.areaLabelOf("[Co-op] Cube"))
        assertNull(FeatureShowcase.areaLabelOf("[UI] Canvas"))
        assertNull(FeatureShowcase.areaLabelOf("Camera"))
        assertNull(FeatureShowcase.areaLabelOf("[Lights"))
    }

    @Test
    fun `terrain area has a small streamed terrain with grey rock scatter and a streaming focus ball`() {
        val go = demo().single { it.name == FeatureShowcase.TERRAIN }
        val terrain = go.getComponent<TerrainComponent>()!!
        assertEquals(TerrainStreaming.ON, terrain.streaming)
        assertTrue(terrain.collider)
        val rule = terrain.biomes.single().scatter.single { it.id == FeatureShowcase.TERRAIN_ROCK_RULE }
        assertEquals(EngineDefaults.Materials.ROCK, rule.material)
        assertEquals(BiomePresets.ROCK_MODEL, rule.model)

        // Built in one go, not streamed, to check the ground and the scatter headless.
        val copy = FeatureShowcase.terrain().apply { streaming = TerrainStreaming.OFF }
        copy.runtime.ensureBuilt(copy.key(42L), parallel = false)
        assertEquals(4, copy.runtime.chunks.size)
        val field = copy.runtime.heightField!!
        assertTrue(field.heightAt(0f, 0f) > 1f, "mound centre: ${field.heightAt(0f, 0f)}")
        assertTrue(field.heightAt(3.9f, 3.9f) < field.heightAt(0f, 0f), "the mound falls toward its edge")
        assertTrue(copy.runtime.chunks.sumOf { it.scatter.size } > 0, "no rocks")

        val ball = demo().single { it.name == FeatureShowcase.TERRAIN_BALL }
        assertNotNull(ball.getComponent<StreamingFocus>(), "the ball streams the physics ring")
        assertNotNull(ball.getComponent<RigidBody3D>())
        val pad = all().single { it.name == "[Terrain] Pad" }.getComponent<Transform>()!!.translation
        assertEquals(pad.x, go.getComponent<Transform>()!!.translation.x, 1e-4f)
        assertEquals(pad.z, go.getComponent<Transform>()!!.translation.z, 1e-4f)
    }

    @Test
    fun `first person camera follows the animated character and is not the default camera`() {
        val go = demo().single { it.name == FeatureShowcase.FIRST_PERSON_CAMERA }
        assertEquals(FeatureShowcase.FIRST_PERSON_TARGET, go.getComponent<FirstPersonCameraComponent>()!!.targetName)
        assertNotNull(demo().single { it.name == FeatureShowcase.FIRST_PERSON_TARGET })
        assertEquals(false, go.getComponent<CameraComponent>()!!.isDefault)
        assertEquals(1, withComponent<CameraComponent>().count { it.getComponent<CameraComponent>()!!.isDefault })
    }

    @Test
    fun `scene has camera, sun, physics settings and no sprites`() {
        assertNotNull(SceneSun.of(scene), "a Sun entity")
        assertNotNull(scene.getComponent<EnvironmentComponent>(), "ambient light lives in the environment")
        assertNotNull(scene.getComponent<ScenePhysicsComponent>())
        val cameras = listOf(
            "Camera", FeatureShowcase.ITEMS_PLAYER_CAMERA, FeatureShowcase.SURFACES_CAMERA,
            FeatureShowcase.RATIOS_CAMERA, FeatureShowcase.FIRST_PERSON_CAMERA, FeatureShowcase.WALKER_CAMERA,
            FeatureShowcase.CUTSCENE_CAMERA, FeatureShowcase.WEAPONS_CAMERA, FeatureShowcase.AUDIO_WALKER_CAMERA,
        )
        // The area groups (SMP-31) set the hierarchy order, not the generation order.
        assertEquals(cameras.sorted(), withComponent<CameraComponent>().map { it.name }.sorted())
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
    fun `physics bodies are no demo object's child and the animated character stays at the root`() {
        val nested = demo().flatMap { it.children }
        assertTrue(nested.none { o -> o.components.any { it is RigidBody3D || it is Animator } })
        val character = demo().single { it.name == "[Animation] Character" }
        assertTrue(character.getComponent<Animator>()!!.isPlaying)
        // Generated as a path reference; the skeleton is built when the scene opens and loads the model.
        assertEquals(EngineDefaults.Models.JAMES, character.getComponent<RenderComponent>()!!.model!!.path)
        assertNull(character.getComponent<SkeletonComponent>())
    }

    @Test
    fun `animation area has an IkSetup example with chains and targets`() {
        val ik = demo().single { it.name == FeatureShowcase.IK_CHARACTER }
            .getComponent<com.pafoid.skate.engine.ecs.components.IkSetup>()!!
        assertTrue(ik.chains.size >= 2)
        ik.chains.forEach { c ->
            val target = demo().firstOrNull { it.name == c.target }
            assertTrue(target?.getComponent<com.pafoid.skate.engine.ecs.components.IkTarget>() != null, c.target)
        }
    }

    @Test
    fun `animation area has a flight of stairs with two foot IK characters on it`() {
        val steps = (1..FeatureShowcase.STAIRS_STEPS).map { i ->
            demo().single { it.name == FeatureShowcase.STAIRS_STEP_PREFIX + i }
        }
        val tops = steps.map { s -> s.getComponent<Transform>()!!.let { it.translation.y + it.scale.y } }
        tops.forEachIndexed { i, top -> assertEquals((i + 1) * FeatureShowcase.STAIRS_RISER, top, 1e-4f, "step ${i + 1}") }
        assertTrue(steps.all { it.getComponent<RigidBody3D>()?.bodyType == BodyType.Static })

        listOf(FeatureShowcase.STAIRS_STANDING, FeatureShowcase.STAIRS_WALKING).forEach { name ->
            val character = demo().single { it.name == name }
            val ik = character.getComponent<com.pafoid.skate.engine.ecs.components.FootIkComponent>()!!
            assertTrue(ik.debugDraw && ik.swingLookahead > 0f && ik.maxHipDrop > 0f, name)
        }
        val standing = demo().single { it.name == FeatureShowcase.STAIRS_STANDING }
            .getComponent<Transform>()!!.translation
        assertEquals(2 * FeatureShowcase.STAIRS_RISER, standing.y, 1e-4f, "stands on the second step, one foot over the first")
    }

    @Test
    fun `the walker vaults the animation area's box, landing beyond it at its run-up speed`() {
        val walker = demo().single { it.name == FeatureShowcase.WALKER }
        val traversal = walker.getComponent<com.pafoid.skate.engine.ecs.components.TraversalComponent>()!!
        assertTrue(traversal.vault && traversal.autoVault)
        val boxObject = demo().single { it.name == FeatureShowcase.VAULT_BOX }
        assertEquals(BodyType.Static, boxObject.getComponent<RigidBody3D>()?.bodyType)
        val boxTransform = boxObject.getComponent<Transform>()!!
        val start = Vector3f(walker.getComponent<Transform>()!!.translation).also { it.y = 0f }

        // Unit colliders scaled by their transforms, on a floor at y = 0.
        val world = com.pafoid.skate.engine.gameplay.traversal.BoxWorld()
        world.box("Floor", Vector3f(start).sub(20f, 1f, 20f), Vector3f(start).add(20f, 0f, 20f))
        staticBoxes()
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
        val walker = demo().single { it.name == FeatureShowcase.WALKER }
        val traversal = walker.getComponent<com.pafoid.skate.engine.ecs.components.TraversalComponent>()!!
        assertTrue(traversal.ledge)
        val wall = demo().single { it.name == FeatureShowcase.LEDGE_WALL }
        assertEquals(BodyType.Static, wall.getComponent<RigidBody3D>()?.bodyType)
        val wallTransform = wall.getComponent<Transform>()!!
        val face = wallTransform.translation.x + wallTransform.scale.x
        val top = wallTransform.translation.y + wallTransform.scale.y
        assertEquals(2f, top, 1e-4f, "a ledge: above the vault band, within reach")
        val start = Vector3f(walker.getComponent<Transform>()!!.translation).also { it.y = 0f }

        val world = com.pafoid.skate.engine.gameplay.traversal.BoxWorld()
        world.box("Floor", Vector3f(start).sub(20f, 1f, 20f), Vector3f(start).add(20f, 0f, 20f))
        staticBoxes()
            .forEach { go -> go.getComponent<Transform>()!!.let { world.add(go, it.translation, it.scale) } }

        val step = com.pafoid.skate.engine.gameplay.traversal.TraversalStep(world)
        val dt = 1f / 60f
        val body = com.pafoid.skate.engine.gameplay.traversal.SlidingBody(Vector3f(face + 0.4f, 0f, start.z), Vector3f())
        val toward = Vector3f(-1f, 0f, 0f)
        fun frame(jump: Boolean = false, move: Vector3f = Vector3f()) = step.update(
            traversal, body,
            com.pafoid.skate.engine.gameplay.traversal.TraversalInput(toward, body.speed, grounded = !body.kinematic, jumpPressed = jump, move = move), dt,
        )
        assertEquals(com.pafoid.skate.engine.gameplay.traversal.TraversalEvent.STARTED, frame(jump = true), "grabs (refusal: ${traversal.lastLedgeRefusal})")
        repeat(60) { frame() }
        assertEquals(com.pafoid.skate.engine.gameplay.traversal.TraversalState.HANG, traversal.state)

        // Facing -X, the right is -Z.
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

        // The vault box moved onto the top leaves the edge free to grab but no room to stand: the climb is refused.
        val animation = ShowcaseLayout.center("animation")
        assertEquals(animation.x - 2.7f, face, 1e-4f)
        assertEquals(animation.z + 2.5f, start.z, 1e-4f)
        val vaultBox = demo().single { it.name == FeatureShowcase.VAULT_BOX }
        world.boxes.removeIf { it.go === vaultBox }
        world.add(vaultBox, Vector3f(animation).add(-3.6f, 2.55f, 2.5f), FeatureShowcase.VAULT_BOX_HALF)
        body.place(Vector3f(face + 0.4f, 0f, start.z), Vector3f())
        assertEquals(com.pafoid.skate.engine.gameplay.traversal.TraversalEvent.STARTED, frame(jump = true), "grabs (refusal: ${traversal.lastLedgeRefusal})")
        repeat(60) { frame() }
        assertEquals(com.pafoid.skate.engine.gameplay.traversal.TraversalEvent.REFUSED, frame(jump = true))
        assertEquals(com.pafoid.skate.engine.gameplay.traversal.LedgeRefusal.NO_ROOM, traversal.lastLedgeRefusal)
        assertEquals(com.pafoid.skate.engine.gameplay.traversal.TraversalState.HANG, traversal.state)
        traversal.reset()
    }

    @Test
    fun `take control of the walker and the surfaces skater, then give the free camera back`() {
        val walker = demo().single { it.name == FeatureShowcase.WALKER }
        val skater = scene.findFirstByName(FeatureShowcase.SURFACES_SKATER)!!
        val free = scene.findFirstByName("Camera")!!
        val walkerCamera = scene.findFirstByName(FeatureShowcase.WALKER_CAMERA)!!
        assertEquals(FeatureShowcase.WALKER, walkerCamera.getComponent<com.pafoid.skate.engine.ecs.components.FollowCameraComponent>()!!.targetName)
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

    /** Built-in paths: no clips load in this test. */
    @Test
    fun `the walker steps up the course's step, climbs its wall and ladder, and runs up the ledge wall`() {
        val walker = demo().single { it.name == FeatureShowcase.WALKER }
        val traversal = walker.getComponent<com.pafoid.skate.engine.ecs.components.TraversalComponent>()!!
        val start = Vector3f(walker.getComponent<Transform>()!!.translation).also { it.y = 0f }
        val world = com.pafoid.skate.engine.gameplay.traversal.BoxWorld()
        world.box("Floor", Vector3f(start).sub(20f, 1f, 20f), Vector3f(start).add(20f, 0f, 20f))
        staticBoxes()
            .forEach { go -> go.getComponent<Transform>()!!.let { world.add(go, it.translation, it.scale) } }
        val step = com.pafoid.skate.engine.gameplay.traversal.TraversalStep(world)
        val dt = 1f / 60f
        fun box(name: String) = demo().single { it.name == name }.getComponent<Transform>()!!
        fun top(name: String) = box(name).let { it.translation.y + it.scale.y }
        fun face(name: String) = box(name).let { it.translation.z - it.scale.z }
        val north = Vector3f(0f, 0f, 1f)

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

        assertEquals(start.x, box(FeatureShowcase.STEP_BOX).translation.x, 1e-4f, "on the Walker's line")
        val walkerBody = com.pafoid.skate.engine.gameplay.traversal.SlidingBody(Vector3f(start.x, 0f, face(FeatureShowcase.STEP_BOX) - 0.4f), Vector3f(0f, 0f, 1.5f))
        assertTrue(com.pafoid.skate.engine.gameplay.traversal.TraversalState.STEP_UP in run(walkerBody, jump = false, speed = 1.5f), "steps up (${traversal.lastReading})")
        assertEquals(top(FeatureShowcase.STEP_BOX), walkerBody.position.y, 1e-4f)
        assertEquals(0.35f, top(FeatureShowcase.STEP_BOX), 1e-4f)

        val wall = demo().single { it.name == FeatureShowcase.CLIMB_WALL }
        assertEquals(com.pafoid.skate.engine.ecs.components.ClimbKind.WALL, wall.getComponent<com.pafoid.skate.engine.ecs.components.ClimbableComponent>()?.kind)
        val climber = com.pafoid.skate.engine.gameplay.traversal.SlidingBody(Vector3f(box(FeatureShowcase.CLIMB_WALL).translation.x, 0f, face(FeatureShowcase.CLIMB_WALL) - 0.5f), Vector3f())
        val climbed = run(climber, jump = true, speed = 0f)
        assertTrue(com.pafoid.skate.engine.gameplay.traversal.TraversalState.WALL_CLIMB in climbed && com.pafoid.skate.engine.gameplay.traversal.TraversalState.CLIMB_UP in climbed, "$climbed")
        assertEquals(top(FeatureShowcase.CLIMB_WALL), climber.position.y, 1e-4f, "on the top")
        assertTrue(top(FeatureShowcase.CLIMB_WALL) > traversal.bands.ledgeMaxHeight, "too high to grab: climbed")

        assertEquals(com.pafoid.skate.engine.ecs.components.ClimbKind.LADDER,
            demo().single { it.name == FeatureShowcase.LADDER }
                .getComponent<com.pafoid.skate.engine.ecs.components.ClimbableComponent>()?.kind)
        val ladderer = com.pafoid.skate.engine.gameplay.traversal.SlidingBody(Vector3f(box(FeatureShowcase.LADDER).translation.x, 0f, face(FeatureShowcase.LADDER) - 0.5f), Vector3f())
        val laddered = run(ladderer, jump = false, speed = 0f)
        assertTrue(com.pafoid.skate.engine.gameplay.traversal.TraversalState.LADDER in laddered && com.pafoid.skate.engine.gameplay.traversal.TraversalState.CLIMB_UP in laddered, "$laddered")
        assertEquals(top(FeatureShowcase.LADDER_PLATFORM), ladderer.position.y, 1e-4f, "on the platform")
        assertTrue(ladderer.position.z > face(FeatureShowcase.LADDER_PLATFORM))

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
            assertEquals(com.pafoid.skate.engine.gameplay.skate.items.SkateItems.HAT, hat.id, "it overrides the bundled hat the mannequin wears")
            file.writeText(file.readText().replace("cosmetic", "edited"))
            FeatureShowcase.writeItems(dir)
            assertTrue("edited" in file.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `physics area has a destructible crate for the inspector`() {
        val crate = demo().single { it.name == FeatureShowcase.DESTRUCTIBLE }
        val d = crate.getComponent<com.pafoid.skate.engine.ecs.components.DestructibleComponent>()!!
        assertEquals(com.pafoid.skate.engine.ecs.components.DestructionMode.SHATTER, d.mode)
        assertTrue(d.maxRuntimePieces in 4..16 && d.integrity > 0f && !d.broken)
        assertNotNull(crate.getComponent<RigidBody3D>())
    }

    @Test
    fun `prefab library pieces come from the prefab catalog`() {
        val pieces = all().filter {
            it.parent?.name == "[Prefabs] Area" && it.name != "[Prefabs] Pad" &&
                it.name != FeatureShowcase.PREFAB_INSTANCE && it.getComponent<WorldTextComponent>() == null
        }
        assertEquals(FeatureShowcase.PREFAB_PIECES.size, pieces.size)
        assertTrue(pieces.all { it.getComponent<RigidBody3D>() != null })
    }

    @Test
    fun `UI overlay has a focus button per area plus overview, a slider and formatted text`() {
        val canvas = overlay()
        val buttons = canvas.getAllChildren().filter { it.getComponent<UIButtonComponent>() != null }.map { it.name }
        val expected = listOf(FeatureShowcase.OVERVIEW) + FeatureShowcase.AREAS.map { it.key }
        assertTrue(buttons.containsAll(expected.map { FeatureShowcase.focusButtonName(it) }), buttons.toString())
        val widgets = canvas.getAllChildren().flatMap { it.components }
        assertTrue(widgets.any { it is UISliderComponent })
        assertTrue(widgets.filterIsInstance<UITextComponent>().any { it.args.isNotEmpty() })
    }

    @Test
    fun `UI overlay is grouped by screen region, with the legend items under the legend panel`() {
        val canvas = overlay()
        assertEquals(
            listOf(FeatureShowcase.HEADER, FeatureShowcase.LEGEND_PANEL, FeatureShowcase.TOOLBAR, FeatureShowcase.WIDGET_PANEL, FeatureShowcase.MAP_CORNER, FeatureShowcase.HUD_GROUP),
            canvas.children.map { it.name },
        )
        fun group(name: String) = canvas.children.single { it.name == name }.children.map { it.name }
        val sections = ShowcaseLayout.ZONES.map(ShowcaseLegend::sectionName)
        val legend = listOf(ShowcaseLegend.TITLE, FeatureShowcase.focusButtonName(FeatureShowcase.OVERVIEW)) + sections
        assertEquals(legend, group(FeatureShowcase.LEGEND_PANEL))
        assertEquals(listOf("Title", "Hint"), group(FeatureShowcase.HEADER))
        val toolbar = listOf(
            FeatureShowcase.FOG_TOGGLE_BUTTON, FeatureShowcase.WIND_TOGGLE_BUTTON, FeatureShowcase.SEED_LABEL,
            FeatureShowcase.INPUT_LABEL, FeatureShowcase.REROLL_BUTTON, FeatureShowcase.COOP_LABEL,
            FeatureShowcase.RATIOS_BUTTON,
        )
        assertEquals(toolbar, group(FeatureShowcase.TOOLBAR))
        assertEquals(
            listOf("TextInput", "List", "FormattedText", "FontSample", "Button", "Progress", "Slider"),
            group(FeatureShowcase.WIDGET_PANEL),
        )
        assertEquals(listOf(FeatureShowcase.MINIMAP, FeatureShowcase.MAP_BUTTON), group(FeatureShowcase.MAP_CORNER))
        val labels = listOf(
            FeatureShowcase.PROMPT_LABEL, FeatureShowcase.BREATH_LABEL,
            FeatureShowcase.TRICK_LABEL, FeatureShowcase.COIN_LABEL,
        )
        assertEquals(labels, group(FeatureShowcase.HUD_GROUP))
        val map = withComponent<UICanvasComponent>().single { it.name == FeatureShowcase.MAP_CANVAS }
        assertEquals(listOf("Dim", FeatureShowcase.HEADER, "FullMap", FeatureShowcase.MAP_CLOSE), map.children.map { it.name })
    }

    /** Grouping only re-parents the items: on screen they stay where the flat overlay put them. */
    @Test
    fun `grouped UI items keep their screen positions`() {
        val canvas = overlay()
        val (w, h) = 1920f to 1080f
        val rects = UiLayout.resolve(UiTree.spec(canvas), w, h)
        fun rect(name: String) = rects.getValue(canvas.getAllChildren().single { it.name == name }.uId)
        fun flat(ax: Float, ay: Float, x: Float, y: Float, rw: Float, rh: Float) = UiRectF(ax * w + x - ax * rw, ay * h + y - ay * rh, rw, rh)
        assertEquals(flat(0.5f, 0f, 0f, 20f, 1000f, 60f), rect("Title"))
        assertEquals(flat(1f, 0f, -20f, 20f, 320f, 64f), rect(FeatureShowcase.FOG_TOGGLE_BUTTON))
        assertEquals(flat(1f, 0f, -20f, 96f, 320f, 64f), rect(FeatureShowcase.WIND_TOGGLE_BUTTON))
        assertEquals(flat(1f, 0f, -20f, 172f, 520f, 36f), rect(FeatureShowcase.SEED_LABEL))
        assertEquals(flat(1f, 0f, -20f, 216f, 520f, 36f), rect(FeatureShowcase.INPUT_LABEL))
        assertEquals(flat(1f, 0f, -20f, 260f, 320f, 64f), rect(FeatureShowcase.REROLL_BUTTON))
        assertEquals(flat(1f, 0f, -20f, 336f, 520f, 36f), rect(FeatureShowcase.COOP_LABEL))
        assertEquals(flat(1f, 0f, -350f, 260f, 200f, 64f), rect(FeatureShowcase.RATIOS_BUTTON))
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
        assertEquals(FeatureShowcase.AREAS.size + ShowcaseLayout.ZONES.size + 1, focus.targets.size)
        focus.targets.forEach { assertTrue(it.buttonName in canvasButtons, "no button ${it.buttonName}") }
    }

    /** 16:9, default fov; x and y in -1..1 means on screen. */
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
    fun `each focus view frames its whole footprint, centred, from above`() {
        FeatureShowcase.AREAS.filter { it.key != "city" }.forEach { area ->
            val pose = FeatureShowcase.focusTarget(area)
            val footprint = ShowcaseLayout.footprint(area.key)
            val above = pose.position.y > area.center.y + 2f && pose.position.z > footprint.maxZ
            assertTrue(above, "${area.key} ${pose.position}")
            val centre = ndc(pose, Vector3f(footprint.centerX, 1f, footprint.centerZ))
            assertEquals(0f, centre.x, 1e-3f, area.key)
            assertEquals(0f, centre.y, 1e-3f, area.key)
            (ShowcaseFraming.corners(footprint) + corners(area)).forEach { c ->
                val p = ndc(pose, c)
                assertTrue(kotlin.math.abs(p.x) < 1f && kotlin.math.abs(p.y) < 1f, "${area.key} corner $c off screen: $p")
            }
        }
    }

    @Test
    fun `each zone view frames the whole zone`() {
        ShowcaseLayout.ZONES.forEach { zone ->
            val pose = FeatureShowcase.zoneTarget(zone)
            ShowcaseFraming.corners(ShowcaseLayout.extent(zone)).forEach { c ->
                val p = ndc(pose, c)
                val onScreen = maxOf(kotlin.math.abs(p.x), kotlin.math.abs(p.y)) < 1f
                assertTrue(onScreen, "${zone.key} corner $c off screen: $p")
            }
        }
    }

    @Test
    fun `the minimap reaches a zone floor from the overview and from every zone view`() {
        val views = listOf(FeatureShowcase.overviewTarget()) + ShowcaseLayout.ZONES.map(FeatureShowcase::zoneTarget)
        views.forEach { view ->
            val half = FeatureShowcase.MINIMAP_VIEW / 2f
            val at = view.position
            val shown = ShowcaseLayout.Footprint(at.x - half, at.x + half, at.z - half, at.z + half)
            val reach = FeatureShowcase.ZONE_FLOORS.minOf { it.second.gapTo(shown) }
            assertTrue(reach <= -MINIMAP_REACH, "${view.name}: the nearest floor is $reach m into the minimap")
        }
    }

    @Test
    fun `city focus view frames the generated city, not the empty city pad`() {
        val city = FeatureShowcase.AREAS.first { it.key == "city" }
        val pose = FeatureShowcase.focusTarget(city)
        val half = 142f
        val centre = FeatureShowcase.CITY_CENTER
        val ground = listOf(-1f, 1f).flatMap { sx ->
            listOf(-1f, 1f).map { sz -> Vector3f(centre).add(sx * half, 0f, sz * FeatureShowcase.CITY_HALF_DEPTH) }
        }
        ground.forEach { c ->
            val p = ndc(pose, c)
            assertTrue(kotlin.math.abs(p.x) < 1f && kotlin.math.abs(p.y) < 1f, "city corner $c off screen: $p")
        }
        assertTrue(Vector3f(pose.position).distance(centre) < 500f)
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
        val group = demo().single { it.name == "[Shadows] Group" }
        assertTrue(group.components.none { it is RenderComponent })
        val child = group.children.single()
        val grandchild = child.children.single()
        assertTrue(listOf(child, grandchild).all { go -> go.components.any { it is RenderComponent && it.castShadow } })
    }

    private fun named(name: String) = demo().single { it.name == name }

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
        val walls = demo().filter { it.name.startsWith("[Nature] Wall") }
        assertEquals(4, walls.size)
        walls.forEach { wall ->
            val t = wall.getComponent<Transform>()!!
            assertTrue(t.translation.y + t.scale.y > surface.y, "${wall.name} top is below the water")
            assertEquals(BodyType.Static, wall.getComponent<RigidBody3D>()!!.bodyType)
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
        val statics = demo().filter {
            !it.name.startsWith("Floor ") && it.getComponent<RigidBody3D>()?.bodyType == BodyType.Static
        }
        statics.forEach { box ->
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
        fun tops(prefix: String) = demo().filter { it.name.startsWith(prefix) }.map {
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

    @Test
    fun `widget panel items do not overlap at the reference resolution and others`() {
        val canvasGo = overlay()
        val canvas = canvasGo.getComponent<UICanvasComponent>()!!
        val panelGo = canvasGo.getAllChildren().single { it.name == FeatureShowcase.WIDGET_PANEL }
        val widgets = panelGo.children
        assertEquals(7, widgets.size)
        fun overlaps(a: UiRectF, b: UiRectF) = a.x < b.right && b.x < a.right && a.y < b.bottom && b.y < a.bottom
        val groups = setOf(FeatureShowcase.HEADER, FeatureShowcase.TOOLBAR, FeatureShowcase.MAP_CORNER, FeatureShowcase.WIDGET_PANEL, FeatureShowcase.HUD_GROUP)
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
    fun `floor and map cover every pad`() {
        FeatureShowcase.AREAS.forEach { area ->
            corners(area).forEach { c ->
                assertTrue(FeatureShowcase.isOnFloor(c.x, c.z), "${area.key} corner $c is off the floor")
                val map = FeatureShowcase.MAP_WORLD
                assertTrue(c.x in map.minX..map.maxX && c.z in map.minZ..map.maxZ, "${area.key} corner $c is off the map")
            }
        }
    }

    @Test
    fun `both maps follow the AI characters`() {
        listOf(FeatureShowcase.MINIMAP, "FullMap").forEach { name ->
            val map = all().single { it.name == name }
            FeatureShowcase.MAP_CHARACTERS.forEach { (character, _) ->
                val marker = map.children.single { it.name == FeatureShowcase.mapMarkerName(character) }
                assertEquals(character, marker.getComponent<UIMapMarkerComponent>()?.follows)
                assertEquals(1, all().count { it.name == character }, "$character: a marker finds its object by name")
            }
        }
    }

    @Test
    fun `both maps outline each zone inside its floor, over the floors and under the pads`() {
        listOf(FeatureShowcase.MINIMAP, "FullMap").forEach { name ->
            val map = all().single { it.name == name }
            val order = map.children.map { it.name }
            val pads = FeatureShowcase.AREAS.minOf { order.indexOf("Area_${it.key}") }
            FeatureShowcase.ZONE_FLOORS.forEach { (zone, floor) ->
                val lines = FeatureShowcase.ZONE_OUTLINE_SIDES.map { side ->
                    map.children.single { it.name == FeatureShowcase.zoneOutlineName(zone, side) }
                }
                val ground = order.indexOf(FeatureShowcase.zoneFloorName(zone))
                val boxes = lines.map { line ->
                    assertTrue(order.indexOf(line.name) in ground + 1 until pads, line.name)
                    val m = requireNotNull(line.getComponent<UIMapMarkerComponent>()) { "${line.name} is no marker" }
                    ShowcaseLayout.Footprint(
                        m.worldX - m.worldWidth / 2f, m.worldX + m.worldWidth / 2f,
                        m.worldZ - m.worldDepth / 2f, m.worldZ + m.worldDepth / 2f,
                    )
                }
                val outer = boxes.reduce(ShowcaseLayout.Footprint::union)
                assertEquals(floor.minX, outer.minX, 1e-3f, zone.key)
                assertEquals(floor.maxX, outer.maxX, 1e-3f, zone.key)
                assertEquals(floor.minZ, outer.minZ, 1e-3f, zone.key)
                assertEquals(floor.maxZ, outer.maxZ, 1e-3f, zone.key)
            }
        }
    }
}
