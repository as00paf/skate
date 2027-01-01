package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ActionValue
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterSystemsChain
import com.pafoid.skate.engine.ecs.systems.FootIkSystem
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.MountFollowSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.gameplay.skate.player.SkateCharacter
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skateboard
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.abs

class MainSceneSkatePushAndTrickTest {

    private val dir: File = kotlin.io.path.createTempDirectory("gpl106").toFile()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }
    private val dt = 1f / 60f

    @AfterEach
    fun cleanup() {
        world.destroy()
        runCatching { dir.deleteRecursively() }
    }

    private class Seen {
        var reachOnDeck = 0f
        var plantedFrames = 0
        var backBelowFront = Float.MAX_VALUE
        var flipFrames = 0
        var flipClearance = Float.MAX_VALUE
        var landedFrames = 0
        var landedOffSpots = 0f
    }

    private class Rig(val scene: Scene, val skater: GameObject, val systems: List<(Float) -> Unit>) {
        val character = need(SkateCharacter.of(skater), "skate character")
        val rider = need(skater.getComponent<MountRiderComponent>(), "MountRiderComponent")
        val skate = need(skater.getComponent<SkateStateComponent>(), "SkateStateComponent")
        val input = need(skater.getComponent<InputStateComponent>(), "InputStateComponent")
        val ik = need(skater.getComponent<FootIkComponent>(), "FootIkComponent")
        val skeleton = need(skater.getComponent<SkeletonComponent>(), "SkeletonComponent").pose.skeleton
        val parents = IkPass.parentsOf(skeleton)
        val locals get() = need(skater.getComponent<SkeletonComponent>(), "SkeletonComponent").pose.localTransforms

        fun model(locals: Array<Matrix4f>, name: String): Vector3f =
            IkSolvers.globalOf(parents, locals, need(skeleton.getBoneByName(name), name).index)
                .getTranslation(Vector3f())

        fun board(): Matrix4f? = scene.findByName(rider.mountTargetName, skater)?.getComponent<Transform>()?.worldMatrix
    }

    private fun rig(): Rig {
        val physics = PhysicsSystem(debug, physics3d = world)
        val running = listOf(GameObjectManager(), TransformSystem(), physics)
        val scene = DiskSceneRig(dir, RepoSkaterAssets().manager()).load(running = running)
        val skater = scene.children.single { it.name == "Skater" }
        val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val chain = CharacterSystemsChain(cameras).init(scene)
        val follow = MountFollowSystem().also { it.init(scene) }
        val transforms = TransformSystem().also { it.init(scene) }
        val animation = AnimationSystem().also { it.init(scene) }
        val footIk = FootIkSystem(physics.groundQueries).also { it.init(scene) }
        scene.start()
        scene.isRunning = true
        val systems = listOf(
            physics::fixedUpdate, probe::fixedUpdate, chain::update, follow::update, transforms::update,
            animation::update, footIk::update,
        )
        return Rig(scene, skater, systems)
    }

    private fun press(input: InputStateComponent, id: String, down: Boolean, edge: String? = null) {
        @Suppress("UNCHECKED_CAST")
        val sampled = InputStateComponent::class.java.getDeclaredField("sampled").apply { isAccessible = true }
            .get(input) as HashMap<String, ActionValue>
        val action = sampled.getOrPut(id) { ActionValue() }
        for (field in listOf("down", "pressed", "released")) {
            ActionValue::class.java.getDeclaredField(field).apply { isAccessible = true }
                .setBoolean(action, if (field == "down") down else field == edge)
        }
    }

    private fun frames(r: Rig, seen: Seen, legLength: Map<String, Float>, n: Int, before: () -> Unit = {}) = repeat(n) {
        before()
        r.systems.forEach { it(dt) }
        r.board()?.takeIf { r.rider.mounted }?.let { look(r, seen, legLength, it) }
    }

    private fun look(r: Rig, seen: Seen, legLength: Map<String, Float>, board: Matrix4f) {
        val locals = r.locals
        val toBoard = Matrix4f(board).invert().mul(need(r.skater.getComponent<Transform>(), "Transform").worldMatrix)
        val feet = SIDES.associateWith { toBoard.transformPosition(r.model(locals, "${it}Foot")) }
        val machine = need(need(r.skater.getComponent<Animator>(), "Animator").stateMachine, "state machine")
        if (machine.currentState in setOf("ride", "ride_idle") && !machine.isTransitioning) {
            SIDES.forEach { s ->
                val hipToAnkle = r.model(locals, "${s}UpLeg").distance(r.model(locals, "${s}Foot"))
                val reach = hipToAnkle / legLength.getValue(s)
                seen.reachOnDeck = maxOf(seen.reachOnDeck, reach)
            }
        }
        if (r.ik.legStates.any { it.stride.held }) {
            seen.plantedFrames++
            seen.backBelowFront = minOf(seen.backBelowFront, feet.getValue("Right").y - feet.getValue("Left").y)
        }
        if (r.skate.state == SkateState.AIR && r.ik.deckLift >= 0.15f) {
            seen.flipFrames++
            seen.flipClearance = minOf(seen.flipClearance, feet.values.minOf { it.length() })
        }
        if (machine.currentState == "land" && !machine.isTransitioning && r.character.landedTricks > 0) {
            seen.landedFrames++
            for ((s, f) in feet) {
                seen.landedOffSpots = maxOf(seen.landedOffSpots, abs(f.z - SPOTS.getValue(s)), abs(f.x))
            }
        }
    }

    @Test
    fun MainScene_PushThenKickflip_RiderCrouches_StepsOffToPush_AndFeetClearTheFlippingBoard() {
        val r = rig()
        val bind = Array(r.skeleton.boneCount) { Matrix4f() }
        r.skeleton.getAllBones().forEach { bind[it.index].set(it.bindLocalTransform) }
        val legLength = SIDES.associateWith { s ->
            val knee = r.model(bind, "${s}Leg")
            r.model(bind, "${s}UpLeg").distance(knee) + knee.distance(r.model(bind, "${s}Foot"))
        }
        val seen = Seen()
        fun frames(n: Int, before: () -> Unit = {}) = frames(r, seen, legLength, n, before)

        frames(30)
        r.character.mounted = true
        frames(20)
        r.input.moveDirection.set(0f, 1f)
        frames(70)
        assertTrue(seen.plantedFrames > 5, "a push stride planted the foot (${seen.plantedFrames} frames)")
        assertTrue(seen.backBelowFront < -0.1f, "the back foot stepped down to push: ${seen.backBelowFront} m")

        r.input.moveDirection.set(0f, 0f)
        frames(1) { press(r.input, SkateActions.OLLIE, down = true, edge = "pressed") }
        frames(18) { press(r.input, SkateActions.OLLIE, down = true) }
        frames(1) { press(r.input, SkateActions.OLLIE, down = false, edge = "released") }
        frames(2) { press(r.input, SkateActions.OLLIE, down = false) }
        frames(1) { press(r.input, SkateActions.FLIP, down = true, edge = "pressed") }
        frames(70) { press(r.input, SkateActions.FLIP, down = false) }

        assertEquals(TrickType.KICKFLIP, r.character.lastLandedTrick, "the kickflip landed")
        assertTrue(seen.flipFrames > 5, "the feet were up for the flip (${seen.flipFrames} frames)")
        assertTrue(seen.flipClearance > 0.3f, "the feet cleared the turning board: ${seen.flipClearance} m")
        assertTrue(seen.landedFrames > 5)
        assertTrue(seen.landedOffSpots < 0.03f, "caught on the foot spots (${seen.landedOffSpots} m off)")
        assertTrue(seen.reachOnDeck in 0.5f..0.97f, "knees bent riding: ${seen.reachOnDeck} of leg length")
    }

    @Test
    fun MainScene_PullingTheTrickStickBack_SinksTheHips_WithTheFeetOnTheDeck() {
        val r = rig()
        fun run(n: Int) = repeat(n) { r.systems.forEach { it(dt) } }
        run(30)
        r.character.mounted = true
        run(60)
        fun onBoard(bone: String): Vector3f {
            val world = need(r.skater.getComponent<Transform>(), "Transform").worldMatrix
            return need(r.board(), "board").invert(Matrix4f()).mul(world).transformPosition(r.model(r.locals, bone))
        }
        val standing = onBoard("Hips").y
        press(r.input, SkateActions.TRICK_Y, down = true)
        value(r.input, SkateActions.TRICK_Y, -1f)
        run(30)
        val crouched = onBoard("Hips").y
        assertTrue(standing - crouched > 0.2f, "the hips sink to $crouched m")
        SIDES.forEach { side ->
            val ankle = onBoard("${side}Foot")
            val onDeck = abs(ankle.x) < 0.15f && ankle.y in 0.17f..0.28f && abs(ankle.z) < 0.35f
            assertTrue(onDeck, "the $side foot leaves the deck: $ankle")
        }
        value(r.input, SkateActions.TRICK_Y, 0f)
        run(30)
        assertTrue(onBoard("Hips").y - crouched > 0.2f, "and come back up to ${onBoard("Hips").y} m")
    }

    private fun value(input: InputStateComponent, id: String, value: Float) {
        val field = ActionValue::class.java.getDeclaredField("value").apply { isAccessible = true }
        field.setFloat(input.action(id), value)
    }

    private companion object {
        val SIDES = listOf("Left", "Right")

        val SPOTS = mapOf("Left" to Skateboard.FRONT_FOOT_SPACING, "Right" to -Skateboard.BACK_FOOT_SPACING)
    }
}

private fun <T : Any> need(value: T?, what: String): T = requireNotNull(value) { "the skater has no $what" }
