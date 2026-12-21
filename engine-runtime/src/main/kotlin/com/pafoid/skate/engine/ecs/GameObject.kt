package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.MainThread
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.toDegreesF
import com.pafoid.skate.engine.utils.toRadiansF
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.asin
import kotlin.math.atan2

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

    /** World position from the local TRS chain, so it is current even before the frame's world-matrix rebuild. */
    val worldPosition: Vector3f get() = worldMatrix().getTranslation(Vector3f())

    /** World rotation, computed like [worldPosition]. */
    val worldRotation: Quaternionf get() = worldMatrix().getUnnormalizedRotation(Quaternionf()).normalize()

    /**
     * Places this object at the world [position] and [rotation] by setting its local translation and rotation
     * (degrees) from its parent's world pose; at the root it is a plain set. Scale is left alone.
     */
    fun setWorldPose(position: Vector3f, rotation: Quaternionf) {
        val transform = getComponent<Transform>() ?: return
        val parentWorld = parent?.takeIf { it !is Scene }?.worldMatrix() ?: Matrix4f()
        val inverse = parentWorld.invert(Matrix4f())
        transform.translation.set(inverse.transformPosition(Vector3f(position)))
        val local = Matrix4f().rotation(inverse.getUnnormalizedRotation(Quaternionf()).normalize().mul(rotation))
        // Matches TransformSystem: R = Rx * Ry * Rz.
        val x = atan2(-local.m21(), local.m22())
        val y = asin(local.m20().coerceIn(-1f, 1f))
        val z = atan2(-local.m10(), local.m00())
        transform.rotation.set(x.toDegreesF(), y.toDegreesF(), z.toDegreesF())
    }

    /** World matrix from the local TRS chain, current even before the frame's world-matrix rebuild. */
    fun worldMatrix(): Matrix4f {
        val local = Matrix4f()
        getComponent<Transform>()?.let {
            local.translate(it.translation)
                .rotate(it.rotation.x.toRadiansF(), 1f, 0f, 0f)
                .rotate(it.rotation.y.toRadiansF(), 0f, 1f, 0f)
                .rotate(it.rotation.z.toRadiansF(), 0f, 0f, 1f)
                .scale(it.scale)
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

    open fun start() {}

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

const val LAYER_COUNT = 32
const val ALL_LAYERS_MASK = -1

fun layerBit(layer: Int): Int = 1 shl layer

fun newGuid(): String = UUID.randomUUID().toString().replace("-", "")
