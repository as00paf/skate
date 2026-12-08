package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.cpumesh.CpuMesh
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.FractureSource
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.physics3d.destruction.DebrisSpawner
import com.pafoid.skate.engine.physics3d.destruction.DestructionSettings
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FracturePiece
import com.pafoid.skate.engine.physics3d.destruction.RuntimeBreakMath
import com.pafoid.skate.engine.physics3d.destruction.RuntimeFractureKey
import com.pafoid.skate.engine.physics3d.destruction.RuntimeFractureService
import com.pafoid.skate.engine.physics3d.destruction.ShatterRequest
import com.pafoid.skate.engine.physics3d.destruction.SpawnedPiece
import com.pafoid.skate.engine.physics3d.fracture.FractureMesh
import com.pafoid.skate.engine.physics3d.fracture.RuntimeFracture
import com.pafoid.skate.engine.removeComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs

/**
 * The runtime break path of [DestructionSystem] (PHY-29 slice 29o, `docs/design/PHY-29.md` §6.4): a SHATTER prop with
 * no `.skfracture` (or a runtime piece breaking again) is cut on a worker by `RuntimeFracture`, and its pieces go to the
 * debris system when the result arrives.
 *
 * - **Waiting:** the prop stays visible and solid until its pieces are ready (normally 1–3 fixed steps). After
 *   [DestructionSettings.fallbackSteps] steps of a running job without a result it is removed instead; the job still
 *   finishes and its result is cached. A model that can't be cut (not watertight, over 4096 triangles, unreadable) is
 *   removed too, warned once per model.
 * - **Seed and point:** a first break draws its seed from the ECS-14 stream `destruction/<GUID>/0` and snaps the impact
 *   point, in the prop's frame, to 5 cm. The seed also carries the piece count (its low 6 bits), so the saved
 *   `fractureSeed` and `fracturePoint` give the same cut again.
 * - **Base piece (§6.4.5):** a prop held in place (static or kinematic body, a parent, or resting on support found by a
 *   ray below it) keeps the cell of an anchor site on its support side as static remains. The prop itself then stays
 *   in the scene as an invisible, bodiless marker that keeps `broken`, the seed and the point; on load ([rebuild]) its
 *   remains are cut again from them.
 * - **Re-fracture (§6.4.6):** every runtime piece gets a destructible with the original's toughness scaled by its
 *   volume share, one level deeper. Past the depth limit, under the size limit, or past the family piece budget, a
 *   breaking piece turns to dust (removed) instead.
 */
internal class RuntimeBreaker(
    private val host: Host,
    private val service: RuntimeFractureService,
    private val settings: () -> DestructionSettings,
    private val cpuMeshes: (String) -> CpuMesh?,
) {
    /** What the breaker needs from [DestructionSystem]. */
    interface Host {
        val scene: Scene
        val debris: DebrisSpawner?
        fun queries(): ScenePhysicsQueries?
        fun seed(stream: String): Long
        fun warnOnce(key: String, message: String)
        fun publish(event: Fractured)
        /** Takes [target] out for good (a debris piece goes back to its pool). */
        fun remove(target: GameObject)
    }

    /** A prop's frame when it broke: where its mesh is placed. */
    private class Frame(val position: Vector3f, val rotation: Quaternionf, val scale: Vector3f)

    private class Waiting(
        val target: GameObject,
        val parent: GameObject,
        val destructible: DestructibleComponent,
        val point: Vector3f,
        val impulse: Float,
        val ticket: RuntimeFractureService.Ticket,
        val modelRef: String?,
        val piece: SpawnedPiece?,
        val depth: Int,
        val seed: Long,
        val maxIntegrity: Float,
        val hasSupport: Boolean,
        val kinematic: Boolean,
        val rebuild: Boolean,
    ) {
        var steps = 0
    }

    private val waiting = ArrayList<Waiting>()
    private val familyPieces = HashMap<String, Int>()
    private var rebuildDone = false

    /** Breaks waiting for their pieces (tests, stats). */
    val waitingCount: Int get() = waiting.size

    fun reset() {
        waiting.forEach { service.cancel(it.ticket) }
        waiting.clear()
        familyPieces.clear()
        rebuildDone = false
    }

    /** True when [target] breaks through this path: runtime source, or a runtime piece breaking again. */
    fun handles(target: GameObject, destructible: DestructibleComponent): Boolean {
        if (destructible.mode != DestructionMode.SHATTER || host.debris == null) return false
        host.debris?.pieceOf(target)?.let { return true }
        return destructible.fractureSource == FractureSource.RUNTIME ||
            (destructible.fractureSource == FractureSource.AUTO && destructible.fracture.isBlank())
    }

    /** Starts the break of [target] (already marked broken); it resolves in a later [step]. */
    fun start(target: GameObject, parent: GameObject, destructible: DestructibleComponent, point: Vector3f, impulse: Float, excess: Float, maxIntegrity: Float) {
        val limits = settings()
        val piece = host.debris?.pieceOf(target)
        val depth = destructible.fractureDepth
        val frame = frameOf(target, parent)
        val body = target.getComponent<RigidBody3D>()
        if (piece != null) {
            val family = familyPieces[piece.family] ?: 0
            val count = RuntimeBreakMath.refractureCount(excess, maxIntegrity)
            val tooSmall = piece.volume < maxOf(limits.minRefractureVolumeShare * piece.familyVolume, limits.minRefractureVolume)
            if (piece.mesh == null || depth >= limits.maxFractureDepth || tooSmall || family + count > limits.familyPieceBudget) {
                dust(target, destructible, point, impulse)
                return
            }
            val seed = RuntimeBreakMath.packSeed(RuntimeBreakMath.refractureSeed(destructible.fractureSeed, piece.index, 0), count)
            val mesh = recentred(piece.mesh, piece.center)
            val support = supportOf(target, parent, body, frame, rebuild = false, extent = { dir -> extentOf(mesh.positions, dir, frame) })
            submit(target, parent, destructible, point, impulse, "${piece.source}#${piece.index}", { mesh }, null, piece, depth, seed, maxIntegrity,
                frame, support, body, rebuild = false)
            return
        }
        val ref = modelRefOf(target)
        if (ref.isBlank()) {
            host.warnOnce("runtime:model:${target.name}", "'${target.name}' has no model to cut at runtime: it was removed instead of shattering")
            remove(target, destructible, point, impulse)
            return
        }
        val count = RuntimeBreakMath.pieceCount(excess, maxIntegrity, destructible.maxRuntimePieces)
        val seed = RuntimeBreakMath.packSeed(host.seed(RuntimeBreakMath.seedStream(target.guid, 0)), count)
        val support = supportOf(target, parent, body, frame, rebuild = false, extent = { dir -> extentOfModel(target, dir, frame) })
        submit(target, parent, destructible, point, impulse, "model:$ref", { cpuMeshes(ref)?.let(::toFractureMesh) }, ref, null, depth, seed,
            maxIntegrity, frame, support, body, rebuild = false)
    }

    private fun submit(
        target: GameObject, parent: GameObject, destructible: DestructibleComponent, point: Vector3f, impulse: Float,
        source: String, mesh: () -> FractureMesh?, modelRef: String?, piece: SpawnedPiece?, depth: Int, seed: Long,
        maxIntegrity: Float, frame: Frame, support: Vector3f?, body: RigidBody3D?, rebuild: Boolean,
        localImpact: Vector3f? = null,
    ) {
        val impact = localImpact ?: RuntimeBreakMath.quantize(toLocal(point, frame, Vector3f()))
        val supportLocal = support?.let { toLocalDirection(it, frame) }
        val count = RuntimeBreakMath.piecesOf(seed)
        if (depth == 0 && !rebuild) {
            destructible.fractureSeed = seed
            destructible.fracturePoint.set(impact)
        }
        val key = RuntimeFractureKey.of(source, seed, impact, count, supportLocal)
        val ticket = service.submit(key, depth, mesh) { input ->
            RuntimeFracture.Request(
                input, Vector3f(impact), count, seed,
                anchor = supportLocal?.let { RuntimeBreakMath.anchor(input.positions, impact, it) },
            )
        }
        waiting += Waiting(
            target, parent, destructible, Vector3f(point), impulse, ticket, modelRef, piece, depth, seed, maxIntegrity,
            hasSupport = support != null, kinematic = body?.bodyType == BodyType.Kinematic, rebuild = rebuild,
        )
    }

    /** Polls the jobs: finished breaks spawn their pieces, failed or late ones are removed. Once per fixed step. */
    fun step() {
        if (!rebuildDone) {
            rebuildDone = true
            rebuild()
        }
        service.pump()
        if (waiting.isEmpty()) return
        val limits = settings()
        val iterator = waiting.iterator()
        while (iterator.hasNext()) {
            val w = iterator.next()
            if (w.target.isDead || w.target.parent == null) {
                service.cancel(w.ticket)
                iterator.remove()
                continue
            }
            when (val outcome = w.ticket.outcome) {
                null -> {
                    if (w.ticket.started && ++w.steps >= limits.fallbackSteps && !w.rebuild) {
                        iterator.remove()
                        host.warnOnce("late", "A runtime fracture took longer than ${limits.fallbackSteps} steps: '${w.target.name}' was removed instead (later breaks of the same kind use the finished result)")
                        remove(w.target, w.destructible, w.point, w.impulse)
                    }
                }
                is RuntimeFractureService.Outcome.Failed -> {
                    iterator.remove()
                    host.warnOnce("runtime:${w.modelRef ?: w.piece?.source}", "'${w.target.name}' can't be cut at runtime (${outcome.reason}): it was removed instead of shattering")
                    if (!w.rebuild) remove(w.target, w.destructible, w.point, w.impulse)
                }
                is RuntimeFractureService.Outcome.Pieces -> {
                    iterator.remove()
                    finish(w, outcome.result)
                }
            }
        }
        service.pump()
    }

    private fun finish(w: Waiting, result: RuntimeFracture.Result.Pieces) {
        val debris = host.debris ?: return
        val target = w.target
        val d = w.destructible
        val frame = frameOf(target, w.parent)
        val volumeScale = abs(frame.scale.x * frame.scale.y * frame.scale.z)
        val total = result.totalVolume.takeIf { it > 0f } ?: result.pieces.sumOf { it.volume.toDouble() }.toFloat()
        val hasBase = w.hasSupport && result.pieces.any { it.isBase }
        val data = FractureData(
            pieces = result.pieces.mapIndexed { i, p -> FracturePiece("", i, p.hull, p.center, p.volume, anchored = p.isBase && w.hasSupport) },
        )
        val family = w.piece?.family ?: target.guid
        val familyVolume = w.piece?.familyVolume ?: (total * volumeScale)
        val render = target.getComponent<RenderComponent>() ?: target.children.firstOrNull()?.getComponent<RenderComponent>()
        val materials = w.piece?.slotMaterials ?: slotMaterials(w.modelRef, render)
        val body = target.getComponent<RigidBody3D>()
        val simulated = body != null && body.bodyType == BodyType.Dynamic
        if (!w.rebuild) {
            familyPieces.merge(family, data.pieces.size, Int::plus)
            host.publish(Fractured(target, Vector3f(w.point), w.impulse, d.surface, DestructionMode.SHATTER, data.pieces.size))
            if (target.isDead || target.parent !== w.parent) return
        }
        val request = ShatterRequest(
            prop = target,
            parent = w.parent,
            fracture = data,
            fractureRef = w.ticket.key.id,
            model = null,
            render = render,
            position = frame.position,
            rotation = frame.rotation,
            scale = frame.scale,
            linearVelocity = Vector3f(if (simulated && !w.rebuild) body!!.linearVelocity else Vector3f()),
            angularVelocity = Vector3f(if (simulated && !w.rebuild) body!!.angularVelocity else Vector3f()),
            mass = if (simulated) body!!.mass else 0f,
            point = Vector3f(w.point),
            breakImpulse = d.breakImpulse,
            collidesWithCharacters = d.debrisCollidesWithCharacters,
            meshes = result.pieces.map { it.mesh },
            slotMaterials = materials,
            pieceDestructible = { i ->
                val share = if (total > 0f) result.pieces[i].volume / total else 1f / result.pieces.size
                DestructibleComponent(
                    mode = DestructionMode.SHATTER,
                    integrity = (w.maxIntegrity * share).coerceAtLeast(MIN_PIECE_INTEGRITY),
                    impactThreshold = d.impactThreshold * share,
                    impactDamagePerNs = d.impactDamagePerNs,
                    fractureSource = FractureSource.RUNTIME,
                    maxRuntimePieces = d.maxRuntimePieces,
                    breakImpulse = d.breakImpulse,
                    surface = d.surface,
                    debrisCollidesWithCharacters = d.debrisCollidesWithCharacters,
                    fractureSeed = w.seed,
                    fractureDepth = w.depth + 1,
                )
            },
            anchoredOnly = w.rebuild,
            anchoredKinematic = w.kinematic,
            family = family,
            familyVolume = familyVolume,
        )
        when {
            w.rebuild -> Unit
            hasBase && w.depth == 0 && w.piece == null -> makeMarker(target)
            else -> host.remove(target)
        }
        debris.shatter(request)
    }

    /**
     * On the first running step after a scene loads (§9): every broken runtime SHATTER prop still in the scene (a
     * marker: it kept a base) becomes a marker again and has its base cut again from its saved seed and point.
     */
    private fun rebuild() {
        if (host.debris == null) return
        val markers = ArrayList<Pair<GameObject, DestructibleComponent>>()
        fun visit(go: GameObject) {
            go.getComponent<DestructibleComponent>()?.let { d ->
                if (d.enabled && d.broken && d.mode == DestructionMode.SHATTER && d.fractureDepth == 0 && d.fractureSeed != 0L &&
                    (d.fractureSource == FractureSource.RUNTIME || (d.fractureSource == FractureSource.AUTO && d.fracture.isBlank()))
                ) markers += go to d
            }
            go.children.forEach(::visit)
        }
        host.scene.children.forEach(::visit)
        for ((go, d) in markers) {
            val parent = go.parent ?: continue
            val ref = modelRefOf(go)
            val body = go.getComponent<RigidBody3D>()
            val frame = frameOf(go, parent)
            val support = supportOf(go, parent, body, frame, rebuild = true) { null }
            val kinematic = body?.bodyType == BodyType.Kinematic
            makeMarker(go)
            if (ref.isBlank() || support == null) continue
            submit(go, parent, d, frame.position, 0f, "model:$ref", { cpuMeshes(ref)?.let(::toFractureMesh) }, ref, null, 0, d.fractureSeed,
                d.integrity.coerceAtLeast(1f), frame, support, body?.takeIf { kinematic }, rebuild = true, localImpact = Vector3f(d.fracturePoint))
        }
    }

    private fun dust(target: GameObject, d: DestructibleComponent, point: Vector3f, impulse: Float) = remove(target, d, point, impulse)

    private fun remove(target: GameObject, d: DestructibleComponent, point: Vector3f, impulse: Float) {
        host.publish(Fractured(target, Vector3f(point), impulse, d.surface, DestructionMode.REMOVE, 0))
        if (!target.isDead && target.parent != null) host.remove(target)
    }

    /**
     * The world direction to the prop's support (§6.4.5), or null when it has no base: towards a parent's origin; else
     * down, when the body is static, kinematic or nearly still and (outside a [rebuild]) a ray finds support just below.
     */
    private fun supportOf(
        target: GameObject, parent: GameObject, body: RigidBody3D?, frame: Frame, rebuild: Boolean,
        extent: (Vector3f) -> Pair<Float, Float>?,
    ): Vector3f? {
        val gravity = host.scene.getComponent<ScenePhysicsComponent>()?.gravity
        val down = if (gravity != null && gravity.lengthSquared() > 1e-8f) Vector3f(gravity).normalize() else Vector3f(0f, -1f, 0f)
        if (parent !is Scene) {
            val toParent = Vector3f(WorldPose.of(parent).position).sub(frame.position)
            return if (toParent.lengthSquared() > 1e-8f) toParent.normalize() else down
        }
        val held = body == null || body.bodyType != BodyType.Dynamic || body.linearVelocity.length() < RuntimeBreakMath.REST_SPEED
        if (!held) return null
        if (rebuild) return down
        val queries = host.queries() ?: return down
        val (lowest, height) = extent(down) ?: return down
        val reach = lowest + height * RuntimeBreakMath.SUPPORT_GAP_SHARE + SUPPORT_EPSILON
        val to = Vector3f(down).mul(reach).add(frame.position)
        return if (queries.raycast(Vector3f(frame.position), to, ALL_LAYERS, body) != null) down else null
    }

    /** How far the mesh reaches along world [dir] from the frame's origin, and its height along it; for the support ray. */
    private fun extentOf(positions: FloatArray, dir: Vector3f, frame: Frame): Pair<Float, Float>? {
        if (positions.isEmpty()) return null
        val p = Vector3f()
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        for (i in 0 until positions.size / 3) {
            frame.rotation.transform(p.set(positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2]).mul(frame.scale))
            val d = p.dot(dir)
            if (d < lo) lo = d
            if (d > hi) hi = d
        }
        return hi to (hi - lo)
    }

    /** [extentOf] over the vertices the prop's model keeps on the CPU; null when it keeps none. */
    private fun extentOfModel(target: GameObject, dir: Vector3f, frame: Frame): Pair<Float, Float>? {
        val parts = target.getComponent<RenderComponent>()?.model?.mesh ?: return null
        val positions = parts.flatMap { it.vertices.asList() }.toFloatArray()
        return extentOf(positions, dir, frame)
    }

    private fun slotMaterials(ref: String?, render: RenderComponent?): (Int) -> Material? {
        val names = ref?.let { cpuMeshes(it)?.materials }.orEmpty()
        val override = render?.material
        val parts = render?.model?.mesh.orEmpty()
        return { slot ->
            override ?: names.getOrNull(slot)?.let { name -> parts.firstOrNull { it.material.name == name }?.material } ?: parts.firstOrNull()?.material
        }
    }

    private fun modelRefOf(go: GameObject): String = go.getComponent<RenderComponent>()?.model?.path.orEmpty()

    private fun frameOf(target: GameObject, parent: GameObject): Frame {
        val pose = WorldPose.of(target)
        // A simulated prop's Transform is last frame's interpolated pose; its body has the current one
        target.getComponent<RigidBody3D>()?.rawBody?.takeIf { parent === host.scene }?.let { handle ->
            handle.getLocation(pose.position)
            handle.getRotation(pose.rotation)
        }
        return Frame(Vector3f(pose.position), Quaternionf(pose.rotation), Vector3f(pose.scale))
    }

    private fun toLocal(world: Vector3f, frame: Frame, dest: Vector3f): Vector3f {
        dest.set(world).sub(frame.position)
        Quaternionf(frame.rotation).conjugate().transform(dest)
        return dest.div(frame.scale.x.nonZero(), frame.scale.y.nonZero(), frame.scale.z.nonZero())
    }

    private fun toLocalDirection(world: Vector3f, frame: Frame): Vector3f {
        val d = Quaternionf(frame.rotation).conjugate().transform(Vector3f(world))
        d.div(frame.scale.x.nonZero(), frame.scale.y.nonZero(), frame.scale.z.nonZero())
        return if (d.lengthSquared() > 1e-12f) d.normalize() else Vector3f(0f, -1f, 0f)
    }

    private fun Float.nonZero() = if (abs(this) < 1e-6f) 1e-6f else this

    companion object {
        /** The prop stays as an invisible, bodiless object that keeps its saved break state (§6.4.5, §9). */
        fun makeMarker(go: GameObject) {
            go.removeComponent(RigidBody3D::class)
            go.components.filter { it is Collider3D }.forEach { go.removeComponent(it) }
            go.isVisible = false
        }

        /** A piece never starts with less integrity than this, so it doesn't break at the first touch. */
        const val MIN_PIECE_INTEGRITY = 1f

        /** Metres added to the support ray, so a prop resting exactly on the floor finds it. */
        const val SUPPORT_EPSILON = 0.01f

        fun toFractureMesh(mesh: CpuMesh) = FractureMesh(mesh.positions, mesh.normals, mesh.uvs, mesh.indices, mesh.triangleMaterials)

        /** [mesh] moved by −[center], into its piece object's frame. */
        fun recentred(mesh: FractureMesh, center: Vector3f): FractureMesh {
            val p = mesh.positions.copyOf()
            for (i in 0 until p.size / 3) { p[i * 3] -= center.x; p[i * 3 + 1] -= center.y; p[i * 3 + 2] -= center.z }
            return FractureMesh(p, mesh.normals, mesh.uvs, mesh.indices, mesh.materials)
        }
    }
}
