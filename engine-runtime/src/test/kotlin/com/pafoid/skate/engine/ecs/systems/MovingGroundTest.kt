package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.CharacterGround
import com.pafoid.skate.engine.physics3d.CharacterScenes.DT
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.abs
import kotlin.math.sin

/** No controller: nothing but the ground under it moves the character. */
class MovingGroundTest {
    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    /** [PLACED]: moved by its pose before each step, as an animation or a network proxy does. */
    enum class Drive { VELOCITY, PLACED, DYNAMIC }

    private inner class Rig(backend: PhysicsBackend, val drive: Drive, stand: Vector3f, vararg others: GameObject) {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        private val physics = PhysicsSystem(mockk(relaxed = true), null, world)
        private val manager = SystemManager().apply {
            addSystem(physics)
            addSystem(PhysicsFrameSystem(physics))
            start()
        }
        val walker = GameObject("Walker").addComponent(Transform(Vector3f(stand))).addComponent(CharacterBody3D())
        val body = walker.requireComponent<CharacterBody3D>()
        private val platformObject = block(
            "Platform", Vector3f(0f, -0.5f, 0f), Vector3f(4f, 0.5f, 4f),
            if (drive == Drive.DYNAMIC) BodyType.Dynamic else BodyType.Kinematic,
        )
        val platform: IRigidBodyHandle get() = platformObject.requireComponent<RigidBody3D>().rawBody.orFail()
        val feet: Vector3f get() = body.getWorldPosition()
        private val start: Vector3f
        private val location = Vector3f()
        private val rotation = Quaternionf()

        init {
            val scene = Scene().apply {
                addComponent(ScenePhysicsComponent())
                addChild(platformObject)
                others.forEach(::addChild)
                addChild(walker)
            }
            manager.loadScene(scene)
            platform.setAngularFactor(Vector3f(0f, 1f, 0f))
            scene.isRunning = true
            repeat(30) { manager.update(DT) }
            start = onPlatform()
        }

        fun removePlatform() {
            platformObject.parent.orFail().removeChild(platformObject)
        }

        fun idle(seconds: Float) = repeat(steps(seconds)) { manager.update(DT) }

        private fun steps(seconds: Float) = (seconds / DT).toInt()

        /** The feet in the platform's own space. */
        fun onPlatform(): Vector3f {
            platform.getLocation(location)
            return Quaternionf(platform.getRotation(rotation)).conjugate().transform(feet.sub(location))
        }

        val drift: Float get() = onPlatform().distance(start)

        fun run(seconds: Float, velocity: Vector3f, spin: Float = 0f, each: () -> Unit = {}) = repeat(steps(seconds)) {
            if (drive == Drive.PLACED) {
                platform.setLocation(platform.getLocation(location).fma(DT, velocity))
                if (spin != 0f) platform.setRotation(platform.getRotation(rotation).rotateLocalY(spin * DT))
            } else {
                platform.linearVelocity = Vector3f(velocity)
                platform.angularVelocity = Vector3f(0f, spin, 0f)
            }
            manager.update(DT)
            each()
        }
    }

    private fun block(name: String, center: Vector3f, half: Vector3f, type: BodyType) = GameObject(name)
        .addComponent(Transform(Vector3f(center)))
        .addComponent(RigidBody3D(if (type == BodyType.Static) 0f else PLATFORM_MASS, type).apply { gravityScale = 0f })
        .addComponent(BoxCollider3D(Vector3f(half)))

    @ParameterizedTest
    @MethodSource("rides")
    fun APlatform_CarriesTheCharacterWithoutDrift(backend: PhysicsBackend, drive: Drive, speed: Float) {
        val r = Rig(backend, drive, Vector3f(1f, 0f, 1f))
        var worst = 0f
        r.run(10f, Vector3f(speed, 0f, 0f)) { worst = maxOf(worst, r.drift) }

        assertEquals(speed * 10f, r.platform.getLocation(Vector3f()).x, 0.2f, "the platform itself moved")
        assertTrue(worst < MAX_DRIFT, "drifted $worst m")
        assertEquals(CharacterGround.ON_GROUND, r.body.groundState)
        assertTrue(r.body.linearVelocity.length() < 0.25f, "stands still on it: ${r.body.linearVelocity}")
    }

    @ParameterizedTest
    @MethodSource("drives")
    fun ATurningPlatform_CarriesAndTurnsTheCharacter(backend: PhysicsBackend, drive: Drive) {
        val r = Rig(backend, drive, Vector3f(2f, 0f, 1f))
        var worst = 0f
        r.run(10f, Vector3f(1f, 0f, 0f), spin = 1f) { worst = maxOf(worst, r.drift) }

        val turned = MotionMath.yawOfRotation(r.platform.getRotation(Quaternionf()))
        assertTrue(worst < MAX_DRIFT, "drifted $worst m")
        assertTrue(abs(turned) > 0.1f, "the platform turned")
        val facing = MotionMath.yawOfRotation(r.body.getRotation().rotateLocalY(-turned))
        assertEquals(0f, facing, 0.02f, "faces the same way on it")
    }

    @ParameterizedTest
    @MethodSource("drives")
    fun ALift_NeitherBouncesNorDropsTheCharacter(backend: PhysicsBackend, drive: Drive) {
        val r = Rig(backend, drive, Vector3f(1f, 0f, 1f))
        val states = HashSet<CharacterGround>()
        var worst = 0f
        val watch = { worst = maxOf(worst, r.drift); states += r.body.groundState; Unit }
        r.run(4f, Vector3f(0f, 3f, 0f), each = watch)
        r.run(1f, Vector3f(), each = watch)
        r.run(4f, Vector3f(0f, -3f, 0f), each = watch)
        r.run(1f, Vector3f(), each = watch)

        assertTrue(worst < MAX_DRIFT, "left the lift by $worst m")
        assertEquals(setOf(CharacterGround.ON_GROUND), states)
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun APlatformThatKeepsChangingSpeed_CarriesTheCharacter(backend: PhysicsBackend) {
        val r = Rig(backend, Drive.PLACED, Vector3f(1f, 0f, 1f))
        var worst = 0f
        repeat(600) {
            r.run(DT * 1.01f, Vector3f(3f * sin(it * DT * 2f), sin(it * DT * 3f), 0f), spin = sin(it * DT))
            worst = maxOf(worst, r.drift)
        }
        assertTrue(worst < MAX_DRIFT, "drifted $worst m")
    }

    @ParameterizedTest
    @MethodSource("drives")
    fun AJumpOffAPlatform_KeepsItsSpeed(backend: PhysicsBackend, drive: Drive) {
        val r = Rig(backend, drive, Vector3f(1f, 0f, 1f))
        val velocity = Vector3f(3f, 0f, 0f)
        r.run(1f, velocity)
        r.body.linearVelocity = Vector3f(0f, 5f, 0f)
        val from = r.feet
        var top = 0f
        r.run(0.5f, velocity) { top = maxOf(top, r.feet.y - from.y) }
        assertEquals(CharacterGround.IN_AIR, r.body.groundState)
        assertTrue(top > 1f, "jumped: $top m")
        assertEquals(1.5f, r.feet.x - from.x, 0.06f, "flies on at the platform's speed")

        r.run(1.5f, velocity)
        assertEquals(CharacterGround.ON_GROUND, r.body.groundState)
        assertTrue(r.drift < 0.06f, "lands where it left: ${r.drift} m")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun AJumpOffALift_AddsTheLiftsSpeed(backend: PhysicsBackend) {
        val r = Rig(backend, Drive.VELOCITY, Vector3f(1f, 0f, 1f))
        r.run(1f, Vector3f(0f, 3f, 0f))
        r.body.linearVelocity = Vector3f(0f, 4f, 0f)
        val from = r.feet.y
        r.run(0.3f, Vector3f(0f, 3f, 0f))
        assertEquals(7f * 0.3f - 4.905f * 0.09f, r.feet.y - from, 0.15f)
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun WalkingFromAPlatformToStillGround_LosesItsSpeed(backend: PhysicsBackend) {
        val floor = block("Floor", Vector3f(0f, -0.5f, 14f), Vector3f(60f, 0.5f, 10f), BodyType.Static)
        val r = Rig(backend, Drive.VELOCITY, Vector3f(0f, 0f, 3f), floor)
        r.run(1f, Vector3f(3f, 0f, 0f)) { r.body.linearVelocity = Vector3f(0f, r.body.linearVelocity.y, 3f) }
        r.body.linearVelocity = Vector3f(0f, r.body.linearVelocity.y, 0f)
        r.run(0.5f, Vector3f(3f, 0f, 0f))
        val rested = r.feet
        assertTrue(rested.z > 4.5f, "is off the platform: $rested")
        r.run(1f, Vector3f(3f, 0f, 0f))
        assertEquals(0f, r.feet.distance(rested), 0.02f, "stands on the still ground")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun AWall_HoldsTheCharacterBackWhileThePlatformSlidesOn(backend: PhysicsBackend) {
        val wall = block("Wall", Vector3f(4f, 1.6f, 1f), Vector3f(0.5f, 1.5f, 1f), BodyType.Static)
        val r = Rig(backend, Drive.VELOCITY, Vector3f(1f, 0f, 1f), wall)
        r.run(2.5f, Vector3f(1.5f, 0f, 0f))
        assertEquals(3.5f - 0.3f, r.feet.x, 0.08f, "stopped at the wall")

        r.run(1f, Vector3f())
        val onIt = r.onPlatform()
        r.run(1f, Vector3f(-1f, 0f, 0f))
        assertEquals(0f, r.onPlatform().distance(onIt), 0.02f, "carried back again, with nothing kept from the push")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun APlatformThatIsMovedFarAway_LeavesTheCharacterBehind(backend: PhysicsBackend) {
        val r = Rig(backend, Drive.PLACED, Vector3f(1f, 0f, 1f))
        r.platform.setLocation(Vector3f(50f, 0f, 0f))
        r.run(0.5f, Vector3f())
        assertEquals(1f, r.feet.x, 0.05f)
        assertTrue(r.feet.y < -0.5f, "falls: ${r.feet}")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun APlatformRemovedUnderTheCharacter_LetsItFallWithItsSpeed(backend: PhysicsBackend) {
        val r = Rig(backend, Drive.VELOCITY, Vector3f(1f, 0f, 1f))
        r.run(1f, Vector3f(3f, 0f, 0f))
        val from = r.feet
        r.removePlatform()
        r.idle(0.5f)
        assertTrue(r.feet.y < -0.5f, "falls: ${r.feet}")
        assertEquals(1.5f, r.feet.x - from.x, 0.06f)
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun AWallHitInTheAir_EndsTheKeptSpeed(backend: PhysicsBackend) {
        val wall = block("Wall", Vector3f(6.5f, 2f, 1f), Vector3f(0.5f, 2f, 1f), BodyType.Static)
        val r = Rig(backend, Drive.VELOCITY, Vector3f(1f, 0f, 1f), wall)
        val velocity = Vector3f(3f, 0f, 0f)
        r.run(1.2f, velocity)
        r.body.linearVelocity = Vector3f(0f, 5f, 0f)
        r.run(0.2f, velocity)
        assertEquals(3f, r.body.groundVelocity.x, 0.01f, "keeps it in the air")
        assertEquals(3f, r.body.getVelocityInPoint(r.feet).x, 0.05f, "and tells its velocity in the world")
        r.run(0.5f, velocity)
        assertEquals(0f, r.body.groundVelocity.x, 0.1f, "lost at the wall: ${r.feet}")
    }

    companion object {
        private const val MAX_DRIFT = 0.02f
        private const val PLATFORM_MASS = 1e5f

        @JvmStatic
        fun backends(): List<PhysicsBackend> = PhysicsBackends.core()

        @JvmStatic
        fun drives(): List<Arguments> = backends().flatMap { b -> Drive.entries.map { arguments(b, it) } }

        @JvmStatic
        fun rides(): List<Arguments> =
            backends().flatMap { b -> Drive.entries.flatMap { d -> listOf(1f, 3f).map { arguments(b, d, it) } } }
    }
}
