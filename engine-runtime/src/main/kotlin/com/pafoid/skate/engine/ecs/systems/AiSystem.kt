package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.CombatAnimation
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.ai.AiProfiles
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AttackComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.characterAnimationOf
import com.pafoid.skate.engine.events.AiStateChanged
import com.pafoid.skate.engine.events.AiTargetSpotted
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.events.NoiseEvent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.DebugLines
import com.pafoid.skate.engine.gameplay.ai.AiDebugDraw
import com.pafoid.skate.engine.gameplay.ai.AiFlee
import com.pafoid.skate.engine.gameplay.ai.AiPatrol
import com.pafoid.skate.engine.gameplay.ai.AiPerception
import com.pafoid.skate.engine.gameplay.ai.AiSenses
import com.pafoid.skate.engine.gameplay.ai.AiState
import com.pafoid.skate.engine.gameplay.ai.AiStep
import com.pafoid.skate.engine.gameplay.ai.AiTuning
import com.pafoid.skate.engine.gameplay.ai.Factions
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.navigation.NavAgentStatus
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.reflect.KClass

/**
 * Sight checks are spread over the frames so the AIs do not all cast rays on one frame. A hit from an attacker it does
 * not see makes that attacker its target at once.
 *
 * It also drives the humanoid controller's combat parameters ([CombatAnimation]) on a character that animates: the aim
 * while a ranged attack aims, a fire or melee trigger per attack, a hit trigger per hit, and the death state when there
 * is no ragdoll. The aim's pitch goes through `PlayerController.aimPitch`, which `LocomotionSystem` writes after its
 * request (a request clears the floats).
 */
class AiSystem(
    private val events: EventSystem,
    private val navigation: NavigationSystem,
    private val combat: CombatSystem,
    private val queries: () -> ScenePhysicsQueries?,
    private val assetPaths: () -> AssetPaths? = { null },
    private val debugLines: DebugLines? = null,
) : System() {

    override val runsAfter: List<KClass<out System>> = listOf(NavigationSystem::class, CombatSystem::class)
    override val runsBefore: List<KClass<out System>> = listOf(NavAgentSystem::class)

    private val ais = query(AiComponent::class, Transform::class)
    private val living = query(HealthComponent::class, Transform::class)
    private val step = AiStep()
    private val senses = AiSenses()
    private val noises = ArrayList<NoiseEvent>()
    private val removals = ArrayList<GameObject>()

    init {
        events.subscribe<NoiseEvent> { noises += it }
        events.subscribe<HitEvent> { hit ->
            val ai = hit.target.getComponent<AiComponent>() ?: return@subscribe
            if (ai.enabled && ai.state != AiState.DEAD && hit.amount > 0f) animationOf(hit.target)?.trigger(CombatAnimation.HIT)
            val attacker = hit.attacker ?: return@subscribe
            if (Factions.hostile(hit.target, attacker) && !(ai.seesTarget && ai.target === attacker)) ai.alert(attacker)
        }
    }

    override fun update(dt: Float) {
        if (!scene.isRunning || scene.isPaused) {
            noises.clear()
            draw()
            return
        }
        val all = ais.entities.filter { it.getComponent<AiComponent>()?.enabled == true }
        all.forEachIndexed { index, go -> tick(go, go.getComponent<AiComponent>()!!, index, all.size, dt) }
        noises.clear()
        removals.forEach { go ->
            (go.parent ?: scene).removeChild(go)
            go.destroy()
        }
        removals.clear()
        draw()
    }

    private fun tick(go: GameObject, ai: AiComponent, index: Int, count: Int, dt: Float) {
        val brain = ai.brain
        val position = CharacterBodies.positionOf(go)
        if (!brain.hasHome) {
            brain.home.set(position)
            brain.hasHome = true
        }
        val health = go.getComponent<HealthComponent>()
        if (health?.dead == true || ai.state == AiState.DEAD) return dead(go, ai, dt)
        if (brain.sightIn.isNaN()) brain.sightIn = period(ai) * index / count.coerceAtLeast(1)
        brain.sightIn -= dt
        val looking = brain.sightIn <= 0f
        if (looking) {
            brain.sightIn += period(ai)
            if (brain.sightIn <= 0f) brain.sightIn = period(ai)
        }
        val tuning = tuningOf(ai, refresh = looking)

        ai.target?.takeUnless { alive(it) }?.let { forget(ai) }
        senses.targetGiven = false
        brain.given?.let { given ->
            brain.given = null
            if (given !== go && alive(given) && Factions.hostile(go, given)) {
                val spotted = ai.target !== given
                ai.target = given
                remember(ai, given)
                senses.targetGiven = true
                if (spotted) events.publish(AiTargetSpotted(go, given))
            }
        }

        if (looking) look(go, ai, tuning, position)
        val target = ai.target
        if (ai.seesTarget && target != null) brain.lostFor = 0f else brain.lostFor += dt

        senses.heardNoise = false
        hear(go, tuning, position)?.let { noise ->
            senses.heardNoise = true
            brain.noise.set(noise)
            brain.hasNoise = true
        }

        val attack = target?.let { attackFor(go, position, it) }
        senses.targetSeen = ai.seesTarget
        senses.lostFor = brain.lostFor
        senses.inAttackRange = ai.seesTarget && attack != null
        senses.healthShare = health?.let { if (it.max > 0f) it.current / it.max else 1f } ?: 1f
        senses.dead = false
        senses.hasPatrol = routeOf(ai, tuning) != null || tuning.wanderRadius > 0f
        senses.mayFlee = !brain.fled
        senses.tuning = tuning

        val before = ai.state
        val forced = brain.forced?.also { brain.forced = null }
        val now = forced ?: step.update(before, ai.stateTime, senses, dt)
        ai.stateTime = if (forced != null) 0f else step.timeInState
        if (now != before || forced != null) {
            ai.state = now
            enter(go, ai, tuning, position, now, forced = forced != null)
            if (now != before) events.publish(AiStateChanged(go, before, now))
        }
        act(go, ai, tuning, position, attack, dt)
        ai.targetName = ai.target?.name.orEmpty()
        ai.lastKnownPosition[0] = brain.lastKnown.x
        ai.lastKnownPosition[1] = brain.lastKnown.y
        ai.lastKnownPosition[2] = brain.lastKnown.z
    }

    private fun period(ai: AiComponent) = 1f / ai.perceptionHz.coerceAtLeast(0.1f)

    /** The merged tuning; merged again when the profile changes, or on [refresh] (each sight check: inspector edits). */
    private fun tuningOf(ai: AiComponent, refresh: Boolean): AiProfile {
        val brain = ai.brain
        val version = AiProfiles.version(ai.tuningAsset)
        if (refresh || brain.tuningFrom != ai.tuningAsset || brain.tuningVersion != version) {
            val profile = ai.tuningAsset.takeIf { it.isNotBlank() }?.let { guid -> assetPaths()?.let { AiProfiles.get(guid, it) } }
            brain.tuning = AiTuning.resolve(profile, ai.tuning)
            brain.tuningFrom = ai.tuningAsset
            brain.tuningVersion = version
        }
        return brain.tuning
    }

    private fun look(go: GameObject, ai: AiComponent, tuning: AiProfile, position: Vector3f) {
        val q = queries() ?: return
        val eye = Vector3f(position).add(0f, tuning.eyeHeight, 0f)
        val yaw = yawOf(go)
        val own = CharacterBodies.of(go)
        fun sees(other: GameObject): Boolean {
            val feet = CharacterBodies.positionOf(other)
            return AiPerception.sees(q, eye, yaw, tuning, other, chestOf(other, feet), headOf(other, feet), own)
        }
        val current = ai.target
        if (current != null && sees(current)) {
            ai.seesTarget = true
            remember(ai, current)
            return
        }
        var best: GameObject? = null
        var bestDistance = Float.MAX_VALUE
        living.forEach { other ->
            if (other === go || other === current || !alive(other) || !Factions.hostile(go, other)) return@forEach
            val d = CharacterBodies.positionOf(other).distanceSquared(position)
            if (d < bestDistance && d <= tuning.sightRange * tuning.sightRange && sees(other)) {
                best = other
                bestDistance = d
            }
        }
        val seen = best
        ai.seesTarget = seen != null
        if (seen != null) {
            ai.target = seen
            remember(ai, seen)
            events.publish(AiTargetSpotted(go, seen))
        }
    }

    private fun hear(go: GameObject, tuning: AiProfile, position: Vector3f): Vector3f? = noises
        .filter { it.source !== go && !Factions.allied(go, it.source) && AiPerception.hears(position, it.position, it.loudness, tuning) }
        .minByOrNull { it.position.distanceSquared(position) }?.position

    private fun remember(ai: AiComponent, target: GameObject) {
        ai.brain.lastKnown.set(CharacterBodies.positionOf(target))
        ai.brain.hasLastKnown = true
        ai.brain.lostFor = 0f
    }

    private fun forget(ai: AiComponent) {
        ai.target = null
        ai.seesTarget = false
        ai.brain.lostFor = Float.POSITIVE_INFINITY
    }

    /** [forced]: asked for from outside the brain (`AiComponent.forceState`), which never spends its one flee. */
    private fun enter(go: GameObject, ai: AiComponent, tuning: AiProfile, position: Vector3f, state: AiState, forced: Boolean) {
        val brain = ai.brain
        when (state) {
            AiState.ALERT -> alertAllies(go, ai, tuning, position)
            AiState.CHASE -> brain.hasNoise = false
            AiState.ATTACK -> {
                brain.hasNoise = false
                brain.shotsLeft = tuning.burstShots.coerceAtLeast(1)
                brain.burstPauseLeft = 0f
                brain.aimingTime = 0f
                brain.strafeIn = 0f
            }
            AiState.FLEE -> {
                if (!forced) brain.fled = true
                val threat = ai.target?.let { CharacterBodies.positionOf(it) } ?: brain.lastKnown.takeIf { brain.hasLastKnown }
                val grid = navigation.navigationAt(position)
                brain.fleeTo.set(if (grid != null && threat != null) AiFlee.point(grid, position, threat, FLEE_RADIUS) else position)
            }
            AiState.PATROL -> brain.patrolWait = 0f
            AiState.IDLE, AiState.INVESTIGATE, AiState.DEAD -> Unit
        }
    }

    private fun alertAllies(go: GameObject, ai: AiComponent, tuning: AiProfile, position: Vector3f) {
        val target = ai.target ?: return
        if (tuning.alertAllies <= 0f) return
        ais.forEach { other ->
            if (other === go || !Factions.allied(go, other)) return@forEach
            val ally = other.getComponent<AiComponent>() ?: return@forEach
            if (ally.target != null || ally.state == AiState.DEAD) return@forEach
            if (CharacterBodies.positionOf(other).distance(position) <= tuning.alertAllies) ally.alert(target)
        }
    }

    private fun act(go: GameObject, ai: AiComponent, tuning: AiProfile, position: Vector3f, attack: Pair<GameObject, AttackComponent>?, dt: Float) {
        val brain = ai.brain
        val agent = go.getComponent<NavAgentComponent>()?.takeIf { it.enabled }
        val controller = go.getComponent<PlayerController>()
        if (ai.state != AiState.ATTACK) aim(controller, Float.NaN, Float.NaN)
        animationOf(go)?.setBool(CombatAnimation.AIM, ai.state == AiState.ATTACK && attack?.second?.kind == AttackKind.RANGED)
        when (ai.state) {
            AiState.IDLE -> agent?.stop()
            AiState.PATROL -> patrol(ai, tuning, position, agent, dt)
            AiState.ALERT -> {
                agent?.stop()
                if (brain.hasLastKnown) aim(controller, AiPerception.headingTo(position, brain.lastKnown), Float.NaN)
            }
            AiState.INVESTIGATE -> when {
                brain.hasNoise -> agent?.setDestination(brain.noise, run = false)
                brain.hasLastKnown -> agent?.setDestination(brain.lastKnown, run = false)
                else -> agent?.stop()
            }
            AiState.CHASE -> if (brain.hasLastKnown) agent?.setDestination(brain.lastKnown, run = true) else agent?.stop()
            AiState.ATTACK -> fight(go, ai, tuning, position, agent, controller, attack, dt)
            AiState.FLEE -> agent?.setDestination(brain.fleeTo, run = true)
            AiState.DEAD -> Unit
        }
    }

    private fun fight(
        go: GameObject, ai: AiComponent, tuning: AiProfile, position: Vector3f, agent: NavAgentComponent?,
        controller: PlayerController?, attack: Pair<GameObject, AttackComponent>?, dt: Float,
    ) {
        val brain = ai.brain
        val target = ai.target ?: return
        val feet = CharacterBodies.positionOf(target)
        val distance = flat(position, feet)
        val away = Vector3f(position).sub(feet).setComponent(1, 0f).let { if (it.lengthSquared() < 1e-6f) it.set(0f, 0f, 1f) else it.normalize() }
        val ranged = attack?.second?.kind == AttackKind.RANGED
        when {
            ranged && tuning.preferredRange > 0f && distance < tuning.preferredRange * BACK_OFF ->
                agent?.setDestination(Vector3f(away).mul(tuning.preferredRange - distance).add(position), run = false)
            ranged && tuning.strafe -> {
                brain.strafeIn -= dt
                if (brain.strafeIn <= 0f) {
                    brain.strafeIn = STRAFE_INTERVAL
                    brain.strafeSide = -brain.strafeSide
                    agent?.setDestination(Vector3f(away.z, 0f, -away.x).mul(STRAFE_STEP * brain.strafeSide).add(position), run = false)
                }
            }
            else -> agent?.stop()
        }
        val (owner, a) = attack ?: return
        val origin = Vector3f(position).add(0f, a.height, 0f)
        val yaw = AiPerception.headingTo(position, feet)
        val pitch = if (a.kind == AttackKind.RANGED) AiPerception.pitchTo(origin, chestOf(target, feet)) else Float.NaN
        aim(controller, yaw, pitch)
        brain.aimingTime += dt
        if (a.kind != AttackKind.RANGED) {
            if (combat.fire(owner, a)) animationOf(go)?.trigger(CombatAnimation.MELEE)
            return
        }
        if (brain.burstPauseLeft > 0f) {
            brain.burstPauseLeft -= dt
            return
        }
        if (a.cooldownLeft > 0f) return
        val error = tuning.aimError * (1f + (1f - brain.aimingTime / AIM_SETTLE_TIME).coerceAtLeast(0f))
        aim(controller, yaw + Math.toRadians(spread(error).toDouble()).toFloat(), pitch + spread(error))
        val fired = combat.fire(owner, a)
        aim(controller, yaw, pitch)
        if (!fired) return
        animationOf(go)?.trigger(CombatAnimation.FIRE)
        brain.shotsLeft--
        if (brain.shotsLeft <= 0) {
            brain.shotsLeft = tuning.burstShots.coerceAtLeast(1)
            brain.burstPauseLeft = tuning.burstPause
        }
    }

    private fun spread(degrees: Float): Float = if (degrees <= 0f) 0f else (random.nextFloat() * 2f - 1f) * degrees

    private fun aim(controller: PlayerController?, yaw: Float, pitch: Float) {
        controller ?: return
        controller.aimYaw = yaw
        controller.aimPitch = pitch
    }

    private fun patrol(ai: AiComponent, tuning: AiProfile, position: Vector3f, agent: NavAgentComponent?, dt: Float) {
        agent ?: return
        val brain = ai.brain
        val points = routePoints(routeOf(ai, tuning))
        if (points.isEmpty() && tuning.wanderRadius <= 0f) return agent.stop()
        if (brain.patrolIndex < 0) {
            brain.patrolIndex = if (points.isEmpty()) 0 else points.indices.minBy { points[it].distanceSquared(position) }
            if (points.isEmpty()) wanderPoint(ai, tuning)
        }
        val goal = if (points.isEmpty()) brain.patrolPoint else points[brain.patrolIndex.coerceIn(0, points.lastIndex)]
        agent.setDestination(goal, run = false)
        if (!agent.arrived && agent.status != NavAgentStatus.UNREACHABLE) return
        brain.patrolWait += dt
        if (brain.patrolWait < tuning.idleTime) return
        brain.patrolWait = 0f
        if (points.isEmpty()) {
            wanderPoint(ai, tuning)
        } else {
            val (next, direction) = AiPatrol.next(tuning.patrolMode, points.size, brain.patrolIndex, brain.patrolDirection, random)
            brain.patrolIndex = next
            brain.patrolDirection = direction
        }
    }

    private fun wanderPoint(ai: AiComponent, tuning: AiProfile) {
        val brain = ai.brain
        val angle = random.nextFloat() * 2f * Math.PI.toFloat()
        val r = tuning.wanderRadius * sqrt(random.nextFloat())
        brain.patrolPoint.set(brain.home.x + sin(angle) * r, brain.home.y, brain.home.z + cos(angle) * r)
        navigation.navigationAt(brain.home)?.let { grid ->
            val span = grid.nearestSpan(brain.patrolPoint, tuning.wanderRadius)
            if (span >= 0) grid.center(span, brain.patrolPoint)
        }
    }

    private fun routeOf(ai: AiComponent, tuning: AiProfile): GameObject? {
        val brain = ai.brain
        if (brain.routeName != tuning.patrolRoute) {
            brain.routeName = tuning.patrolRoute
            brain.route = tuning.patrolRoute.takeIf { it.isNotBlank() }?.let { scene.findFirstByName(it) }
        }
        return brain.route?.takeIf { it.children.isNotEmpty() }
    }

    private fun routePoints(route: GameObject?): List<Vector3f> =
        route?.children?.mapNotNull { it.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) }.orEmpty()

    private fun attackFor(go: GameObject, position: Vector3f, target: GameObject): Pair<GameObject, AttackComponent>? {
        val distance = flat(position, CharacterBodies.positionOf(target))
        var best: Pair<GameObject, AttackComponent>? = null
        fun visit(owner: GameObject) {
            owner.getComponent<AttackComponent>()?.takeIf { it.enabled && it.kind != AttackKind.AREA && distance <= it.range }?.let { a ->
                if (best == null || (a.kind == AttackKind.MELEE && best!!.second.kind != AttackKind.MELEE)) best = owner to a
            }
            owner.children.forEach(::visit)
        }
        visit(go)
        return best
    }

    private fun dead(go: GameObject, ai: AiComponent, dt: Float) {
        if (ai.state != AiState.DEAD) {
            val before = ai.state
            ai.state = AiState.DEAD
            ai.stateTime = 0f
            forget(ai)
            go.getComponent<NavAgentComponent>()?.stop()
            go.getComponent<PlayerController>()?.let {
                aim(it, Float.NaN, Float.NaN)
                it.enabled = false
            }
            val ragdoll = go.getComponent<RagdollComponent>()?.takeIf { it.enabled }
            if (ragdoll != null) {
                ragdoll.state = RagdollState.RAGDOLL
            } else {
                animationOf(go)?.let {
                    it.setBool(CombatAnimation.AIM, false)
                    it.request(CharacterMotion(DEATH_STATE, animation = CombatAnimation.DEATH))
                }
            }
            events.publish(AiStateChanged(go, before, AiState.DEAD))
        } else {
            ai.stateTime += dt
        }
        ai.brain.deadFor += dt
        if (ai.removeAfterDeath >= 0f && ai.brain.deadFor >= ai.removeAfterDeath && go !in removals) removals += go
    }

    /** Null for a character that does not animate; added beside an [Animator] (as `LocomotionSystem` does). */
    private fun animationOf(go: GameObject): CharacterAnimationComponent? =
        go.getComponent<CharacterAnimationComponent>()?.takeIf { it.enabled } ?: go.getComponent<Animator>()?.let { characterAnimationOf(go) }

    private fun alive(go: GameObject): Boolean =
        !go.isDead && go.parent != null && go.getComponent<HealthComponent>()?.dead != true

    private fun yawOf(go: GameObject): Float {
        val transform = go.getComponent<Transform>() ?: return 0f
        val forward = if (go.parent == null || go.parent is Scene) {
            val r = transform.rotation
            Quaternionf().rotationXYZ(Math.toRadians(r.x.toDouble()).toFloat(), Math.toRadians(r.y.toDouble()).toFloat(), Math.toRadians(r.z.toDouble()).toFloat())
                .transform(Vector3f(0f, 0f, 1f))
        } else {
            transform.worldMatrix.transformDirection(Vector3f(0f, 0f, 1f))
        }
        return atan2(forward.x, forward.z)
    }

    private fun draw() {
        val lines = debugLines ?: return
        ais.forEach { go ->
            val ai = go.getComponent<AiComponent>()?.takeIf { it.enabled && it.debugDraw } ?: return@forEach
            val tuning = if (scene.isRunning) ai.brain.tuning else AiTuning.resolve(
                ai.tuningAsset.takeIf { it.isNotBlank() }?.let { guid -> assetPaths()?.let { AiProfiles.get(guid, it) } }, ai.tuning,
            )
            val position = CharacterBodies.positionOf(go)
            val eye = Vector3f(position).add(0f, tuning.eyeHeight, 0f)
            val target = ai.target?.let { chestOf(it, CharacterBodies.positionOf(it)) }
            val route = routePoints(tuning.patrolRoute.takeIf { it.isNotBlank() }?.let { scene.findFirstByName(it) })
            AiDebugDraw.ai(eye, yawOf(go), tuning, ai.seesTarget, target, ai.brain.lastKnown.takeIf { ai.brain.hasLastKnown }, route, lines)
        }
    }

    private fun flat(a: Vector3f, b: Vector3f): Float {
        val dx = a.x - b.x
        val dz = a.z - b.z
        return sqrt(dx * dx + dz * dz)
    }

    private fun heightOf(go: GameObject): Float =
        go.getComponent<CharacterBody3D>()?.let { it.height + 2f * it.radius } ?: DEFAULT_BODY_HEIGHT

    private fun chestOf(go: GameObject, feet: Vector3f) = Vector3f(feet).add(0f, heightOf(go) * CHEST, 0f)

    private fun headOf(go: GameObject, feet: Vector3f) = Vector3f(feet).add(0f, heightOf(go) * HEAD, 0f)
}

/** The base state requested when the AI dies without a ragdoll; it plays [CombatAnimation.DEATH]. */
private const val DEATH_STATE = "DEATH"

/** How far a fleeing AI looks for a place away from the threat (m). */
private const val FLEE_RADIUS = 15f

private const val STRAFE_INTERVAL = 1.5f

private const val STRAFE_STEP = 2.5f

/** A ranged AI closer than this share of its preferred range backs off. */
private const val BACK_OFF = 0.75f

/** Seconds of aiming over which the extra aim error shrinks to the profile's `aimError`. */
private const val AIM_SETTLE_TIME = 2f

private const val DEFAULT_BODY_HEIGHT = 1.8f

private const val CHEST = 0.7f

private const val HEAD = 0.92f
