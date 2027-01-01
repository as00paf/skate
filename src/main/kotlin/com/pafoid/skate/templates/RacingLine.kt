package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.ecs.components.Transform

private const val BEND_LEAD = 8f
private const val LONGEST_BEND_STEP = 16f

internal fun racingLine(name: String, start: Float): GameObject {
    val line = GameObject(name).addComponent(Transform())
        .addComponent(DrivingPathComponent(halfWidth = RacingTrack.HALF_WIDTH))
    linePlaces(start).forEachIndexed { i, along ->
        val point = RacingTrack.at(start + along).position
        line.addChild(GameObject("Point_%02d".format(i)).addComponent(Transform(point)))
    }
    return line
}

private fun linePlaces(start: Float): List<Float> {
    val bends = RacingTrack.corners.flatMap { bend ->
        val step = minOf(RacingTrack.at(bend.start).radius / 2f, LONGEST_BEND_STEP)
        val inside = RacingTrack.chunks(bend.start, bend.endInclusive, step).map { it.first }
        inside + listOf(bend.start - BEND_LEAD, bend.endInclusive, bend.endInclusive + BEND_LEAD)
    }
    val onStraights = listOf(RacingTrack.jump.start, RacingTrack.jump.endInclusive)
    val places = (bends + onStraights).map { RacingTrack.gap(start, it) }.sorted()
    val apart = places.zipWithNext().filter { (place, next) -> next - place > BEND_LEAD / 2f }.map { it.first }
    return listOf(0f) + apart + places.last()
}
