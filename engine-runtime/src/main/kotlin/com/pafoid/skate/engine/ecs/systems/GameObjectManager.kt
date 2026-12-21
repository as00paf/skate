package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getAllChildren

class GameObjectManager : System(priority = ExecutionPriority.EARLY) {

    override fun init(scene: Scene) {
        super.init(scene)
        scene.getAllChildren().forEach {
            it.components.forEach { component -> component.init(it) }
            it.start()
        }
    }

    override fun start() {
        scene.children.forEach { go ->
            go.start()
        }
    }

    /** Runs in edit mode too, but only to sweep destroyed objects: objects update in Play only. */
    override val runsInEditMode: Boolean get() = true

    /** Sweeps dead objects at every depth, then updates the top-level objects in Play. */
    override fun update(dt: Float) {
        sweepDead(scene)
        if (!scene.isRunning) return
        for (go in scene.children.toTypedArray()) go.update(dt)
    }

    /**
     * Removes every [GameObject.isDead] object from its parent's children, at any depth, and detaches it; the
     * subtree of a dead object goes with it.
     */
    private fun sweepDead(node: GameObject) {
        val iterator = node.children.iterator()
        while (iterator.hasNext()) {
            val go = iterator.next()
            if (go.isDead) {
                iterator.remove()
                go.parent = null
                EcsChanges.touch()
                continue
            }
            sweepDead(go)
        }
    }

    /** Clears [GameObject.isDead], so an object removed by [removeGameObject] can be re-added (undo of delete). */
    fun addGameObject(gameObject: GameObject, parent: GameObject = scene, index: Int = -1) {
        scene.assertSceneMutationOnMainThread("addGameObject")
        gameObject.isDead = false
        parent.addChild(gameObject, index)
        gameObject.start()
    }

    fun removeGameObject(gameObject: GameObject) {
        scene.assertSceneMutationOnMainThread("removeGameObject")
        (gameObject.parent ?: scene).removeChild(gameObject)
        gameObject.destroy()
    }

    private val idIndex = HashMap<Int, GameObject>()
    private var indexVersion = -1L
    private var indexRoot: Scene? = null

    var indexRebuildCount = 0
        private set

    /**
     * Backed by an id index rebuilt lazily when the scene or the [EcsChanges] version changes. If two objects share an
     * id, the first in pre-order wins.
     */
    fun getGameObject(id: Int): GameObject? {
        val currentRoot = scene
        if (indexVersion != EcsChanges.version || indexRoot !== currentRoot) {
            idIndex.clear()
            fun walk(node: GameObject) {
                for (child in node.children) {
                    idIndex.putIfAbsent(child.uId, child)
                    walk(child)
                }
            }
            walk(currentRoot)
            indexVersion = EcsChanges.version
            indexRoot = currentRoot
            indexRebuildCount++
        }
        return idIndex[id]
    }

    override fun destroy() {
        scene.children.forEach { it.destroy() }
        scene.children.clear()
        EcsChanges.touch()
    }
}
