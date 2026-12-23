package com.pafoid.skate.engine.gameplay.weapons

import kotlinx.serialization.Serializable

/** What holding the aim action does with one weapon. */
@Serializable
data class AimDefinition(
    /** Magnification once aimed; 1 does not zoom. */
    val zoom: Float = 1.3f,
    /** Seconds from the hip to fully aimed, and back; 0 is at once. */
    val seconds: Float = 0.2f,
    /** Share of the weapon's spread left once aimed. */
    val spreadScale: Float = 0.35f,
    /** Share of the walk speed left once aimed. */
    val moveScale: Float = 0.6f,
)

/** How far a character has its weapon up, and what its shots of this frame do to the view. No engine references. */
class AimDownSights {
    /** 0 at the hip, 1 fully aimed. */
    var raised = 0f
        private set

    /** Degrees the shots of this frame push the view up. */
    var kick = 0f
        private set

    private var aim = AimDefinition()

    /** Magnification now. */
    val zoom: Float get() = blend(aim.zoom)

    val moveScale: Float get() = blend(aim.moveScale)

    /** A weapon swapped while aimed is lowered with its own zoom before the next one can come up. */
    fun update(next: AimDefinition, held: Boolean, dt: Float) {
        kick = 0f
        if (raised == 0f) aim = next
        val step = if (aim.seconds <= 0f) 1f else dt / aim.seconds
        raised = (if (held && aim == next) raised + step else raised - step).coerceIn(0f, 1f)
    }

    fun shot(recoil: Float) {
        kick += recoil
    }

    fun clear() {
        raised = 0f
        kick = 0f
    }

    private fun blend(aimed: Float): Float = 1f + (aimed - 1f) * raised
}
