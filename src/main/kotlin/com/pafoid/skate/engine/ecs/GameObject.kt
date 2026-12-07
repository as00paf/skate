package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.MainThread
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.Transient

@Serializable
open class GameObject(
    open var name: String,
) {
    /**
     * Persistent id (EDT-60 §7.1): assigned once when the object is created, saved with the scene and kept on load, so
     * saving an unchanged scene writes the same bytes and two people's objects never share an id. Copies and prefab
     * instances get a new one ([generateUid]). Use it for references that are saved (e.g. joint targets).
     */
    var guid: String = newGuid()

    /**
     * Session id: unique while the program runs, never saved (a fresh one on every load). Use it for runtime lookups,
     * picking and ImGui ids; saved references use [guid]. Changing it bumps [EcsChanges] so id lookups
     * (`GameObjectManager.getGameObject`) stay consistent.
     */
    @Transient
    var uId = ID_COUNTER.getAndIncrement()
        set(value) {
            field = value
            EcsChanges.touch()
        }
    var isDead: Boolean = false
    var isEnabled = true
    var isVisible = true
    var isLocked = false

    /** Free-form tag for lookup (`Scene.findByTag`); empty means untagged. */
    var tag: String = ""

    /** Layer index in [0, [LAYER_COUNT]); used by layer masks in queries, culling and picking. Default layer is 0. */
    var layer: Int = 0
        set(value) {
            require(value in 0 until LAYER_COUNT) { "layer must be in 0..${LAYER_COUNT - 1}, was $value" }
            field = value
        }

    val components = mutableListOf<Component>()

    /**
     * The object this one hangs under. Top-level objects have their [Scene] as parent (set by [addChild],
     * `GameObjectManager.addGameObject` and scene loading via [linkChildren]); only a detached object or a
     * Scene itself has none. Not serialized: links are rebuilt from [children] on load.
     */
    @Transient
    var parent: GameObject? = null

    /**
     * Children in order. Runtime-only ones ([isRuntimeOnly]) are skipped when saving, so scene files, prefabs, the
     * clipboard and Play snapshots never contain them.
     */
    @Serializable(with = PersistentChildrenSerializer::class)
    val children = mutableListOf<GameObject>()

    /**
     * Owned by a system that spawns it at runtime (ECS-19: terrain prefab scatter): never saved or copied with its
     * parent, and not shown in the hierarchy. Not serialized itself (a saved object is never runtime-only).
     */
    @Transient
    var isRuntimeOnly: Boolean = false

    /** [children] without runtime-only objects: what the scene saves and the hierarchy shows. */
    val persistentChildren: List<GameObject> get() = children.filterNot { it.isRuntimeOnly }

    /** The one rule for "top-level": directly under its [Scene]. */
    val isTopLevel: Boolean get() = parent is Scene

    /** Parents from the nearest one up to the top-level object; the [Scene] is not included. */
    fun ancestors(): Sequence<GameObject> = generateSequence(parent) { it.parent }.takeWhile { it !is Scene }

    /** Restores [parent] on every descendant from [children] (after decoding, links are missing). */
    fun linkChildren() {
        children.forEach { child ->
            child.parent = this
            child.linkChildren()
        }
        EcsChanges.touch()
    }

    /** Reports (see [MainThread]) a scene mutation attempted off the main thread while attached to a [Scene]. */
    fun assertSceneMutationOnMainThread(what: String) {
        if (MainThread.isMainThread()) return
        var node: GameObject? = this
        while (node != null) {
            if (node is Scene) {
                if (node.isPreparing) return
                MainThread.assertOnMainThread("Scene mutation ($what on '$name')")
                return
            }
            node = node.parent
        }
    }

    /** Moves [child] under this object, at [index] among [children] (appended when out of range). */
    open fun addChild(child: GameObject, index: Int = -1) {
        assertSceneMutationOnMainThread("addChild")
        child.parent?.removeChild(child)
        child.parent = this
        if (index in 0..children.size) children.add(index, child) else children.add(child)
        EcsChanges.touch()
    }

    fun removeChild(child: GameObject) {
        assertSceneMutationOnMainThread("removeChild")
        children.remove(child)
        child.parent = null
        EcsChanges.touch()
    }

    open fun start() {}

    open fun reset() {
        components.forEach { component -> component.reset() }
    }

    open fun update(dt: Float) {
        if (!isEnabled) return
        components.forEach {
            if (it.enabled) it.update(dt)
        }
    }

    /** Gives this object a new identity: a new session [uId] and a new persistent [guid] (copies, prefab instances). */
    fun generateUid() {
        uId = ID_COUNTER.getAndIncrement()
        guid = newGuid()
    }

    fun destroy() {
        this.isDead = true
        components.forEach { it.destroy() }
    }

    fun copy(serializer: Serializer): GameObject {
        val objAsJSON = serializer.encode(this)
        val result = serializer.decode<GameObject>(objAsJSON)
        result.linkChildren()
        // The whole copy gets new ids, children included, so the scene never holds two objects with one guid.
        fun renew(go: GameObject) {
            go.generateUid()
            go.components.forEach {
                it.generateId()
                it.init(go) // Re-initialize with the new parent
            }
            go.children.forEach(::renew)
        }
        renew(result)

        // Restore transform reference
        val currentTransform = getComponent<Transform>() ?: return result
        result.getComponent<Transform>()?.let {
            it.scale.set(currentTransform.scale)
            it.rotation.set(currentTransform.rotation)
            it.translation.set(currentTransform.translation)
        }

        return result
    }

    override fun toString(): String {
        return super.toString() + "::$name"
    }
}

/** [GameObject.children] as a plain list, leaving out runtime-only objects (ECS-19). */
internal object PersistentChildrenSerializer : KSerializer<MutableList<GameObject>> {
    private val delegate by lazy { ListSerializer(GameObject.serializer()) }
    override val descriptor: SerialDescriptor get() = delegate.descriptor
    override fun serialize(encoder: Encoder, value: MutableList<GameObject>) =
        delegate.serialize(encoder, value.filterNot { it.isRuntimeOnly })
    override fun deserialize(decoder: Decoder): MutableList<GameObject> = delegate.deserialize(decoder).toMutableList()
}

/** Atomic: scenes are decoded and prepared on loader threads while the main thread creates objects (ECS-36). */
private val ID_COUNTER = java.util.concurrent.atomic.AtomicInteger(0)

fun gameObjectIdCounter(): Int = ID_COUNTER.get()

const val LAYER_COUNT = 32
const val ALL_LAYERS_MASK = -1

fun layerBit(layer: Int): Int = 1 shl layer

/** A new persistent object id: 32 lowercase hex digits, the same format as asset GUIDs. */
fun newGuid(): String = java.util.UUID.randomUUID().toString().replace("-", "")
