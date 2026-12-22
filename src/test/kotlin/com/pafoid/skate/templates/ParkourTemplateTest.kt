package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.assets.defaults.clips.CrouchClips
import com.pafoid.skate.engine.assets.defaults.clips.MixamoParkourClips
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.gameplay.LandingMath
import com.pafoid.skate.engine.gameplay.LandingTuning
import com.pafoid.skate.engine.gameplay.Posture
import com.pafoid.skate.engine.gameplay.PostureMath
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.gameplay.traversal.BoxWorld
import com.pafoid.skate.engine.gameplay.traversal.LedgeRefusal
import com.pafoid.skate.engine.gameplay.traversal.LedgeTuning
import com.pafoid.skate.engine.gameplay.traversal.Probe
import com.pafoid.skate.engine.gameplay.traversal.SlidingBody
import com.pafoid.skate.engine.gameplay.traversal.Surroundings
import com.pafoid.skate.engine.gameplay.traversal.TraversalBands
import com.pafoid.skate.engine.gameplay.traversal.TraversalEvent
import com.pafoid.skate.engine.gameplay.traversal.TraversalGoals
import com.pafoid.skate.engine.gameplay.traversal.TraversalInput
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.gameplay.traversal.TraversalStep
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.BodyType
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The Parkour template's arena: a locally driven runner that can swim, a solid course with one labelled station per
 * traversal move, and the engine's own traversal rules ([TraversalStep]) run over the course's exact boxes, so each
 * station starts the move it is built for.
 */
class ParkourTemplateTest {

    private val dt = 1f / 60f
    private val forward = Vector3f(0f, 0f, -1f)
    /** Facing -Z, the runner's right is +X. */
    private val right = Vector3f(1f, 0f, 0f)
    private val world = BoxWorld().apply {
        ParkourTemplate.COURSE.forEach { b -> box(b.name, b.min, b.max).also { go -> b.climb?.let { go.addComponent(ClimbableComponent(it)) } } }
    }
    private val step = TraversalStep(world)
    private val tuning = LedgeTuning()

    private fun scene(): Scene {
        val assets = pathEchoAssets()
        val prefabs = prefabsOver(assets)
        return ParkourTemplate.course(prefabs, "course.kts")
    }

    private fun input(b: SlidingBody, jump: Boolean = false, move: Vector3f = Vector3f(), drop: Boolean = false, speed: Float = b.speed) =
        TraversalInput(forward, speed, grounded = !b.kinematic && b.position.y < 0.01f, jumpPressed = jump, move = move, dropPressed = drop)

    /** Frames of the traversal rules (and the sliding body) until the move ends or [frames] pass. */
    private fun play(
        c: TraversalComponent, b: SlidingBody, frames: Int, jump: Boolean = false, move: Vector3f = Vector3f(), drop: Boolean = false,
    ): List<TraversalEvent> {
        val events = ArrayList<TraversalEvent>()
        repeat(frames) { i ->
            val e = step.update(c, b, input(b, jump = jump && i == 0, move = move, drop = drop), dt)
            events += e
            if (e == TraversalEvent.FINISHED) return events
            b.integrate(dt)
        }
        return events
    }

    /** Stands 0.4 m in front of the wall whose face is at [faceZ], at [x], jumps, and plays the grab until it hangs. */
    private fun hang(c: TraversalComponent, faceZ: Float, x: Float = 0f): SlidingBody {
        val b = SlidingBody(Vector3f(x, 0f, faceZ + 0.4f), Vector3f())
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(b, jump = true), dt), "jump at the wall grabs (${c.lastLedgeRefusal}, ${c.lastReading})")
        repeat(120) { if (c.state == TraversalState.GRAB) step.update(c, b, input(b), dt) }
        assertEquals(TraversalState.HANG, c.state)
        return b
    }

    @Test
    fun Scene_HasALocalSwimmingRunnerWithTraversal_AFollowCamera_AndASolidCourse() {
        val scene = scene()
        val runner = scene.children.single { it.name == ParkourTemplate.RUNNER }
        val source = runner.requireComponent<InputStateComponent>().source
        assertEquals(InputSource.LOCAL, source, "the player drives the runner")
        listOf(PlayerController::class, LocomotionComponent::class, TraversalComponent::class, FootIkComponent::class, CharacterBody3D::class, SwimComponent::class)
            .forEach { type -> assertTrue(runner.components.any { type.isInstance(it) }, "the runner has ${type.simpleName}") }
        val water = runner.requireComponent<PlayerController>().waterResponse
        assertEquals(WaterResponse.SWIM, water, "the runner swims the pool")
        // An upright capsule, not a box rigid body (it tipped, caught on edges and stuck to walls).
        assertNull(runner.getComponent<RigidBody3D>())
        assertNull(runner.getComponent<BoxCollider3D>())
        val body = runner.requireComponent<CharacterBody3D>()
        assertEquals(ParkourTemplate.RUNNER_HEIGHT, body.height + 2f * body.radius, 1e-4f)
        assertTrue(ParkourTemplate.STAIRS_RISER <= body.stepHeight, "walks up the stairs")
        val locomotion = runner.requireComponent<LocomotionComponent>()
        assertEquals(0f, locomotion.takeOffTime, "the jump leaves at once")
        assertTrue(locomotion.coyoteTime > 0f && locomotion.jumpBufferTime > 0f)
        assertTrue(runner.requireComponent<TraversalComponent>().airGrab)
        val traversal = runner.requireComponent<TraversalComponent>()
        assertTrue(traversal.vault && traversal.autoVault && traversal.ledge && traversal.stepUp && traversal.wallRun && traversal.climb && traversal.climbOut)
        val camera = scene.children.single { it.name == ParkourTemplate.CAMERA }
        assertEquals(ParkourTemplate.RUNNER, camera.requireComponent<FollowCameraComponent>().targetName)
        ParkourTemplate.COURSE.forEach { box ->
            val go = scene.children.single { it.name == box.name }
            assertEquals(BodyType.Static, go.requireComponent<RigidBody3D>().bodyType, "${box.name} is solid")
            assertEquals(box.center, go.requireComponent<Transform>().translation)
            assertEquals(box.climb, go.getComponent<ClimbableComponent>()?.kind, "${box.name} climbable")
        }
        assertNotNull(scene.children.singleOrNull { it.name == ParkourTemplate.GOAL })
        assertNotNull(scene.children.singleOrNull { it.name == ParkourTemplate.CONTROLLER })
    }

    @Test
    fun Arena_HasOneLabelledStationPerMove_InCourseOrder() {
        val scene = scene()
        val moves = ParkourTemplate.STATIONS.map { it.move }
        assertEquals(
            listOf(
                "VAULT", "STAIRS", "STEP_UP", "WALL_RUN", "LEDGE", "DROP", "SHIMMY", "WALL_CLIMB", "LADDER", "SWIM",
                "SLIDE", "CRAWL", "BALANCE", "POLE", "BARS", "SWING", "SIDE_WALL_RUN",
            ),
            moves,
        )
        ParkourTemplate.STATIONS.forEach { station ->
            assertNotNull(scene.children.singleOrNull { it.name == station.obstacle }, "${station.move}: ${station.obstacle} is in the scene")
        }
        assertEquals(ParkourTemplate.STATIONS.sortedByDescending { it.faceZ }, ParkourTemplate.STATIONS, "stations from the start down -Z")
        ParkourTemplate.STATIONS.zipWithNext().forEach { (a, b) -> assertTrue(a.faceZ - b.faceZ >= 10f, "room to run up between ${a.move} and ${b.move}") }
        assertTrue(ParkourTemplate.GOAL_Z < ParkourTemplate.SIDE_WALL_Z - ParkourTemplate.SIDE_WALL_PIT,
            "the goal is past the last station")
    }

    @Test
    fun Pool_IsDeepEnoughToDiveIn_WithItsSurfaceUnderTheFloor() {
        val water = scene().children.single { it.name == ParkourTemplate.POOL }
        val w = water.requireComponent<WaterComponent>()
        assertTrue(w.depth >= SwimComponent().diveInMinDepth, "a running jump dives in")
        assertEquals(ParkourTemplate.POOL_SURFACE, water.requireComponent<Transform>().translation.y)
        assertEquals(2f * ParkourTemplate.HALF_WIDTH, w.sizeX, "the pool spans the course")
        assertEquals(ParkourTemplate.POOL_NEAR_Z - ParkourTemplate.POOL_FAR_Z, w.sizeZ)
    }

    @Test
    fun Vault_TheBoxIsVaultedAtARun_AndTheRunnerLandsBeyondIt() {
        val face = ParkourTemplate.VAULT_Z
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, face + 4f), Vector3f(0f, 0f, -6f))
        val events = ArrayList<TraversalEvent>()
        var frames = 0
        while (TraversalEvent.FINISHED !in events && frames++ < 600) {
            events += step.update(c, b, input(b), dt)
            b.integrate(dt)
        }
        assertTrue(TraversalEvent.STARTED in events, "running into the box vaults (${c.lastReading}, ${c.lastRefusal})")
        assertTrue(TraversalEvent.FINISHED in events)
        assertTrue(b.position.z < face - ParkourTemplate.VAULT_DEPTH, "lands beyond the box: ${b.position}")
        assertEquals(0f, b.position.y, 1e-3f, "on the floor")
    }

    @Test
    fun Stairs_AreSteps_NotVaults() {
        val bands = TraversalBands()
        assertTrue(ParkourTemplate.STAIRS_RISER in bands.stepMinHeight..bands.stepMaxHeight, "each riser is a step for foot IK")
        assertTrue(ParkourTemplate.STAIRS_RISER < TraversalComponent().climbTuning.stepUpMinHeight, "too low for the step-up move")
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, ParkourTemplate.STAIRS_Z + 0.4f), Vector3f(0f, 0f, -2f))
        repeat(10) { step.update(c, b, input(b, move = forward), dt) }
        assertEquals(TraversalState.NONE, c.state, "walking at the first step starts no move")
    }

    @Test
    fun StepUp_WalkingIntoTheStep_StepsUpOntoIt() {
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, ParkourTemplate.STEP_UP_Z + 0.4f), Vector3f(0f, 0f, -1.5f))
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(b, move = forward), dt), "${c.lastReading} ${c.lastClimbRefusal}")
        assertEquals(TraversalState.STEP_UP, c.state)
        assertEquals(TraversalEvent.FINISHED, play(c, b, 300).last())
        assertEquals(ParkourTemplate.STEP_UP_HEIGHT, b.position.y, 1e-3f, "on the step")
    }

    @Test
    fun Ledge_AJumpShortOfTheWall_CatchesItsEdgeInTheAir() {
        // A jump from 1 m out does not reach on the ground; rising past the face, the edge is caught.
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, ParkourTemplate.LEDGE_Z + 1.4f), Vector3f(0f, 0f, -3f))
        assertEquals(TraversalEvent.NONE, step.update(c, b, input(b, jump = true), dt), "too far to grab from the ground")
        b.position.y = 0.5f
        val events = (1..30).map { step.update(c, b, input(b), dt).also { b.integrate(dt) } }
        assertTrue(TraversalEvent.STARTED in events, "caught in the air (${c.lastReading}, ${c.lastLedgeRefusal})")
        repeat(120) { if (c.state == TraversalState.GRAB) step.update(c, b, input(b), dt) }
        assertEquals(TraversalState.HANG, c.state)
    }

    @Test
    fun WallRun_ARunningJumpAtTheWall_RunsUpOntoItsTop() {
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, ParkourTemplate.WALL_RUN_Z + 2.5f), Vector3f(0f, 0f, -6f))
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(b, jump = true), dt), "refusal: ${c.lastClimbRefusal}")
        assertEquals(TraversalState.WALL_RUN, c.state)
        assertEquals(TraversalEvent.FINISHED, play(c, b, 600).last())
        assertEquals(ParkourTemplate.WALL_HEIGHT, b.position.y, 1e-3f, "standing on the wall's top")
    }

    @Test
    fun Ledge_IsGrabbedAndClimbed() {
        val c = TraversalComponent()
        val b = hang(c, ParkourTemplate.LEDGE_Z)
        val events = play(c, b, 600, move = forward)
        assertEquals(TraversalEvent.FINISHED, events.last(), "W climbs up")
        assertEquals(ParkourTemplate.WALL_HEIGHT, b.position.y, 1e-3f, "standing on the wall's top")
        assertTrue(b.position.z < ParkourTemplate.LEDGE_Z, "past the edge")
    }

    @Test
    fun Drop_LettingGoOfTheLedge_PlaysTheDrop_AndFalls() {
        val c = TraversalComponent()
        val b = hang(c, ParkourTemplate.DROP_Z)
        step.update(c, b, input(b, drop = true), dt)
        assertEquals(TraversalState.DROP, c.state)
        assertEquals(TraversalEvent.FINISHED, play(c, b, 600).last())
        assertFalse(b.kinematic, "falls under physics")
    }

    @Test
    fun Shimmy_TheClimbIsRefusedUnderTheRoof_AndAllowedAfterShimmyingRight() {
        val c = TraversalComponent()
        val b = hang(c, ParkourTemplate.SHIMMY_WALL_Z)
        assertEquals(TraversalEvent.REFUSED, play(c, b, 1, jump = true).single(), "no room to stand under the roof")
        assertEquals(LedgeRefusal.NO_ROOM, c.lastLedgeRefusal)
        assertEquals(TraversalState.HANG, c.state)

        play(c, b, 600, move = right)
        val openFrom = ParkourTemplate.HALF_WIDTH - ParkourTemplate.SHIMMY_OPEN_WIDTH
        assertTrue(b.position.x > openFrom + tuning.bodyRadius, "D shimmies to the open end: ${b.position}")
        play(c, b, 1)
        val events = play(c, b, 1, jump = true) + play(c, b, 600)
        assertEquals(TraversalEvent.FINISHED, events.last(), "Space climbs at the open end (${c.lastLedgeRefusal})")
        assertEquals(ParkourTemplate.WALL_HEIGHT, b.position.y, 1e-3f, "standing on the wall's top")
    }

    @Test
    fun ClimbingWall_AJumpAtItClimbs_AndWClimbsOntoTheTop() {
        assertEquals(ClimbKind.WALL, ParkourTemplate.COURSE.single { it.name == ParkourTemplate.CLIMB_WALL }.climb)
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, ParkourTemplate.CLIMB_WALL_Z + 0.5f), Vector3f())
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(b, jump = true), dt))
        assertEquals(TraversalState.WALL_CLIMB, c.state)
        assertEquals(TraversalEvent.FINISHED, play(c, b, 1200, move = forward).last(), "state ${c.state}, ${c.lastLedgeRefusal}")
        assertEquals(ParkourTemplate.CLIMB_WALL_HEIGHT, b.position.y, 1e-3f, "standing on the wall's top")
    }

    @Test
    fun Ladder_WalkingIntoItClimbs_OntoThePlatform() {
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, ParkourTemplate.LADDER_Z + 0.5f), Vector3f())
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(b, move = forward), dt))
        assertEquals(TraversalState.LADDER, c.state)
        assertEquals(TraversalEvent.FINISHED, play(c, b, 1200, move = forward).last(), "state ${c.state}, ${c.lastLedgeRefusal}")
        assertEquals(ParkourTemplate.LADDER_HEIGHT, b.position.y, 1e-3f, "on the platform")
    }

    @Test
    fun Pool_ASwimmerTreadingAtTheFarEdge_ClimbsOut() {
        val swim = SwimComponent()
        val c = TraversalComponent()
        val feetY = ParkourTemplate.POOL_SURFACE + swim.surfaceHeadHeight - swim.bodyHeight
        val b = SlidingBody(Vector3f(0f, feetY, ParkourTemplate.POOL_FAR_Z + 0.4f), Vector3f())
        val jump = TraversalInput(forward, 0f, grounded = false, jumpPressed = true)
        assertEquals(TraversalEvent.STARTED, step.climbOut(c, b, jump, swim.climbOutMinHeight, swim.climbOutMaxHeight), "refusal ${c.lastLedgeRefusal}")
        assertEquals(TraversalState.CLIMB_UP, c.state)
        var frames = 0
        while (c.active && frames++ < 600) {
            step.update(c, b, jump.copy(jumpPressed = false), dt)
            b.integrate(dt)
        }
        assertEquals(0f, b.position.y, 0.05f, "standing on the floor beyond the pool")
        assertTrue(b.position.z < ParkourTemplate.POOL_FAR_Z, "past the edge")
    }

    @Test
    fun Runner_HasTheParkourIk_TheParkourClips_AndRollAndHardLandingClips() {
        val runner = scene().children.single { it.name == ParkourTemplate.RUNNER }
        val ik = runner.requireComponent<IkSetup>()
        assertEquals(IkPreset.PARKOUR.chains, ik.chains, "hands, feet and the look chain on gameplay goals")
        assertTrue(ik.chains.any { it.goal == TraversalGoals.LOOK })
        val clips = runner.requireComponent<Animator>().animations.map { it.path }
        assertEquals(MixamoParkourClips.STATE_CLIPS.size + 5, ParkourTemplate.RUNNER_PARKOUR_CLIPS.size,
            "the state clips, the roll, the swing, the slide, the crawl and the balance")
        ParkourTemplate.RUNNER_PARKOUR_CLIPS.forEach { spec ->
            assertTrue(clips.any { it.contains(MixamoParkourClips.clipName(spec)) },
                "${spec.file} is on the runner: $clips")
        }
        val locomotion = runner.requireComponent<LocomotionComponent>()
        assertTrue(clips.any { it.contains(locomotion.animations.getValue(LandingMath.ROLL)) },
            "the roll plays a clip the runner has")
        val traversal = runner.requireComponent<TraversalComponent>()
        val swing = requireNotNull(traversal.animationOf(TraversalState.SWING.name)) { "no swing clip" }
        assertTrue(clips.any { it.contains(swing) }, "the swing too")
    }

    @Test
    fun Runner_PostureAndSideRunRequests_PlayTheirClips_IdleStillPlaysTheStandingIdle() {
        val runner = scene().children.single { it.name == ParkourTemplate.RUNNER }
        val names = requireNotNull(runner.getComponent<Animator>()).animations
            .map { it.path.substringAfterLast('/').substringBeforeLast('.') }
        val locomotion = requireNotNull(runner.getComponent<LocomotionComponent>())
        fun played(key: String) =
            names.firstOrNull { it.contains(locomotion.animations.getValue(key), ignoreCase = true) }
        assertEquals(CrouchClips.IDLE, played(PostureMath.CROUCH_IDLE), "$names")
        assertEquals(CrouchClips.WALK, played(PostureMath.CROUCH_WALK))
        assertEquals("idle_0", played("IDLE"), "$names")
        assertEquals("parkour_run_slide", played(Posture.SLIDE.name))
        assertEquals("parkour_crawl", played(Posture.CRAWL.name))
        assertEquals("parkour_balance", played(PostureMath.BALANCE))
        val traversal = requireNotNull(runner.getComponent<TraversalComponent>())
        fun moved(key: String) =
            names.firstOrNull { it.contains(requireNotNull(traversal.animationOf(key)), ignoreCase = true) }
        assertEquals("parkour_wall_run_right", moved(TraversalState.WALL_RUN_SIDE.name))
        assertEquals("parkour_wall_run_left", moved(TraversalComponent.WALL_RUN_SIDE_LEFT))
        assertEquals("parkour_monkey_bars", moved(TraversalState.BARS.name))
    }

    @Test
    fun SlideBar_TheCrouchedRunnerFitsUnder_TheStandingOneDoesNot() {
        val body = scene().children.single { it.name == ParkourTemplate.RUNNER }.requireComponent<CharacterBody3D>()
        val feet = Vector3f(0f, 0f, ParkourTemplate.SLIDE_Z - ParkourTemplate.SLIDE_DEPTH / 2f)
        val overhead = Surroundings.overhead(feet, 2.5f, Probe(world))
        assertEquals(ParkourTemplate.SLIDE_BOTTOM, overhead, 1e-3f)
        assertTrue(body.crouchHeight + 2f * body.radius < overhead, "crouched or sliding, under it")
        assertTrue(body.standingHeight > overhead, "standing, blocked")
        assertTrue(overhead >= LocomotionComponent().postureTuning.crawlClearance, "a slide or crouch, not a crawl")
    }

    @Test
    fun CrawlTunnel_IsLowerThanTheCrawlClearance_AndFitsTheCrouchedRunner() {
        val body = scene().children.single { it.name == ParkourTemplate.RUNNER }.requireComponent<CharacterBody3D>()
        val overhead = Surroundings.overhead(Vector3f(0f, 0f, ParkourTemplate.CRAWL_Z - 1f), 2.5f, Probe(world))
        assertTrue(overhead < LocomotionComponent().postureTuning.crawlClearance, "crawls: $overhead")
        assertTrue(body.crouchHeight + 2f * body.radius < overhead, "the crouched capsule fits")
    }

    @Test
    fun BalanceBeam_IsNarrowEnoughToBalance_OverAPit() {
        val feet = Vector3f(0f, 0f, ParkourTemplate.BALANCE_Z - ParkourTemplate.BALANCE_LENGTH / 2f)
        val width = Surroundings.groundWidth(feet, forward, LocomotionComponent().postureTuning.balanceMaxWidth,
            Probe(world))
        assertTrue(!width.isNaN() && width < LocomotionComponent().postureTuning.balanceMaxWidth, "balances: $width")
        assertNull(world.raycast(Vector3f(2f, 0.1f, feet.z), Vector3f(2f, -20f, feet.z), ALL_LAYERS, null),
            "beside the beam: the pit")
    }

    @Test
    fun Pole_AJumpAtItClimbs_AndCrouchSlidesBackDown() {
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, ParkourTemplate.POLE_Z + 0.5f), Vector3f())
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(b, jump = true), dt))
        assertEquals(TraversalState.POLE, c.state)
        repeat(120) { step.update(c, b, input(b, move = forward), dt) }
        assertTrue(b.position.y > 1.5f, "up the pole: ${b.position}")
        assertEquals(TraversalEvent.FINISHED, play(c, b, 600, drop = true).last())
        assertEquals(0f, b.position.y, 1e-3f, "slid down to the floor")
    }

    @Test
    fun MonkeyBars_CaughtFromAJump_CarryTheRunnerOverThePit() {
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0.3f, ParkourTemplate.BARS_Z + 0.5f), Vector3f(0f, 3f, 0f))
        assertEquals(TraversalEvent.STARTED, step.update(c, b, TraversalInput(forward, 0f, grounded = false,
            jumpPressed = false), dt))
        assertEquals(TraversalState.BARS, c.state)
        repeat(60 * 5) { step.update(c, b, TraversalInput(forward, 0f, grounded = false, jumpPressed = false,
            move = forward), dt) }
        assertTrue(b.position.z < ParkourTemplate.BARS_Z - ParkourTemplate.BARS_LENGTH, "past the pit: ${b.position}")
        assertEquals(TraversalEvent.FINISHED, step.update(c, b, TraversalInput(forward, 0f, grounded = false,
            jumpPressed = false, dropPressed = true), dt))
        assertNotNull(world.raycast(Vector3f(b.position).add(0f, 0.1f, 0f), Vector3f(b.position).sub(0f, 3f, 0f),
            ALL_LAYERS, null), "lets go over the floor")
    }

    @Test
    fun SwingBar_ARunningJumpIsCaught_AndTheReleaseClearsThePit() {
        val c = TraversalComponent()
        val runSpeed = LocomotionComponent().runSpeed
        val b = SlidingBody(Vector3f(0f, ParkourTemplate.SWING_HEIGHT + 0.04f - c.overheadTuning.handReach,
            ParkourTemplate.SWING_Z), Vector3f(0f, 2f, -runSpeed))
        assertEquals(TraversalEvent.STARTED, step.update(c, b, TraversalInput(forward, runSpeed, grounded = false,
            jumpPressed = false), dt), "${b.position}")
        assertEquals(TraversalState.SWING, c.state)
        val hold = requireNotNull(c.barHold) { "no bar hold" }
        var frames = 0
        while (!(hold.rate > 0f && hold.angle > 0.6f) && frames++ < 600) step.update(c, b, TraversalInput(forward, 0f,
            grounded = false, jumpPressed = false, move = forward), dt)
        assertEquals(TraversalEvent.FINISHED, step.update(c, b, TraversalInput(forward, 0f, grounded = false,
            jumpPressed = true), dt))
        val p = Vector3f(b.position)
        val v = Vector3f(b.velocity)
        while (p.y > 0f || v.y > 0f) {
            v.y -= 9.81f * dt
            p.fma(dt, v)
        }
        assertTrue(p.z < ParkourTemplate.SWING_Z - ParkourTemplate.SWING_PIT, "lands past the pit: $p")
    }

    @Test
    fun SideWall_ARunningJumpBesideItRunsAlong_AndCarriesTheRunnerAcrossThePit() {
        val c = TraversalComponent()
        val runSpeed = LocomotionComponent().runSpeed
        val x = ParkourTemplate.SIDE_WALL_X - 0.6f
        val b = SlidingBody(Vector3f(x, 0.6f, ParkourTemplate.SIDE_WALL_Z + 0.5f), Vector3f(0f, 3f, -runSpeed))
        assertEquals(TraversalEvent.STARTED, step.update(c, b, TraversalInput(forward, runSpeed, grounded = false,
            jumpPressed = false), dt))
        assertEquals(TraversalState.WALL_RUN_SIDE, c.state)
        var frames = 0
        while (c.active && b.position.z > ParkourTemplate.SIDE_WALL_Z - 6f && frames++ < 600) {
            step.update(c, b, TraversalInput(forward, runSpeed, grounded = false, jumpPressed = false), dt)
        }
        assertEquals(TraversalEvent.FINISHED, step.update(c, b, TraversalInput(forward, runSpeed, grounded = false,
            jumpPressed = true), dt))
        val p = Vector3f(b.position)
        val v = Vector3f(b.velocity)
        while (p.y > 0f || v.y > 0f) {
            v.y -= 9.81f * dt
            p.fma(dt, v)
        }
        assertTrue(p.z < ParkourTemplate.SIDE_WALL_Z - ParkourTemplate.SIDE_WALL_PIT,
            "the kick-off lands past the pit: $p")
    }

    @Test
    fun LadderPlatform_IsHighEnoughForARollOffItsFarSide() {
        assertTrue(ParkourTemplate.LADDER_HEIGHT >= LandingTuning().rollMinHeight, "running off the platform rolls")
    }
}

private inline fun <reified T : Component> GameObject.requireComponent(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }
