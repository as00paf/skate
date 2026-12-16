package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.FootIkSystem
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.gameplay.ik.DeckFeet
import com.pafoid.skate.engine.gameplay.ik.FootIkBinder
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skateboard
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.PhysicsHit
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.floor

/**
 * The human saw the skater's feet stretch. On the real James rig with its real clips, through AnimationSystem
 * and FootIkSystem in the engine's order (solve with last frame's goals, then foot IK sets new ones), the thigh, shin
 * and foot keep their bind lengths while walking, riding, pushing and walking down stairs; IK never pulls a leg
 * straight reaching for a goal past its length (it stops short, at the soft reach's ceiling); and a rolling rider's feet stand on the board's sockets of this
 * frame, not a frame behind.
 */
class SkaterFootIkBoneLengthTest {
    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb")
    private val skeleton get() = james.skeleton!!
    private val parents get() = IkPass.parentsOf(skeleton)
    private val dt = 1f / 60f

    private fun clip(path: String): Animation = AnimationLoader().loadAnimations(path).first()

    private class Handle(velocity: Vector3f) : IRigidBodyHandle {
        override val mass = 80f
        override val linearDamping = 0f
        override val angularDamping = 0f
        override var friction = 0f
        override var restitution = 0f
        override var collisionLayer = 1
        override var collisionMask = -1
        override var isTrigger = false
        override var isKinematic = false
        override var linearVelocity = velocity
        override var angularVelocity = Vector3f()
        override fun setContinuousCollision(motionThreshold: Float, sweptRadius: Float) {}
        override fun setDamping(linear: Float, angular: Float) {}
        override fun setAngularFactor(factor: Vector3f) {}
        override fun applyCentralForce(force: Vector3f) {}
        override fun applyImpulse(impulse: Vector3f, relPos: Vector3f) {}
        override fun applyTorqueImpulse(torque: Vector3f) {}
        override fun applyForce(force: Vector3f, relPos: Vector3f) {}
        override fun getLocation(out: Vector3f): Vector3f = out.set(0f, 0f, 0f)
        override fun setLocation(location: Vector3f) {}
        override fun getRotation(out: Quaternionf): Quaternionf = out.identity()
        override fun setRotation(rotation: Quaternionf) {}
    }

    /** Ground height at [z] (the skater travels along +Z). */
    private fun interface Ground { fun height(z: Float): Float }

    private class Run(val skater: Skater, val board: GameObject?, val footIk: FootIkComponent, val clipOnly: Array<Matrix4f>?)

    /**
     * The skater (with its board under it when [mounted]) travels along +Z at [speed] over [ground], playing [clip];
     * [check] sees the solved pose of each frame.
     */
    private fun ride(
        clip: Animation, mounted: Boolean, speed: Float, ground: Ground, frames: Int = 150,
        check: (frame: Int, run: Run) -> Unit,
    ) {
        val scene = Scene("Park").apply { isRunning = true }
        val skater = Skater("Skater", james, animations = listOf(clip)).also(scene::addChild)
        skater.animator.controllerPath = null
        skater.animator.play(clip.name, 0f)
        val transform = skater.getComponent<Transform>()!!
        skater.getComponent<RigidBody3D>()!!.rawBody = Handle(Vector3f(0f, 0f, speed))
        skater.getComponent<GroundStateComponent>()!!.ground = GroundInfo(found = true, distance = 0f, grounded = true)
        val rider = skater.getComponent<MountRiderComponent>()!!
        val board = if (mounted) Skateboard(mockk(relaxed = true)).also { it.name = "Board"; scene.addChild(it) } else null
        rider.mountTargetName = "Board"
        rider.mounted = mounted
        val queries = object : GroundQueries {
            override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?) =
                PhysicsHit(null, Vector3f(from.x, ground.height(from.z), from.z), Vector3f(0f, 1f, 0f), 0.5f)
            override fun sphereCast(radius: Float, from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?): PhysicsHit? = null
        }
        val footIk = FootIkSystem(queries).also { it.init(scene) }
        val animation = AnimationSystem().also { it.init(scene) }
        var z = 0f
        repeat(frames) { f ->
            // Physics moved the rider (and its board under it) since the last frame.
            z += speed * dt
            val floor = ground.height(z)
            transform.worldMatrix.translation(0f, floor, z)
            board?.let { placeTree(it, Matrix4f().translation(0f, floor + BOARD_CENTRE, z)) }
            animation.update(dt)
            check(f, Run(skater, board, skater.getComponent<FootIkComponent>()!!, skater.animator.ik.sourcePose))
            footIk.update(dt)
        }
    }

    /** Sets [go]'s world matrix to [world] and its children's from their local translations (no TransformSystem). */
    private fun placeTree(go: GameObject, world: Matrix4f) {
        go.getComponent<Transform>()?.worldMatrix?.set(world) ?: return
        go.children.forEach { child -> child.getComponent<Transform>()?.let { placeTree(child, Matrix4f(world).translate(it.translation)) } }
    }

    private fun bonePosition(locals: Array<Matrix4f>, name: String): Vector3f =
        IkSolvers.globalOf(parents, locals, skeleton.getBoneByName(name)!!.index).getTranslation(Vector3f())

    private fun locals(run: Run) = run.skater.getComponent<SkeletonComponent>()!!.pose.localTransforms

    private fun worldBone(run: Run, name: String): Vector3f =
        run.skater.getComponent<Transform>()!!.worldMatrix.transformPosition(bonePosition(locals(run), name))

    private val sides = listOf("Left", "Right")

    private fun segments(side: String) =
        listOf("${side}UpLeg" to "${side}Leg", "${side}Leg" to "${side}Foot", "${side}Foot" to "${side}ToeBase")

    /** Bind lengths of thigh (UpLeg to Leg), shin (Leg to Foot) and foot (Foot to ToeBase), per side. */
    private val bindLengths: Map<String, List<Float>> by lazy {
        val bind = Array(skeleton.boneCount) { Matrix4f() }
        skeleton.getAllBones().forEach { bind[it.index].set(it.bindLocalTransform) }
        sides.associateWith { s -> segments(s).map { (a, b) -> bonePosition(bind, a).distance(bonePosition(bind, b)) } }
    }

    /** Hip-to-ankle distance over thigh + shin (1: the leg straight). */
    private fun reach(locals: Array<Matrix4f>, side: String) =
        bonePosition(locals, "${side}UpLeg").distance(bonePosition(locals, "${side}Foot")) /
            (bindLengths.getValue(side)[0] + bindLengths.getValue(side)[1])

    /**
     * Asserts the leg bones keep their lengths; returns the reach of a leg IK straightened past its soft ceiling
     * (0 when none did): [FootIkBinder.LEG_SOFTNESS]'s eased zone above the clip's own reach, never full reach.
     */
    private fun assertLegs(what: String, frame: Int, run: Run): Float {
        var worst = 0f
        val pose = locals(run)
        for (side in sides) {
            segments(side).zip(bindLengths.getValue(side)).forEach { (bones, bind) ->
                val length = bonePosition(pose, bones.first).distance(bonePosition(pose, bones.second))
                assertEquals(bind, length, LENGTH_TOLERANCE, "$what frame $frame: ${bones.first}-${bones.second} keeps its length")
            }
            val solved = reach(pose, side)
            val clip = run.clipOnly?.let { reach(it, side) } ?: solved
            val start = maxOf(1f - FootIkBinder.LEG_SOFTNESS, clip)
            val ceiling = start + IkSolvers.SOFT_EASE * (1f - start)
            if (solved > ceiling + 1e-3f) worst = maxOf(worst, solved)
        }
        return worst
    }

    @Test
    fun LegBones_KeepTheirLength_AndIkNeverLocksALegStraight_WalkSkatePushStairs() {
        val flat = Ground { 0f }
        // Walking down 18 cm risers on 28 cm treads: the leading foot reaches a tread lower than the hips can drop.
        val stairsDown = Ground { z -> -STAIR_RISE * floor(z / STAIR_TREAD) }
        val walking = clip("assets/Animations/walking.fbx")
        val cases = listOf(
            Case("walk", walking, mounted = false, speed = 1.2f, ground = flat),
            Case("skate", clip("assets/Animations/skate riding.fbx"), mounted = true, speed = 6f, ground = flat),
            Case("push", clip("assets/Animations/Skate/skate_push.skanim"), mounted = true, speed = 3f, ground = flat),
            Case("stairs", walking, mounted = false, speed = 1f, ground = stairsDown),
        )
        for (case in cases) {
            var straightened = 0f
            var ikActive = false
            ride(case.clip, case.mounted, case.speed, case.ground) { f, run ->
                straightened = maxOf(straightened, assertLegs(case.name, f, run))
                ikActive = ikActive || run.footIk.legStates.any { it.weight > 0f || it.deckWeight > 0f }
            }
            assertTrue(ikActive, "${case.name}: foot IK acted")
            assertEquals(0f, straightened, "${case.name}: IK pulled a leg straight (${"%.4f".format(straightened)} of its reach)")
        }
    }

    private class Case(val name: String, val clip: Animation, val mounted: Boolean, val speed: Float, val ground: Ground)

    @Test
    fun Riding_FeetStandOnThisFramesSockets_NotOneFrameBehindTheBoard() {
        val ankle = DeckFeet.ankleHeight(skeleton, "LeftFoot")
        val sockets = mapOf("LeftFoot" to Skateboard.FRONT_FOOT, "RightFoot" to Skateboard.BACK_FOOT)
        var checked = 0
        ride(clip("assets/Animations/skate riding.fbx"), mounted = true, speed = 6f, ground = { 0f }, frames = 60) { f, run ->
            if (f < 20) return@ride // the deck lock ramps in
            for ((foot, socketName) in sockets) {
                val socket = run.board!!.children.single { it.name == socketName }.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())
                val goal = Vector3f(socket).add(0f, ankle, 0f)
                val at = worldBone(run, foot)
                assertTrue(at.distance(goal) < SOCKET_TOLERANCE, "frame $f: $foot at $at, its socket goal now $goal (${"%.3f".format(at.distance(goal))} m)")
            }
            checked++
        }
        assertEquals(40, checked)
    }

    private companion object {
        const val LENGTH_TOLERANCE = 1e-3f
        const val SOCKET_TOLERANCE = 0.02f
        const val STAIR_RISE = 0.18f
        const val STAIR_TREAD = 0.28f
        /** The Skateboard's origin is its box centre, 5 cm above the ground. */
        const val BOARD_CENTRE = 0.05f
    }
}
