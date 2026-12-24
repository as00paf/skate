package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.CombatAnimation
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.ai.AiProfiles
import com.pafoid.skate.engine.assets.ai.PatrolMode
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.AreaEffectComponent
import com.pafoid.skate.engine.ecs.components.AttackComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.AiStateChanged
import com.pafoid.skate.engine.events.AiTargetSpotted
import com.pafoid.skate.engine.events.AttackRequest
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.events.NoiseEvent
import com.pafoid.skate.engine.gameplay.ai.AiState
import com.pafoid.skate.engine.gameplay.ai.SightWorld
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.navigation.FakeNavWorld
import com.pafoid.skate.engine.gameplay.navigation.NavAgentStatus
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2

class AiSystemTest {

    @TempDir
    lateinit var dir: File

    private val dt = 1f / 60f
    private val events = EventSystem()
    private val scene = Scene("ai")
    private val sight = SightWorld()
    private val floor = FakeNavWorld().apply { floor(30f) }
    private var paths: AssetPaths? = null
    private val navigation = NavigationSystem { floor }
    private val combat = CombatSystem(events) { sight }
    private val system = AiSystem(events, navigation, combat, { sight }, { paths })
    private val requests = ArrayList<AttackRequest>()
    private val changes = ArrayList<AiStateChanged>()
    private val spotted = ArrayList<AiTargetSpotted>()

    init {
        events.subscribe<AttackRequest> { requests += it }
        events.subscribe<AiStateChanged> { changes += it }
        events.subscribe<AiTargetSpotted> { spotted += it }
        listOf<System>(navigation, combat, system).forEach { it.init(scene) }
        scene.isRunning = true
        AiProfiles.clear()
    }

    @AfterEach
    fun tearDown() = AiProfiles.clear()

    private fun frames(n: Int) = repeat(n) {
        navigation.update(dt)
        combat.update(dt)
        system.update(dt)
    }

    private fun ai(
        name: String, at: Vector3f, yawDeg: Float = 0f, faction: String = "enemy", tuning: AiProfile = AiProfile(),
        gun: Boolean = true,
    ): GameObject {
        val go = GameObject(name).addComponent(Transform(Vector3f(at)).also { it.rotation.y = yawDeg })
            .addComponent(HealthComponent(max = 100f))
            .addComponent(InputStateComponent(source = InputSource.AI))
            .addComponent(PlayerController())
            .addComponent(NavAgentComponent())
            .addComponent(AiComponent(faction = faction, tuning = tuning))
        if (gun) go.addChild(GameObject("Gun").addComponent(Transform()).addComponent(AttackComponent(kind = AttackKind.RANGED, range = 30f, cooldown = 0.2f, height = 1.4f)))
        scene.addChild(go)
        return go
    }

    private fun player(at: Vector3f) = GameObject("Player").addComponent(Transform(Vector3f(at)))
        .addComponent(HealthComponent(max = 100f)).addComponent(PlayerController()).also { scene.addChild(it) }

    private fun brain(go: GameObject) = go.requireComponent<AiComponent>()
    private fun agent(go: GameObject) = go.requireComponent<NavAgentComponent>()

    @Test
    fun Sight_IsStaggeredOverTheFrames() {
        player(Vector3f(0f, 0f, 10f))
        repeat(12) { ai("Guard $it", Vector3f(it - 6f, 0f, 0f), tuning = AiProfile(fieldOfView = 360f, reactionTime = 100f)) }
        val perFrame = ArrayList<Int>()
        repeat(60) {
            val before = sight.rays
            frames(1)
            perFrame += sight.rays - before
        }
        assertTrue(perFrame.max() <= 3, "never more than three of the 12 look on one frame: $perFrame")
        assertTrue(perFrame.sum() in 114..126, "each looks 10 times a second: ${perFrame.sum()}")
    }

    @Test
    fun SeesThePlayer_TurnsToIt_ThenShootsInBursts_AimingAtItsChest() {
        val target = player(Vector3f(0f, 0f, 10f))
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0.4f, burstShots = 3, burstPause = 1f, aimError = 0f))
        frames(2)
        assertEquals(AiState.ALERT, brain(guard).state)
        assertSame(target, brain(guard).target)
        assertTrue(brain(guard).seesTarget)
        assertEquals("Player", brain(guard).targetName)
        assertEquals(listOf(target), spotted.map { it.target })
        assertEquals(0f, guard.requireComponent<PlayerController>().aimYaw, 1e-4f, "turns to it")
        assertTrue(requests.isEmpty(), "no shot during the reaction time")

        frames(30)
        assertEquals(AiState.ATTACK, brain(guard).state)
        assertTrue(changes.map { it.to }.containsAll(listOf(AiState.ALERT, AiState.ATTACK)))
        frames(60)
        val shots = requests.size
        assertTrue(shots in 3..6, "bursts of 3 with a 1 s pause: $shots shots")
        val shot = requests.first()
        assertSame(guard, shot.attacker)
        assertEquals(1f, shot.direction.z, 0.01f)
        val pitch = Math.toDegrees(-asin(shot.direction.y.toDouble())).toFloat()
        val chest = 1.8f * 0.7f
        assertEquals(Math.toDegrees(atan2(1.4 - chest, 10.0)).toFloat(), pitch, 0.1f, "at the chest of a 1.8 m body")
    }

    @Test
    fun Smoke_CutsItsSight_UntilItIsOver() {
        player(Vector3f(0f, 0f, 10f))
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0f, memoryTime = 1f))
        frames(30)
        assertTrue(brain(guard).seesTarget)
        assertEquals(AiState.ATTACK, brain(guard).state)

        val cloud = AreaEffectComponent(radius = 3f, seconds = 5f, blocksSight = true)
        scene.addChild(GameObject("Smoke").addComponent(Transform(Vector3f(0f, 0f, 5f))).addComponent(cloud))
        frames(10)
        assertFalse(brain(guard).seesTarget, "hidden behind the smoke")
        assertEquals(AiState.CHASE, brain(guard).state, "goes where it last saw it")
        requests.clear()
        frames(60)
        assertTrue(requests.isEmpty(), "does not shoot through it")

        cloud.age = 5f
        frames(10)
        assertTrue(brain(guard).seesTarget)
    }

    @Test
    fun Blinded_ItStandsStillAndDoesNotShoot_ThenSeesAgain() {
        player(Vector3f(0f, 0f, 10f))
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0f, aimError = 0f))
        frames(30)
        requests.clear()

        brain(guard).blind(1f)
        frames(55)
        assertFalse(brain(guard).seesTarget)
        assertTrue(requests.isEmpty(), "${requests.size} shots")
        assertEquals(NavAgentStatus.IDLE, agent(guard).status, "stands still")
        frames(40)
        assertTrue(brain(guard).seesTarget)
        assertTrue(requests.isNotEmpty())
    }

    @Test
    fun AimError_SpreadsTheShots_WithinTwiceTheErrorAtFirst() {
        player(Vector3f(0f, 0f, 10f))
        ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0f, burstShots = 100, aimError = 5f))
        frames(120)
        val yaws = requests.map { Math.toDegrees(atan2(it.direction.x.toDouble(), it.direction.z.toDouble())) }
        assertTrue(yaws.size > 5)
        assertTrue(yaws.all { abs(it) <= 10.01 }, "within twice the error: $yaws")
        assertTrue(yaws.any { abs(it) > 0.5 }, "spread: $yaws")
    }

    @Test
    fun AHitFromAnUnseenAttacker_MakesItTheTarget_AtOnce() {
        val attacker = player(Vector3f(0f, 0f, -10f))
        val guard = ai("Guard", Vector3f())
        frames(10)
        assertEquals(AiState.IDLE, brain(guard).state, "behind it: unseen")
        events.publish(HitEvent(attacker, guard, 5f, "physical", Vector3f(), Vector3f()))
        frames(1)
        assertEquals(AiState.ALERT, brain(guard).state)
        assertSame(attacker, brain(guard).target)
        assertEquals(PI.toFloat(), abs(guard.requireComponent<PlayerController>().aimYaw), 1e-3f, "turns round")

        val friend = ai("Friend", Vector3f(5f, 0f, 0f))
        events.publish(HitEvent(friend, guard, 5f, "physical", Vector3f(), Vector3f()))
        frames(1)
        assertSame(attacker, brain(guard).target, "an ally's stray hit is no reason to turn on it")
    }

    @Test
    fun NoticingATarget_AlertsIdleAlliesWithinRange_NotFartherOnes_NorOtherFactions() {
        val target = player(Vector3f(0f, 0f, 10f))
        val spotter = ai("Spotter", Vector3f(), tuning = AiProfile(alertAllies = 15f))
        val near = ai("Near", Vector3f(8f, 0f, 0f), yawDeg = 180f)
        val far = ai("Far", Vector3f(30f, 0f, 0f), yawDeg = 180f)
        val other = ai("Other", Vector3f(-5f, 0f, 0f), yawDeg = 180f, faction = "robots")
        frames(3)
        assertEquals(AiState.ALERT, brain(spotter).state)
        assertSame(target, brain(near).target, "told by its ally")
        assertEquals(AiState.ALERT, brain(near).state)
        assertNull(brain(far).target)
        assertEquals(AiState.IDLE, brain(far).state)
        assertNull(brain(other).target, "another faction is not told")
    }

    @Test
    fun ANoise_SendsItToInvestigate_WalkingThere_ButNotItsOwnOrAnAllysNoise() {
        val guard = ai("Guard", Vector3f())
        val ally = ai("Ally", Vector3f(3f, 0f, 0f), yawDeg = 90f)
        events.publish(NoiseEvent(Vector3f(0f, 0f, -20f), 30f, ally))
        events.publish(NoiseEvent(Vector3f(0f, 0f, -20f), 30f, guard))
        frames(1)
        assertEquals(AiState.IDLE, brain(guard).state)
        events.publish(NoiseEvent(Vector3f(0f, 0f, -20f), 30f, null))
        frames(1)
        assertEquals(AiState.INVESTIGATE, brain(guard).state)
        assertEquals(Vector3f(0f, 0f, -20f), agent(guard).state.destination)
        assertFalse(agent(guard).run, "walks")
        events.publish(NoiseEvent(Vector3f(0f, 0f, -40f), 6f, null))
        frames(1)
        assertEquals(Vector3f(0f, 0f, -20f), agent(guard).state.destination, "too far to hear a run step")
    }

    @Test
    fun ALostTarget_IsChasedToWhereItWasLastSeen_ThenInvestigated_ThenForgotten() {
        val target = player(Vector3f(0f, 0f, 10f))
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0f, memoryTime = 1f), gun = false)
        frames(3)
        assertEquals(AiState.CHASE, brain(guard).state, "no attack reaches: chases")
        assertTrue(agent(guard).run)
        target.requireComponent<Transform>().translation.set(0f, 0f, -10f)
        frames(30)
        assertFalse(brain(guard).seesTarget)
        assertEquals(Vector3f(0f, 0f, 10f), agent(guard).state.destination, "runs to where it was last seen")
        frames(40)
        assertEquals(AiState.INVESTIGATE, brain(guard).state)
        frames(90)
        assertEquals(AiState.PATROL, brain(guard).state, "back to wandering round its start")
    }

    @Test
    fun Patrol_WalksTheRouteInOrder_WaitingAtEachPoint() {
        val route = GameObject("Route").addComponent(Transform())
        listOf(Vector3f(5f, 0f, 0f), Vector3f(5f, 0f, 5f), Vector3f(0f, 0f, 5f)).forEachIndexed { i, p ->
            val point = GameObject("P$i").addComponent(Transform(Vector3f(p)))
            point.requireComponent<Transform>().worldMatrix.translation(p)
            route.addChild(point)
        }
        scene.addChild(route)
        val guard = ai("Guard", Vector3f(4f, 0f, -1f), yawDeg = 180f, tuning = AiProfile(patrolRoute = "Route", patrolMode = PatrolMode.LOOP, idleTime = 0.5f))
        frames(40)
        assertEquals(AiState.PATROL, brain(guard).state)
        assertEquals(Vector3f(5f, 0f, 0f), agent(guard).state.destination, "starts at the nearest point")
        fun arrive() {
            agent(guard).status = NavAgentStatus.ARRIVED
            frames(20)
        }
        arrive()
        assertEquals(Vector3f(5f, 0f, 0f), agent(guard).state.destination, "waits there first")
        frames(15)
        assertEquals(Vector3f(5f, 0f, 5f), agent(guard).state.destination)
        agent(guard).status = NavAgentStatus.MOVING
        frames(60)
        assertEquals(Vector3f(5f, 0f, 5f), agent(guard).state.destination, "walking: no change")
        arrive(); frames(15)
        assertEquals(Vector3f(0f, 0f, 5f), agent(guard).state.destination)
        arrive(); frames(15)
        assertEquals(Vector3f(5f, 0f, 0f), agent(guard).state.destination, "loops")
    }

    @Test
    fun Wander_WithoutARoute_PicksWalkablePointsRoundItsStart() {
        scene.addChild(GameObject("Navigation").addComponent(Transform()).addComponent(NavigationComponent(size = Vector3f(60f, 6f, 60f), cellSize = 0.5f)))
        val guard = ai("Guard", Vector3f(2f, 0f, 2f), yawDeg = 180f, tuning = AiProfile(wanderRadius = 4f, idleTime = 0.1f))
        val points = HashSet<Vector3f>()
        repeat(6) {
            frames(10)
            points += Vector3f(agent(guard).state.destination)
            agent(guard).status = NavAgentStatus.ARRIVED
        }
        assertTrue(points.size >= 3, "new points: $points")
        assertTrue(points.all { it.distance(Vector3f(2f, 0f, 2f)) <= 4.5f }, "within the radius: $points")
    }

    @Test
    fun HurtBadly_ItFleesOnce_AwayFromTheThreat_ThenComesBack() {
        scene.addChild(GameObject("Navigation").addComponent(Transform()).addComponent(NavigationComponent(size = Vector3f(60f, 6f, 60f), cellSize = 0.5f)))
        player(Vector3f(0f, 0f, 10f))
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0f, fleeHealth = 0.3f, fleeTime = 1f))
        frames(5)
        assertEquals(AiState.ATTACK, brain(guard).state)
        guard.requireComponent<HealthComponent>().current = 20f
        frames(1)
        assertEquals(AiState.FLEE, brain(guard).state)
        assertTrue(agent(guard).run)
        val to = agent(guard).state.destination
        assertTrue(to.z < -10f, "runs away from the player: $to")
        assertTrue(Vector3f(to.x, 0f, to.z).length() <= 15.5f)
        frames(70)
        assertTrue(brain(guard).state == AiState.CHASE || brain(guard).state == AiState.ATTACK, "${brain(guard).state}")
        frames(30)
        assertEquals(AiState.ATTACK, brain(guard).state, "fled once: fights on")
    }

    @Test
    fun Dead_ItStops_GoesRagdoll_AndIsRemovedAfterFiveSeconds() {
        player(Vector3f(0f, 0f, 10f))
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0f)).addComponent(RagdollComponent())
        frames(10)
        val health = guard.requireComponent<HealthComponent>()
        health.current = 0f
        health.dead = true
        frames(1)
        assertEquals(AiState.DEAD, brain(guard).state)
        assertEquals(RagdollState.RAGDOLL, guard.requireComponent<RagdollComponent>().state)
        assertFalse(guard.requireComponent<PlayerController>().enabled, "no more walking")
        assertFalse(agent(guard).state.hasDestination)
        assertNull(brain(guard).target)
        assertEquals(AiState.DEAD, changes.last().to)
        val shots = requests.size
        frames((4.8f / dt).toInt())
        assertEquals(shots, requests.size, "no more shots")
        assertSame(scene, guard.parent, "still there before 5 s")
        frames(20)
        assertNull(guard.parent, "removed after 5 s")
        assertTrue(guard.isDead)
    }

    @Test
    fun AKeptBody_StaysWhenRemoveAfterDeathIsNegative() {
        val guard = ai("Guard", Vector3f())
        brain(guard).removeAfterDeath = -1f
        guard.requireComponent<HealthComponent>().dead = true
        frames(400)
        assertSame(scene, guard.parent)
    }

    @Test
    fun TheProfile_TunesIt_AndTheComponentsChangedValuesOverrideIt() {
        val project = File(dir, "Game").also { ProjectLayout.create(it) }
        paths = AssetPaths().apply { projectRoot = project.absoluteFile; engineDefaults = EngineDefaultResolver() }
        val file = File(ProjectLayout.scenesDir(project), "Shortsighted.${AiProfile.EXTENSION}")
        file.writeText(AiProfile(sightRange = 5f, reactionTime = 0f).encode())
        val guid = AssetRegistry(project).register(file).value
        player(Vector3f(0f, 0f, 8f))
        val guard = ai("Guard", Vector3f())
        brain(guard).tuningAsset = guid
        frames(10)
        assertFalse(brain(guard).seesTarget, "the profile's 5 m sight misses the player at 8 m")
        assertEquals(5f, brain(guard).brain.tuning.sightRange)
        assertEquals(0f, brain(guard).brain.tuning.reactionTime)
        brain(guard).tuning.sightRange = 10f
        frames(10)
        assertTrue(brain(guard).seesTarget, "the component's own range wins")
    }

    private fun navigationFloor() = scene.addChild(
        GameObject("Navigation").addComponent(Transform()).addComponent(NavigationComponent(size = Vector3f(60f, 6f, 60f), cellSize = 0.5f)),
    )

    @Test
    fun ForceState_EntersTheStateOnTheNextUpdate_ThenTheBrainCarriesOn() {
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(memoryTime = 1f))
        frames(5)
        brain(guard).forceState(AiState.INVESTIGATE)
        assertEquals(AiState.IDLE, brain(guard).state, "not before the update")
        frames(1)
        assertEquals(AiState.INVESTIGATE, brain(guard).state)
        assertEquals(0f, brain(guard).stateTime)
        assertNull(brain(guard).brain.forced, "taken once")
        assertEquals(listOf(AiState.IDLE to AiState.INVESTIGATE), changes.map { it.from to it.to })
        frames(70)
        assertEquals(AiState.PATROL, brain(guard).state, "nothing to investigate: back to wandering after Memory Time")
    }

    @Test
    fun ForcingTheCurrentState_EntersItAgain_WithoutAStateChangeEvent() {
        player(Vector3f(0f, 0f, 10f))
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0f, burstShots = 3, burstPause = 5f, aimError = 0f))
        frames(60)
        assertEquals(AiState.ATTACK, brain(guard).state)
        assertTrue(brain(guard).brain.burstPauseLeft > 0f, "pausing after a burst")
        val events = changes.size
        brain(guard).forceState(AiState.ATTACK)
        frames(1)
        assertEquals(AiState.ATTACK, brain(guard).state)
        assertTrue(brain(guard).stateTime < dt)
        assertEquals(events, changes.size)
        assertEquals(0f, brain(guard).brain.burstPauseLeft, "a fresh burst")
    }

    @Test
    fun DeathWinsOverAForcedState_AndDeadCannotBeForced() {
        val guard = ai("Guard", Vector3f())
        brain(guard).forceState(AiState.DEAD)
        assertNull(brain(guard).brain.forced)
        frames(2)
        assertEquals(AiState.IDLE, brain(guard).state)
        brain(guard).forceState(AiState.CHASE)
        guard.requireComponent<HealthComponent>().dead = true
        frames(1)
        assertEquals(AiState.DEAD, brain(guard).state)
        frames(5)
        assertEquals(AiState.DEAD, brain(guard).state)
    }

    @Test
    fun AForcedFlee_RunsFromTheTarget_AndLeavesItsOwnFleeForLater() {
        navigationFloor()
        player(Vector3f(0f, 0f, 10f))
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0f, fleeHealth = 0.3f, fleeTime = 1f))
        frames(5)
        assertEquals(AiState.ATTACK, brain(guard).state)
        brain(guard).forceState(AiState.FLEE)
        frames(1)
        assertEquals(AiState.FLEE, brain(guard).state)
        assertTrue(agent(guard).state.destination.z < -10f, "away from the player: ${agent(guard).state.destination}")
        assertFalse(brain(guard).brain.fled)
        frames(70)
        assertEquals(AiState.ATTACK, brain(guard).state)
        guard.requireComponent<HealthComponent>().current = 20f
        frames(1)
        assertEquals(AiState.FLEE, brain(guard).state, "its own flee still comes when hurt")
        assertTrue(brain(guard).brain.fled)
    }

    @Test
    fun AForcedFlee_WithNoThreatKnown_StaysWhereItIs() {
        navigationFloor()
        val guard = ai("Guard", Vector3f(6f, 0f, 6f))
        frames(2)
        brain(guard).forceState(AiState.FLEE)
        frames(1)
        assertEquals(AiState.FLEE, brain(guard).state)
        assertTrue(agent(guard).state.destination.distance(Vector3f(6f, 0f, 6f)) < 0.01f, "not away from the world's origin: ${agent(guard).state.destination}")
    }

    /** Triggers sent each frame, as `CharacterAnimationSystem` would send and clear them. */
    private val sent = ArrayList<Set<String>>()

    private fun animated(go: GameObject) = CharacterAnimationComponent().also { go.addComponent(it) }

    private fun animatedFrames(animation: CharacterAnimationComponent, n: Int) = repeat(n) {
        frames(1)
        sent += animation.triggers.toSet()
        animation.triggers.clear()
    }

    private fun sentCount(trigger: String) = sent.count { trigger in it }

    @Test
    fun RangedAttack_AimsWhileAttacking_PitchedAtTheChest_AndFiresOneTriggerPerShot() {
        val target = player(Vector3f(0f, 0f, 10f))
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0.4f, burstShots = 3, burstPause = 1f, aimError = 0f))
        val animation = animated(guard)
        animatedFrames(animation, 2)
        assertEquals(AiState.ALERT, brain(guard).state)
        assertEquals(false, animation.bools[CombatAnimation.AIM], "no aim before the attack")
        assertEquals(0, sentCount(CombatAnimation.FIRE))

        animatedFrames(animation, 120)
        assertEquals(AiState.ATTACK, brain(guard).state)
        assertEquals(true, animation.bools[CombatAnimation.AIM])
        val controller = guard.requireComponent<PlayerController>()
        val chest = Vector3f(0f, 1.8f * 0.7f, 10f)
        val expected = Math.toDegrees(-atan2((chest.y - 1.4f).toDouble(), 10.0)).toFloat()
        assertEquals(expected, controller.aimPitch, 1e-3f, "aimPitch: + down, at the chest from the gun's height")
        assertEquals(requests.size, sentCount(CombatAnimation.FIRE), "one fire trigger per shot")
        assertTrue(requests.size >= 3)
        assertEquals(0, sentCount(CombatAnimation.MELEE))

        target.requireComponent<HealthComponent>().dead = true
        animatedFrames(animation, 2)
        assertNotEquals(AiState.ATTACK, brain(guard).state)
        assertEquals(false, animation.bools[CombatAnimation.AIM], "the aim drops with the attack")
        assertTrue(controller.aimPitch.isNaN())
    }

    @Test
    fun MeleeAttack_SwingsOneTriggerPerBlow_WithoutAiming() {
        player(Vector3f(0f, 0f, 1f))
        val brute = ai("Brute", Vector3f(), tuning = AiProfile(reactionTime = 0f), gun = false)
        brute.addChild(GameObject("Fist").addComponent(Transform()).addComponent(AttackComponent(kind = AttackKind.MELEE, range = 1.5f, cooldown = 0.5f)))
        val animation = animated(brute)
        animatedFrames(animation, 120)
        assertEquals(AiState.ATTACK, brain(brute).state)
        assertTrue(requests.size >= 2, "${requests.size} blows")
        assertEquals(requests.size, sentCount(CombatAnimation.MELEE), "one melee trigger per blow")
        assertEquals(0, sentCount(CombatAnimation.FIRE))
        assertEquals(false, animation.bools[CombatAnimation.AIM])
    }

    @Test
    fun AHit_TriggersTheFlinch_ButNotOnceDead() {
        val attacker = player(Vector3f(0f, 0f, -10f))
        val guard = ai("Guard", Vector3f())
        val animation = animated(guard)
        frames(2)
        events.publish(HitEvent(attacker, guard, 5f, "physical", Vector3f(), Vector3f()))
        assertTrue(CombatAnimation.HIT in animation.triggers)
        animation.triggers.clear()
        events.publish(HitEvent(attacker, guard, 0f, "physical", Vector3f(), Vector3f()))
        assertFalse(CombatAnimation.HIT in animation.triggers, "no flinch for no damage")

        guard.requireComponent<HealthComponent>().dead = true
        frames(1)
        animation.triggers.clear()
        events.publish(HitEvent(attacker, guard, 5f, "physical", Vector3f(), Vector3f()))
        assertFalse(CombatAnimation.HIT in animation.triggers, "the dead do not flinch")
    }

    @Test
    fun DeadWithoutARagdoll_RequestsTheDeathState_AndDropsTheAim() {
        player(Vector3f(0f, 0f, 10f))
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0f))
        val animation = animated(guard)
        frames(30)
        assertEquals(true, animation.bools[CombatAnimation.AIM])
        guard.requireComponent<HealthComponent>().dead = true
        frames(1)
        assertEquals(AiState.DEAD, brain(guard).state)
        assertEquals("DEATH", animation.requestedState)
        assertEquals(CombatAnimation.DEATH, animation.clip)
        assertTrue(animation.pending)
        assertEquals(false, animation.bools[CombatAnimation.AIM])
    }

    @Test
    fun DeadWithARagdoll_GoesLimp_WithoutTheDeathClip() {
        player(Vector3f(0f, 0f, 10f))
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0f)).addComponent(RagdollComponent())
        val animation = animated(guard)
        frames(10)
        guard.requireComponent<HealthComponent>().dead = true
        frames(1)
        assertEquals(RagdollState.RAGDOLL, guard.requireComponent<RagdollComponent>().state)
        assertNotEquals("DEATH", animation.requestedState)
    }

    @Test
    fun ACharacterThatDoesNotAnimate_GetsNoAnimationComponent() {
        player(Vector3f(0f, 0f, 10f))
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0f))
        frames(30)
        guard.requireComponent<HealthComponent>().dead = true
        frames(1)
        assertNull(guard.getComponent<CharacterAnimationComponent>())
    }

    /** The real humanoid controller on James: the attack's parameters reach its combat layers. */
    @Test
    fun HumanoidController_AnAttackingAi_AimsAndRecoilsInTheCombatLayers() {
        val james = com.pafoid.skate.engine.assets.loaders.AssimpLoader(io.mockk.mockk(relaxed = true), io.mockk.mockk(relaxed = true))
            .loadModel("assets/Models/james.glb").skeleton.orFail()
        fun load(path: String): com.pafoid.skate.engine.assets.data.models.animations.Animation {
            val file = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(path).orFail())
            return if (file.extension == "skanim") com.pafoid.skate.engine.animation.edit.SkAnimFormat.toAnimation(com.pafoid.skate.engine.animation.edit.SkAnimFormat.decode(file.readText()), file.path)
            else com.pafoid.skate.engine.assets.loaders.AnimationLoader().loadAnimations(file.path).first()
        }
        val animator = com.pafoid.skate.engine.ecs.components.Animator(
            animations = listOf("idle_0", "walking", "running", "jump", "falling idle")
                .map { com.pafoid.skate.engine.assets.data.models.animations.Animation(it, emptyList(), 1f, "$it.fbx") }.toMutableList(),
        ).apply {
            controllerPath = com.pafoid.skate.engine.animation.graph.HUMANOID_CONTROLLER
            assertTrue(resolveController(com.pafoid.skate.engine.core.LoggerService(), james, loadClip = ::load))
        }
        val machine = animator.stateMachine.orFail()
        fun layer(name: String) = machine.layers[machine.controller.layers.indexOfFirst { it.name == name }]

        player(Vector3f(0f, 0f, 10f))
        val guard = ai("Guard", Vector3f(), tuning = AiProfile(reactionTime = 0f, aimError = 0f))
        val animation = animated(guard)
        var recoiled = false
        repeat(90) {
            frames(1)
            animation.setFloat(
                CombatAnimation.AIM_PITCH,
                guard.requireComponent<PlayerController>().aimPitch.takeUnless { it.isNaN() } ?: 0f,
            )
            animation.pending = true
            CharacterAnimationDriver.apply(animation, animator)
            machine.update(dt)
            val recoil = layer(CombatAnimation.RECOIL_LAYER)
            if ((recoil.nextState ?: recoil.currentState) == "fire") recoiled = true
        }
        assertEquals(AiState.ATTACK, brain(guard).state)
        assertEquals("aim", layer(CombatAnimation.UPPER_BODY_LAYER).currentState)
        assertTrue(requests.isNotEmpty())
        assertTrue(recoiled, "a shot plays the recoil")
    }
}
