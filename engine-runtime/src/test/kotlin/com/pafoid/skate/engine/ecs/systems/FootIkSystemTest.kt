package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ik.IkDebugSink
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.gameplay.ik.DeckFeet
import com.pafoid.skate.engine.gameplay.ik.FootIkDebugDraw
import com.pafoid.skate.engine.gameplay.ik.PushStride
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.CharacterGround
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import com.pafoid.skate.engine.physics3d.ICharacterHandle
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Through the systems in game order: foot IK after the animation, the solve in the next animation update. */
class FootIkSystemTest {
    private val dt = 1f / 60f

    /** x > 0 is under the left foot of the test humanoid. */
    private var leftGround = 0f
    private var rightGround = 0f
    private var groundNormal = Vector3f(0f, 1f, 0f)
    private val queries = object : GroundQueries {
        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?): PhysicsHit {
            val y = (if (from.x > 0f) leftGround else rightGround) - groundNormal.z / groundNormal.y * from.z
            return PhysicsHit(null, Vector3f(from.x, y, from.z), Vector3f(groundNormal), (from.y - y) / (from.y - to.y))
        }
        override fun sphereCast(radius: Float, from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?): PhysicsHit? = null
    }

    private val scene = Scene("Feet").apply { isRunning = true }
    private val footIk = FootIkComponent(rampSeconds = 0f, smoothing = 0f)
    private val character = GameObject("Walker")
        .addComponent(Transform())
        .addComponent(SkeletonComponent(SkeletonPose(TestHumanoid.skeleton())))
        .addComponent(Animator())
        .addComponent(footIk)
        .also(scene::addChild)
    private val ikSystem = FootIkSystem(queries).also { it.init(scene) }
    private val animation = AnimationSystem().also { it.init(scene) }

    private val animated: Map<String, Vector3f> = positions()

    /** Engine order: the animation solves with last frame's targets, then foot IK probes. */
    private fun frames(n: Int = 3) = repeat(n) { animation.update(dt); ikSystem.update(dt) }

    private fun positions(): Map<String, Vector3f> {
        val pose = character.requireComponent<SkeletonComponent>().pose
        val parents = IkPass.parentsOf(pose.skeleton)
        return listOf("Hips", "LeftFoot", "RightFoot").associateWith { name ->
            val i = pose.skeleton.getBoneByName("mixamorig:$name").orFail().index
            IkSolvers.globalOf(parents, pose.localTransforms, i).getTranslation(Vector3f())
        }
    }

    private fun assertNear(expected: Vector3f, actual: Vector3f, tolerance: Float, what: String) =
        assertTrue(expected.distance(actual) <= tolerance, "$what: expected $expected, was $actual")

    /** mockk cannot stub this interface's Vector3f property. */
    private class MovingHandle(speed: Float) : FakeBodyHandle(linearVelocity = Vector3f(speed, 0f, 0f))

    private fun moving(speed: Float) {
        val handle = MovingHandle(speed)
        character.getComponent<RigidBody3D>()?.let { it.rawBody = handle } ?: character.addComponent(RigidBody3D(80f).also { it.rawBody = handle })
    }

    private class WalkingHandle(speed: Float) : ICharacterHandle {
        override var linearVelocity = Vector3f(speed, 0f, 0f)
        override val mass = 70f
        override val groundState = CharacterGround.ON_GROUND
        override val crouching = false
        override val body: IRigidBodyHandle? = null
        override fun getPosition(out: Vector3f): Vector3f = out.zero()
        override fun getRotation(out: Quaternionf): Quaternionf = out.identity()
        override fun setRotation(rotation: Quaternionf) = Unit
        override fun setPose(position: Vector3f, rotation: Quaternionf, clearMotion: Boolean) = Unit
        override fun groundNormal(out: Vector3f): Vector3f = out.set(0f, 1f, 0f)
        override fun setCrouching(crouch: Boolean) = false
    }

    private fun walking(speed: Float): CharacterBody3D {
        val body = character.getComponent<CharacterBody3D>() ?: CharacterBody3D().also { character.addComponent(it) }
        return body.also { it.rawCharacter = WalkingHandle(speed) }
    }

    private fun assertFadesWithSpeed(body: String, move: (Float) -> Unit) {
        for ((speed, weight) in listOf(0f to 1f, 2.5f to 1f, 3.5f to 0.5f, 8f to 0f)) {
            move(speed)
            frames()
            assertEquals(weight, footIk.appliedWeight, 1e-4f, "$body at $speed m/s")
        }
    }

    @Test
    fun Running_FadesFootIkOut_ForARigidBody() = assertFadesWithSpeed("RigidBody3D", ::moving)

    @Test
    fun Running_FadesFootIkOut_ForACharacterBody() = assertFadesWithSpeed("CharacterBody3D") { walking(it) }

    @Test
    fun OnAMovingPlatform_OnlyTheSpeedOnItCounts() {
        val body = walking(0f)
        body.groundVelocity.set(8f, 0f, 0f)
        val world = character.requireComponent<Transform>().worldMatrix
        fun ride() = repeat(5) {
            world.translateLocal(8f * dt, 0f, 0f)
            frames(1)
        }
        ride()
        assertEquals(1f, footIk.appliedWeight, 1e-4f, "stands on it")
        assertFalse(footIk.legStates.any { it.swinging }, "the platform moves the feet, no stride does")
        walking(8f)
        ride()
        assertEquals(0f, footIk.appliedWeight, 1e-4f, "runs on it")
    }

    /** The body and the clip stand still, so every movement of a foot is a correction. */
    @Test
    fun PassingTheSpeedWhereFootIkFades_OnASteepRamp_DoesNotPopTheFeet() {
        footIk.rampSeconds = 0.15f
        footIk.smoothing = 0.08f
        groundNormal = Vector3f(0f, 1f, -0.7f).normalize()
        moving(2.5f)
        frames(60)
        fun largestStep(speeds: List<Float>): Float {
            var last = positions()
            return speeds.maxOf { speed ->
                moving(speed)
                frames(1)
                val now = positions()
                now.keys.maxOf { now.getValue(it).distance(last.getValue(it)) }.also { last = now }
            }
        }
        val up = (0..60).map { 2.5f + it / 30f }
        assertTrue(largestStep(up + up.reversed()) < 0.01f, "speeding up and slowing down")
        assertTrue(footIk.legStates.all { it.lift?.lift?.height == 0f }, "foot IK has the feet again")
        val worst = largestStep(List(30) { 8f } + List(30) { 0f })
        assertTrue(worst < 0.04f, "at once: $worst m")
    }

    @Test
    fun RunningOnASteepRamp_LiftsTheToesOutOfIt_AlsoWhileTheClipIsPaused() {
        groundNormal = Vector3f(0f, 1f, -0.7f).normalize()
        moving(8f)
        frames(30)
        fun toes(): Vector3f {
            val pose = character.requireComponent<SkeletonComponent>().pose
            val toes = pose.skeleton.getBoneByName("mixamorig:LeftToeBase").orFail()
            return pose.globalTransforms[toes.index].getTranslation(Vector3f())
        }
        val first = toes()
        assertTrue(first.y >= first.z * 0.7f - 0.01f, "toes at $first")
        assertEquals(0f, footIk.appliedWeight)
        assertTrue(footIk.legStates[0].lift.orFail().lift.pitch > 0.1f, "tilted by the lift")
        frames(30)
        assertNear(first, toes(), 1e-3f, "the lift does not add up")
    }

    @Test
    fun FlatGround_LeavesTheAnimatedPoseAlone() {
        frames()
        val now = positions()
        for ((bone, p) in animated) assertNear(p, now.getValue(bone), 1e-4f, bone)
        assertEquals(1f, footIk.appliedWeight)
        assertTrue(footIk.legStates.all { it.valid && it.weight == 1f })
    }

    @Test
    fun UnevenGround_FeetStayOnTheGround() {
        leftGround = 0.1f   // a step under the left foot
        rightGround = -0.08f // a dip under the right one
        frames()
        val now = positions()
        val left = animated.getValue("LeftFoot")
        val right = animated.getValue("RightFoot")
        assertNear(Vector3f(left).add(0f, 0.1f, 0f), now.getValue("LeftFoot"), 0.01f, "left foot on the step")
        assertNear(Vector3f(right).add(0f, -0.08f, 0f), now.getValue("RightFoot"), 0.01f, "right foot in the dip")
        assertEquals(animated.getValue("Hips").y - 0.08f, now.getValue("Hips").y, 1e-3f, "the pelvis drops for the lower foot")
        assertEquals(-0.08f, footIk.pelvisOffset, 1e-5f)
        assertEquals("mixamorig:Hips", footIk.resolvedPelvis)
    }

    @Test
    fun FirstFrame_FeetStandOnUnevenGroundAlready_AndDoNotMoveInTheNextOnes() {
        footIk.rampSeconds = 0.15f
        footIk.smoothing = 0.08f
        leftGround = 0.1f
        rightGround = -0.08f
        frames(1)
        val first = positions()
        val onTheStep = Vector3f(animated.getValue("LeftFoot")).add(0f, 0.1f, 0f)
        assertNear(onTheStep, first.getValue("LeftFoot"), 0.01f, "on the step")
        repeat(10) {
            frames(1)
            for ((bone, p) in first) assertNear(p, positions().getValue(bone), 1e-3f, "$bone, frame $it")
        }
    }

    @Test
    fun Ramp_FeetRollToTheSlope_AndFlatGroundLeavesThemAlone() {
        fun footUp(name: String): Vector3f {
            val pose = character.requireComponent<SkeletonComponent>().pose
            val i = pose.skeleton.getBoneByName("mixamorig:$name").orFail().index
            return IkSolvers.globalOf(IkPass.parentsOf(pose.skeleton), pose.localTransforms, i).transformDirection(Vector3f(0f, 1f, 0f)).normalize()
        }
        frames()
        val flat = footUp("LeftFoot")

        groundNormal = Vector3f(0.3f, 1f, 0f).normalize() // a ramp rising toward +x
        frames()
        assertEquals(0f, footUp("LeftFoot").angle(groundNormal), 0.02f, "left foot rests on the ramp")
        assertEquals(0f, footUp("RightFoot").angle(groundNormal), 0.02f, "right foot rests on the ramp")
        assertTrue(footUp("LeftFoot").angle(flat) > 0.2f)

        footIk.footRoll = 0f
        frames()
        assertEquals(0f, footUp("LeftFoot").angle(flat), 0.02f, "no roll leaves the foot as animated")
    }

    /** While swimming the feet do not plant on the floor under the water. */
    @Test
    fun Suspended_Swimming_FeetFollowTheClip() {
        leftGround = 0.1f
        frames()
        assertTrue(footIk.appliedWeight > 0.99f)
        footIk.suspended = true
        frames()
        assertEquals(0f, footIk.appliedWeight)
        assertNear(animated.getValue("LeftFoot"), positions().getValue("LeftFoot"), 1e-4f, "suspended: the clip as authored")
        footIk.suspended = false
        frames()
        assertTrue(footIk.appliedWeight > 0.99f, "back on land: the feet plant again")
    }

    @Test
    fun Inspector_TogglesAndRetunesLive() {
        leftGround = 0.1f
        frames()
        footIk.enabled = false // the component's toggle in the inspector
        frames()
        assertNear(animated.getValue("LeftFoot"), positions().getValue("LeftFoot"), 1e-4f, "off: the clip as authored")
        assertEquals(0f, footIk.appliedWeight)

        footIk.enabled = true
        footIk.weight = 0.5f
        frames()
        val half = positions().getValue("LeftFoot").y - animated.getValue("LeftFoot").y
        assertTrue(half > 0.02f && half < 0.09f, "half weight: partway onto the step ($half m)")

        footIk.weight = 1f
        footIk.legs.removeAt(0) // only the right leg now
        frames()
        val rig = character.requireComponent<Animator>().ik
        assertEquals(listOf("mixamorig:RightFoot", "mixamorig:RightFoot"), rig.twoBone.map { it.endBone })
        assertEquals(1, footIk.legStates.size)
    }

    /** Foot IK stays on while walking (stairs need it), holds its targets while fading, and is off when running. */
    @Test
    fun Walking_KeepsFootIk_RunningFadesItOut_TargetsHoldStillWhileFading() {
        moving(2.5f) // the skater's walk speed
        leftGround = 0.1f
        frames()
        assertFalse(footIk.frozen)
        assertEquals(1f, footIk.appliedWeight, 1e-4f)
        assertEquals(0.1f, footIk.legStates[0].offset, 1e-5f, "walking: the feet follow the ground")
        val held = footIk.legStates.map { it.offset }

        moving(3.5f) // between activeBelowSpeed (3) and fully faded (4)
        leftGround = 0.3f
        frames()
        assertTrue(footIk.frozen)
        assertEquals(held, footIk.legStates.map { it.offset }, "targets do not move while speed > threshold")
        assertEquals(0.5f, footIk.appliedWeight, 1e-4f)

        moving(7.5f)
        leftGround = 0f
        frames(10)
        assertEquals(held, footIk.legStates.map { it.offset })
        assertEquals(0f, footIk.appliedWeight)
        assertNear(animated.getValue("LeftFoot"), positions().getValue("LeftFoot"), 1e-4f, "running plays the clip as authored")

        moving(0f)
        leftGround = 0.3f
        frames()
        assertFalse(footIk.frozen)
        assertEquals(0.3f, footIk.legStates[0].offset, 1e-5f, "standing again: the targets follow the ground")
    }

    /** The game sets the sink depth; mounted, the feet do not sink. */
    @Test
    fun SoftGround_FeetAndPelvisSinkTogether_NotWhileMounted() {
        footIk.sinkDepth = 0.12f // snow
        frames()
        val now = positions()
        assertNear(Vector3f(animated.getValue("LeftFoot")).add(0f, -0.12f, 0f), now.getValue("LeftFoot"), 0.01f, "left foot in the snow")
        assertNear(Vector3f(animated.getValue("RightFoot")).add(0f, -0.12f, 0f), now.getValue("RightFoot"), 0.01f, "right foot in the snow")
        assertEquals(animated.getValue("Hips").y - 0.12f, now.getValue("Hips").y, 1e-3f, "the body goes down with the feet")
        assertEquals(0f, footIk.pelvisOffset, 1e-6f, "the ground drop is apart from the sink")

        leftGround = 0.1f // a bump in the snow under the left foot
        frames()
        assertNear(Vector3f(animated.getValue("LeftFoot")).add(0f, 0.1f - 0.12f, 0f), positions().getValue("LeftFoot"), 0.01f, "sinks into the bump too")

        character.addComponent(MountRiderComponent().also { it.mounted = true })
        leftGround = 0f
        frames(10)
        assertEquals(0f, footIk.sink, 1e-6f, "riding: the board's hover sink applies instead")
    }

    @Test
    fun AirborneOrMounted_FeetFollowTheClip() {
        leftGround = 0.1f
        val ground = GroundStateComponent().also { character.addComponent(it) }
        ground.ground = GroundInfo(found = true, distance = 0.5f, grounded = false)
        frames()
        assertEquals(0f, footIk.appliedWeight, "in the air")

        ground.ground = GroundInfo(found = true, distance = 0f, grounded = true)
        val rider = MountRiderComponent().also { character.addComponent(it) }
        rider.mounted = true
        frames()
        assertEquals(0f, footIk.appliedWeight, "on the board")
        rider.mounted = false
        frames()
        assertEquals(1f, footIk.appliedWeight)
    }

    private fun mountedOnABoard(): Transform {
        val board = GameObject("Board").addComponent(Transform()).also(scene::addChild)
        character.addComponent(MountRiderComponent(mountTargetName = "Board").also { it.mounted = true })
        return board.requireComponent<Transform>()
    }

    @Test
    fun Mounted_FeetStandOnTheDeckThroughAnOllie() {
        val board = mountedOnABoard()
        val feet = listOf("LeftFoot", "RightFoot")
        for (height in listOf(0f, 0.1f, 0.2f, 0.05f)) {
            board.worldMatrix.translation(0f, height, 0f)
            frames(4)
            val now = positions()
            val ankle = footIk.legStates.first().ankleHeight
            val offsets = listOf(footIk.deckFrontFoot, -footIk.deckBackFoot)
            feet.zip(offsets).forEach { (foot, along) ->
                val expected = Vector3f(0f, height + footIk.deckHeight + ankle, along)
                assertNear(expected, now.getValue(foot), 0.02f, "$foot at board height $height")
            }
        }
        assertTrue(footIk.legStates.all { it.deckWeight == 1f })
    }

    private fun socket(board: Transform, name: String, world: Vector3f): Transform =
        GameObject(name).addComponent(Transform())
            .also { board.gameObject.orFail().addChild(it) }
            .requireComponent<Transform>()
            .also { it.worldMatrix.translation(world) }

    @Test
    fun Mounted_FrontFootSocket_MovingItMovesTheLockedFoot_BackFootKeepsTheDeckField() {
        val board = mountedOnABoard()
        board.worldMatrix.translation(0f, 0.1f, 0f)
        val front = socket(board, DeckFeet.FRONT_FOOT_SOCKET, Vector3f(0.05f, 0.15f, 0.25f))
        frames(4)
        val ankle = footIk.legStates.first().ankleHeight
        assertNear(Vector3f(0.05f, 0.15f + ankle, 0.25f), positions().getValue("LeftFoot"), 0.02f, "front foot on its socket")
        assertNear(Vector3f(0f, 0.1f + footIk.deckHeight + ankle, -footIk.deckBackFoot), positions().getValue("RightFoot"), 0.02f,
            "no back foot socket: the deck fields")
        front.worldMatrix.translation(-0.03f, 0.2f, 0.12f)
        frames(4)
        assertNear(Vector3f(-0.03f, 0.2f + ankle, 0.12f), positions().getValue("LeftFoot"), 0.02f, "the foot followed the moved socket")
    }

    @Test
    fun Mounted_BoardWithoutFootSockets_UsesTheDeckFields() {
        val board = mountedOnABoard()
        socket(board, "nose grab", Vector3f(0f, 0.05f, 0.36f))
        footIk.deckFrontFoot = 0.15f
        frames(4)
        val ankle = footIk.legStates.first().ankleHeight
        assertNear(Vector3f(0f, footIk.deckHeight + ankle, 0.15f), positions().getValue("LeftFoot"), 0.02f, "front deck field")
        assertNear(Vector3f(0f, footIk.deckHeight + ankle, -footIk.deckBackFoot), positions().getValue("RightFoot"), 0.02f, "back deck field")
    }

    @Test
    fun Mounted_SpunBoard_SocketFeetKeepTheirSpotsUnlessTheyFollowTheSpin() {
        val board = mountedOnABoard()
        val rider = character.requireComponent<MountRiderComponent>()
        rider.mountSpin = Quaternionf().rotateY(Math.PI.toFloat())
        board.worldMatrix.rotation(rider.mountSpin.orFail())
        socket(board, DeckFeet.FRONT_FOOT_SOCKET, Vector3f(0f, 0.05f, -0.2f))
        frames(4)
        val ankle = footIk.legStates.first().ankleHeight
        assertNear(Vector3f(0f, 0.05f + ankle, 0.2f), positions().getValue("LeftFoot"), 0.02f, "the board turns under the foot")
        footIk.deckFollowSpin = true
        frames(4)
        assertTrue(positions().getValue("LeftFoot").z < 0f, "the foot turned with the board")
    }

    @Test
    fun SocketGoal_IsTheSocketPlusTheAnkle_InTheDespunFrame() {
        val board = Matrix4f().translation(1f, 0.5f, 2f).rotateY(Math.PI.toFloat() / 2f)
        val socketWorld = board.transformPosition(Vector3f(0f, 0.05f, 0.2f))
        val frame = DeckFeet.frame(board, null, false)
        assertNear(Vector3f(socketWorld).add(0f, 0.1f, 0f), DeckFeet.socketGoal(board, frame, socketWorld, 0.1f), 1e-4f, "no spin: socket + ankle")
    }

    @Test
    fun Mounted_BoardSpinMovesTheFeetOnlyWhenTheyFollowIt() {
        val board = mountedOnABoard()
        val rider = character.requireComponent<MountRiderComponent>()
        board.worldMatrix.translation(0f, 0f, 0f)
        rider.mountSpin = Quaternionf().rotateY(Math.PI.toFloat())
        board.worldMatrix.rotation(rider.mountSpin.orFail())
        frames(4)
        val front = positions().getValue("LeftFoot")
        assertTrue(front.z > 0f, "the feet keep their spots while the board turns under them: $front")
        footIk.deckFollowSpin = true
        frames(4)
        assertTrue(positions().getValue("LeftFoot").z < 0f, "the feet turned with the board")
    }

    @Test
    fun Mounted_PushingBackFootGetsItsWeightFromGameplay_AndDismountReleasesTheFeet() {
        val board = mountedOnABoard()
        board.worldMatrix.translation(0f, 0f, 0f)
        footIk.backFootDeckWeight = 0f
        frames(4)
        val weights = footIk.legStates.map { it.deckWeight }
        assertEquals(listOf(1f, 0f), weights, "front (left) foot held, back foot free to push")
        character.requireComponent<MountRiderComponent>().mounted = false
        frames(4)
        assertTrue(footIk.legStates.all { it.deckWeight == 0f })
    }

    /** The board rides 0.15 m up on ground 0.1 m high. The back foot pushes, on a cycle that starts at the clip's 0. */
    private fun pushingOnABoard(): Transform {
        leftGround = 0.1f
        rightGround = 0.1f
        footIk.pushWithFrontFoot = false
        footIk.pushStart = 0f
        footIk.pushLiftEnd = 0.2f
        footIk.pushPlantEnd = 0.55f
        footIk.pushReturnEnd = 0.8f
        return mountedOnABoard().also { it.worldMatrix.translation(0f, 0.15f, 0f) }
    }

    private val ankle get() = footIk.legStates.first().ankleHeight
    private fun deckSpot(boardZ: Float, along: Float) = Vector3f(0f, 0.15f + footIk.deckHeight + ankle, boardZ + along)

    /** The right of a rider facing along +Z, at ground height. */
    private fun groundSpot(z: Float) = Vector3f(-footIk.pushPlantSide, 0.1f + ankle, z)

    @Test
    fun Pushing_DeckPhase_BothFeetOnTheDeck() {
        pushingOnABoard()
        footIk.pushPhase = 0.9f
        frames(4)
        assertEquals(PushStride.Phase.DECK, footIk.pushStepPhase)
        assertNear(deckSpot(0f, -footIk.deckBackFoot), positions().getValue("RightFoot"), 0.02f, "push foot rests on the deck")
        assertNear(deckSpot(0f, footIk.deckFrontFoot), positions().getValue("LeftFoot"), 0.02f, "front foot")
    }

    @Test
    fun Pushing_LiftPhase_PushFootStepsDownBesideTheBoard() {
        pushingOnABoard()
        footIk.pushPhase = 0.1f
        frames(4)
        assertEquals(PushStride.Phase.LIFT, footIk.pushStepPhase)
        val foot = positions().getValue("RightFoot")
        val deck = deckSpot(0f, -footIk.deckBackFoot)
        val ground = groundSpot(footIk.pushPlantAlong)
        assertTrue(foot.x < deck.x - 0.05f && foot.x > ground.x + 0.05f, "half way off the deck: $foot")
        assertTrue(foot.y > (deck.y + ground.y) / 2f + 0.03f, "raised by the step arc: $foot")
        assertNear(deckSpot(0f, footIk.deckFrontFoot), positions().getValue("LeftFoot"), 0.02f, "front foot stays locked")
    }

    @Test
    fun Pushing_PlantedPhase_PushFootOnTheGround_HoldsItsSpotWhileTheBoardRolls() {
        val board = pushingOnABoard()
        footIk.pushPhase = 0.1f
        frames(2)
        footIk.pushPhase = 0.3f
        frames(4)
        assertEquals(PushStride.Phase.PLANTED, footIk.pushStepPhase)
        assertNear(groundSpot(footIk.pushPlantAlong), positions().getValue("RightFoot"), 0.02f, "push foot planted on the ground")
        assertNear(deckSpot(0f, footIk.deckFrontFoot), positions().getValue("LeftFoot"), 0.02f, "front foot stays locked")
        assertEquals(1f, footIk.legStates[1].deckWeight, "the push foot keeps a full-weight goal: the ground spot")

        board.worldMatrix.translation(0f, 0.15f, 0.2f)
        footIk.pushPhase = 0.4f
        frames(4)
        assertNear(groundSpot(footIk.pushPlantAlong), positions().getValue("RightFoot"), 0.02f, "the planted foot does not slide with the board")
        assertNear(deckSpot(0.2f, footIk.deckFrontFoot), positions().getValue("LeftFoot"), 0.02f, "front foot rides with the board")

        board.worldMatrix.translation(0f, 0.15f, 1f)
        frames(1)
        assertEquals(1f + footIk.pushPlantAlong - footIk.pushMaxStride, footIk.legStates[1].pushGround.z, 1e-4f, "dragged at the stride limit")
    }

    @Test
    fun Pushing_ReturnPhase_PushFootGoesBackToTheDeck() {
        pushingOnABoard()
        footIk.pushPhase = 0.3f
        frames(2)
        footIk.pushPhase = 0.7f
        frames(4)
        assertEquals(PushStride.Phase.RETURN, footIk.pushStepPhase)
        val foot = positions().getValue("RightFoot")
        assertTrue(foot.x > -footIk.pushPlantSide + 0.03f && foot.x < -0.03f, "on its way back: $foot")
        footIk.pushPhase = 0.8f
        frames(4)
        assertEquals(PushStride.Phase.DECK, footIk.pushStepPhase)
        assertNear(deckSpot(0f, -footIk.deckBackFoot), positions().getValue("RightFoot"), 0.02f, "back on the deck")
        assertFalse(footIk.legStates[1].pushHeld)
    }

    @Test
    fun Pushing_FollowsTheAnimatorsPushClip_WithoutGameplay() {
        pushingOnABoard()
        val animator = requireNotNull(character.getComponent<Animator>()) { "the character has an Animator" }
        animator.currentAnimation = Animation("skater_push", emptyList(), 1f, "push.glb")
        animator.currentTime = 0.3f
        frames(4)
        assertEquals(PushStride.Phase.PLANTED, footIk.pushStepPhase)
        assertEquals(0.3f, footIk.pushCycle, 1e-4f)
        assertNear(groundSpot(footIk.pushPlantAlong), positions().getValue("RightFoot"), 0.02f, "planted from the clip's time")

        animator.currentAnimation = Animation("ride", emptyList(), 1f, "ride.glb")
        frames(4)
        assertEquals(-1f, footIk.pushCycle)
        assertNear(deckSpot(0f, -footIk.deckBackFoot), positions().getValue("RightFoot"), 0.02f, "riding: on the deck")
    }

    @Test
    fun PushingWithTheFrontFoot_FrontFootPlantsBesideTheBoard_BackFootSlidesToTheFrontSpot() {
        pushingOnABoard()
        footIk.pushWithFrontFoot = true
        footIk.pushPhase = 0.9f
        frames(4)
        assertNear(deckSpot(0f, footIk.deckFrontFoot), positions().getValue("LeftFoot"), 0.02f, "front foot")
        assertNear(deckSpot(0f, -footIk.deckBackFoot), positions().getValue("RightFoot"), 0.02f, "back foot")

        footIk.pushPhase = 0.3f
        frames(4)
        assertEquals(PushStride.Phase.PLANTED, footIk.pushStepPhase)
        val leftGroundSpot = Vector3f(footIk.pushPlantSide, 0.1f + ankle, footIk.pushPlantAlong)
        assertNear(leftGroundSpot, positions().getValue("LeftFoot"), 0.02f, "front foot planted on the ground")
        assertNear(deckSpot(0f, footIk.deckFrontFoot), positions().getValue("RightFoot"), 0.02f, "back foot in front")
    }

    @Test
    fun Pushing_ClipCycleCountsFromWhenTheFootLeavesTheDeck() {
        pushingOnABoard()
        footIk.pushStart = 0.17f
        val animator = requireNotNull(character.getComponent<Animator>()) { "the character has an Animator" }
        animator.currentAnimation = Animation("skater_push", emptyList(), 1f, "push.glb")
        animator.currentTime = 0.3f
        frames(1)
        assertEquals(0.13f, footIk.pushCycle, 1e-4f)
        animator.currentTime = 0.1f
        frames(1)
        assertEquals(0.93f, footIk.pushCycle, 1e-4f, "before the clip's foot leaves, the cycle wraps")
        footIk.pushPhase = 0.4f
        frames(1)
        assertEquals(0.4f, footIk.pushCycle, 1e-4f, "a gameplay phase is not shifted")
    }

    @Test
    fun Mounted_DeckLiftRaisesBothFeet_FlickMovesTheFrontFootToTheToeSide() {
        mountedOnABoard()
        footIk.deckLift = 0.2f
        footIk.frontFootFlick = 0.1f
        frames(4)
        val lifted = footIk.deckHeight + ankle + 0.2f
        assertNear(Vector3f(-0.1f, lifted, footIk.deckFrontFoot), positions().getValue("LeftFoot"), 0.02f, "front foot")
        assertNear(Vector3f(0f, lifted, -footIk.deckBackFoot), positions().getValue("RightFoot"), 0.02f, "back foot")
        footIk.deckLift = 0f
        footIk.frontFootFlick = 0f
        frames(4)
        val onDeck = deckSpot(0f, footIk.deckFrontFoot).sub(0f, 0.15f, 0f)
        assertNear(onDeck, positions().getValue("LeftFoot"), 0.02f, "caught: back on the deck")
    }

    @Test
    fun Pushing_PushStepOff_FootStaysOnTheDeck() {
        pushingOnABoard()
        footIk.pushPhase = 0.3f
        footIk.pushStep = false
        frames(4)
        assertEquals(-1f, footIk.pushCycle)
        assertNear(deckSpot(0f, -footIk.deckBackFoot), positions().getValue("RightFoot"), 0.02f, "push step off")
    }

    @Test
    fun RemovingTheComponent_RemovesItsConstraints() {
        frames()
        val rig = character.requireComponent<Animator>().ik
        assertEquals(4, rig.twoBone.size, "ground and deck constraints of both legs")
        character.removeComponent(footIk)
        frames()
        assertTrue(rig.twoBone.isEmpty() && rig.boneOffsets.isEmpty())
    }

    @Test
    fun DebugView_DrawsProbesTargetsAndLegs() {
        val lines = ArrayList<Vector3f>()
        ikSystem.debugSink = IkDebugSink { _, _, color -> lines += color }
        frames()
        assertTrue(lines.isEmpty(), "off by default")
        footIk.debugDraw = true
        frames(1)
        assertTrue(FootIkDebugDraw.PROBE in lines)
        assertTrue(FootIkDebugDraw.TARGET in lines)
        assertTrue(FootIkDebugDraw.LEG in lines)
    }
}
