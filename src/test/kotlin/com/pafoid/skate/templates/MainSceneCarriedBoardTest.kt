package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.ik.CarryArm
import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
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
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.skate.player.SkateState
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateboardShape
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.utils.SkeletonMath
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import java.io.File
import kotlin.math.abs

class MainSceneCarriedBoardTest {
    private val dir: File = kotlin.io.path.createTempDirectory("gpl152").toFile()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }
    private val physics = PhysicsSystem(debug, physics3d = world)
    private val scene = DiskSceneRig(dir, RepoSkaterAssets().manager())
        .load(running = listOf(GameObjectManager(), TransformSystem(), physics))
    private val skater = scene.children.single { it.name == "Skater" }
    private val board: GameObject = scene.findByName("Skateboard", skater).orFail()
    private val rider = skater.requireComponent<MountRiderComponent>()
    private val skate = skater.requireComponent<SkateStateComponent>()
    private val input = skater.requireComponent<InputStateComponent>()
    private val body = skater.requireComponent<RigidBody3D>()
    private val perFrame: List<(Float) -> Unit>
    private val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }

    init {
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val chain = CharacterSystemsChain(cameras).init(scene)
        val systems = listOf(
            PhysicsFrameSystem(physics), AnimationSystem(), MountFollowSystem(), TransformSystem(),
            FootIkSystem(physics.groundQueries),
        )
        systems.forEach { it.init(scene) }
        perFrame = listOf<(Float) -> Unit>(chain::update) + systems.map { system -> { dt: Float -> system.update(dt) } }
        scene.start()
        scene.isRunning = true
        body.rawBody.orFail().setLocation(Vector3f(START))
    }

    @AfterEach
    fun cleanup() {
        world.destroy()
        runCatching { dir.deleteRecursively() }
    }

    private fun step() {
        physics.fixedUpdate(DT)
        probe.fixedUpdate(DT)
        perFrame.forEach { it(DT) }
        input.recallPressed = false
        input.mountPressed = false
    }

    private fun boneAt(name: String): Vector3f =
        pose.globalTransforms[pose.skeleton.getBoneByName(name).orFail().index].getTranslation(Vector3f())

    private fun toRider(point: Vector3f): Vector3f =
        Matrix4f(skater.requireComponent<Transform>().worldMatrix).invert().transformPosition(point)

    private fun call(stance: PreferredStance) {
        skate.preferredStance = stance
        repeat(20) { step() }
        input.recallPressed = true
        repeat(30) { step() }
        assertTrue(rider.carried)
    }

    private fun palmOnBoard(side: CarrySide): Vector3f =
        Matrix4f(board.requireComponent<Transform>().worldMatrix).invert()
            .mul(skater.requireComponent<Transform>().worldMatrix)
            .transformPosition(CarryArm.palm(pose.skeleton, pose.globalTransforms, side).orFail().position)

    private class SkinVertex(val rest: Vector3f, val joints: List<Pair<Int, Float>>)

    private val pose get() = skater.requireComponent<SkeletonComponent>().pose

    private val torsoAndLegs: List<SkinVertex> by lazy {
        val arms = pose.skeleton.getAllBones()
            .filter { b -> listOf("Arm", "Hand", "Shoulder").any { it in b.name } }.map { it.index }.toSet()
        val meshes = AssimpLoader(mockk(relaxed = true), RepoSkaterAssets.keepingVao())
            .loadModel("assets/Models/james.glb").mesh
        meshes.flatMap { part ->
            (0 until part.vertices.size / 3).map { v ->
                val slots = (4 * v until 4 * v + 4).filter { part.weights[it] > 0f }
                val rest = Vector3f(part.vertices[3 * v], part.vertices[3 * v + 1], part.vertices[3 * v + 2])
                SkinVertex(rest, slots.map { part.joints[it] to part.weights[it] })
            }
        }.filter { v -> v.rest.y in 0.3f..1.3f && v.joints.none { it.first in arms } }
    }

    private fun throughTheDeck(): Float {
        val palette = Array(pose.skeleton.boneCount) { Matrix4f() }
        SkeletonMath.buildSkinMatrices(pose, palette)
        val toBoard = Matrix4f(board.requireComponent<Transform>().worldMatrix).invert()
            .mul(skater.requireComponent<Transform>().worldMatrix)
        return torsoAndLegs.map { v ->
            val p = Vector3f()
            v.joints.forEach { (bone, w) -> p.add(palette[bone].transformPosition(Vector3f(v.rest)).mul(w)) }
            toBoard.transformPosition(p)
        }.filter { abs(it.x) < SkateboardShape.HALF_WIDTH && abs(it.z) < SkateboardShape.KICK_START }
            .maxOfOrNull { DECK_TOP - it.y } ?: -1f
    }

    @ParameterizedTest
    @CsvSource("REGULAR, 0", "GOOFY, 0", "REGULAR, 2.5", "GOOFY, 2.5", "REGULAR, 8", "GOOFY, 8")
    fun Carried_AtTheSideOfTheStance_ByTheMiddleOfTheDeck_ClearOfTheBody(stance: PreferredStance, speed: Float) {
        call(stance)
        input.moveDirection.set(0f, if (speed == 0f) 0f else 1f)
        input.sprintPressed = speed > 3f
        input.digitalMove = true
        val left = stance == PreferredStance.REGULAR
        val side = if (left) CarrySide.LEFT else CarrySide.RIGHT
        repeat(40) { step() }
        assertTrue(abs(body.linearVelocity.length() - speed) < 0.8f, "moves at ${body.linearVelocity.length()} m/s")
        repeat(60) {
            step()
            val at = board.requireComponent<Transform>().worldMatrix
            val center = toRider(at.getTranslation(Vector3f()))
            assertTrue((if (left) center.x else -center.x) > 0.15f, "at the $side: $center")
            assertTrue(center.y in 0.75f..1.25f && abs(center.z) < 0.3f, "beside the hip: $center")
            val nose = skater.requireComponent<Transform>().worldMatrix.invert(Matrix4f())
                .transformDirection(at.transformDirection(Vector3f(0f, 0f, 1f)))
            assertTrue(nose.z > 0.85f, "along the body, nose ahead: $nose")
            val held = palmOnBoard(side)
            assertTrue(abs(held.z) < 0.02f && abs(held.y - DECK_BOTTOM) < 0.02f, "palm under the middle: $held")
            assertTrue(throughTheDeck() < 0.01f, "${throughTheDeck()} m through the deck, frame $it")
        }
    }

    @ParameterizedTest
    @CsvSource("REGULAR, 0", "GOOFY, 0", "REGULAR, 8", "GOOFY, 8")
    fun ThrownDown_EndsOnTheBoard_AtTheSameSpeed_WithNoJumpOnTheWay(stance: PreferredStance, speed: Float) {
        call(stance)
        input.moveDirection.set(0f, if (speed == 0f) 0f else 1f)
        input.sprintPressed = speed > 3f
        input.digitalMove = true
        repeat(40) { step() }
        val before = body.linearVelocity.length()
        input.moveDirection.zero()
        input.sprintPressed = false
        input.mountPressed = true
        val path = ArrayList<Vector3f>()
        val side = if (stance == PreferredStance.REGULAR) CarrySide.LEFT else CarrySide.RIGHT
        repeat(THROW_FRAMES) {
            step()
            path += toRider(board.worldPosition)
            val palm = palmOnBoard(side)
            assertTrue(it >= HELD_FRAMES || abs(palm.z) < 0.02f && abs(palm.y - DECK_BOTTOM) < 0.02f, "in the hand")
            assertEquals(SkateState.THROW_DOWN, skate.state)
        }
        assertTrue(path.zipWithNext().all { (a, b) -> a.distance(b) < 0.14f }, "no jump: $path")
        assertTrue(path.maxOf { it.z } > 0.5f, "lands ahead: $path")
        assertEquals(before, body.linearVelocity.length(), 0.2f, "keeps its speed")
        val feet = (1..16).map {
            step()
            listOf("LeftFoot", "RightFoot").map(::boneAt)
        }
        val longest = feet.zipWithNext().maxOf { (a, b) -> a.zip(b).maxOf { (p, q) -> p.distance(q) } }
        assertTrue(longest < 0.15f, "a foot moves $longest m in a frame")
        assertTrue(rider.mounted && !rider.carried && !rider.flight.active)
        assertEquals(if (speed == 0f) SkateState.IDLE else SkateState.RIDE, skate.state)
        assertTrue(body.linearVelocity.length() > before * 0.9f, "rolls on at ${body.linearVelocity.length()} m/s")
        val toBoard = Matrix4f(board.requireComponent<Transform>().worldMatrix).invert()
            .mul(skater.requireComponent<Transform>().worldMatrix)
        val front = if (stance == PreferredStance.REGULAR) "LeftFoot" else "RightFoot"
        for (foot in listOf("LeftFoot", "RightFoot")) {
            val ankle = toBoard.transformPosition(boneAt(foot))
            val onDeck = abs(ankle.x) < 0.15f && abs(ankle.y - 0.195f) < 0.01f && abs(ankle.z) in 0.07f..0.26f
            assertTrue(onDeck && (ankle.z > 0f) == (foot == front), "$foot at $ankle, not on the deck")
        }
        assertTrue(abs(board.worldPosition.y - BOARD_ORIGIN_HEIGHT) < 0.03f, "on its wheels: ${board.worldPosition.y}")
    }

    @ParameterizedTest
    @EnumSource(PreferredStance::class)
    fun CarryingHand_ClosesRoundTheEdge_WithNoFingerThroughTheDeck(stance: PreferredStance) {
        call(stance)
        repeat(30) { step() }
        val hand = if (stance == PreferredStance.REGULAR) "LeftHand" else "RightHand"
        val toBoard = Matrix4f(board.requireComponent<Transform>().worldMatrix).invert()
            .mul(skater.requireComponent<Transform>().worldMatrix)
        fun joint(name: String): Vector3f {
            val bone = pose.skeleton.getBoneByName(hand + name).orFail().index
            return toBoard.transformPosition(pose.globalTransforms[bone].getTranslation(Vector3f()))
        }
        listOf("Thumb", "Index", "Middle", "Ring", "Pinky").forEach { finger ->
            val (a, b, c) = (1..3).map { joint("$finger$it") }
            val tip = Vector3f(c).add(Vector3f(c).sub(b).normalize(0.02f))
            listOf(a to b, b to c, c to tip).forEach { (from, to) ->
                (0..10).map { Vector3f(from).lerp(to, it / 10f) }.forEach { p ->
                    val inside = abs(p.x) < SkateboardShape.HALF_WIDTH && p.y in DECK_BOTTOM..DECK_TOP + 0.01f
                    assertFalse(inside, "$finger through the deck: $a $b $c $tip")
                }
            }
            if (finger !in listOf("Thumb", "Pinky")) assertTrue(tip.y > DECK_TOP, "$finger round the edge: $tip")
        }
    }

    @ParameterizedTest
    @EnumSource(PreferredStance::class)
    fun TheMountButton_DuringTheThrow_DoesNotStepOff(stance: PreferredStance) {
        call(stance)
        input.mountPressed = true
        repeat(10) { step() }
        input.mountPressed = true
        step()
        assertTrue(rider.mounted)
        repeat(60) { step() }
        input.mountPressed = true
        step()
        assertFalse(rider.mounted, "once on the board it does")
    }

    @ParameterizedTest
    @CsvSource("REGULAR, 0", "GOOFY, 0", "REGULAR, 4", "GOOFY, 4")
    fun SteppingOff_TheFeetGoRoundTheDeck_AndTheSpeedIsKept(stance: PreferredStance, speed: Float) {
        call(stance)
        input.mountPressed = true
        repeat(80) { step() }
        body.linearVelocity = Vector3f(0f, 0f, speed)
        repeat(20) { step() }
        val before = body.linearVelocity.length()
        input.mountPressed = true
        repeat(33) {
            step()
            assertFalse(rider.mounted)
            val toBoard = Matrix4f(board.requireComponent<Transform>().worldMatrix).invert()
                .mul(skater.requireComponent<Transform>().worldMatrix)
            for (foot in listOf("LeftFoot", "RightFoot")) {
                val ankle = toBoard.transformPosition(boneAt(foot))
                val over = abs(ankle.x) < SkateboardShape.HALF_WIDTH && abs(ankle.z) < SkateboardShape.KICK_START
                assertTrue(!over || ankle.y > DECK_TOP + 0.05f, "$foot through the deck: $ankle")
            }
        }
        val aside = toRider(board.worldPosition).x * if (stance == PreferredStance.REGULAR) 1f else -1f
        assertTrue(aside > 0.3f, "on the ground at the toe side: $aside")
        assertEquals(0f, body.getWorldPosition().y, 0.03f)
        assertTrue(before < 0.5f || body.linearVelocity.length() > before * 0.9f)
    }

    private companion object {
        const val DT = 1f / 60f
        const val THROW_FRAMES = 54
        const val HELD_FRAMES = 14
        const val BOARD_ORIGIN_HEIGHT = 0.05f
        const val DECK_TOP = SkateboardShape.DECK_TOP - BOARD_ORIGIN_HEIGHT
        const val DECK_BOTTOM = SkateboardShape.DECK_BOTTOM - BOARD_ORIGIN_HEIGHT

        val START = Vector3f(-8.5f, 0.05f, 17f)
    }
}
