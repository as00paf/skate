package com.pafoid.skate.android

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.host.ScriptLanguage

internal object SceneScripts {
    fun under(root: GameObject): List<ScriptComponent> =
        listOfNotNull(root.getComponent<ScriptComponent>()?.takeIf { it.enabled && it.path.isNotBlank() }) +
            root.children.flatMap(::under)

    fun of(language: ScriptLanguage, paths: List<String>): List<String> =
        paths.filter { it.substringAfterLast('.').lowercase() in language.extensions }
}
