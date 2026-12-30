package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.assets.serialization.FileVersion
import com.pafoid.skate.engine.ecs.prefab.PrefabSource
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import com.pafoid.skate.engine.render.marks.SurfaceMarks
import com.pafoid.skate.engine.terrain.surface.MeshTrails
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.io.File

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

    fun setSelection(objects: Collection<GameObject>) {
        selection.clear()
        objects.forEach { addToSelection(it) }
    }

    fun findByTag(tag: String): List<GameObject> = collectWhere { it.tag == tag }

    fun findFirstByTag(tag: String): GameObject? = findByTag(tag).firstOrNull()

    @Transient
    private var nameIndex: Map<String, List<GameObject>> = emptyMap()

    @Transient
    private var nameIndexVersion = -1L

    /**
     * The object called [name] at any depth, the shallowest first (pre-order among equals), skipping [exclude].
     * Backed by an index rebuilt when [EcsChanges] moved; a stale hit (renamed or removed since) falls back to a scan.
     */
    fun findByName(name: String, exclude: GameObject? = null): GameObject? {
        if (nameIndexVersion != EcsChanges.version) {
            nameIndex = buildNameIndex()
            nameIndexVersion = EcsChanges.version
        }
        if (name.isEmpty()) return null
        val hit = nameIndex[name]?.firstOrNull { it !== exclude }?.takeIf { it.isCurrent(name) }
        return hit ?: findShallowest(name, exclude)
    }

    private fun GameObject.isCurrent(name: String) = !isDead && this.name == name && rootScene() === this@Scene

    private fun GameObject.rootScene(): GameObject? {
        var node: GameObject? = this
        while (node != null && node !is Scene) node = node.parent
        return node
    }

    private fun buildNameIndex(): Map<String, List<GameObject>> {
        val index = HashMap<String, MutableList<GameObject>>()
        var level = children.toList()
        while (level.isNotEmpty()) {
            level.forEach { index.getOrPut(it.name) { ArrayList(1) }.add(it) }
            level = level.flatMap { it.children }
        }
        return index
    }

    private fun findShallowest(name: String, exclude: GameObject?): GameObject? {
        var level = children.toList()
        while (level.isNotEmpty()) {
            level.firstOrNull { it !== exclude && it.name == name }?.let { return it }
            level = level.flatMap { it.children }
        }
        return null
    }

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

    /** Runtime state: never saved to scene files or snapshots. */
    @Transient
    var isRunning: Boolean = false

    @Transient
    var isPaused: Boolean = false

    /**
     * Set to play a recorded replay: the scene enters replay mode at the next frame, and leaves it (the live state
     * restored) when set back to null. Runtime state, never saved.
     */
    @Transient
    var replay: ReplayPlayback? = null

    /** Tyre marks and bullet holes laid while the scene runs. Runtime state, never saved. */
    @Transient
    val surfaceMarks = SurfaceMarks()

    /** Trails pressed into the scene's meshes while it runs. Never in scene files; save games keep them. */
    @Transient
    val meshTrails = MeshTrails()

    /**
     * Set while [SceneManager.prepareScene] sets up this scene before it opens, possibly on a loader thread. Nothing
     * else sees the scene then, so mutating it off the main thread is allowed.
     */
    @Transient
    @Volatile
    internal var isPreparing: Boolean = false

    /**
     * The thread that built this scene while nothing else can see it (a template or a loader running in the
     * background); it may mutate it there. [SceneManager] clears it when the scene opens.
     */
    @Transient
    @Volatile
    internal var builderThread: Thread? = Thread.currentThread()

    @Transient
    @Volatile
    internal var isPrepared: Boolean = false

    /** Unsaved changes. Editor state, never saved: a file must not differ by whether it was dirty when saved. */
    @Transient
    var isDirty: Boolean = false

    /**
     * The scene file this scene was read from or last written to, absolute and normalized: saving writes there,
     * whatever the scene is called. Null for a scene that has no file yet. Editor state, never saved.
     */
    @Transient
    var sourceFile: File? = null
        set(value) {
            field = value?.absoluteFile?.normalize()
        }

    /**
     * What [sourceFile], or a prefab stage's `.prefab`, holds as far as this scene knows. Null when nobody recorded
     * it. Editor state, never saved.
     */
    @Transient
    var fileVersion: FileVersion? = null

    /** Where saving writes this scene: its [sourceFile], or `<name>.scene` in [newSceneDir] when it has none. */
    fun saveFile(newSceneDir: File): File = sourceFile ?: File(newSceneDir, "$name.scene").absoluteFile.normalize()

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
