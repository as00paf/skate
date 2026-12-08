package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.ecs.components.OceanComponent

/**
 * Setup mistakes in a scene that the engine tolerates but that do not do what the author expects; each is one warning
 * text. Pure: [com.pafoid.skate.engine.ecs.systems.SceneCheckSystem] reports them when the scene's structure changes.
 */
object SceneChecks {

    fun warnings(scene: Scene): List<String> = listOfNotNull(secondOcean(scene))

    /**
     * More than one enabled Ocean (ECS-45, REN-29 §3.5): only the first one in hierarchy order (depth-first, parents
     * before children, as `OceanRuntime.find` picks it) is drawn and simulated; the others are ignored.
     */
    fun secondOcean(scene: Scene): String? {
        val oceans = ArrayList<GameObject>()
        fun visit(go: GameObject) {
            if (go.components.any { it is OceanComponent && it.enabled }) oceans += go
            go.children.forEach(::visit)
        }
        visit(scene)
        if (oceans.size < 2) return null
        val ignored = oceans.drop(1).joinToString { "'${it.name}'" }
        return "Scene '${scene.name}' has ${oceans.size} Oceans, but only the first one (on '${oceans.first().name}') is used. " +
            "Remove or disable the Ocean on $ignored."
    }
}
