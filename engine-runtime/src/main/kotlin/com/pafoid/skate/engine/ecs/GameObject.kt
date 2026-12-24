package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.MainThread
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.KSerializer
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Quaternionfc
import org.joml.Vector3f
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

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
        set(value) {
            if (field && !value) switchedOffAt = SwitchOffs.next()
            field = value
        }

    /** The [SwitchOffs] number of the last time this object itself was switched off; 0 for never. */
    @Transient
    internal var switchedOffAt = 0L
        private set

    var isVisible = true
    var isLocked = false

    var tag: String = ""

    @SerialName("components")
    @Serializable(with = SavedComponentsSerializer::class)
    private val componentList = mutableListOf<Component>()

    /** In order. Read-only: change it with `addComponent`, `attachComponent` and `removeComponent`. */
    val components: List<Component> get() = componentList

    /**
     * The object this one hangs under. Top-level objects have their [Scene] as parent (set by [addChild],
     * `GameObjectManager.addGameObject` and scene loading via [linkChildren]); only a detached object or a
     * Scene itself has none. Not serialized: links are rebuilt from [children] on load.
     */
    @Transient
    var parent: GameObject? = null

    /**
     * Children in order. Runtime-only ones ([isRuntimeOnly]) are skipped when saving, so scene files, prefabs, the
     * clipboard and Play snapshots never contain them. So are destroyed ones ([isDead]) that `GameObjectManager` has
     * not swept yet.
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

    /** World position from the local TRS chain, so it is current even before the frame's world-matrix rebuild. */
    val worldPosition: Vector3f get() = worldMatrix().getTranslation(Vector3f())

    /** World rotation, computed like [worldPosition]. */
    val worldRotation: Quaternionf get() = worldMatrix().getUnnormalizedRotation(Quaternionf()).normalize()

    /**
     * Places this object at the world [position] and [rotation] by setting its local translation and orientation
     * from its parent's world pose; at the root it is a plain set. Scale is left alone.
     */
    fun setWorldPose(position: Vector3f, rotation: Quaternionfc) {
        val transform = getComponent<Transform>() ?: return
        val parentWorld = parent?.takeIf { it !is Scene }?.worldMatrix() ?: Matrix4f()
        val inverse = parentWorld.invert(Matrix4f())
        transform.translation.set(inverse.transformPosition(Vector3f(position)))
        transform.setOrientation(inverse.getUnnormalizedRotation(Quaternionf()).normalize().mul(rotation))
    }

    /** World matrix from the local TRS chain, current even before the frame's world-matrix rebuild. */
    fun worldMatrix(): Matrix4f {
        val local = Matrix4f()
        getComponent<Transform>()?.let {
            local.translationRotateScale(it.translation, it.orientation, it.scale)
        }
        val up = parent?.takeIf { it !is Scene } ?: return local
        return up.worldMatrix().mul(local)
    }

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
                if (node.isPreparing || node.builderThread === Thread.currentThread()) return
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

    internal fun insertComponent(component: Component, index: Int = -1) {
        if (index in 0..componentList.size) componentList.add(index, component) else componentList.add(component)
        EcsChanges.touch()
    }

    internal fun removeComponentsIf(predicate: (Component) -> Boolean): Boolean {
        val removed = componentList.removeAll(predicate)
        if (removed) EcsChanges.touch()
        return removed
    }

    open fun start() {}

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
        fun renew(go: GameObject) {
            go.generateUid()
            go.components.forEach {
                it.generateId()
                it.init(go)
            }
            go.children.forEach(::renew)
        }
        renew(result)

        val currentTransform = getComponent<Transform>() ?: return result
        result.getComponent<Transform>()?.let {
            it.copyFrom(currentTransform)
        }

        return result
    }

    override fun toString(): String {
        return super.toString() + "::$name"
    }
}

internal object SavedComponentsSerializer : KSerializer<MutableList<Component>> {
    private val delegate = ListSerializer(PolymorphicSerializer(Component::class))
    override val descriptor: SerialDescriptor get() = delegate.descriptor
    override fun serialize(encoder: Encoder, value: MutableList<Component>) =
        delegate.serialize(encoder, value.mapNotNull { it.savedForm() })

    override fun deserialize(decoder: Decoder): MutableList<Component> = delegate.deserialize(decoder).toMutableList()
}

internal object PersistentChildrenSerializer : KSerializer<MutableList<GameObject>> {
    private val delegate by lazy { ListSerializer(GameObject.serializer()) }
    override val descriptor: SerialDescriptor get() = delegate.descriptor
    override fun serialize(encoder: Encoder, value: MutableList<GameObject>) {
        delegate.serialize(encoder, if (WithoutChildren.active) emptyList() else saved(value))
    }

    fun saved(children: List<GameObject>): List<GameObject> = children.filterNot { it.isRuntimeOnly || it.isDead }

    override fun deserialize(decoder: Decoder): MutableList<GameObject> = delegate.deserialize(decoder).toMutableList()
}

/** Atomic: scenes are decoded and prepared on loader threads while the main thread creates objects. */
private val ID_COUNTER = AtomicInteger(0)

fun newGuid(): String = UUID.randomUUID().toString().replace("-", "")
