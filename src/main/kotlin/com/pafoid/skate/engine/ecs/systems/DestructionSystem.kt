package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.components.ScatterItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import com.pafoid.skate.engine.assets.cpumesh.CpuMesh
import com.pafoid.skate.engine.assets.cpumesh.ModelCpuMeshes
import com.pafoid.skate.engine.ecs.random.RandomService
import com.pafoid.skate.engine.physics3d.destruction.DestructionSettings
import com.pafoid.skate.engine.physics3d.destruction.RuntimeFractureService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.FractureSource
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.physics3d.destruction.DebrisSpawner
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.ShatterRequest
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.events.Collision
import com.pafoid.skate.engine.events.DamagedEvent
import com.pafoid.skate.engine.events.DiedEvent
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.events.DestructibleDamaged
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.destruction.DAMAGE_TYPE_EXPLOSION
import com.pafoid.skate.engine.physics3d.destruction.DAMAGE_TYPE_IMPACT
import com.pafoid.skate.engine.physics3d.destruction.DestructionService
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.physics3d.destruction.explosionFalloff
import com.pafoid.skate.engine.utils.toDegreesF
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.IdentityHashMap

/**
 * Damage and breaking of [DestructibleComponent] props (PHY-29 slice 29a, `docs/design/PHY-29.md` §5). Runs in the
 * fixed step right after [PhysicsSystem]:
 *
 * 1. `Collision` events from that step become impact damage, `max(0, J − impactThreshold) × impactDamagePerNs`, using
 *    only the largest impulse each prop got this step. Both sides of a contact can be destructible.
 * 2. Damage lowers `integrity` and publishes [DestructibleDamaged]; at 0 the prop is queued to break. Calls to
 *    [damage] and [breakNow] (scripts, weapons) do the same at once.
 * 3. At most [MAX_BREAKS_PER_STEP] queued props break per step, oldest first, so a chain reaction never spikes a frame.
 *    A queued prop can't be damaged or queued again.
 *
 * Breaking sets `broken`, publishes [Fractured] while the prop is still in the scene, then [DestructionMode.REMOVE]
 * destroys it and [DestructionMode.SWAP] puts [prefabs]`(brokenPrefab)` in its place (same parent, sibling index and
 * Transform, or the body's current pose for a simulated prop); the broken version gets the original body's velocities once its own body exists. [DestructionMode.SHATTER]
 * (slice 29c) hands the prop's `.skfracture` pieces to [debris] (`DebrisSystem`). A swap whose prefab is missing, and a
 * shatter without debris system, fracture data or mesh parts (or with runtime fracture, slice 29o), break like a
 * removal, and [Fractured.mode] says so.
 *
 * A destructible with a `HealthComponent` (§5.3, slice 29g) leaves `integrity` alone: its impact, explosion and script
 * damage are published as [HitEvent]s (attacker: the other body's object for impacts), `HealthSystem` applies them
 * with resistances, and the prop breaks on its [DiedEvent]; each [DamagedEvent] is reported as [DestructibleDamaged]
 * too, for crack sounds. A [HitEvent] from a weapon or script on a destructible without health lowers its integrity.
 *
 * [explode] (slice 29d) finds bodies through [queries] (`PhysicsSystem.queries`), damages destructibles and pushes
 * dynamic bodies and characters. A prop with an explosion (`explosionRadius` and damage or impulse, PHY-56) calls it
 * from its centre as it breaks; [showBroken] and loads never do.
 *
 * Broken state (§9, PHY-55): a destructible that is `broken` but was not broken by this system (a loaded scene or
 * save, a scatter item streamed back in with its recorded state, [showBroken]) is shown broken at the next running
 * step, without debris or events: SHATTER remains, the SWAP prefab, or nothing. A broken prop's marker takes its
 * remains (and a scatter item's swapped-in prefab) with it when it leaves the scene. As a [SaveParticipant] it saves
 * the broken and damaged props of its scene by GUID; scatter items are saved by their terrain instead (they keep a
 * marker, so their chunk records them as `CHANGED`).
 */
class DestructionSystem(
    private val eventSystem: EventSystem? = null,
    private val prefabs: (String) -> GameObject? = { null },
    private val warn: (String) -> Unit = {},
    private val queries: () -> ScenePhysicsQueries? = { null },
    /** Spawns SHATTER pieces (the scene's `DebrisSystem`); null breaks SHATTER props like REMOVE. */
    private val debris: DebrisSpawner? = null,
    /** `.skfracture` data by reference. */
    private val fractures: (String) -> FractureData? = { FractureAssets.get(it) },
    /** Models by GUID or path, for a fractured model the prop doesn't render itself. */
    private val models: (String) -> `3dModel`? = { null },
    /** Limits of runtime breaks and re-fracture (§6.4.6). */
    private val settings: () -> DestructionSettings = { DestructionSettings() },
    /** Runs runtime fractures on workers and caches them (§6.4.3). */
    fractureService: RuntimeFractureService = RuntimeFractureService(settings),
    /** Models' CPU meshes by reference, for runtime fracture (AST-63). */
    cpuMeshes: (String) -> CpuMesh? = { ModelCpuMeshes.get(it) },
) : System(priority = ExecutionPriority.EARLY), DestructionService, SaveParticipant {

    override val phase = SystemPhase.FIXED_UPDATE
    override val runsAfter = listOf(PhysicsSystem::class)

    /** The largest impact a prop got during the current physics step ([DestructionRuntime] in §4.2). */
    private class Impact(var impulse: Float, val point: Vector3f, var attacker: GameObject?)

    /** The last hit on a health prop: where its break or crack happens, and the impulse its `Fractured` reports. */
    private class LastHit(val point: Vector3f, var type: String, var impulse: Float)

    private class PendingBreak(val target: GameObject, val point: Vector3f, val impulse: Float, val excess: Float, val seed: Long?)

    /** Velocities a swapped-in broken prefab gets once [PhysicsSystem] has created its body. */
    private class Inherited(val linear: Vector3f, val angular: Vector3f, var stepsLeft: Int)

    private val impacts = IdentityHashMap<GameObject, Impact>()
    private val queue = ArrayDeque<PendingBreak>()
    private val queued = IdentityHashMap<GameObject, Unit>()
    private val inherited = IdentityHashMap<GameObject, Inherited>()
    private val lastHits = IdentityHashMap<GameObject, LastHit>()
    /** Each destructible's integrity when first seen: its maximum, for piece counts and piece toughness (§6.4.3). */
    private val maxIntegrity = IdentityHashMap<DestructibleComponent, Float>()
    /** Broken destructibles this system has shown broken, with their object (a marker, or gone). */
    private val shown = IdentityHashMap<DestructibleComponent, GameObject>()
    /** A scatter item's marker → the broken prefab swapped in beside it (PHY-55). */
    private val companions = IdentityHashMap<GameObject, GameObject>()
    /** Broken props saved by GUID ([write]); their components keep the break state after the object is gone. */
    private val brokenProps = LinkedHashMap<String, DestructibleComponent>()
    private val destructibles = query(DestructibleComponent::class)
    private var scannedVersion = -1L
    private var initialized = false
    /** A save read by [read], applied at the next running step. */
    private var pendingSave: SaveGame? = null

    private val breaker = RuntimeBreaker(
        object : RuntimeBreaker.Host {
            override val scene: Scene get() = this@DestructionSystem.scene
            override val debris: DebrisSpawner? get() = this@DestructionSystem.debris
            override fun queries() = this@DestructionSystem.queries()
            override fun seed(stream: String) = (randomService ?: RandomService()).stream(stream).nextLong()
            override fun warnOnce(key: String, message: String) = this@DestructionSystem.warnOnce(key, message)
            override fun publish(event: Fractured) { eventSystem?.publish(event) }
            override fun remove(target: GameObject) = removeTarget(target)
        },
        fractureService, settings, cpuMeshes,
    )

    /** Runtime breaks waiting for their pieces (tests, stats). */
    val runtimeBreaksWaiting: Int get() = breaker.waitingCount

    /** The prop whose [HitEvent] this system is publishing (its [LastHit] is already recorded). */
    private var publishingHitOn: GameObject? = null
    private val warnedPrefabs = HashSet<String>()
    private val rotation = Quaternionf()
    private val euler = Vector3f()

    /** Props waiting to break (tests, stats). */
    val queuedBreaks: Int get() = queue.size

    init {
        eventSystem?.subscribe<Collision> { onCollision(it) }
        eventSystem?.subscribe<HitEvent> { onHit(it) }
        eventSystem?.subscribe<DamagedEvent> { onDamaged(it) }
        eventSystem?.subscribe<DiedEvent> { onDied(it) }
    }

    override fun init(scene: Scene) {
        super.init(scene)
        impacts.clear()
        queue.clear()
        queued.clear()
        inherited.clear()
        lastHits.clear()
        maxIntegrity.clear()
        shown.clear()
        companions.clear()
        brokenProps.clear()
        breaker.reset()
        scannedVersion = -1L
        initialized = true
    }

    private fun onCollision(event: Collision) {
        if (!scene.isRunning || !event.impulse.isFinite() || event.impulse <= 0f) return
        val self = event.self
        if (destructibleOf(self) == null || self in queued) return
        val impact = impacts[self]
        if (impact == null) {
            impacts[self] = Impact(event.impulse, Vector3f(event.contactPoint), event.other)
        } else if (event.impulse > impact.impulse) {
            impact.impulse = event.impulse
            impact.point.set(event.contactPoint)
            impact.attacker = event.other
        }
    }

    override fun fixedUpdate(fixedDt: Float) {
        if (!scene.isRunning) {
            impacts.clear()
            return
        }
        applyInheritedVelocities()
        if (impacts.isNotEmpty()) {
            for ((target, impact) in impacts) {
                val destructible = destructibleOf(target) ?: continue
                if (target in queued) continue
                if (healthOf(target)?.dead == true) continue
                val amount = destructible.impactDamage(impact.impulse)
                if (amount > 0f) applyDamage(target, destructible, amount, impact.point, DAMAGE_TYPE_IMPACT, impact.impulse, impact.attacker)
            }
            impacts.clear()
        }
        dropLeftMarkers()
        pendingSave?.let {
            pendingSave = null
            applySave(it)
        }
        showUnshownBroken()
        var breaks = 0
        while (breaks < MAX_BREAKS_PER_STEP && queue.isNotEmpty()) {
            val pending = queue.removeFirst()
            queued.remove(pending.target)
            if (breakProp(pending)) breaks++
        }
        breaker.step()
    }

    private fun maxIntegrityOf(d: DestructibleComponent): Float = maxIntegrity.getOrPut(d) { d.integrity.coerceAtLeast(1f) }

    /** Takes [target] out for good: a debris piece goes back to its pool, anything else is destroyed. */
    private fun removeTarget(target: GameObject) {
        if (debris?.release(target) == true) return
        target.parent?.removeChild(target)
        target.destroy()
    }

    /** Shows broken destructibles nobody showed yet (§9): checked again whenever the ECS structure changes. */
    private fun showUnshownBroken() {
        if (scannedVersion == EcsChanges.version) return
        val found = ArrayList<GameObject>()
        destructibles.forEach { go ->
            val d = go.getComponent<DestructibleComponent>()
            if (d != null && d.enabled && d.broken && d !in shown && go !in queued) found += go
        }
        for (go in found) {
            val d = go.getComponent<DestructibleComponent>() ?: continue
            if (!go.isDead && isInScene(go)) restore(go, d)
        }
        scannedVersion = EcsChanges.version
    }

    /** A marker that left the scene (streamed out, destroyed) takes its remains and swapped-in prefab with it. */
    private fun dropLeftMarkers() {
        if (shown.isEmpty()) return
        // Copied out: an IdentityHashMap entry forgets its key once removed
        val gone = shown.entries.filter { (_, go) -> go.isDead || !isInScene(go) }.map { it.key to it.value }
        for ((d, go) in gone) {
            shown.remove(d)
            debris?.releaseRemainsOf(go)
            companions.remove(go)?.let { companion ->
                companion.parent?.removeChild(companion)
                companion.destroy()
            }
        }
    }

    override fun showBroken(target: GameObject, seed: Long?, localPoint: Vector3f?): Boolean {
        if (target in queued) return false
        val d = destructibleOf(target) ?: return false
        if (seed != null) d.fractureSeed = seed
        if (localPoint != null) d.fracturePoint.set(localPoint)
        restore(target, d)
        return true
    }

    /** Shows [target] broken without debris, events or inherited velocities (§9): its remains, its broken prefab or nothing. */
    private fun restore(target: GameObject, d: DestructibleComponent) {
        maxIntegrityOf(d)
        d.broken = true
        d.integrity = 0f
        shown[d] = target
        remember(target, d)
        val parent = target.parent ?: return
        when {
            debris?.pieceOf(target) != null || d.fractureDepth > 0 -> removeTarget(target)
            breaker.handles(target, d) -> breaker.restore(target, parent, d)
            d.mode == DestructionMode.SHATTER -> {
                val request = shatterRequest(target, parent, d, positionOf(target), anchoredOnly = true)
                if (request != null && request.fracture.pieces.any { it.anchored }) {
                    RuntimeBreaker.makeMarker(target)
                    debris?.shatter(request)
                } else {
                    removeTarget(target)
                }
            }
            d.mode == DestructionMode.SWAP -> {
                val replacement = instantiateBroken(d.brokenPrefab)
                if (replacement == null) removeTarget(target) else swapIn(target, parent, replacement, parent.children.indexOf(target), null)
            }
            else -> removeTarget(target)
        }
    }

    /** Remembers [target]'s break for saves: props of the scene, not debris pieces or scatter items. */
    private fun remember(target: GameObject, d: DestructibleComponent) {
        if (d.fractureDepth == 0 && debris?.pieceOf(target) == null && target.getComponent<ScatterItem>() == null) brokenProps[target.guid] = d
    }

    private fun isScatterItem(go: GameObject): Boolean = go.getComponent<ScatterItem>()?.isRecording == true

    /**
     * Puts [replacement] at [target]'s place (Transform, or [body]'s current pose for a simulated top-level prop) and
     * takes [target] out; a scatter item stays as a marker instead, so its chunk records it `CHANGED` (PHY-55).
     */
    private fun swapIn(target: GameObject, parent: GameObject, replacement: GameObject, index: Int, body: RigidBody3D?) {
        val from = target.getComponent<Transform>()
        val to = replacement.getComponent<Transform>()
        if (from != null && to != null) {
            to.translation.set(from.translation)
            to.rotation.set(from.rotation)
            to.scale.set(from.scale)
            // A simulated prop's Transform is last frame's interpolated pose; its body has the current one
            body?.rawBody?.takeIf { parent === scene }?.let { handle ->
                handle.getLocation(to.translation)
                handle.getRotation(rotation).getEulerAnglesXYZ(euler)
                to.rotation.set(euler.x.toDegreesF(), euler.y.toDegreesF(), euler.z.toDegreesF())
            }
        }
        // A broken prefab that is itself broken is shown as it is, never swapped again
        fun visit(go: GameObject) {
            go.getComponent<DestructibleComponent>()?.takeIf { it.broken }?.let { shown[it] = go }
            go.children.forEach(::visit)
        }
        visit(replacement)
        if (isScatterItem(target)) {
            RuntimeBreaker.makeMarker(target)
            replacement.isRuntimeOnly = true
            companions[target] = replacement
        } else {
            removeTarget(target)
        }
        parent.addChild(replacement, index.coerceIn(0, parent.children.size))
    }

    override fun damage(target: GameObject, amount: Float, point: Vector3f, type: String): Boolean {
        if (!amount.isFinite() || amount <= 0f || target in queued) return false
        val destructible = destructibleOf(target) ?: return false
        if (healthOf(target)?.dead == true) return false
        applyDamage(target, destructible, amount, point, type, impulse = 0f, attacker = null)
        return true
    }

    override fun breakNow(target: GameObject, point: Vector3f, impulse: Float, seed: Long?): Boolean {
        if (target in queued) return false
        val destructible = destructibleOf(target) ?: return false
        maxIntegrityOf(destructible)
        destructible.integrity = 0f
        enqueue(target, point, impulse.takeIf { it.isFinite() && it > 0f } ?: 0f, seed = seed)
        // A health prop dies with it, once, so gameplay (score, loot) hears of it like any death
        healthOf(target)?.takeIf { !it.dead }?.let { health ->
            health.current = 0f
            health.dead = true
            eventSystem?.publish(DiedEvent(target, null))
        }
        return true
    }

    /** A weapon's or script's hit: lowers a health-less destructible's integrity (health props are `HealthSystem`'s). */
    private fun onHit(hit: HitEvent) {
        val target = hit.target
        if (target in queued) return
        val destructible = destructibleOf(target) ?: return
        if (healthOf(target) != null) {
            if (target === publishingHitOn) return
            // A weapon's or script's hit: the point of its crack and break (if seen before HealthSystem's death)
            val last = lastHits.getOrPut(target) { LastHit(Vector3f(hit.point), hit.type, 0f) }
            last.point.set(hit.point)
            last.type = hit.type
            last.impulse = 0f
            return
        }
        if (!hit.amount.isFinite() || hit.amount <= 0f) return
        applyDamage(target, destructible, hit.amount, hit.point, hit.type, impulse = 0f, attacker = hit.attacker)
    }

    private fun onDamaged(event: DamagedEvent) {
        val target = event.target
        if (destructibleOf(target) == null || healthOf(target) == null) return
        val last = lastHits[target]
        eventSystem?.publish(
            DestructibleDamaged(target, event.applied, event.remaining, Vector3f(last?.point ?: positionOf(target)), last?.type ?: DEFAULT_HIT_TYPE),
        )
    }

    private fun onDied(event: DiedEvent) {
        val target = event.target
        if (target in queued) return
        val destructible = destructibleOf(target) ?: return
        if (healthOf(target) == null) return
        val last = lastHits.remove(target)
        maxIntegrityOf(destructible)
        destructible.integrity = 0f
        enqueue(target, last?.point ?: positionOf(target), last?.impulse ?: 0f)
    }

    private fun healthOf(go: GameObject): HealthComponent? = go.getComponent<HealthComponent>()?.takeIf { it.enabled }

    private fun positionOf(go: GameObject): Vector3f =
        if (go.getComponent<Transform>() != null) Vector3f(WorldPose.of(go).position) else Vector3f()

    override fun explode(
        position: Vector3f,
        radius: Float,
        damage: Float,
        impulse: Float,
        type: String,
        layerMask: Int,
    ): List<GameObject> {
        if (!radius.isFinite() || radius <= 0f || !damage.isFinite() || damage < 0f || !impulse.isFinite() || impulse < 0f) {
            return emptyList()
        }
        val physics = queries() ?: return emptyList()
        val affected = ArrayList<GameObject>()
        val origin = Vector3f()
        for (go in physics.overlap(ColliderShape.Capsule(radius, 0f, SPHERE_AXIS), position, layerMask = layerMask)) {
            val body = go.getComponent<RigidBody3D>() ?: go.getComponent<CharacterBody3D>()
            originOf(go, body, origin)
            val share = explosionFalloff(origin.distance(position), radius)
            if (share <= 0f) continue
            var hit = false
            if (impulse > 0f && body != null && isPushable(body)) {
                val away = Vector3f(origin).sub(position)
                if (away.lengthSquared() < MIN_PUSH_DISTANCE_SQ) away.set(0f, 1f, 0f) else away.normalize()
                body.applyImpulse(away.mul(impulse * share))
                hit = true
            }
            if (damage > 0f && damage(go, damage * share, origin, type)) hit = true
            if (hit) affected += go
        }
        return affected
    }

    /** Where an explosion measures [go] from: its body's current position, else its Transform's world position. */
    private fun originOf(go: GameObject, body: IPhysicsBody3D?, out: Vector3f): Vector3f {
        val handle = (body as? RigidBody3D)?.rawBody
        return when {
            handle != null -> handle.getLocation(out)
            body is CharacterBody3D -> out.set(body.getWorldPosition())
            else -> out.set(positionOf(go))
        }
    }

    private fun isPushable(body: IPhysicsBody3D): Boolean = when (body) {
        is RigidBody3D -> body.rawBody != null && body.bodyType == BodyType.Dynamic && body.mass > 0f && !body.isTrigger
        is CharacterBody3D -> body.rawCharacter != null
        else -> false
    }

    private fun applyDamage(
        target: GameObject,
        destructible: DestructibleComponent,
        amount: Float,
        point: Vector3f,
        type: String,
        impulse: Float,
        attacker: GameObject?,
    ) {
        val events = eventSystem
        if (events != null && healthOf(target) != null) {
            // Health is the only source of truth: HealthSystem applies the hit and the break follows its DiedEvent
            val last = lastHits.getOrPut(target) { LastHit(Vector3f(point), type, impulse) }
            last.point.set(point)
            last.type = type
            last.impulse = impulse
            publishingHitOn = target
            try {
                events.publish(HitEvent(attacker, target, amount, type, Vector3f(point)))
            } finally {
                publishingHitOn = null
            }
            return
        }
        maxIntegrityOf(destructible)
        val before = destructible.integrity
        destructible.integrity = (before - amount).coerceAtLeast(0f)
        eventSystem?.publish(DestructibleDamaged(target, amount, destructible.integrity, Vector3f(point), type))
        if (destructible.integrity <= 0f) enqueue(target, point, impulse, excess = amount - before)
    }

    private fun enqueue(target: GameObject, point: Vector3f, impulse: Float, excess: Float = 0f, seed: Long? = null) {
        if (queued.put(target, Unit) == null) queue.addLast(PendingBreak(target, Vector3f(point), impulse, excess, seed))
    }

    /** A live, unbroken, enabled destructible in this scene, or null. */
    private fun destructibleOf(go: GameObject): DestructibleComponent? {
        if (go.isDead) return null
        val destructible = go.getComponent<DestructibleComponent>() ?: return null
        if (!destructible.enabled || destructible.broken || !isInScene(go)) return null
        return destructible
    }

    private fun isInScene(go: GameObject): Boolean {
        var node: GameObject? = go.parent
        while (node != null) {
            if (node === scene) return true
            node = node.parent
        }
        return false
    }

    /** Breaks [pending]'s prop; false when it went away or broke some other way while queued. */
    private fun breakProp(pending: PendingBreak): Boolean {
        val target = pending.target
        val destructible = destructibleOf(target) ?: return false
        val parent = target.parent ?: return false
        destructible.broken = true
        shown[destructible] = target
        remember(target, destructible)
        // An explosive prop goes off from where it was, whatever is left of it (PHY-56)
        val center = if (destructible.explodes) originOf(target, target.getComponent<RigidBody3D>(), Vector3f()) else null
        breakApart(pending, target, destructible, parent)
        center?.let { explodeOnBreak(it, destructible) }
        return true
    }

    /**
     * The explosion of an explosive prop that just broke (PHY-56): [explode] at its [center]. Neighbours it breaks
     * are queued like any break, so a chain of barrels goes off a few per step.
     */
    private fun explodeOnBreak(center: Vector3f, d: DestructibleComponent) {
        explode(center, d.explosionRadius, d.explosionDamage.coerceAtLeast(0f), d.explosionImpulse.coerceAtLeast(0f), DAMAGE_TYPE_EXPLOSION)
    }

    /** Removes, swaps or shatters [target], which has just been marked broken. */
    private fun breakApart(pending: PendingBreak, target: GameObject, destructible: DestructibleComponent, parent: GameObject) {
        if (breaker.handles(target, destructible)) {
            breaker.start(target, parent, destructible, pending.point, pending.impulse, pending.excess, maxIntegrityOf(destructible), pending.seed)
            return
        }

        val replacement = if (destructible.mode == DestructionMode.SWAP) instantiateBroken(destructible.brokenPrefab) else null
        val shatter = if (destructible.mode == DestructionMode.SHATTER) shatterRequest(target, parent, destructible, pending.point) else null
        val mode = when {
            replacement != null -> DestructionMode.SWAP
            shatter != null -> DestructionMode.SHATTER
            else -> DestructionMode.REMOVE
        }
        val pieces = when {
            replacement != null -> 1
            shatter != null -> shatter.fracture.pieces.size
            else -> 0
        }
        eventSystem?.publish(Fractured(target, pending.point, pending.impulse, destructible.surface, mode, pieces = pieces))
        // A listener may already have removed or replaced it
        if (target.isDead || target.parent !== parent) {
            replacement?.destroy()
            return
        }

        val index = parent.children.indexOf(target)
        val body = target.getComponent<RigidBody3D>()
        // Only a simulated body has velocities (Bullet asserts on a static one's)
        val simulated = body?.takeIf { it.bodyType == BodyType.Dynamic && it.rawBody != null }
        val linear = simulated?.linearVelocity ?: Vector3f()
        val angular = simulated?.angularVelocity ?: Vector3f()
        if (replacement != null) {
            swapIn(target, parent, replacement, index, body)
            if (replacement.getComponent<RigidBody3D>() != null && (linear.lengthSquared() > 0f || angular.lengthSquared() > 0f)) {
                inherited[replacement] = Inherited(linear, angular, INHERIT_STEPS)
            }
            return
        }
        // A shatter with remains keeps the prop as a marker of its saved break state (§9); the rest go
        if (shatter != null && shatter.fracture.pieces.any { it.anchored }) RuntimeBreaker.makeMarker(target) else removeTarget(target)
        if (shatter != null) debris?.shatter(shatter)
    }

    private fun instantiateBroken(reference: String): GameObject? {
        if (reference.isBlank()) {
            warnOnce("", "A SWAP destructible has no broken prefab; it was removed instead")
            return null
        }
        val result = runCatching { prefabs(reference) }.getOrNull()
        if (result == null) warnOnce(reference, "Broken prefab '$reference' could not be instantiated; the prop was removed instead")
        return result
    }

    /**
     * The pieces [target] shatters into (§5.4), or null to remove it instead: no debris system, runtime fracture (slice
     * 29o), or a `.skfracture` that is missing, empty or whose mesh parts its model lacks.
     */
    private fun shatterRequest(
        target: GameObject, parent: GameObject, destructible: DestructibleComponent, point: Vector3f, anchoredOnly: Boolean = false,
    ): ShatterRequest? {
        if (debris == null) return null
        val reference = destructible.fracture
        if (destructible.fractureSource == FractureSource.RUNTIME || reference.isBlank()) {
            warnOnce("runtime:${target.name}", "'${target.name}' has no .skfracture to shatter into: it was removed instead")
            return null
        }
        val fracture = fractures(reference)?.takeIf { it.pieces.isNotEmpty() } ?: run {
            warnOnce("fracture:$reference", "Fracture '$reference' is missing or has no pieces: '${target.name}' was removed instead of shattering")
            return null
        }
        val render = target.getComponent<RenderComponent>()
        val model = (if (fracture.model.isNotBlank()) models(fracture.model) else null) ?: render?.model
        if (model == null || fracture.pieces.any { DebrisSystem.partOf(model, it.meshPart, it.partIndex) == null }) {
            warnOnce("parts:$reference", "The model of fracture '$reference' lacks some of its pieces' mesh parts: '${target.name}' was removed instead of shattering")
            return null
        }
        val pose = WorldPose.of(target)
        val body = target.getComponent<RigidBody3D>()
        // A simulated prop's Transform is last frame's interpolated pose; its body has the current one
        body?.rawBody?.takeIf { parent === scene }?.let { handle ->
            handle.getLocation(pose.position)
            handle.getRotation(pose.rotation)
        }
        val simulated = body != null && body.bodyType == BodyType.Dynamic
        return ShatterRequest(
            prop = target,
            parent = parent,
            fracture = fracture,
            fractureRef = reference,
            model = model,
            render = render,
            position = Vector3f(pose.position),
            rotation = Quaternionf(pose.rotation),
            scale = Vector3f(pose.scale),
            linearVelocity = Vector3f(if (simulated) body!!.linearVelocity else Vector3f()),
            angularVelocity = Vector3f(if (simulated) body!!.angularVelocity else Vector3f()),
            mass = if (simulated) body!!.mass else 0f,
            point = Vector3f(point),
            breakImpulse = destructible.breakImpulse,
            collidesWithCharacters = destructible.debrisCollidesWithCharacters,
            anchoredOnly = anchoredOnly,
        )
    }

    private fun warnOnce(key: String, message: String) {
        if (warnedPrefabs.add(key)) warn(message)
    }

    private fun applyInheritedVelocities() {
        if (inherited.isEmpty()) return
        val done = ArrayList<GameObject>()
        for ((go, velocities) in inherited) {
            val body = go.getComponent<RigidBody3D>()
            when {
                go.isDead || body == null -> done += go
                body.rawBody != null -> {
                    body.linearVelocity = velocities.linear
                    body.angularVelocity = velocities.angular
                    done += go
                }
                --velocities.stepsLeft <= 0 -> done += go
            }
        }
        done.forEach { inherited.remove(it) }
    }

    /**
     * Saves the scene's broken props and damaged ones (`integrity` below what it was when first seen) by GUID, in
     * section [destructionSaveSection] of the scene's GUID. Debris and scatter items are never saved here (§9).
     */
    override fun write(save: SaveGame) {
        if (!initialized) return
        val props = LinkedHashMap<String, SavedDestructible>()
        for ((guid, d) in brokenProps) props[guid] = SavedDestructible.of(guid, d)
        for ((d, max) in maxIntegrity) {
            val go = d.gameObject ?: continue
            if (d.broken || d.integrity >= max || d.fractureDepth != 0 || go.isDead || !isInScene(go)) continue
            if (debris?.pieceOf(go) != null || go.getComponent<ScatterItem>() != null) continue
            props[go.guid] = SavedDestructible.of(go.guid, d)
        }
        save.put(destructionSaveSection(scene.guid), SAVE_JSON.encodeToString(DestructionSave.serializer(), DestructionSave(props = props.values.toList())).toByteArray())
    }

    /** Reads this scene's broken and damaged props from [save]; they are applied at the next running step. */
    override fun read(save: SaveGame) {
        pendingSave = save
    }

    /**
     * Applies [save] to the scene: saved broken props are shown broken ([showBroken]), saved damage is restored, and a
     * prop the save does not list gets its first-seen integrity back. A prop broken since the save can't be mended
     * (load the scene again first); that is warned once.
     */
    private fun applySave(save: SaveGame) {
        val bytes = save[destructionSaveSection(scene.guid)]
        val saved = bytes?.let { runCatching { SAVE_JSON.decodeFromString(DestructionSave.serializer(), it.decodeToString()) }.getOrNull() }
        if (bytes != null && saved == null) warnOnce("save", "The saved destruction state of this scene can't be read; props keep their current state")
        val byGuid = saved?.props?.associateBy { it.guid }.orEmpty()
        val live = ArrayList<GameObject>()
        destructibles.forEach { live += it }
        for (go in live) {
            val d = go.getComponent<DestructibleComponent>() ?: continue
            if (go in queued || debris?.pieceOf(go) != null || go.getComponent<ScatterItem>() != null || d.fractureDepth != 0) continue
            val entry = byGuid[go.guid]
            when {
                entry != null && entry.broken -> if (!d.broken) {
                    d.fractureDepth = entry.depth
                    showBroken(go, entry.seed, Vector3f(entry.point[0], entry.point[1], entry.point[2]))
                }
                d.broken -> warnOnce("save:mend", "'${go.name}' broke after the save was made and can't be mended by loading it; load the scene again first")
                entry != null -> d.integrity = entry.integrity
                else -> maxIntegrity[d]?.let { d.integrity = it }
            }
        }
    }
}

/** One prop's saved destruction state (PHY-55): `broken`, `integrity`, the runtime cut and its depth. */
@Serializable
internal data class SavedDestructible(
    val guid: String,
    val broken: Boolean,
    val integrity: Float,
    val seed: Long = 0L,
    val point: List<Float> = listOf(0f, 0f, 0f),
    val depth: Int = 0,
) {
    companion object {
        fun of(guid: String, d: DestructibleComponent) = SavedDestructible(
            guid, d.broken, d.integrity, d.fractureSeed, listOf(d.fracturePoint.x, d.fracturePoint.y, d.fracturePoint.z), d.fractureDepth,
        )
    }
}

@Serializable
internal data class DestructionSave(val version: Int = 1, val props: List<SavedDestructible> = emptyList())

private val SAVE_JSON = Json { ignoreUnknownKeys = true }

/** Save-game section of the destruction state of the scene with GUID [sceneGuid] (PHY-55). */
fun destructionSaveSection(sceneGuid: String): String = "destruction/$sceneGuid"

/** Damage type reported for a health prop's damage when the hit that caused it was not seen. */
private const val DEFAULT_HIT_TYPE = "physical"

/** Breaks run per fixed step (§5.4, §12); the rest wait. */
const val MAX_BREAKS_PER_STEP = 4

/** A capsule with no straight part is a sphere (every backend accepts it); its axis does not matter. */
private const val SPHERE_AXIS = 1

/** Below this squared distance (m²) from the centre, a body is pushed straight up. */
private const val MIN_PUSH_DISTANCE_SQ = 1e-6f

/** Steps a swapped-in prefab may take to get its body before its inherited velocities are dropped. */
private const val INHERIT_STEPS = 4
