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

    fun addToSelection(go: GameObject) {
        selection.remove(go)
        selection.add(go)
    }

    fun removeFromSelection(go: GameObject) {
        selection.remove(go)
    }

    fun toggleSelection(go: GameObject) {
        if (!selection.remove(go)) selection.add(go)
    }

    fun setSelection(objects: Collection<GameObject>) {
        selection.clear()
        objects.forEach { addToSelection(it) }
    }

    fun findByTag(tag: String): List<GameObject> = collectWhere { it.tag == tag }

    fun findFirstByTag(tag: String): GameObject? = findByTag(tag).firstOrNull()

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

    /** Runtime state: never saved to scene files or snapshots. */
    @Transient
    var isRunning: Boolean = false

    @Transient
    var isPaused: Boolean = false
    /**
     * Set while [SceneManager.prepareScene] sets up this scene before it opens, possibly on a loader thread. Nothing
     * else sees the scene then, so mutating it off the main thread is allowed.
     */
    @Transient
    @Volatile
    internal var isPreparing: Boolean = false

    @Transient
    @Volatile
    internal var isPrepared: Boolean = false

    /** Unsaved changes. Editor state, never saved: a file must not differ by whether it was dirty when saved. */
    @Transient
    var isDirty: Boolean = false

    /** A prefab stage's `.prefab`: saving writes that file instead of a scene file. Editor state, never saved. */
    @Transient
    var prefabSource: PrefabSource? = null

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
