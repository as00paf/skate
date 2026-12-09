package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.physics3d.BodyFreezer
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.HeightfieldCollider3D
import com.pafoid.skate.engine.physics3d.ScatterCollider3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.environment.WaterQueries
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollBuilder
import com.pafoid.skate.engine.physics3d.RaycastVehicleSolver
import com.pafoid.skate.engine.physics3d.VehicleWheelVisuals
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.physics3d.CharacterSync
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.events.Collision
import com.pafoid.skate.engine.events.CollisionMeshUnavailable
import com.pafoid.skate.engine.events.PhysicsBackendFellBack
import com.pafoid.skate.engine.events.PoweredRagdollFellBack
import com.pafoid.skate.engine.events.TriggerEntered
import com.pafoid.skate.engine.events.TriggerExited
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.ContactSurfaces
import com.pafoid.skate.engine.physics3d.CollisionMeshes
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.PhysicsContactListener
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.physics3d.constraints.IPhysicsConstraint
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.utils.toDegreesF
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Drives one physics world for the loaded scene. Without an injected world, the world comes from [Physics3DFactory]
 * and follows the project's settings: it is rebuilt on [Physics3DFactory.defaultBackend] when that changes
 * (at the next scene load or edit-mode frame, never mid-play) and takes [Physics3DFactory.solverIterations] at once.
 */
class PhysicsSystem(
    private val debugRenderer: DebugRenderer,
    private val eventSystem: EventSystem? = null,
    physics3d: IPhysics3D? = null,
) : System(priority = ExecutionPriority.EARLY) {

    /** The backend the factory-made world was requested on; null for an injected world, which is never replaced. */
    private var worldBackend: PhysicsBackend? = if (physics3d == null) Physics3DFactory.defaultBackend else null

    private var world: IPhysics3D = physics3d ?: createWorld(Physics3DFactory.defaultBackend)

    /** The backend requested for the current world, or null when the world was injected. */
    val backend: PhysicsBackend? get() = worldBackend

    /** Solver iterations the current world runs with (0 when its backend has no iterative solver). */
    val solverIterations: Int get() = world.solverIterations

    private fun createWorld(backend: PhysicsBackend): IPhysics3D =
        Physics3DFactory.create(debugRenderer, backend) { fallback ->
            eventSystem?.publish(PhysicsBackendFellBack(fallback.requested, fallback.used, fallback.reason))
        }

    override val phase = SystemPhase.FIXED_UPDATE

    /**
     * Every RigidBody3D, child objects included (PHY-49). Each is its own body, placed from its world pose (its
     * Transform composed with its parents', [WorldPose]). Static and kinematic children follow their parents' edits;
     * a dynamic child is simulated in world space, does not follow its parent while simulated, and gets its Transform
     * written back relative to the parent. Ragdolls and vehicles stay top-level only.
     */
    private val bodies = query(RigidBody3D::class, topLevelOnly = false, includeDisabled = true)
    // Identity-keyed: joint/ragdoll components are data classes, so a reloaded scene's copy would equal the old one
    private val activeJoints = IdentityHashMap<JointComponent, IPhysicsConstraint>()
    /** Static world anchors created for joints with no connected body; removed with their joint. */
    private val jointAnchors = IdentityHashMap<JointComponent, IRigidBodyHandle>()
    private val ragdolls = query(RagdollComponent::class, topLevelOnly = true, includeDisabled = true)

    /** Walking characters (PHY-19e), kept in line with their backend characters by [characterSync]. */
    private val characters = query(CharacterBody3D::class, topLevelOnly = false, includeDisabled = true)
    private val characterSync = CharacterSync { world }
    private val characterList = ArrayList<GameObject>()

    /** The scene's character objects, gathered into a reused list (called every fixed step). */
    private fun characterObjects(): List<GameObject> {
        characterList.clear()
        characters.forEach { characterList += it }
        return characterList
    }
    private val vehicles = query(VehicleComponent::class, RigidBody3D::class, topLevelOnly = true)
    private var vehicleSolver = RaycastVehicleSolver(world)

    /** Chassis objects whose vehicle the backend simulates natively (PHY-19c), for read-back and removal. */
    private val nativeVehicles = LinkedHashSet<GameObject>()
    private val activeRagdolls: MutableSet<RagdollComponent> = Collections.newSetFromMap(IdentityHashMap())
    private val waters = query(WaterComponent::class, Transform::class)
    private val buoyancy = BuoyancySystem(eventSystem)
    private val terrains = query(TerrainComponent::class, Transform::class)
    /** Ground and scatter colliders of one terrain. */
    private inner class TerrainColliders(val terrain: TerrainComponent) {
        val ground = HeightfieldCollider3D(world)
        val scatter = ScatterCollider3D(world)
        /** World position the colliders were last synced at. */
        val position = Vector3f()
        /** Chunk indices with bodies frozen over them: their colliders are added first. */
        val urgent = HashSet<Int>()

        fun clear() {
            ground.clear()
            scatter.clear()
            urgent.clear()
        }
    }

    /** Bodies frozen over streamed terrain chunks whose collider is not in the world yet. */
    private val freezer = BodyFreezer()
    private val freezeSeen: MutableSet<IRigidBodyHandle> = Collections.newSetFromMap(IdentityHashMap())

    /** Colliders per terrain; identity-keyed like the joints. */
    private val terrainColliders = IdentityHashMap<TerrainComponent, TerrainColliders>()
    private val terrainPosition = Vector3f()

    /**
     * Rays, shape sweeps and overlaps against this scene's physics world, for gameplay systems such as
     * `CombatSystem`; they take [ScenePhysicsQueries] so tests can pass a fake.
     */
    val queries: ScenePhysicsQueries = ScenePhysicsQueries.of { world }

    /**
     * Water lookups (surface, flow, depth, capsule submersion) for gameplay and audio, refreshed every fixed step
     * while running.
     */
    val waterQueries = WaterQueries()

    /** False until the first running step has waited for the ocean's sea mask; reset when the scene stops. */
    private var oceanMaskAwaited = false

    /**
     * Which surface (sand, rock, ice, water, ...) is where, for gameplay, audio and particles (PHY-47): refreshed every
     * fixed step while running, after [waterQueries], from this scene's terrains.
     */
    val surfaceQueries = SurfaceQueries()

    /**
     * Terrain contacts take friction and rolling resistance from the surface under them (PHY-46). Jolt calls this on
     * its worker threads, so lookups are serialised; [surfaceQueries] is refreshed before each step, never during one.
     */
    private val contactSurfaces = ContactSurfaces { x, _, z, out ->
        synchronized(surfaceQueries) {
            if (surfaceQueries.terrainCount == 0) return@ContactSurfaces false
            val surface = surfaceQueries.surfaceAt(x, z)
            out.friction = surface.friction
            out.rollingResistance = surface.rollingResistance
            true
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
        // A changed project backend applies here; the bodies are re-added below like any loaded scene's
        if (worldOutdated()) rebuildWorld()
        applySolverIterations()
        releaseObjectsOutsideScene()
        buoyancy.reset()
        // Rebuilt from the loaded scene's terrains on the next sync
        terrainColliders.values.forEach { it.clear() }
        terrainColliders.clear()
        freezer.releaseAll()
        // Adds new bodies; bodies kept from a previous load restart from the loaded pose
        bodies.forEach { teleport(it) }
        characterSync.sync(characterObjects(), followEdits = false)
        characters.forEach { characterSync.teleport(it) }
        simulating = false
        publishCollisionMeshFailures()

        scene.getComponent<ScenePhysicsComponent>()?.let { component ->
            world.debugEnabled = component.debugEnabled
            appliedGravity.set(component.gravity)
            world.setGravity(component.gravity)
        }
    }

    // Scratch values reused every step/frame so the sync loops do not allocate
    private val tempPos = Vector3f()
    private val tempEuler = Vector3f()
    private val blendedRot = Quaternionf()
    private val parentPose = WorldPose()
    private val appliedGravity = Vector3f(0f, -9.81f, 0f)

    /** The gravity the world currently uses (a copy); scripts read it as `ctx.physics.gravity`. */
    val gravity: Vector3f get() = Vector3f(appliedGravity)

    /** The two most recent simulated poses of a body, blended per frame so motion stays smooth at any frame rate. */
    private class BodyState(val go: GameObject) {
        val prevPos = Vector3f()
        val currPos = Vector3f()
        val prevRot = Quaternionf()
        val currRot = Quaternionf()
        var transform: Transform? = null
        var stamp = 0L
        private var initialized = false

        /** The world pose the body was last synced to (or that the simulation last wrote), see [WorldPose]. */
        private val synced = WorldPose()
        private val current = WorldPose()

        fun markSynced() {
            WorldPose.of(go, synced)
        }

        fun poseMatches() = WorldPose.of(go, current).matches(synced)
        fun scaleMatches() = WorldPose.of(go, current).scaleMatches(synced)

        /** Restarts interpolation at the body's current pose so a teleport does not blend from the old one. */
        fun restartAt(handle: IRigidBodyHandle) {
            initialized = false
            push(handle)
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

    private val states = HashMap<GameObject, BodyState>()
    private val stateList = ArrayList<BodyState>()
    private var stepStamp = 0L

    private fun trackedState(go: GameObject): BodyState =
        states.getOrPut(go) { BodyState(go).also { stateList.add(it) } }

    /**
     * Per-frame work. In edit mode, bodies follow Transform edits (see [syncEditedTransforms]); while running,
     * interpolated poses are written into transforms. Then debug shapes are drawn.
     */
    fun onFrame(dt: Float, alpha: Float) {
        applySolverIterations()
        applyCollisionLayers()
        if (!scene.isRunning) {
            simulating = false
            // Re-adds every body to a rebuilt world (their handles were released)
            if (worldOutdated()) rebuildWorld()
            syncEditedTransforms()
        }
        world.debugEnabled = isDebugEnabled()
        world.debugDraw(dt)
        if (!scene.isRunning) return

        for (i in stateList.indices) {
            val state = stateList[i]
            val transform = state.transform ?: state.go.getComponent<Transform>()?.also { state.transform = it } ?: continue
            // A static child never moves: writing it back would only round its local pose through Euler angles
            if (WorldPose.isChild(state.go) && state.go.getComponent<RigidBody3D>()?.bodyType == BodyType.Static) continue
            state.prevPos.lerp(state.currPos, alpha, tempPos)
            state.prevRot.nlerp(state.currRot, alpha, blendedRot)

            if (WorldPose.isChild(state.go)) {
                // A child's Transform is relative to its parents (PHY-49)
                WorldPose.writeLocal(transform, WorldPose.parentOf(state.go, parentPose), tempPos, blendedRot)
            } else {
                transform.translation.set(tempPos)
                blendedRot.getEulerAnglesXYZ(tempEuler)
                transform.rotation.set(tempEuler.x.toDegreesF(), tempEuler.y.toDegreesF(), tempEuler.z.toDegreesF())
            }
            state.markSynced()
        }
        characterSync.writeTransforms(alpha)
        // Wheel visuals follow the last step's wheel states, under the chassis's interpolated pose (PHY-61)
        vehicles.forEach { go -> go.getComponent<VehicleComponent>()?.let { VehicleWheelVisuals.place(go, it) } }
    }

    /**
     * Vehicles (PHY-19c): a backend with native vehicles (Jolt) gets each vehicle's inputs before the step; on the
     * others [RaycastVehicleSolver] runs the same model and applies its impulses before the step.
     */
    private fun stepVehicles(fixedDt: Float) {
        val native = world.supportsNativeVehicles
        val driven = HashSet<GameObject>()
        vehicles.forEach { go ->
            val vehicle = go.getComponent<VehicleComponent>() ?: return@forEach
            val body = go.getComponent<RigidBody3D>() ?: return@forEach
            if (native) {
                if (world.driveVehicle(go, vehicle)) driven += go
            } else {
                vehicleSolver.step(vehicle, body, fixedDt)
            }
        }
        if (native) {
            nativeVehicles.filter { it !in driven }.forEach { world.removeVehicle(it) }
            nativeVehicles.clear()
            nativeVehicles += driven
        } else {
            vehicleSolver.endStep()
        }
    }

    private fun readNativeVehicles() {
        for (go in nativeVehicles) go.getComponent<VehicleComponent>()?.let { world.readVehicle(go, it) }
    }

    /** False until the first fixed step after the scene starts running. */
    private var simulating = false

    private fun worldOutdated(): Boolean = worldBackend.let { it != null && it != Physics3DFactory.defaultBackend }

    /** The layer table the bodies' masks were last computed from (PHY-30). */
    private var appliedLayers: CollisionLayerTable? = null

    /** Re-applies every body's effective mask when Project Settings replaced the collision layer table (PHY-30). */
    private fun applyCollisionLayers() {
        val table = Physics3DFactory.collisionLayers
        if (table === appliedLayers) return
        appliedLayers = table
        bodies.forEach { go -> go.getComponent<RigidBody3D>()?.applyCollisionMask(table) }
    }

    private fun applySolverIterations() {
        val wanted = Physics3DFactory.solverIterations
        // Backends without a solver report 0 and never match; skip them so they are not set every frame
        val current = world.solverIterations
        if (current != 0 && current != wanted) world.solverIterations = wanted
    }

    /**
     * Replaces the world with one on the project's backend. Everything made in the old world is released:
     * body handles, joint constraints and anchors, ragdoll bones (rebuilt from the skeleton), terrain colliders and
     * frozen bodies. The caller re-adds the scene's bodies ([init] or [syncEditedTransforms]); joints, ragdolls and
     * terrain colliders follow on their usual sync.
     */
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
        ragdolls.forEach { go ->
            val ragdoll = go.getComponent<RagdollComponent>() ?: return@forEach
            ragdoll.boneBodies.clear()
            ragdoll.joints.clear()
            ragdoll.bonesBuilt = false
            ragdoll.boundBodyCount = -1
        }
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
     * Brings the world in line with Transforms changed outside the simulation (inspector, gizmos, undo/redo, scripts
     * in edit mode). Bodies whose pose changed are teleported with velocities cleared, bodies whose scale changed are
     * rebuilt, and new or removed objects gain or lose their body. Only runs while the scene is not simulating:
     * during play other systems (e.g. [MountFollowSystem]) write transforms on purpose; use [teleport] there.
     */
    fun syncEditedTransforms() {
        val stamp = ++stepStamp
        var liveCount = 0
        bodies.forEach { go ->
            liveCount++
            val state = trackedState(go)
            state.stamp = stamp
            val transform = go.getComponent<Transform>()?.also { state.transform = it } ?: return@forEach
            val body = go.getComponent<RigidBody3D>() ?: return@forEach
            when {
                body.rawBody == null -> world.add(go)
                !state.scaleMatches() -> {
                    world.remove(go)
                    world.add(go)
                }
                !state.poseMatches() -> world.teleport(go)
                else -> return@forEach
            }
            state.markSynced()
            body.rawBody?.let { state.restartAt(it) }
        }
        if (stateList.size != liveCount) removeStaleBodies(stamp)
        characterSync.sync(characterObjects(), followEdits = true)
        syncTerrainColliders(waitForStableEdits = true)
        publishCollisionMeshFailures()
    }

    /**
     * Keeps each terrain's ground ([HeightfieldCollider3D]) and scatter ([ScatterCollider3D]) colliders in line with its
     * chunks and position. In edit mode a sculpt stroke's ground colliders are rebuilt once the stroke stops changing
     * the terrain.
     */
    private fun syncTerrainColliders(waitForStableEdits: Boolean) {
        var live = 0
        terrains.forEach { go ->
            val terrain = go.getComponent<TerrainComponent>() ?: return@forEach
            val transform = go.getComponent<Transform>() ?: return@forEach
            live++
            transform.worldMatrix.getTranslation(terrainPosition)
            val colliders = terrainColliders.getOrPut(terrain) { TerrainColliders(terrain) }
            colliders.position.set(terrainPosition)
            // While a streamed terrain plays, shapes build on workers and a few bodies change per step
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

    /**
     * Freezes dynamic bodies over a streamed terrain chunk whose collider is not in the world
     * (`TerrainRuntime.colliderPresent`) and resumes them, with their velocity, once it is. Bodies outside every
     * streamed terrain's bounds never freeze. Then holds the frozen ones in place for this step.
     */
    private fun updateFreezes() {
        terrainColliders.values.forEach { it.urgent.clear() }
        if (freezer.size == 0 && terrainColliders.keys.none { it.runtime.streamed }) return
        freezeSeen.clear()
        bodies.forEach { go ->
            val handle = go.getComponent<RigidBody3D>()?.rawBody ?: return@forEach
            if (handle.mass <= 0f || (handle.isKinematic && !freezer.isFrozen(handle))) return@forEach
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

    /** Bodies currently frozen over missing terrain chunks (tests, stats). */
    val frozenBodyCount: Int get() = freezer.size

    /** Heightfield bodies currently in the world for all terrains (tests, stats). */
    val terrainColliderBodyCount: Int get() = terrainColliders.values.sumOf { it.ground.bodyCount }

    /** Scatter item bodies currently in the world for all terrains (tests, stats). */
    val scatterColliderBodyCount: Int get() = terrainColliders.values.sumOf { it.scatter.bodyCount }

    /** Reports `meshRef` models that could not be loaded (each once; see [CollisionMeshes]). */
    private fun publishCollisionMeshFailures() {
        CollisionMeshes.drainFailures().forEach { eventSystem?.publish(CollisionMeshUnavailable(it.reference, it.reason)) }
    }

    /**
     * Moves [go]'s body to its current Transform (rebuilding it if the scale changed) and clears its velocities.
     * For poses set on purpose at runtime (respawn, editor edits during play).
     */
    fun teleport(go: GameObject) {
        if (go.getComponent<CharacterBody3D>() != null) characterSync.teleport(go)
        val transform = go.getComponent<Transform>() ?: return world.add(go)
        val body = go.getComponent<RigidBody3D>() ?: return
        val state = trackedState(go)
        // Moved on purpose: a frozen body restarts at rest; the next step freezes it again if it is still over a gap
        body.rawBody?.let(freezer::release)
        if (body.rawBody != null && !state.scaleMatches()) world.remove(go)
        world.teleport(go)
        state.transform = transform
        state.markSynced()
        body.rawBody?.let { state.restartAt(it) }
    }

    override fun fixedUpdate(fixedDt: Float) {
        if (!scene.isRunning) {
            simulating = false
            oceanMaskAwaited = false
            freezer.releaseAll()
            return
        }
        if (!simulating) {
            // Catch edits made since the last edit-mode frame so play starts from the edited pose
            syncEditedTransforms()
            simulating = true
        }
        stepVehicles(fixedDt)
        syncTerrainColliders(waitForStableEdits = false)
        updateFreezes()
        stepWater(fixedDt)
        characterSync.sync(characterObjects(), followEdits = false)
        characterSync.beforeStep(fixedDt)
        world.step(fixedDt)
        characterSync.afterStep()
        readNativeVehicles()

        scene.getComponent<ScenePhysicsComponent>()?.let { component ->
            if (appliedGravity != component.gravity) {
                appliedGravity.set(component.gravity)
                world.setGravity(component.gravity)
            }
        }

        val stamp = ++stepStamp
        var liveCount = 0
        bodies.forEach { go ->
            liveCount++
            val state = trackedState(go)
            state.stamp = stamp
            val body = go.getComponent<RigidBody3D>() ?: return@forEach
            val handle = body.rawBody
            if (handle == null) {
                teleport(go) // object or body added while running
            } else {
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
        // The ocean (PHY-58): the first step of a run waits for its sea mask, so nothing floats on land meanwhile
        waterQueries.refresh(waterEntities, environment, scene, awaitMask = !oceanMaskAwaited)
        oceanMaskAwaited = true
        val time = environment?.runtime?.animationTime ?: 0f
        synchronized(surfaceQueries) { surfaceQueries.refresh(terrains.entities, waterQueries, time) }
        // Dry scenes skip the body walk; a body still marked wet gets its WaterExited first
        if (waterQueries.volumes.isEmpty() && buoyancy.bodiesInWater == 0) return
        buoyancy.step(bodies.entities, waterQueries, time, fixedDt, appliedGravity)
    }

    /**
     * Ragdoll bones come from code ([RagdollBuilder]) or, for an empty component (placed in a scene or loaded from a
     * saved one), are built here once the object's skeleton exists.
     * Joints join the world with the bones, bones follow the ragdoll state, and everything leaves with the component.
     */
    private fun syncRagdolls(fixedDt: Float) {
        var live = 0
        ragdolls.forEach { go ->
            val ragdoll = go.getComponent<RagdollComponent>() ?: return@forEach
            if (!ragdoll.bonesBuilt && !buildRagdoll(go, ragdoll)) return@forEach
            live++
            if (activeRagdolls.add(ragdoll)) {
                ragdoll.joints.forEach { world.addConstraint(it) }
                ragdoll.playTime = 0f
            }
            ragdoll.playTime += fixedDt
            val after = ragdoll.ragdollAfterSeconds
            if (after >= 0f && ragdoll.state == RagdollState.ANIMATED && ragdoll.playTime >= after && ragdoll.playTime - fixedDt < after) {
                ragdoll.state = RagdollState.RAGDOLL
            }
            if (ragdoll.state == RagdollState.RAGDOLL || ragdoll.state == RagdollState.POWERED) {
                ragdoll.boneBodies.values.forEach { if (it.isKinematic) it.isKinematic = false }
            }
            driveRagdollMotors(ragdoll)
        }
        if (live != activeRagdolls.size) removeStaleRagdolls()
    }

    /**
     * POWERED (PHY-19b): each joint's motor goes to the target the ragdoll system computed from the animation pose.
     * Any other state releases motors still driving. A backend without joint motors stays limp, with one warning.
     */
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
            // Ragdolls are top-level, so the local TRS is the world matrix (worldMatrix may not be computed yet)
            val rootMatrix = Matrix4f()
            go.getComponent<Transform>()?.let { t ->
                rootMatrix.translate(t.translation)
                    .rotate(t.rotation.x.toRadiansF(), 1f, 0f, 0f)
                    .rotate(t.rotation.y.toRadiansF(), 0f, 1f, 0f)
                    .rotate(t.rotation.z.toRadiansF(), 0f, 0f, 1f)
                    .scale(t.scale)
            }
            // Laid out from the bind pose: the pose's globals are not computed until animation runs
            if (!RagdollBuilder.buildInto(world, skeletonComponent.pose.skeleton, ragdoll, ragdoll.totalMass, rootMatrix)) return false
        }
        ragdoll.bonesBuilt = true
        return true
    }

    private fun removeStaleRagdolls() {
        val liveSet = ragdolls.entities.mapNotNull { it.getComponent<RagdollComponent>() }
        activeRagdolls.filter { r -> liveSet.none { it === r } }.forEach { ragdoll ->
            ragdoll.joints.forEach { world.removeConstraint(it) }
            ragdoll.boneBodies.values.forEach { world.removeRigidBody(it) }
            activeRagdolls.remove(ragdoll)
        }
    }

    /** Number of rigid bodies in the physics world; each scene body must be registered exactly once. */
    val worldBodyCount: Int get() = world.rigidBodyCount

    /**
     * On (re)load, removes every body, joint and ragdoll registered for objects that are not in the newly loaded scene.
     * Without this, opening another scene instance (new project, scene switch, play snapshot restore) left the old
     * instance's bodies in the world, overlapping the new ones.
     */
    private fun releaseObjectsOutsideScene() {
        val live: MutableSet<GameObject> = Collections.newSetFromMap(IdentityHashMap())
        live.addAll(bodies.entities)
        val stale = stateList.filter { it.go !in live }
        stale.forEach {
            world.remove(it.go)
            states.remove(it.go)
        }
        stateList.removeAll(stale.toSet())
        characterSync.releaseOutside(characters.entities)
        removeStaleJoints()
        removeStaleRagdolls()
    }

    /** Drops bodies whose object left the scene or lost its RigidBody3D; only runs when membership changed. */
    private fun removeStaleBodies(stamp: Long) {
        val stale = stateList.filter { it.stamp != stamp }
        stale.forEach {
            world.remove(it.go)
            states.remove(it.go)
        }
        stateList.removeAll(stale.toSet())
    }

    /** Creates joints whose bodies are ready and removes joints whose component or object is gone. */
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
        activeJoints.keys.filter { joint -> live.none { it === joint } }.forEach { joint ->
            joint.constraint?.let { world.removeConstraint(it) }
            joint.constraint = null
            activeJoints.remove(joint)
            jointAnchors.remove(joint)?.let { world.removeRigidBody(it) }
        }
    }

    private fun createJoint(go: GameObject, joint: JointComponent) {
        val bodyA = go.getComponent<RigidBody3D>()?.rawBody ?: return
        val bodyB = if (joint.connectedBodyGuid.isEmpty()) {
            // Static world anchor placed at this body's anchor point
            val worldAnchor = Vector3f(joint.anchor).add(bodyA.getLocation(Vector3f()))
            joint.connectedAnchor.set(0f, 0f, 0f)
            world.createStaticAnchor(worldAnchor).also { jointAnchors[joint] = it }
        } else {
            bodies.entities.firstOrNull { it.guid == joint.connectedBodyGuid }?.getComponent<RigidBody3D>()?.rawBody ?: return
        }
        val constraint = joint.createConstraint(bodyA, bodyB)
        world.addConstraint(constraint)
        joint.constraint = constraint
        activeJoints[joint] = constraint
    }

    /**
     * Flips the collider debug view. The scene's [ScenePhysicsComponent] is the source of truth when present,
     * so the toolbar state, scene saves and a re-[init] (play / snapshot restore) all agree with what is drawn.
     */
    fun toggleDebug() {
        val enabled = !isDebugEnabled()
        world.debugEnabled = enabled
        scene.getComponent<ScenePhysicsComponent>()?.debugEnabled = enabled
    }

    fun isDebugEnabled(): Boolean = scene.getComponent<ScenePhysicsComponent>()?.debugEnabled ?: world.debugEnabled

    /**
     * Sweeps a sphere of [radius] from [from] to [to] against solid bodies (triggers ignored), skipping [exclude];
     * returns the hit fraction (0..1) or null when clear. Used by camera spring arms.
     */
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
class PhysicsFrameSystem(private val physicsSystem: PhysicsSystem) : System() {
    override val runsAfter = listOf(CharacterMotionSystem::class)

    override fun update(dt: Float) = physicsSystem.onFrame(dt, fixedStepAlpha)
}

/** Ground and scatter chunk bodies added or removed per fixed step on a streamed terrain. */
private const val STREAMED_CHANGES_PER_STEP = 2

/** A capsule this short is a sphere for every practical purpose (not every backend has a sphere shape). */
private const val SPHERE_CAPSULE_HEIGHT = 1e-3f
