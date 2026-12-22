package com.pafoid.skate.engine.gameplay.ik

import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DeckFeetTest {
    private val boardRight = Vector3f(1f, 0f, 0f)

    @Test
    fun ToeSide_SidewaysRiderFacesItsToes_NoseFirstRiderStandsAsItsStance() {
        val noseFirst = Vector3f(0f, 0f, 1f)
        assertEquals(1f, DeckFeet.toeSide(Vector3f(1f, 0f, 0f), boardRight, true), "facing the board's right")
        assertEquals(-1f, DeckFeet.toeSide(Vector3f(-1f, 0f, 0.2f).normalize(), boardRight, false), "facing its left")
        assertEquals(-1f, DeckFeet.toeSide(noseFirst, boardRight, leftFootForward = true), "regular: the board's left")
        assertEquals(1f, DeckFeet.toeSide(noseFirst, boardRight, leftFootForward = false), "goofy: its right")
    }

    @Test
    fun Lift_RaisesAlongTheDeckUp_AndMovesAlongItsRight() {
        val tilted = Quaternionf().rotationZ(Math.PI.toFloat() / 2f)
        val goal = DeckFeet.lift(tilted, 0.2f, 0.1f, Vector3f(1f, 2f, 3f))
        assertEquals(1f - 0.2f, goal.x, 1e-5f, "deck up is world -X once rolled a quarter turn")
        assertEquals(2f + 0.1f, goal.y, 1e-5f, "deck right is world +Y")
        assertEquals(3f, goal.z, 1e-5f)
        val same = Vector3f(1f, 2f, 3f)
        assertEquals(same, DeckFeet.lift(tilted, 0f, 0f, Vector3f(same)), "nothing to add")
    }
}
