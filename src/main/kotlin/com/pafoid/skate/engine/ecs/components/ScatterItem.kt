package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.terrain.scatter.ScatterItemKey
import com.pafoid.skate.engine.terrain.scatter.ScatterStateStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import com.pafoid.skate.engine.addComponent
import org.joml.Matrix4f
import org.joml.Matrix4fc
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Marks an entity spawned from a prefab scatter rule (REN-28 §15.10.3): which placed item it is ([key]) and where
 * placement put it ([originX], [originZ], terrain-local). `TerrainScatterEntitySystem` adds it on spawn; gameplay
 * uses it to tell the terrain what happened to the item, so the item stays that way when its chunk reloads:
 *
 * - destroying the entity (`GameObject.destroy`, `GameObjectManager.removeGameObject`) records `DESTROYED`;
 * - [detach] records `TAKEN` and turns the entity into an ordinary scene object (picked up, kept by the player);
 * - moving it is captured when its chunk unloads (`CHANGED`, or `MOVED_OUT` plus a foreign item where it rests).
 *
 * Records are written only while the scene runs (Play, exported game): in edit mode scatter entities are previews.
 * Everything here is runtime state: scatter entities are never saved, and a detached entity drops this component.
 */
@Serializable
class ScatterItem : Component() {
    /** The placed item this entity is (rule id, chunk, ordinal); null until spawned. */
    @Transient
    var key: ScatterItemKey? = null
        internal set

    /** The rule's prefab reference, kept for foreign items (§15.10.2). */
    @Transient
    var prefab: String = ""
        internal set

    @Transient
    var originX: Float = 0f
        internal set

    @Transient
    var originZ: Float = 0f
        internal set

    /** Set when the entity rests, as a foreign item, in chunk (cx, cz) other than its origin. */
    @Transient
    internal var foreignChunk: Long? = null

    /** The terrain's state store while the scene runs; null in edit mode (nothing is recorded). */
    @Transient
    internal var store: ScatterStateStore? = null

    /** Game time of the terrain, for respawn times. */
    @Transient
    internal var clock: () -> Float = { 0f }

    /** The store's [ScatterStateStore.generation] when this entity spawned: a loaded save or new world supersedes it. */
    @Transient
    internal var generation = 0L

    /** Set by streaming before it despawns the entity itself: that is not a gameplay destroy. */
    @Transient
    internal var released = false

    /** True while the terrain manages this entity and records what happens to it. */
    val isRecording: Boolean get() = store.let { it != null && it.generation == generation } && key != null && !released

    /**
     * The item leaves terrain management (REN-28 §15.10.3): records `TAKEN`, moves the entity under the scene with the
     * same world transform (its terrain's translation, rotation and scale applied), makes it a saved scene object and
     * removes this component. Returns false when the entity was not a managed scatter item.
     */
    fun detach(): Boolean {
        val go = gameObject ?: return false
        if (key == null || released) return false
        detachRecordOnly()
        val parent = go.parent
        val transform = go.getComponent<Transform>()
        val scene = generateSequence(parent) { it.parent }.firstOrNull { it is Scene }
        val parentWorld = parent?.takeIf { it !is Scene }?.getComponent<Transform>()?.worldMatrix
        if (transform != null && parentWorld != null) toWorld(transform, parentWorld)
        go.isRuntimeOnly = false
        if (scene != null) scene.addChild(go) else parent?.removeChild(go)
        go.removeComponent(ScatterItem::class)
        gameObject = null
        return true
    }

    /** Records `TAKEN` (when recording) and stops recording; the entity itself is left where it is. */
    internal fun detachRecordOnly() {
        val s = store
        val k = key
        if (s != null && k != null && !released && s.generation == generation) {
            foreignChunk?.let { s.removeForeign(ScatterStateStore.cx(it), ScatterStateStore.cz(it), k) }
            s.take(k, originX, originZ, clock())
        }
        released = true
    }

    /** A gameplay destroy: records `DESTROYED` (the item stays gone until its rule's respawn time). */
    override fun destroy() {
        val s = store
        val k = key
        if (s != null && k != null && !released && s.generation == generation) {
            foreignChunk?.let { s.removeForeign(ScatterStateStore.cx(it), ScatterStateStore.cz(it), k) }
            s.destroy(k, originX, originZ, clock())
        }
        released = true
    }

    /** Called by streaming: binds this entity to item [key] of [store] (null in edit mode). */
    internal fun bind(key: ScatterItemKey, prefab: String, originX: Float, originZ: Float, foreignChunk: Long?, store: ScatterStateStore?, clock: () -> Float) {
        this.key = key
        this.prefab = prefab
        this.originX = originX
        this.originZ = originZ
        this.foreignChunk = foreignChunk
        this.store = store
        this.clock = clock
        generation = store?.generation ?: 0L
        released = false
    }

    internal companion object {
        /** The [ScatterItem] of [go], added when missing. */
        fun of(go: GameObject): ScatterItem = go.getComponent<ScatterItem>()
            ?: ScatterItem().also { go.addComponent(ScatterItem::class, it) }

        /** Sets [t] (local to a parent at [parentWorld]) to the same transform in world space. */
        fun toWorld(t: Transform, parentWorld: Matrix4fc) {
            val r = t.rotation
            val world = Matrix4f(parentWorld).mul(
                Matrix4f().translation(t.translation)
                    .rotateXYZ(Math.toRadians(r.x.toDouble()).toFloat(), Math.toRadians(r.y.toDouble()).toFloat(), Math.toRadians(r.z.toDouble()).toFloat())
                    .scale(t.scale),
            )
            world.getTranslation(t.translation)
            world.getScale(t.scale)
            val euler = Quaternionf().setFromUnnormalized(world).normalize().getEulerAnglesXYZ(Vector3f())
            t.rotation.set(Math.toDegrees(euler.x.toDouble()).toFloat(), Math.toDegrees(euler.y.toDouble()).toFloat(), Math.toDegrees(euler.z.toDouble()).toFloat())
        }
    }
}
