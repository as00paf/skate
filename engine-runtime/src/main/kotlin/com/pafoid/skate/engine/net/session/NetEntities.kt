package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.net.NetBodies
import com.pafoid.skate.engine.net.RigidBodyNetBodies

/**
 * The game world a [NetSession] replicates: spawning prefabs by id (the scripts' prefab spawn in the engine) and the
 * loaded scene's objects. Every peer must resolve the same prefab ids.
 */
interface NetEntities {
    /** Creates [prefabId] in the loaded scene; null (and a log line from the game) when it cannot. */
    fun spawn(prefabId: String): GameObject?

    fun despawn(go: GameObject)

    /** Objects of the loaded scene that carry a NetworkIdentity: every peer adopts them at scene loads. */
    fun sceneObjects(): List<GameObject>

    /** No world: nothing spawns, nothing is adopted. */
    object None : NetEntities {
        override fun spawn(prefabId: String): GameObject? = null
        override fun despawn(go: GameObject) = Unit
        override fun sceneObjects(): List<GameObject> = emptyList()
    }
}

/**
 * The game world of a [NetSession]: how it loads scenes ([loadScene]), what it replicates ([entities]), how it
 * switches their physics ([bodies]) and the local player's input ([input], sampled for [NetInputs]; null when the
 * game has none).
 *
 * [loadScene] returns false when there is no such scene. Otherwise it calls `opened` once, during the call or later:
 * true when the scene is the loaded one ([entities] then gives its objects), false when it could not be opened.
 */
class NetWorld(
    val loadScene: (name: String, opened: (Boolean) -> Unit) -> Boolean,
    val entities: NetEntities = NetEntities.None,
    val bodies: NetBodies = RigidBodyNetBodies,
    val input: () -> InputReader? = { null },
)
