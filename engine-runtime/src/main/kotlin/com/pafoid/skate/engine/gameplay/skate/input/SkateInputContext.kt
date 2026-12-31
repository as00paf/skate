package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.gameplay.ActionQuery
import com.pafoid.skate.engine.gameplay.InputContextRequest
import com.pafoid.skate.engine.input.ContextBlocking

/**
 * Above `gameplay` and consuming the sources it binds, so the sticks, A and X ride instead of walking, looking around
 * and jumping.
 */
object SkateInputContext {
    const val PRIORITY = 10

    val REQUEST = InputContextRequest(SkateActions.CONTEXT, PRIORITY, ContextBlocking.CONSUME_BOUND)

    private val riding = listOf(REQUEST)

    fun wanted(mounted: Boolean): List<InputContextRequest> = if (mounted) riding else emptyList()

    fun sync(actions: ActionQuery, mounted: Boolean) = actions.holdContexts(wanted(mounted))
}
