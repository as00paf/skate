package com.pafoid.skate.engine.gameplay.ai

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.getComponent

/** Sides in a fight: an AI's faction is its own; a player's is [PLAYER]; anything else has none. */
object Factions {
    const val PLAYER = "player"

    /** [go]'s faction; blank when it takes no side (a crate, a prop). */
    fun of(go: GameObject?): String {
        if (go == null) return ""
        go.getComponent<AiComponent>()?.let { return it.faction }
        return if (go.getComponent<PlayerController>() != null) PLAYER else ""
    }

    /** [a] and [b] are on one side: both have the same, non-blank faction. */
    fun allied(a: GameObject?, b: GameObject?): Boolean = of(a).let { it.isNotBlank() && it == of(b) }

    /** [a] and [b] are on different sides, both taking one. */
    fun hostile(a: GameObject?, b: GameObject?): Boolean {
        val fa = of(a)
        val fb = of(b)
        return fa.isNotBlank() && fb.isNotBlank() && fa != fb
    }
}
