package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.MainThread
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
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
     * Assigned once when the object is created, saved with the scene and kept on load, so saving an unchanged scene
     * writes the same bytes and two people's objects never share an id. Copies and prefab instances get a new one
     * ([generateUid]). Use it for references that are saved (e.g. joint targets).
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

    var tag: String = ""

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
     * Owned by a system that spawns it at runtime: never saved or copied with its parent, and not shown in the
     * hierarchy. Not serialized itself (a saved object is never runtime-only).
     */
    @Transient
    var isRuntimeOnly: Boolean = false

    val persistentChildren: List<GameObject> get() = children.filterNot { it.isRuntimeOnly }

    val isTopLevel: Boolean get() = parent is Scene

    fun ancestors(): Sequence<GameObject> = generateSequence(parent) { it.parent }.takeWhile { it !is Scene }

    fun linkChildren() {
        children.forEach { child ->
            child.parent = this
            child.linkChildren()
        }
        EcsChanges.touch()
    }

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

internal object PersistentChildrenSerializer : KSerializer<MutableList<GameObject>> {
    private val delegate by lazy { ListSerializer(GameObject.serializer()) }
    override val descriptor: SerialDescriptor get() = delegate.descriptor
    override fun serialize(encoder: Encoder, value: MutableList<GameObject>) =
        delegate.serialize(encoder, value.filterNot { it.isRuntimeOnly })
    override fun deserialize(decoder: Decoder): MutableList<GameObject> = delegate.deserialize(decoder).toMutableList()
}

/** Atomic: scenes are decoded and prepared on loader threads while the main thread creates objects. */
private val ID_COUNTER = AtomicInteger(0)

fun gameObjectIdCounter(): Int = ID_COUNTER.get()

const val LAYER_COUNT = 32
const val ALL_LAYERS_MASK = -1

fun layerBit(layer: Int): Int = 1 shl layer

fun newGuid(): String = UUID.randomUUID().toString().replace("-", "")
