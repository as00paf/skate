package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.ClimbKind
import org.joml.Vector3f

internal object ParkourYard {
    const val LEFT = -150f
    const val FAR = -190f

    private val GAPS = listOf(1f, 1f, 1.5f, 2f, 2f, 3f, 3f, 4f, 5f, 7f)
    private const val RISE = 0.3f
    private const val BLOCK = 2.5f

    private fun block(
        x: ClosedFloatingPointRange<Float>, ahead: ClosedFloatingPointRange<Float>, y: ClosedFloatingPointRange<Float>,
        climb: ClimbKind? = null, limit: LabLimit = LabLimit.PLAIN,
    ) = LabCourse.climbable(
        labBox(ahead.start, ahead.endInclusive, y.start, y.endInclusive, limit, x.start, x.endInclusive), climb,
    )

    private fun rising(): List<LabBlock> {
        var ahead = 0f
        return (0..GAPS.size).map { i ->
            if (i > 0) ahead += BLOCK + GAPS[i - 1]
            block(-22f..-19f, ahead..ahead + BLOCK, 0f..(i + 1) * RISE, limit = LabLimit.WITHIN)
        }
    }

    private fun stairs(): List<LabBlock> = (0 until 5).map { i ->
        block(14f..18f, 26f + i * 0.3f..28f, 0f..(i + 1) * 0.2f)
    }

    private fun walls() = listOf(
        block(6f..14f, 8f..10f, 0f..2.2f),
        block(12f..14f, 2f..8f, 0f..2.2f),
        block(18f..20f, 2f..10f, 0f..3.2f, ClimbKind.WALL),
        block(22f..22.5f, 14f..26f, 0f..4f, limit = LabLimit.WITHIN),
    )

    private fun climbs() = listOf(
        block(-8f..-4f, 14.1f..18f, 0f..3f),
        block(-6.3f..-5.7f, 14f..14.1f, 0f..3f, ClimbKind.LADDER),
        block(-1.08f..-0.92f, 14f..14.16f, 0f..6f, ClimbKind.POLE),
        block(2.92f..3.08f, 14f..14.16f, 0f..6f, ClimbKind.POLE),
        block(-2.5f..1f, 17f..20f, 0f..3f),
    )

    private fun overhead() = listOf(
        block(5.6f..6.4f, 16f..26f, 2.4f..2.48f, ClimbKind.BARS),
        block(5.6f..5.7f, 15.8f..15.9f, 0f..2.48f), block(6.3f..6.4f, 15.8f..15.9f, 0f..2.48f),
        block(5.6f..5.7f, 26.1f..26.2f, 0f..2.48f), block(6.3f..6.4f, 26.1f..26.2f, 0f..2.48f),
        block(10f..13f, 17f..17.08f, 2.6f..2.68f, ClimbKind.SWING),
        block(9.8f..9.9f, 17f..17.1f, 0f..2.68f), block(13.1f..13.2f, 17f..17.1f, 0f..2.68f),
    )

    private fun low() = listOf(
        block(-14f..-10f, 8f..8.4f, 0f..1f, limit = LabLimit.WITHIN),
        block(-14f..-10f, 14f..15f, 1.4f..2.2f, limit = LabLimit.WITHIN),
        block(-14f..-10f, 22f..22.4f, 0f..0.8f, limit = LabLimit.WITHIN),
        block(-14f..-10f, 30f..34f, 1.2f..1.6f, limit = LabLimit.WITHIN),
    )

    private fun balance() = listOf(
        block(-6f..-3f, 26f..28f, 0f..0.35f),
        block(-4.65f..-4.35f, 28f..36f, 0.05f..0.35f, limit = LabLimit.WITHIN),
        block(-6f..-3f, 36f..38f, 0f..0.35f),
    )

    private fun tower() = listOf(
        block(10f..18f, 38f..41f, 0f..3f),
        block(13.7f..14.3f, 37.9f..38f, 0f..3f, ClimbKind.LADDER),
    )

    val station = LabStation(
        "yard", emptyList(), "free",
        rising() + stairs() + walls() + climbs() + overhead() + low() + balance() + tower(), goal = null,
        pools = listOf(LabPool(labBox(41f, 57f, -4f, 0f, LabLimit.PLAIN, 8f, 20f), -0.4f)),
        pad = Vector3f(0f, 0f, 7.5f),
    )
}
