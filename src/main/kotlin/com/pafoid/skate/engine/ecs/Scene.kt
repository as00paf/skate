package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.ecs.prefab.PrefabSource
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
class Scene(@SerialName("sceneName") override var name: String = "MainScene") : GameObject(name) {

    @Transient
    var hoveredGameObject: GameObject? = null
    @Transient
    private val selection = LinkedHashSet<GameObject>()

    /** Ordered selection (oldest first); the last element is the primary object. */
    val selectedGameObjects: List<GameObject> get() = selection.toList()

    /**
     * Primary selected object (the most recently selected). Assigning replaces the whole
     * selection with that object (or clears it when null).
     */
    var selectedGameObject: GameObject?
        get() = selection.lastOrNull()
        set(value) {
            selection.clear()
            if (value != null) selection.add(value)
        }

    fun isSelected(go: GameObject): Boolean = go in selection

    /** Adds [go] to the selection and makes it the primary object. */
    fun addToSelection(go: GameObject) {
        selection.remove(go)
        selection.add(go)
    }

    fun removeFromSelection(go: GameObject) {
        selection.remove(go)
    }

    /** Removes [go] from the selection if present, otherwise adds it. */
    fun toggleSelection(go: GameObject) {
        if (!selection.remove(go)) selection.add(go)
    }

    /** Replaces the selection; the last element of [objects] becomes the primary object. */
    fun setSelection(objects: Collection<GameObject>) {
        selection.clear()
        objects.forEach { addToSelection(it) }
    }

    /** All descendants carrying [tag], pre-order. */
    fun findByTag(tag: String): List<GameObject> = collectWhere { it.tag == tag }

    fun findFirstByTag(tag: String): GameObject? = findByTag(tag).firstOrNull()

    /** First descendant named [name] in pre-order (any depth), skipping [exclude]; null when none. */
    fun findFirstByName(name: String, exclude: GameObject? = null): GameObject? {
        fun walk(node: GameObject): GameObject? {
            for (child in node.children) {
                if (child !== exclude && child.name == name) return child
                walk(child)?.let { return it }
            }
            return null
        }
        return walk(this)
    }

    /** All descendants whose layer is set in [layerMask] (bit i = layer i), pre-order. */
    fun findByLayer(layerMask: Int): List<GameObject> = collectWhere { (layerMask and layerBit(it.layer)) != 0 }

    private fun collectWhere(predicate: (GameObject) -> Boolean): List<GameObject> {
        val out = ArrayList<GameObject>()
        fun walk(node: GameObject) {
            for (child in node.children) {
                if (predicate(child)) out.add(child)
                walk(child)
            }
        }
        walk(this)
        return out
    }

    fun clearSelection() {
        selection.clear()
    }

    /** In Play (set by the engine each frame). Runtime state: never saved to scene files or snapshots. */
    @Transient
    var isRunning: Boolean = false

    /** In Play but paused (pause menu); set by [com.pafoid.skate.engine.ecs.systems.SystemManager.paused]. */
    @Transient
    var isPaused: Boolean = false
    /**
     * Set while [SceneManager.prepareScene] sets up this scene before it opens, possibly on a loader thread (ECS-36).
     * Nothing else sees the scene then, so mutating it off the main thread is allowed.
     */
    @Transient
    @Volatile
    internal var isPreparing: Boolean = false

    /** True once [SceneManager.prepareScene] ran: opening the scene skips that part (ECS-36). */
    @Transient
    @Volatile
    internal var isPrepared: Boolean = false

    /** Unsaved changes. Editor state, never saved: a file must not differ by whether it was dirty when saved. */
    @Transient
    var isDirty: Boolean = false

    /**
     * Set when this scene is a prefab stage (ECS-23): the `.prefab` it edits. Saving writes that file instead of a
     * scene file. Editor state, never saved.
     */
    @Transient
    var prefabSource: PrefabSource? = null

    /** The prefab being edited: a prefab stage's one saved top-level object; null in a normal scene. */
    val prefabRoot: GameObject? get() = if (prefabSource == null) null else children.firstOrNull { !it.isRuntimeOnly }

    /** A prefab stage keeps one top-level object: anything else added at top level goes under [prefabRoot]. */
    override fun addChild(child: GameObject, index: Int) {
        val root = prefabRoot
        if (root != null && child !== root && !child.isRuntimeOnly) root.addChild(child) else super.addChild(child, index)
    }

    override fun start() {
        isRunning = true
        super.start()
    }

    fun destroyScene() {
        super.destroy()
    }
}
