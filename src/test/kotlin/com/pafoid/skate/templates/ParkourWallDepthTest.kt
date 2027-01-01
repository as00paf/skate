package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ParkourWallDepthTest {
    private class Shown(val move: TraversalState, val who: String, val deep: Map<CharacterSkin.Part, Float>)

    private fun intoTheWall(p: Vector3f) = minOf(LEDGE_FACE - p.z, LEDGE_TOP - p.y)

    private fun hangShimmyAndJumpBack(): List<Shown> = ParkourCourse().use { course ->
        val skins = listOf("Jimbo", "James").associateWith { CharacterSkin("assets/Models/${it.lowercase()}.glb") }
        val shown = ArrayList<Shown>()
        val run = FlowRun("into the wall", ParkourFlowCourses.ledgeAhead, FRAMES) {
            val hung = framesIn(TraversalState.HANG)
            val along = framesIn(TraversalState.SHIMMY)
            if (hung == 0) hold(CharacterActions.MOVE_Y, if (z > JUMP_Z) 1f else 0f)
            tapOnce(CharacterActions.JUMP, whenever = z < JUMP_Z)
            val goes = hung > HANG_FRAMES && along < 2 * SHIMMY_FRAMES
            hold(CharacterActions.MOVE_X, if (!goes) 0f else if (along < SHIMMY_FRAMES) 1f else -1f)
            if (hung > HANG_FRAMES + STILL_FRAMES) hold(CharacterActions.MOVE_Y, -1f)
            tapOnce(CharacterActions.JUMP, "off", framesIn(TraversalState.DROP) > 2)
            val scene = requireNotNull(course.engine.sceneManager.currentScene)
            val runner = requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER))
            if (now.move in HOLDING && hung > FADED_FRAMES) {
                skins.forEach { (who, skin) -> shown += Shown(now.move, who, skin.deepest(runner, ::intoTheWall)) }
            }
        }
        ParkourFlow(course).record(run)
        shown
    }

    @Test
    fun OnTheEdge_ThePalmsLieOnIt_AndTheFeetAreOnTheWall() {
        val shown = hangShimmyAndJumpBack()
        assertEquals(HOLDING, shown.map { it.move }.toSet())
        val tooDeep = shown.groupBy { it.move to it.who }.flatMap { (at, frames) ->
            CharacterSkin.Part.entries.mapNotNull { part ->
                val deep = frames.maxOf { it.deep.getValue(part) }
                val pushes = at.first == TraversalState.JUMP_BACK && part == CharacterSkin.Part.FOOT
                val limit = if (pushes) PUSHING else ON_IT
                if (deep > limit) "$at: $part ${deep * 100} cm" else null
            }
        }
        assertEquals(emptyList<String>(), tooDeep)
        for ((who, hung) in shown.filter { it.move == TraversalState.HANG }.groupBy { it.who }) {
            val feet = hung.last().deep.getValue(CharacterSkin.Part.FOOT)
            assertTrue(feet > -ON_IT, "$who: the feet hang ${-feet} m off the wall")
        }
    }

    private companion object {
        val HOLDING = setOf(TraversalState.HANG, TraversalState.SHIMMY, TraversalState.JUMP_BACK)
        const val LEDGE_FACE = -5f
        const val LEDGE_TOP = 2.2f
        const val FRAMES = 420
        const val JUMP_Z = -4.4f
        const val HANG_FRAMES = 60
        const val SHIMMY_FRAMES = 50
        const val STILL_FRAMES = 40

        const val FADED_FRAMES = 15

        const val ON_IT = 0.01f
        const val PUSHING = 0.045f
    }
}
