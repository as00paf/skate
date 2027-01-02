package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SwitchOffs
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriveComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.environment.WaterQueries
import com.pafoid.skate.engine.events.Collision
import com.pafoid.skate.engine.events.CollisionEnded
import com.pafoid.skate.engine.events.CollisionMeshUnavailable
import com.pafoid.skate.engine.events.PhysicsBackendFellBack
import com.pafoid.skate.engine.events.PoweredRagdollFellBack
import com.pafoid.skate.engine.events.Teleported
import com.pafoid.skate.engine.events.TriggerEntered
import com.pafoid.skate.engine.events.TriggerExited
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.gameplay.vehicle.VehicleAssists
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.ActiveQuery
import com.pafoid.skate.engine.physics3d.BodyFreezer
import com.pafoid.skate.engine.physics3d.BodyProblems
import com.pafoid.skate.engine.physics3d.BodyRefusals
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.CharacterSync
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.CollisionMeshes
import com.pafoid.skate.engine.physics3d.ContactSurface
import com.pafoid.skate.engine.physics3d.ContactSurfaces
import com.pafoid.skate.engine.physics3d.HeightfieldCollider3D
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsContactListener
import com.pafoid.skate.engine.physics3d.RaycastVehicleSolver
import com.pafoid.skate.engine.physics3d.ScatterCollider3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.physics3d.TransformWatch
import com.pafoid.skate.engine.physics3d.VehicleWheelVisuals
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.physics3d.constraints.IPhysicsConstraint
import com.pafoid.skate.engine.physics3d.isActiveInHierarchy
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollBuilder
import com.pafoid.skate.engine.physics3d.ragdollBodyOwner
import com.pafoid.skate.engine.physics3d.switchedOffInHierarchyAt
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.Collections
import java.util.IdentityHashMap

/**
 * The world follows the project's backend (rebuilt at the next scene load or edit-mode frame, never mid-play).
 * Each play gets a new world ([prepareForPlay]), so it goes like the one before.
 * A null [debugRenderer] runs headless (CLI, MCP, tests): no GL context, and debug drawing stays off.
 *
 * An inactive object (disabled, or under a disabled parent) is out of the simulation: its body, character, joints and
 * ragdoll bones leave the world, and come back at its Transform, at rest, on the first fixed step after activation.
 * A body or character switched off and on again between two steps restarts at its Transform too.
 *
 * In Play, paused or not, a Transform written between two frames (the editor) teleports its body or character. One a
 * system or script writes during the frame does not, as some place only what is drawn: those call [teleport].
 *
 * An object whose body cannot be built ([BodyProblems], or a collider the backend refuses) stays in the scene without
 * physics. [report] gets one message naming it, again at each scene load and each Play.
 */
class PhysicsSystem(
    private val debugRenderer: DebugRenderer?,
    private val eventSystem: EventSystem? = null,
    physics3d: IPhysics3D? = null,
    report: (String) -> Unit = {},
) : System() {
    override val runsInEditMode: Boolean get() = true

    /** The backend the factory-made world was requested on; null for an injected world, which is never replaced. */
    private var worldBackend: PhysicsBackend? = if (physics3d == null) Physics3DFactory.defaultBackend else null

    private var world: IPhysics3D = physics3d ?: createWorld(Physics3DFactory.defaultBackend)

    val backend: PhysicsBackend? get() = worldBackend

    val solverIterations: Int get() = world.solverIterations

    private fun createWorld(backend: PhysicsBackend): IPhysics3D =
        Physics3DFactory.create(debugRenderer, backend) { fallback ->
            eventSystem?.publish(PhysicsBackendFellBack(fallback.requested, fallback.used, fallback.reason))
        }

    override val phase = SystemPhase.FIXED_UPDATE

    /** Child bodies start at their world pose; a simulated dynamic child writes its Transform back parent-relative. */
    private val bodies = ActiveQuery(query(RigidBody3D::class, topLevelOnly = false))
    private val activeJoints = IdentityHashMap<JointComponent, ActiveJoint>()
    private var jointsMade = 0L

    /** Static world anchors created for joints with no connected body; removed with their joint. */
    private val jointAnchors = IdentityHashMap<JointComponent, IRigidBodyHandle>()
    private val ragdolls = ActiveQuery(query(RagdollComponent::class, nesting = Nesting.OUTERMOST))

    private val characters = ActiveQuery(query(CharacterBody3D::class, topLevelOnly = false))
    private val characterSync = CharacterSync(report) { world }
    private val refusals = BodyRefusals(report)
    private val characterList = ArrayList<GameObject>()

    private fun characterObjects(): List<GameObject> {
        characterList.clear()
        characters.forEach { characterList += it }
        return characterList
    }
    private val vehicles = ActiveQuery(query(VehicleComponent::class, RigidBody3D::class, nesting = Nesting.OUTERMOST))
    private val vehicleAssists = VehicleAssists()
    private var vehicleSolver = RaycastVehicleSolver(world)

    /** Chassis objects whose vehicle the backend simulates natively, for read-back and removal. */
    private val nativeVehicles = LinkedHashSet<GameObject>()
    private val activeRagdolls = ArrayList<RagdollComponent>()
    private val waters = query(WaterComponent::class, Transform::class)
    private val buoyancy = BuoyancySystem(eventSystem)
    private val terrains = ActiveQuery(query(TerrainComponent::class, Transform::class))
    private inner class TerrainColliders(val terrain: TerrainComponent) {
        val ground = HeightfieldCollider3D(world)
        val scatter = ScatterCollider3D(world)
        val position = Vector3f()
        /** Chunk indices with bodies frozen over them: their colliders are added first. */
        val urgent = HashSet<Int>()

        fun clear() {
            ground.clear()
            scatter.clear()
            urgent.clear()
        }
    }

    private val freezer = BodyFreezer()
    private val freezeSeen: MutableSet<IRigidBodyHandle> = Collections.newSetFromMap(IdentityHashMap())

    private val terrainColliders = IdentityHashMap<TerrainComponent, TerrainColliders>()
    private val terrainPosition = Vector3f()

    /** Scene queries for gameplay; systems take [ScenePhysicsQueries] so tests can pass a fake. */
    val queries: ScenePhysicsQueries = ScenePhysicsQueries.of { world }

    val waterQueries = WaterQueries()

    /** False until the first running step has waited for the ocean's sea mask; reset when the scene stops. */
    private var oceanMaskAwaited = false

    /** Refreshed every fixed step while running, after [waterQueries]. */
    val surfaceQueries = SurfaceQueries()

    /** Jolt calls this on worker threads, so lookups are serialised; [surfaceQueries] never changes during a step. */
    private val contactSurfaces = object : ContactSurfaces {
        override fun lookup(x: Float, y: Float, z: Float, out: ContactSurface): Boolean = synchronized(surfaceQueries) {
            if (surfaceQueries.terrainCount == 0) return false
            val surface = surfaceQueries.surfaceAt(x, z)
            out.friction = surface.friction
            out.rollingResistance = surface.rollingResistance
            out.surface = surface.id
            true
        }

        /** A terrain GameObject reads the splat at the point, any other body its mesh material's surface. */
        override fun surfaceOf(gameObject: GameObject, x: Float, y: Float, z: Float): String? {
            if (gameObject.getComponent<TerrainComponent>() == null) return SurfaceQueries.surfaceOfMesh(gameObject).id
            return synchronized(surfaceQueries) {
                if (surfaceQueries.terrainCount == 0) null else surfaceQueries.surfaceAt(x, z).id
            }
        }
    }

    init {
        listenForContacts(world)
    }

    private fun listenForContacts(target: IPhysics3D) {
        target.contactSurfaces = contactSurfaces
        target.contactListener = object : PhysicsContactListener {
            override fun onCollisionStarted(a: GameObject, b: GameObject, point: Vector3f, normal: Vector3f, impulse: Float) {
                eventSystem?.publish(Collision(a, b, point, normal, impulse))
                eventSystem?.publish(Collision(b, a, point, Vector3f(normal).negate(), impulse))
            }

            override fun onCollisionEnded(a: GameObject, b: GameObject) {
                eventSystem?.publish(CollisionEnded(a, b))
                eventSystem?.publish(CollisionEnded(b, a))
            }

            override fun onTriggerEnter(trigger: GameObject, other: GameObject) {
                eventSystem?.publish(TriggerEntered(trigger, other))
            }

            override fun onTriggerExit(trigger: GameObject, other: GameObject) {
                eventSystem?.publish(TriggerExited(trigger, other))
            }
        }
    }

    override fun init(scene: Scene) {
        super.init(scene)
        if (worldOutdated()) rebuildWorld()
        forgetRefusals()
        applySolverIterations()
        releaseObjectsOutsideScene()
        buoyancy.reset()
        terrainColliders.values.forEach { it.clear() }
        terrainColliders.clear()
        freezer.releaseAll()
        bodies.forEach {
            it.getComponent<JointComponent>()?.worldAnchor = null
            placeAtTransform(it)
        }
        characterSync.sync(characterObjects(), followEdits = false)
        characters.forEach { characterSync.teleport(it) }
        simulating = false
        prepared = false
        publishCollisionMeshFailures()

        scene.getComponent<ScenePhysicsComponent>()?.let { component ->
            world.debugEnabled = component.debugEnabled
            appliedGravity.set(component.gravity)
            world.setGravity(component.gravity)
        }
    }

    private val tempPos = Vector3f()
    private val blendedRot = Quaternionf()
    private val parentPose = WorldPose()
    private val appliedGravity = Vector3f(0f, -9.81f, 0f)

    /** The gravity the world currently uses (a copy); scripts read it as `ctx.physics.gravity`. */
    val gravity: Vector3f get() = Vector3f(appliedGravity)

    fun gravity(out: Vector3f): Vector3f = out.set(appliedGravity)

    /** The two most recent simulated poses of a body, blended per frame so motion stays smooth at any frame rate. */
    private class BodyState(val go: GameObject) {
        val prevPos = Vector3f()
        val currPos = Vector3f()
        val prevRot = Quaternionf()
        val currRot = Quaternionf()
        var transform: Transform? = null
        var stamp = 0L

        /** Outlives its RigidBody3D, so the body of a removed or replaced component can still be released. */
        var body: IRigidBodyHandle? = null
        private var initialized = false

        /** False for an object without a body: its Transform is its own. */
        val hasPose: Boolean get() = initialized

        private val synced = WorldPose()
        private val current = WorldPose()
        val watch = TransformWatch(go)

        fun markSynced() {
            WorldPose.of(go, synced)
        }

        fun poseMatches() = WorldPose.of(go, current).matches(synced)
        fun scaleMatches() = WorldPose.of(go, current).scaleMatches(synced)

        /** Set while the body is static: its pose only changes through [restartAt], so steps skip reading it back. */
        var staticHandle: IRigidBodyHandle? = null

        /** Restarts interpolation at the body's current pose so a teleport does not blend from the old one. */
        fun restartAt(handle: IRigidBodyHandle) {
            watch.record()
            initialized = false
            push(handle)
            staticHandle = handle.takeIf { it.mass <= 0f && !it.isKinematic }
        }

        fun forgetPose() {
            initialized = false
            staticHandle = null
        }

        fun push(handle: IRigidBodyHandle) {
            if (initialized) {
                prevPos.set(currPos)
                prevRot.set(currRot)
            }
            handle.getLocation(currPos)
            handle.getRotation(currRot)
            if (!initialized) {
                prevPos.set(currPos)
                prevRot.set(currRot)
                initialized = true
            }
        }
    }

    /** [connected] is null for a joint to the world. A body that was removed or rebuilt no longer has its handle. */
    private class ActiveJoint(
        val order: Long,
        val constraint: IPhysicsConstraint,
        val body: RigidBody3D,
        val connected: RigidBody3D?,
    ) {
        private val bodyHandle = body.rawBody
        private val connectedHandle = connected?.rawBody

        val isBroken: Boolean get() = body.rawBody !== bodyHandle || connected?.rawBody !== connectedHandle
    }

    private val states = HashMap<GameObject, BodyState>()
    private val stateList = ArrayList<BodyState>()
    private var stepStamp = 0L

    private fun trackedState(go: GameObject): BodyState =
        states.getOrPut(go) { BodyState(go).also { stateList.add(it) } }

    /** Before a step, so inactive bodies take no part in it; before a frame, so their Transform is not overwritten. */
    private fun releaseInactive() {
        if (stateList.any { !it.go.isActiveInHierarchy() }) {
            dropBodies(stateList.filterNot { it.go.isActiveInHierarchy() })
        }
        val since = seenSwitchOff
        seenSwitchOff = SwitchOffs.latest
        val anySwitched = seenSwitchOff != since
        if (anySwitched) stateList.filter { it.go.switchedOffInHierarchyAt() > since }.forEach { restart(it.go) }
        if (activeJoints.values.any { it.isBroken }) releaseJoints { _, active -> active.isBroken }
        characterSync.releaseInactive()
        if (anySwitched) characterSync.restartSwitched(since)
        if (activeRagdolls.any { it.gameObject?.isActiveInHierarchy() == false }) removeStaleRagdolls()
    }

    private var seenSwitchOff = 0L

    private fun restart(go: GameObject) {
        val body = go.getComponent<RigidBody3D>() ?: return
        body.rawBody?.let(freezer::release)
        body.replaceBody(go.switchedOffInHierarchyAt()) { world.remove(go) }
        placeAtTransform(go)
    }

    private fun dropBodies(dropped: List<BodyState>) {
        dropped.forEach {
            it.go.getComponent<RigidBody3D>()?.rawBody?.let(freezer::release)
            world.remove(it.go)
            releaseReplacedBody(it, null)
            states.remove(it.go)
            refusals.forget(it.go)
        }
        stateList.removeAll(dropped.toSet())
    }

    /** [current] is the body the object has now; one it had through another component leaves the world. */
    private fun releaseReplacedBody(state: BodyState, current: IRigidBodyHandle?) {
        val old = state.body?.takeIf { it !== current } ?: return
        freezer.release(old)
        world.removeRigidBody(old)
        state.body = null
    }

    /** Teleports what was moved since [recordTransforms], and wakes the bodies that may have rested on it. */
    fun followEdits() {
        if (!scene.isRunning || !simulating) return
        if (editedObjects().isEmpty()) return
        releaseInactive()
        editedObjects().filter { it.isActiveInHierarchy() }.forEach(::placeAtTransform)
        stateList.forEach { if (it.staticHandle == null) it.go.getComponent<RigidBody3D>()?.rawBody?.wake() }
    }

    private fun editedObjects() = stateList.filter { it.watch.isEdited() }.map { it.go } + characterSync.edited()

    fun recordTransforms() {
        if (!scene.isRunning || !simulating) return
        stateList.forEach { it.watch.record() }
        characterSync.recordTransforms()
    }

    fun onFrame(dt: Float, alpha: Float) {
        if (scene.isRunning) releaseInactive()
        applySolverIterations()
        applyCollisionLayers()
        if (!scene.isRunning) {
            simulating = false
            prepared = false
            if (worldOutdated()) {
                rebuildWorld()
                forgetRefusals()
            }
            syncEditedTransforms()
        }
        world.debugEnabled = isDebugEnabled()
        world.debugDraw(dt)
        if (!scene.isRunning) return

        for (i in stateList.indices) {
            val state = stateList[i]
            if (!state.hasPose) continue
            val transform = state.transform ?: state.go.getComponent<Transform>()?.also { state.transform = it } ?: continue
            if (WorldPose.isChild(state.go) && state.go.getComponent<RigidBody3D>()?.bodyType == BodyType.Static) continue
            state.prevPos.lerp(state.currPos, alpha, tempPos)
            state.prevRot.nlerp(state.currRot, alpha, blendedRot)

            if (WorldPose.isChild(state.go)) {
                WorldPose.writeLocal(transform, WorldPose.parentOf(state.go, parentPose), tempPos, blendedRot)
            } else {
                transform.translation.set(tempPos)
                transform.setOrientation(blendedRot)
            }
            state.markSynced()
        }
        characterSync.writeTransforms(alpha)
        vehicles.forEach { go -> go.getComponent<VehicleComponent>()?.let { VehicleWheelVisuals.place(go, it) } }
    }

    private fun stepVehicles(fixedDt: Float) {
        val native = world.supportsNativeVehicles
        val driven = LinkedHashSet<GameObject>()
        vehicles.forEach { go ->
            val vehicle = go.getComponent<VehicleComponent>() ?: return@forEach
            val body = go.getComponent<RigidBody3D>() ?: return@forEach
            vehicleAssists.apply(vehicle, go.getComponent<VehicleDriveComponent>(), body, fixedDt)
            if (native && !vehicle.hasRunners()) {
                if (world.driveVehicle(go, vehicle)) driven += go
            } else {
                vehicleSolver.step(vehicle, body, fixedDt)
            }
        }
        if (native) {
            nativeVehicles.filter { it !in driven }.forEach { world.removeVehicle(it) }
            nativeVehicles.clear()
            nativeVehicles += driven
        }
        vehicleSolver.endStep()
    }

    private fun readNativeVehicles() {
        for (go in nativeVehicles) go.getComponent<VehicleComponent>()?.let { world.readVehicle(go, it) }
    }

    private var simulating = false

    /** Whether this play has had its [prepareForPlay]. */
    private var prepared = false

    private fun worldOutdated(): Boolean = worldBackend.let { it != null && it != Physics3DFactory.defaultBackend }

    private var appliedLayers: CollisionLayerTable? = null

    private fun applyCollisionLayers() {
        val table = Physics3DFactory.collisionLayers
        if (table === appliedLayers) return
        appliedLayers = table
        bodies.forEach { go -> go.getComponent<RigidBody3D>()?.applyCollisionMask(table) }
    }

    private fun applySolverIterations() {
        val wanted = Physics3DFactory.solverIterations
        val current = world.solverIterations
        if (current != 0 && current != wanted) world.solverIterations = wanted
    }

    /** Everything made in the old world is released; the caller re-adds bodies, the rest follow on their usual sync. */
    private fun rebuildWorld() {
        val backend = Physics3DFactory.defaultBackend
        val old = world
        freezer.releaseAll()
        freezeSeen.clear()
        terrainColliders.values.forEach { it.clear() }
        terrainColliders.clear()
        activeJoints.keys.forEach { it.constraint = null }
        activeJoints.clear()
        jointAnchors.clear()
        activeRagdolls.forEach { it.forgetBones() }
        ragdolls.forEach { go -> go.getComponent<RagdollComponent>()?.forgetBones() }
        activeRagdolls.clear()
        stateList.forEach { old.remove(it.go) }
        bodies.forEach { go -> go.getComponent<RigidBody3D>()?.rawBody = null }
        characterSync.forgetAll()
        states.clear()
        stateList.clear()
        buoyancy.reset()
        old.contactListener = null
        old.destroy()

        val fresh = createWorld(backend)
        listenForContacts(fresh)
        fresh.setGravity(appliedGravity)
        fresh.debugEnabled = old.debugEnabled
        world = fresh
        worldBackend = backend
        vehicleSolver = RaycastVehicleSolver(fresh)
        nativeVehicles.clear()
        simulating = false
    }

    /**
     * Once per play, before anything acts on a body: a new world with the scene's bodies in the scene's order. What an
     * earlier play or the editor left in the old one (contacts, freed body slots, the order of edits) changes how
     * contacts are solved.
     */
    fun prepareForPlay() {
        if (!scene.isRunning || simulating || prepared) return
        prepared = true
        if (worldBackend != null) rebuildWorld()
        applyGravity()
        syncEditedTransforms()
    }

    private fun applyGravity() {
        val gravity = scene.getComponent<ScenePhysicsComponent>()?.gravity ?: return
        if (appliedGravity == gravity) return
        appliedGravity.set(gravity)
        world.setGravity(gravity)
    }

    private fun forgetRefusals() {
        refusals.clear()
        characterSync.forgetRefusals()
    }

    /** A body built before its object got a value no body can have leaves the world, so Play and Stop agree. */
    private fun dropImpossibleBodies() {
        forgetRefusals()
        dropBodies(stateList.filter { BodyProblems.ofBody(it.go).isNotEmpty() })
    }

    private fun build(go: GameObject, action: () -> Unit) {
        refusals.attempt(go, BodyProblems.ofBody(go), undo = { world.remove(go) }, build = action)
    }

    /** Edit mode only: Play uses [followEdits]. */
    fun syncEditedTransforms() {
        val stamp = ++stepStamp
        var liveCount = 0
        bodies.forEach { go ->
            liveCount++
            val state = trackedState(go)
            state.stamp = stamp
            val transform = go.getComponent<Transform>()?.also { state.transform = it } ?: return@forEach
            val body = go.getComponent<RigidBody3D>() ?: return@forEach
            releaseReplacedBody(state, body.rawBody)
            when {
                body.rawBody == null -> build(go) { world.add(go) }
                !state.scaleMatches() || !centerOfMassMatches(body) -> build(go) {
                    world.remove(go)
                    world.add(go)
                }
                !state.poseMatches() -> build(go) { world.teleport(go) }
                else -> return@forEach
            }
            state.body = body.rawBody
            state.markSynced()
            restartPose(state, body)
        }
        if (stateList.size != liveCount) removeStaleBodies(stamp)
        characterSync.sync(characterObjects(), followEdits = true)
        syncTerrainColliders(waitForStableEdits = true)
        publishCollisionMeshFailures()
    }

    /** In edit mode a sculpt stroke's ground colliders are rebuilt once the stroke stops changing the terrain. */
    private fun syncTerrainColliders(waitForStableEdits: Boolean) {
        var live = 0
        terrains.forEach { go ->
            val terrain = go.getComponent<TerrainComponent>() ?: return@forEach
            val transform = go.getComponent<Transform>() ?: return@forEach
            live++
            transform.worldMatrix.getTranslation(terrainPosition)
            val colliders = terrainColliders.getOrPut(terrain) { TerrainColliders(terrain) }
            colliders.position.set(terrainPosition)
            val streaming = terrain.runtime.streamed && !waitForStableEdits
            val budget = if (streaming) STREAMED_CHANGES_PER_STEP else Int.MAX_VALUE
            colliders.ground.sync(terrain, terrainPosition, waitForStableEdits, async = streaming, maxChanges = budget, urgent = colliders.urgent::contains)
            colliders.scatter.sync(terrain, terrainPosition, budget)
        }
        if (live != terrainColliders.size) {
            val current = terrains.entities.mapNotNull { it.getComponent<TerrainComponent>() }
            terrainColliders.keys.filter { t -> current.none { it === t } }.forEach { terrainColliders.remove(it)?.clear() }
        }
    }

    /** Bodies over a streamed chunk without a collider freeze, and resume with their velocity once it arrives. */
    private fun updateFreezes() {
        terrainColliders.values.forEach { it.urgent.clear() }
        if (freezer.size == 0 && terrainColliders.keys.none { it.runtime.streamed }) return
        freezeSeen.clear()
        bodies.forEach { go ->
            val handle = freezable(go.getComponent<RigidBody3D>()) ?: return@forEach
            handle.getLocation(tempPos)
            var missing = false
            for (colliders in terrainColliders.values) {
                val index = missingChunkUnder(colliders, tempPos)
                if (index >= 0) { missing = true; colliders.urgent += index }
            }
            if (missing) {
                freezer.freeze(handle)
                freezeSeen += handle
            } else {
                freezer.unfreeze(handle)
            }
        }
        if (freezer.size != freezeSeen.size) freezer.retainOnly(freezeSeen::contains)
        freezer.hold()
    }

    /** A massive body that is not kinematic, or one frozen earlier. A static body is skipped before native calls. */
    private fun freezable(rb: RigidBody3D?): IRigidBodyHandle? {
        val handle = rb?.rawBody?.takeIf { rb.bodyType != BodyType.Static } ?: return null
        return handle.takeIf { it.mass > 0f && (!it.isKinematic || freezer.isFrozen(it)) }
    }

    /** Index of the chunk of a streamed terrain under [point] when it has no collider; -1 otherwise. */
    private fun missingChunkUnder(colliders: TerrainColliders, point: Vector3f): Int {
        val terrain = colliders.terrain
        val runtime = terrain.runtime
        if (!runtime.streamed || !terrain.collider || !terrain.enabled) return -1
        val layout = runtime.layout ?: return -1
        val x = point.x - colliders.position.x
        val z = point.z - colliders.position.z
        if (!layout.contains(x, z)) return -1
        val index = layout.chunkZ(z) * layout.chunksPerSide + layout.chunkX(x)
        val present = runtime.colliderPresent
        return if (index < present.size && present[index]) -1 else index
    }

    val frozenBodyCount: Int get() = freezer.size

    val terrainColliderBodyCount: Int get() = terrainColliders.values.sumOf { it.ground.bodyCount }

    val scatterColliderBodyCount: Int get() = terrainColliders.values.sumOf { it.scatter.bodyCount }

    private fun publishCollisionMeshFailures() {
        CollisionMeshes.drainFailures().forEach { eventSystem?.publish(CollisionMeshUnavailable(it.reference, it.reason)) }
    }

    /**
     * For poses set on purpose at runtime (respawn); rebuilds the body if the scale changed. An inactive object needs
     * none: its body comes back at its Transform. Publishes [Teleported].
     */
    fun teleport(go: GameObject) {
        if (!go.isActiveInHierarchy()) return
        placeAtTransform(go)
        eventSystem?.publish(Teleported(go))
    }

    private fun placeAtTransform(go: GameObject) {
        if (go.getComponent<CharacterBody3D>() != null) characterSync.teleport(go)
        val transform = go.getComponent<Transform>() ?: return build(go) { world.add(go) }
        val body = go.getComponent<RigidBody3D>() ?: return
        val state = trackedState(go)
        releaseReplacedBody(state, body.rawBody)
        body.rawBody?.let(freezer::release)
        if (body.rawBody != null && (!state.scaleMatches() || !centerOfMassMatches(body))) world.remove(go)
        build(go) { world.teleport(go) }
        state.transform = transform
        state.body = body.rawBody
        state.markSynced()
        restartPose(state, body)
    }

    private fun restartPose(state: BodyState, body: RigidBody3D) {
        val handle = body.rawBody
        if (handle == null) state.forgetPose() else state.restartAt(handle)
    }

    /** False when the component's centre of mass changed since its body was built. */
    private fun centerOfMassMatches(body: RigidBody3D): Boolean {
        val handle = body.rawBody ?: return true
        return body.bodyType != BodyType.Dynamic || handle.mass <= 0f || handle.centerOfMass == body.centerOfMass
    }

    override fun fixedUpdate(fixedDt: Float) {
        if (!scene.isRunning) {
            simulating = false
            prepared = false
            oceanMaskAwaited = false
            freezer.releaseAll()
            return
        }
        if (!simulating) {
            dropImpossibleBodies()
            syncEditedTransforms()
            seenSwitchOff = SwitchOffs.latest
            simulating = true
        }
        releaseInactive()
        stepVehicles(fixedDt)
        syncTerrainColliders(waitForStableEdits = false)
        updateFreezes()
        stepWater(fixedDt)
        characterSync.sync(characterObjects(), followEdits = false)
        characterSync.beforeStep(fixedDt)
        characters.forEach { go ->
            go.getComponent<CharacterBody3D>()?.rawCharacter?.body?.let { world.setPassable(it, isCorpse(go)) }
        }
        world.step(fixedDt)
        characterSync.afterStep()
        readNativeVehicles()

        applyGravity()

        val stamp = ++stepStamp
        var liveCount = 0
        bodies.forEach { go ->
            liveCount++
            val state = trackedState(go)
            state.stamp = stamp
            val body = go.getComponent<RigidBody3D>() ?: return@forEach
            val handle = body.rawBody
            if (handle == null) {
                placeAtTransform(go) // object or body added while running
            } else if (handle !== state.staticHandle) {
                state.push(handle)
            }

        }
        if (stateList.size != liveCount) removeStaleBodies(stamp)

        syncJoints()
        syncRagdolls(fixedDt)
        publishCollisionMeshFailures()
    }

    /** Water and surface lookups, then buoyancy and drag for bodies in water, on the same clock as the rendered waves. */
    private fun stepWater(fixedDt: Float) {
        val environment = scene.getComponent<EnvironmentComponent>()
        val waterEntities = waters.entities
        waterQueries.refresh(waterEntities, environment, scene, awaitMask = !oceanMaskAwaited)
        oceanMaskAwaited = true
        val time = environment?.runtime?.animationTime ?: 0f
        synchronized(surfaceQueries) { surfaceQueries.refresh(terrains.entities, waterQueries, time) }
        if (waterQueries.volumes.isEmpty() && buoyancy.bodiesInWater == 0) return
        buoyancy.step(bodies.entities, waterQueries, time, fixedDt, appliedGravity)
    }

    /** An empty component (placed in or loaded from a scene) gets its bones built here once the skeleton exists. */
    private fun syncRagdolls(fixedDt: Float) {
        var live = 0
        ragdolls.forEach { go ->
            val ragdoll = go.getComponent<RagdollComponent>() ?: return@forEach
            if (ragdoll.sleeps || !ragdoll.bonesBuilt && !buildRagdoll(go, ragdoll)) return@forEach
            live++
            attachBones(go, ragdoll)
            letCharactersThrough(ragdoll)
            if (activeRagdolls.none { it === ragdoll }) {
                activeRagdolls += ragdoll
                ragdoll.joints.forEach { world.addConstraint(it) }
                ragdoll.playTime = 0f
            }
            ragdoll.playTime += fixedDt
            val after = ragdoll.ragdollAfterSeconds
            if (after >= 0f && ragdoll.state == RagdollState.ANIMATED && ragdoll.playTime >= after && ragdoll.playTime - fixedDt < after) {
                ragdoll.state = RagdollState.RAGDOLL
            }
            if (ragdoll.state == RagdollState.RAGDOLL || ragdoll.state == RagdollState.POWERED) {
                ragdoll.goLimp(fixedDt)
            }
            driveRagdollMotors(ragdoll)
        }
        if (live != activeRagdolls.size) removeStaleRagdolls()
    }

    /** Again when the ragdoll moved to another character: its bones must not push the body they belong to. */
    private fun attachBones(go: GameObject, ragdoll: RagdollComponent) {
        val owner = ragdollBodyOwner(go)
        if (owner === ragdoll.boneOwner) return
        ragdoll.boneBodies.values.forEach { world.attachPart(it, owner) }
        ragdoll.boneOwner = owner
    }

    private fun letCharactersThrough(ragdoll: RagdollComponent) {
        val passable = isCorpse(ragdoll.boneOwner)
        if (passable == ragdoll.bonesPassable) return
        ragdoll.boneBodies.values.forEach { world.setPassable(it, passable) }
        ragdoll.bonesPassable = passable
    }

    /** A backend without joint motors leaves POWERED ragdolls limp, with one warning. */
    private fun driveRagdollMotors(ragdoll: RagdollComponent) {
        if (ragdoll.state != RagdollState.POWERED) {
            if (ragdoll.motorsActive) {
                ragdoll.joints.forEach { world.releaseJointMotor(it) }
                ragdoll.motorsActive = false
            }
            return
        }
        if (!world.supportsJointMotors) {
            if (!ragdoll.poweredFellBack) {
                ragdoll.poweredFellBack = true
                ragdoll.gameObject?.let { eventSystem?.publish(PoweredRagdollFellBack(it)) }
            }
            return
        }
        val targets = ragdoll.motorTargets
        ragdoll.joints.forEachIndexed { i, joint ->
            val target = targets.getOrNull(i) ?: return@forEachIndexed
            if (world.setJointMotorTarget(joint, target)) ragdoll.motorsActive = true
        }
    }

    /** Marks code-built bones as built, or builds them from the object's skeleton; false while there is no skeleton yet. */
    private fun buildRagdoll(go: GameObject, ragdoll: RagdollComponent): Boolean {
        if (ragdoll.boneBodies.isEmpty()) {
            val skeletonComponent = go.getComponent<SkeletonComponent>() ?: return false
            val rootMatrix = go.worldMatrix()
            if (!RagdollBuilder.buildInto(world, skeletonComponent.pose.skeleton, ragdoll, ragdoll.totalMass, rootMatrix)) return false
            if (ragdoll.bonesOnlyWhenLimp) ragdoll.placeBones(skeletonComponent.pose, rootMatrix)
            restoreParkedPose(ragdoll, rootMatrix)
        }
        ragdoll.bonesBuilt = true
        return true
    }

    private fun parkPose(ragdoll: RagdollComponent) {
        val toObject = (ragdoll.gameObject?.worldMatrix() ?: Matrix4f()).invert()
        ragdoll.parkedPose = ragdoll.boneBodies.mapValues { (_, bone) ->
            Matrix4f(toObject).translate(bone.getLocation(Vector3f())).rotate(bone.getRotation(Quaternionf()))
        }
    }

    private fun restoreParkedPose(ragdoll: RagdollComponent, rootMatrix: Matrix4f) {
        val pose = Matrix4f()
        for ((name, local) in ragdoll.parkedPose) {
            val bone = ragdoll.boneBodies[name] ?: continue
            rootMatrix.mul(local, pose)
            bone.setLocation(pose.getTranslation(Vector3f()))
            bone.setRotation(pose.getUnnormalizedRotation(Quaternionf()).normalize())
        }
        ragdoll.parkedPose = emptyMap()
    }

    private fun removeStaleRagdolls() {
        val liveSet = ragdolls.entities.mapNotNull { it.getComponent<RagdollComponent>() }.filterNot { it.sleeps }
        val stale = activeRagdolls.filter { r -> liveSet.none { it === r } }
        activeRagdolls.removeAll { r -> stale.any { it === r } }
        stale.forEach { ragdoll ->
            if (ragdoll.gameObject?.isActiveInHierarchy() == false) parkPose(ragdoll)
            ragdoll.joints.forEach { world.removeConstraint(it) }
            ragdoll.boneBodies.values.forEach { world.removeRigidBody(it) }
            if (ragdoll.parkedPose.isNotEmpty() || ragdoll.bonesOnlyWhenLimp) ragdoll.forgetBones()
        }
    }

    /** Number of rigid bodies in the physics world; each scene body must be registered exactly once. */
    val worldBodyCount: Int get() = world.rigidBodyCount

    /** Without this, a newly loaded scene instance overlapped the old instance's bodies still in the world. */
    private fun releaseObjectsOutsideScene() {
        val live: MutableSet<GameObject> = Collections.newSetFromMap(IdentityHashMap())
        live.addAll(bodies.entities)
        dropBodies(stateList.filter { it.go !in live })
        characterSync.releaseOutside(characters.entities)
        removeStaleJoints()
        removeStaleRagdolls()
    }

    /** Drops bodies whose object left the scene or lost its RigidBody3D; only runs when membership changed. */
    private fun removeStaleBodies(stamp: Long) = dropBodies(stateList.filter { it.stamp != stamp })

    private fun syncJoints() {
        var liveActive = 0
        bodies.forEach { go ->
            val joint = go.getComponent<JointComponent>() ?: return@forEach
            if (joint.constraint != null) {
                if (joint in activeJoints) liveActive++
                return@forEach
            }
            createJoint(go, joint)
        }
        if (liveActive != activeJoints.size) removeStaleJoints()
    }

    private fun removeStaleJoints() {
        val live = bodies.entities.mapNotNull { it.getComponent<JointComponent>() }
        releaseJoints { joint, _ -> live.none { it === joint } }
    }

    /** In the order they were made: the world solves the joints that stay in an order that depends on it. */
    private fun releaseJoints(which: (JointComponent, ActiveJoint) -> Boolean) {
        activeJoints.entries.filter { which(it.key, it.value) }.sortedBy { it.value.order }.map { it.key }
            .forEach(::releaseJoint)
    }

    private fun releaseJoint(joint: JointComponent) {
        activeJoints.remove(joint)?.let { world.removeConstraint(it.constraint) }
        joint.constraint = null
        jointAnchors.remove(joint)?.let { world.removeRigidBody(it) }
    }

    private fun anchorToWorld(joint: JointComponent, body: IRigidBodyHandle): IRigidBodyHandle {
        val worldAnchor = joint.worldAnchor
            ?: Vector3f(joint.anchor).add(body.getLocation(Vector3f())).also { joint.worldAnchor = it }
        joint.connectedAnchor.set(0f, 0f, 0f)
        return world.createStaticAnchor(worldAnchor).also { jointAnchors[joint] = it }
    }

    private fun createJoint(go: GameObject, joint: JointComponent) {
        val body = go.getComponent<RigidBody3D>()
        val bodyA = body?.rawBody ?: return
        val isWorldJoint = joint.connectedBodyGuid.isEmpty()
        val connected = bodies.entities.takeUnless { isWorldJoint }
            ?.firstOrNull { it.guid == joint.connectedBodyGuid }?.getComponent<RigidBody3D>()
        val bodyB = (if (isWorldJoint) anchorToWorld(joint, bodyA) else connected?.rawBody) ?: return
        val constraint = joint.createConstraint(bodyA, bodyB)
        world.addConstraint(constraint)
        joint.constraint = constraint
        activeJoints[joint] = ActiveJoint(jointsMade++, constraint, body, connected)
    }

    /** The scene's [ScenePhysicsComponent] is the source of truth, so toolbar, saves and a re-[init] agree. */
    fun toggleDebug() {
        val enabled = !isDebugEnabled()
        world.debugEnabled = enabled
        scene.getComponent<ScenePhysicsComponent>()?.debugEnabled = enabled
    }

    fun isDebugEnabled(): Boolean = scene.getComponent<ScenePhysicsComponent>()?.debugEnabled ?: world.debugEnabled

    /** Hit fraction (0..1) of a sphere sweep against solid bodies, or null when clear; used by camera spring arms. */
    fun sphereCast(from: Vector3f, to: Vector3f, radius: Float, exclude: IPhysicsBody3D? = null): Float? =
        world.shapeCast(ColliderShape.Capsule(radius, SPHERE_CAPSULE_HEIGHT, 1), from, to, ALL_LAYERS, exclude)?.fraction

    val groundQueries = object : GroundQueries {
        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?) =
            world.raycast(from, to, layerMask, exclude)

        override fun sphereCast(radius: Float, from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?) =
            world.shapeCast(ColliderShape.Capsule(radius, SPHERE_CAPSULE_HEIGHT, 1), from, to, layerMask, exclude)
    }
}

/** Per-frame companion of [PhysicsSystem], which itself only runs in the fixed-update phase. */
class PhysicsFrameSystem(private val physicsSystem: PhysicsSystem) : System(), FrameListener {
    override val runsInEditMode: Boolean get() = true

    override val runsAfter = listOf(CharacterMotionSystem::class)

    override fun beginFrame() {
        physicsSystem.prepareForPlay()
        physicsSystem.followEdits()
    }

    override fun update(dt: Float) = physicsSystem.onFrame(dt, fixedStepAlpha)

    override fun endFrame() = physicsSystem.recordTransforms()
}

/** Ground and scatter chunk bodies added or removed per fixed step on a streamed terrain. */
private const val STREAMED_CHANGES_PER_STEP = 2

/** A capsule this short is a sphere for every practical purpose (not every backend has a sphere shape). */
private const val SPHERE_CAPSULE_HEIGHT = 1e-3f
