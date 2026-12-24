package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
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
import com.pafoid.skate.engine.gameplay.MountMath
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateboardShape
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File
import kotlin.math.abs
import kotlin.math.asin

class MainSceneBoardTiltTest {

    private val dir: File = kotlin.io.path.createTempDirectory("gpl137").toFile()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }

    @AfterEach
    fun cleanup() {
        world.destroy()
        runCatching { dir.deleteRecursively() }
    }

    private class Frame(
        val z: Float,
        val speed: Float,
        val pitch: Float,
        val wheelHeights: List<Float?>,
        val ankles: List<Vector3f>,
        val soles: List<Float>,
    )

    private fun ride(start: Vector3f, speed: Float, frames: Int): List<Frame> {
        val physics = PhysicsSystem(debug, physics3d = world)
        val running = listOf(GameObjectManager(), TransformSystem(), physics)
        val scene = DiskSceneRig(dir, RepoSkaterAssets().manager()).load(running = running)
        val skater = scene.children.single { it.name == "Skater" }
        val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val chain = CharacterSystemsChain(cameras).init(scene)
        val sync = PhysicsFrameSystem(physics).also { it.init(scene) }
        val follow = MountFollowSystem().also { it.init(scene) }
        val transforms = TransformSystem().also { it.init(scene) }
        val animation = AnimationSystem().also { it.init(scene) }
        val footIk = FootIkSystem(physics.groundQueries).also { it.init(scene) }
        scene.start()
        scene.isRunning = true
        val perFrame = listOf(
            chain::update, sync::update, follow::update, transforms::update, animation::update, footIk::update,
        )
        fun step() {
            physics.fixedUpdate(DT)
            probe.fixedUpdate(DT)
            perFrame.forEach { it(DT) }
        }
        val body = skater.requireComponent<RigidBody3D>()
        repeat(20) { step() }
        body.rawBody.orFail().setLocation(Vector3f(start))
        skater.requireComponent<MountRiderComponent>().mounted = true
        skater.requireComponent<InputStateComponent>().moveDirection.zero()
        repeat(40) { step() }
        body.linearVelocity = Vector3f(0f, 0f, speed)

        val board = scene.findByName("Skateboard", skater).orFail().requireComponent<Transform>()
        val skeleton = skater.requireComponent<SkeletonComponent>().pose.skeleton
        val parents = IkPass.parentsOf(skeleton)
        val shoes = shoes(skeleton)
        val palette = Array(skeleton.boneCount) { Matrix4f() }
        val notTheBoard = MountMath.characterMask(-1)
        fun ground(p: Vector3f) =
            world.raycast(Vector3f(p).add(0f, 0.3f, 0f), Vector3f(p).sub(0f, 0.5f, 0f), notTheBoard, body)
        return List(frames) {
            step()
            val m = Matrix4f(board.worldMatrix)
            val locals = skater.requireComponent<SkeletonComponent>().pose.localTransforms
            val toBoard = Matrix4f(m).invert().mul(skater.requireComponent<Transform>().worldMatrix)
            val center = m.getTranslation(Vector3f())
            val pose = skater.requireComponent<SkeletonComponent>().pose
            SkeletonMath.buildSkinMatrices(pose, palette)
            Frame(
                z = center.z,
                speed = body.linearVelocity.z,
                pitch = degrees(m.transformDirection(Vector3f(0f, 0f, 1f)).y),
                wheelHeights = listOf(SkateboardShape.TRUCK_Z, -SkateboardShape.TRUCK_Z).map { z ->
                    val wheel = m.transformPosition(Vector3f(0f, -0.05f, z))
                    ground(wheel)?.let { (wheel.y - it.point.y) * it.normal.y }
                },
                ankles = listOf("LeftFoot", "RightFoot").map { bone ->
                    val index = skeleton.getBoneByName(bone).orFail().index
                    toBoard.transformPosition(IkSolvers.globalOf(parents, locals, index).getTranslation(Vector3f()))
                },
                soles = shoes.map { soleHeight(it, palette, toBoard) },
            )
        }
    }

    private fun degrees(sine: Float) = Math.toDegrees(asin(sine.coerceIn(-1f, 1f)).toDouble()).toFloat()

    private fun assertSmoothAndLocked(frames: List<Frame>, footSlip: Float) {
        frames.zipWithNext().forEach { (a, b) ->
            assertTrue(abs(b.pitch - a.pitch) < 8f, "${a.pitch} to ${b.pitch} at z ${b.z}")
        }
        frames.drop(1).forEach { f ->
            ANKLES_ON_DECK.zip(f.ankles).forEach { (spot, ankle) ->
                assertTrue(ankle.distance(spot) < footSlip, "z ${f.z}: $ankle off $spot")
            }
        }
    }

    private fun assertWheelsOnSlope(frames: List<Frame>, from: Float, to: Float) {
        val riding = frames.filter { it.z in from..to }
        assertTrue(riding.size > 5, "rode ${riding.size} frames from $from to $to")
        riding.forEach { f ->
            assertTrue(f.wheelHeights.all { it != null && abs(it) < 0.04f }, "z ${f.z}: ${f.wheelHeights} m off")
        }
    }

    private class ShoeVertex(val rest: Vector3f, val joints: List<Pair<Int, Float>>)

    private fun shoes(skeleton: Skeleton): List<List<ShoeVertex>> {
        val loader = AssimpLoader(mockk(relaxed = true), RepoSkaterAssets.keepingVao())
        val meshes = loader.loadModel("assets/Models/james.glb").mesh
        return listOf("Left", "Right").map { side ->
            val bones = listOf("Foot", "ToeBase").map { skeleton.getBoneByName(side + it).orFail().index }
            meshes.flatMap { part ->
                (0 until part.vertices.size / 3).map { v ->
                    val slots = (4 * v until 4 * v + 4).filter { part.weights[it] > 0f }
                    val rest = Vector3f(part.vertices[3 * v], part.vertices[3 * v + 1], part.vertices[3 * v + 2])
                    ShoeVertex(rest, slots.map { part.joints[it] to part.weights[it] })
                }
            }.filter { vertex -> vertex.rest.y < SOLE_REST_HEIGHT && vertex.joints.any { it.first in bones } }
        }
    }

    private fun skinned(vertex: ShoeVertex, palette: Array<Matrix4f>, toBoard: Matrix4f): Vector3f {
        val p = Vector3f()
        vertex.joints.forEach { (bone, weight) ->
            p.add(palette[bone].transformPosition(Vector3f(vertex.rest)).mul(weight))
        }
        return toBoard.transformPosition(p)
    }

    private fun soleHeight(shoe: List<ShoeVertex>, palette: Array<Matrix4f>, toBoard: Matrix4f): Float =
        shoe.map { skinned(it, palette, toBoard) }
            .filter { abs(it.x) < SkateboardShape.HALF_WIDTH && abs(it.z) < SkateboardShape.LENGTH / 2f }
            .minOf { it.y - DECK_TOP - SkateboardShape.kick(it.z) }

    @Test
    fun Board_UpTheKicker_PitchesWithTheRamp_AndEasesBackInTheAir() {
        val frames = ride(Vector3f(-12f, 0.1f, -4f), speed = 6f, frames = 68)
        assertWheelsOnSlope(frames, from = -2.9f, to = -1.75f)
        assertSmoothAndLocked(frames, footSlip = 0.05f)
        val mid = frames.first { it.z > -2f }
        assertTrue(mid.pitch in 20f..35f, "halfway up: ${mid.pitch} degrees")
        assertTrue(frames.maxOf { it.pitch } in 38f..50f, "at the lip: ${frames.maxOf { it.pitch }} degrees")
        assertTrue(frames.last().pitch < 5f, "before landing: ${frames.last().pitch} degrees")
    }

    @Test
    fun Board_UpTheBank_LiesOnItAndOnItsDeck() {
        val frames = ride(Vector3f(-17f, 0.1f, 1.5f), speed = 5f, frames = 48)
        assertWheelsOnSlope(frames, from = 2f, to = 4.2f)
        assertSmoothAndLocked(frames, footSlip = 0.05f)
        assertEquals(21.8f, frames.first { it.z > 3.7f }.pitch, 1f)
        assertEquals(0f, frames.last().pitch, 1f)
    }

    @Test
    fun Board_UpTheQuarterPipe_FollowsTheCurve() {
        val frames = ride(Vector3f(13f, 0.1f, 7f), speed = 5f, frames = 70)
        assertWheelsOnSlope(frames, from = 8f, to = 9.75f)
        assertSmoothAndLocked(frames, footSlip = 0.09f)
        assertTrue(frames.maxOf { it.pitch } > 48f, "highest: ${frames.maxOf { it.pitch }} degrees")
    }

    @ParameterizedTest
    @ValueSource(floats = [3f, 5f, 7f])
    fun Board_OffTheBankOntoTheStairs_KeepsItsSpeed_AndTipsOnce(speed: Float) {
        val frames = ride(Vector3f(-17f, 0.1f, 1.5f), speed = speed, frames = 200)
        assertTrue(frames.last().z > BANK_END + 0.5f, "stopped at ${frames.last().z}")
        frames.zipWithNext().filter { (_, b) -> b.z in BANK_END - 0.6f..FIRST_STEP_DOWN }.forEach { (a, b) ->
            assertTrue(a.speed - b.speed < 0.15f, "${a.speed} to ${b.speed} m/s at z ${b.z}")
        }
        val pitches = frames.filter { it.z in BANK_END - 0.3f..BANK_END + 0.7f }.map { it.pitch }
        val lowest = pitches.indexOf(pitches.min())
        assertEquals(-11f, pitches[lowest], 1f, "across the seam")
        val falling = pitches.take(lowest + 1).zipWithNext { a, b -> b - a }
        val rising = pitches.drop(lowest).zipWithNext { a, b -> a - b }
        assertTrue((falling + rising).all { it < 1.5f }, "back and forth: $pitches")
    }

    @Test
    fun Shoes_UpTheKicker_StayOnTheDeck() {
        val frames = ride(Vector3f(-12f, 0.1f, -4f), speed = 6f, frames = 68)
        frames.drop(1).forEach { f ->
            assertTrue(f.soles.all { it in -0.015f..0.02f }, "z ${f.z}, ${f.pitch} degrees: soles ${f.soles} m up")
        }
    }

    private companion object {
        const val SOLE_REST_HEIGHT = 0.03f

        const val BANK_END = 5.1f
        const val FIRST_STEP_DOWN = 6.3f

        const val BOARD_ORIGIN_HEIGHT = 0.05f
        const val DECK_TOP = SkateboardShape.DECK_TOP - BOARD_ORIGIN_HEIGHT
        const val DT = 1f / 60f

        val ANKLES_ON_DECK = listOf(Vector3f(0f, 0.19f, 0.15f), Vector3f(0f, 0.19f, -0.2f))
    }
}
