package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputReader

data class InputContextRequest(
    val context: InputContext,
    val priority: Int = 0,
    val blocking: ContextBlocking = ContextBlocking.CONSUME_BOUND,
)

/** Steps read their own actions here instead of reinterpreting the generic character fields. [NONE] reads nothing. */
interface ActionQuery {
    fun isDown(action: String): Boolean
    fun wasPressed(action: String): Boolean
    fun value(action: String): Float

    /** Call it every frame with the current wish. The engine releases them when play stops or the scene changes. */
    fun holdContexts(contexts: List<InputContextRequest>)

    companion object {
        val NONE: ActionQuery = object : ActionQuery {
            override fun isDown(action: String) = false
            override fun wasPressed(action: String) = false
            override fun value(action: String) = 0f
            override fun holdContexts(contexts: List<InputContextRequest>) {}
        }

        /** Null [hold] ignores contexts. */
        fun of(reader: InputReader, hold: ((List<InputContextRequest>) -> Unit)? = null): ActionQuery = object : ActionQuery {
            override fun isDown(action: String) = reader.isActionDown(action)
            override fun wasPressed(action: String) = reader.wasActionPressed(action)
            override fun value(action: String) = reader.actionValue(action)
            override fun holdContexts(contexts: List<InputContextRequest>) { hold?.invoke(contexts) }
        }
    }
}
