package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.gameplay.ActionQuery
import com.pafoid.skate.engine.gameplay.InputContextRequest

/**
 * [down] actions are held, [pressed] went down this frame, [tapped] went down and up again within this frame (an
 * ollie tap pops at once), [values] gives analog actions.
 */
class FakeActions(
    var down: Set<String> = emptySet(),
    var pressed: Set<String> = emptySet(),
    var values: Map<String, Float> = emptyMap(),
    var tapped: Set<String> = emptySet(),
) : ActionQuery {
    /** What the behavior last asked to hold. */
    var held: List<InputContextRequest> = emptyList()
        private set

    override fun isDown(action: String) = action in down || action in pressed
    override fun wasPressed(action: String) = action in pressed || action in tapped
    override fun value(action: String) = values[action] ?: if (isDown(action)) 1f else 0f
    override fun holdContexts(contexts: List<InputContextRequest>) {
        held = contexts
    }

    companion object {
        fun skate(push: Boolean = false, manual: Boolean = false, ollie: Boolean = false) = FakeActions(
            down = setOfNotNull(SkateActions.PUSH.takeIf { push }, SkateActions.MANUAL.takeIf { manual }),
            tapped = setOfNotNull(SkateActions.OLLIE.takeIf { ollie }),
        )

        /** Trick stick at ([x], [y]), front foot at ([fx], [fy]). */
        fun sticks(x: Float = 0f, y: Float = 0f, fx: Float = 0f, fy: Float = 0f) = FakeActions(
            values = mapOf(SkateActions.TRICK_X to x, SkateActions.TRICK_Y to y, SkateActions.FRONT_X to fx, SkateActions.FRONT_Y to fy),
        )
    }
}
