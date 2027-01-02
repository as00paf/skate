package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Creates, rebuilds and steps each character, and interpolates its pose into the Transform every frame. [report] gets a
 * message naming each object whose character cannot be built.
 */
class CharacterSync(report: (String) -> Unit = {}, private val world: () -> IPhysics3D) {
    private val refusals = BodyRefusals(report)

    private class State(val go: GameObject, var component: CharacterBody3D) {
        var handle: ICharacterHandle? = null
        var settings: CharacterBody3D? = null
        var mask = 0
        var stamp = 0L
        val prevPos = Vector3f()
        val currPos = Vector3f()
        val prevRot = Quaternionf()
        val currRot = Quaternionf()
        val synced = WorldPose()
        val watch = TransformWatch(go)
        private val heldAt = Vector3f()
        private val heldVelocity = Vector3f()
        private var holds = false
        private var initialized = false

        fun hold() {
            val h = handle ?: return
            holds = component.held
            if (!holds) return
            h.getPosition(heldAt)
            heldVelocity.set(h.linearVelocity)
            h.linearVelocity = Vector3f()
            h.gravityScale = 0f
        }

        fun release() {
            val h = handle ?: return
            if (!holds) return
            holds = false
            h.setPose(heldAt, h.getRotation(Quaternionf()), clearMotion = false)
            h.linearVelocity = heldVelocity
            h.gravityScale = component.gravityScale
        }

        fun restart() {
            watch.record()
            initialized = false
            push()
        }

        fun push() {
            val h = handle ?: return
            if (initialized) {
                prevPos.set(currPos)
                prevRot.set(currRot)
            }
            h.getPosition(currPos)
            h.getRotation(currRot)
            if (!initialized) {
                prevPos.set(currPos)
                prevRot.set(currRot)
                initialized = true
            }
        }
    }

    /** In the order the characters came in: they are stepped one after the other and push each other. */
    private val states = LinkedHashMap<GameObject, State>()
    private var stamp = 0L
    private val scratchPose = WorldPose()
    private val tempPos = Vector3f()
    private val tempRot = Quaternionf()

    fun forgetRefusals() = refusals.clear()

    val count: Int get() = states.values.count { it.handle != null }

    /** With [followEdits] (edit mode), moved objects teleport. */
    fun sync(characters: Iterable<GameObject>, followEdits: Boolean) {
        val now = ++stamp
        for (go in characters) {
            val component = go.getComponent<CharacterBody3D>() ?: continue
            if (go.getComponent<Transform>() == null) continue
            val state = states.getOrPut(go) { State(go, component) }
            state.stamp = now
            if (state.component !== component) {
                release(state)
                state.component = component
            }
            when {
                state.handle == null || component != state.settings || component.effectiveCollisionMask() != state.mask -> build(state)
                followEdits && !WorldPose.of(go, scratchPose).matches(state.synced) -> moveToTransform(state)
            }
        }
        if (states.size != states.values.count { it.stamp == now }) {
            states.values.filter { it.stamp != now }.forEach { release(it) }
            states.values.removeIf { it.stamp != now }
        }
    }

    /** Moves [go]'s character to its Transform and stops it (respawn, edits during play). */
    fun teleport(go: GameObject) {
        val state = states[go] ?: return
        if (state.handle == null) build(state) else moveToTransform(state)
    }

    fun recordTransforms() = states.values.forEach { it.watch.record() }

    /** The characters whose Transform was written since [recordTransforms]. */
    fun edited(): List<GameObject> = states.values.filter { it.watch.isEdited() }.map { it.go }

    /**
     * Before a step: rebuilds characters whose settings changed in play, applies crouch requests, forces and the
     * motion of the ground.
     */
    fun beforeStep(fixedDt: Float) {
        for (state in states.values) {
            val component = state.component
            if (state.handle != null && component != state.settings) rebuildInPlace(state)
            val handle = state.handle ?: continue
            if (component.crouching != handle.crouching) handle.setCrouching(component.crouching)
            val force = component.pendingForce
            if (force.lengthSquared() > 0f) {
                handle.linearVelocity = handle.linearVelocity.fma(fixedDt / handle.mass, force)
                force.zero()
            }
            state.hold()
            (handle as? RigidBodyCharacter)?.beforeStep(fixedDt)
        }
    }

    /** After a step: probes the ground of rigid-body characters, records the pose and fills the component's read-back. */
    fun afterStep() {
        for (state in states.values) {
            val handle = state.handle ?: continue
            state.release()
            (handle as? RigidBodyCharacter)?.update()
            state.push()
            val component = state.component
            component.groundState = handle.groundState
            handle.groundNormal(component.groundNormal)
            component.groundVelocity.set(handle.groundVelocity)
            component.isCrouched = handle.crouching
        }
    }

    /** Writes each character's pose, blended between the last two steps by [alpha], into its Transform. */
    fun writeTransforms(alpha: Float) {
        for (state in states.values) {
            if (state.handle == null) continue
            val transform = state.go.getComponent<Transform>() ?: continue
            state.prevPos.lerp(state.currPos, alpha, tempPos)
            state.prevRot.nlerp(state.currRot, alpha, tempRot)
            if (WorldPose.isChild(state.go)) {
                WorldPose.writeLocal(transform, WorldPose.parentOf(state.go, scratchPose), tempPos, tempRot)
            } else {
                transform.translation.set(tempPos)
                transform.setOrientation(tempRot)
            }
            WorldPose.of(state.go, state.synced)
        }
    }

    /** Removes the characters of objects not in [live] (another scene was loaded). */
    fun releaseOutside(live: Collection<GameObject>) {
        val keep: MutableSet<GameObject> = Collections.newSetFromMap(IdentityHashMap())
        keep.addAll(live)
        states.values.filter { it.go !in keep }.forEach { release(it) }
        states.keys.retainAll(keep)
    }

    /** Removes the characters of inactive objects; they are built again at their Transform once active. */
    fun releaseInactive() {
        if (states.keys.all { it.isActiveInHierarchy() }) return
        val inactive = states.values.filterNot { it.go.isActiveInHierarchy() }
        inactive.forEach {
            release(it)
            states.remove(it.go)
        }
    }

    /** Moves the characters switched off and on again since [since] to their Transform. */
    fun restartSwitched(since: Long) {
        states.keys.filter { it.switchedOffInHierarchyAt() > since }.forEach(::teleport)
    }

    /** Forgets every character without touching the world (it is being destroyed and replaced). */
    fun forgetAll() {
        for (state in states.values) state.component.rawCharacter = null
        states.clear()
    }

    private fun build(state: State) {
        release(state)
        val desc = CharacterDescription.of(state.go) ?: return
        val handle = create(state.go, desc) ?: return
        attach(state, handle)
        WorldPose.of(state.go, state.synced)
        state.restart()
    }

    private fun create(go: GameObject, desc: CharacterDescription): ICharacterHandle? {
        val w = world()
        var handle: ICharacterHandle? = null
        refusals.attempt(go, BodyProblems.ofCharacter(go)) {
            handle = w.createCharacter(desc, go) ?: RigidBodyCharacter.create(w, desc, go)
        }
        return handle
    }

    /** Rebuilds at the character's current position, keeping its velocity. */
    private fun rebuildInPlace(state: State) {
        val old = state.handle ?: return build(state)
        val feet = old.getPosition(Vector3f())
        val rotation = old.getRotation(Quaternionf())
        val velocity = old.linearVelocity
        release(state)
        val base = CharacterDescription.of(state.go) ?: return
        val desc = CharacterDescription(
            base.radius, base.height, base.crouchHeight, base.mass, base.maxSlopeAngle, base.stepHeight, base.maxStrength,
            base.collisionLayer, base.collisionMask, feet, rotation,
        )
        val handle = create(state.go, desc) ?: return
        attach(state, handle)
        handle.linearVelocity = velocity
        state.push()
    }

    private fun attach(state: State, handle: ICharacterHandle) {
        state.handle = handle
        state.settings = state.component.copy()
        state.mask = state.component.effectiveCollisionMask()
        state.component.rawCharacter = handle
        state.component.pendingForce.zero()
    }

    private fun moveToTransform(state: State) {
        val handle = state.handle ?: return
        if (BodyProblems.ofCharacter(state.go).isNotEmpty()) return build(state)
        val pose = WorldPose.of(state.go, scratchPose)
        handle.setPose(pose.position, pose.rotation, clearMotion = true)
        state.synced.set(pose)
        state.restart()
    }

    private fun release(state: State) {
        val handle = state.handle ?: return
        val w = world()
        if (handle is RigidBodyCharacter) w.removeRigidBody(handle.capsule) else w.removeCharacter(handle)
        state.handle = null
        if (state.component.rawCharacter === handle) state.component.rawCharacter = null
    }
}
