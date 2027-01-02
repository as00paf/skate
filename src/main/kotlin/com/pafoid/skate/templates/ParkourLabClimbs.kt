package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.ClimbKind
import org.joml.Vector3f

internal object ParkourLabClimbs {
    private const val DEPTH = 4f
    private const val LADDER = 0.3f
    private const val THIN = 0.08f
    private const val PLATE = 2.5f
    private const val TOUCHING = 112
    private const val PLATE_TOP = 2.2f
    private const val WIDE = 4f
    private const val DECK_NEAR = 0.65f
    private const val DECK_TOP = 1.2f

    val climbs: List<LabStation> = listOf(
        wall(3f, 0f, LabLimit.WITHIN, 325),
        wall(6f, 0f, LabLimit.WITHIN, 655),
        wall(4f, 5f, LabLimit.WITHIN, 440),
        wall(4f, 15f, LabLimit.AT, 400),
        LabStation(
            "climb_roof", listOf(metres(1.2f)), "holds_roof",
            listOf(
                labBox(0f, DEPTH, 0f, 3f, LabLimit.PAST).climbs(ClimbKind.WALL),
                labBox(-0.3f, DEPTH, 4.2f, 4.4f, LabLimit.PLAIN),
            ),
            labBox(-0.8f, 0f, 0.8f, 3f, LabLimit.PLAIN), listOf(up(420)),
        ),
        ladder(3f, 0f, LabLimit.WITHIN, 300),
        ladder(6f, 0f, LabLimit.WITHIN, 610),
        ladder(3f, 45f, LabLimit.WITHIN, 300),
        ladder(3f, 60f, LabLimit.AT, 300),
        ladder(3f, 70f, LabLimit.PAST, 220),
        LabStation(
            "ladder_top", listOf(metres(3f)), "climbs_ladder_down",
            listOf(
                labBox(-ParkourLab.RUN_UP - 1f, 0f, 0f, 3f, LabLimit.WITHIN),
                labBox(0f, THIN, 0f, 3f, LabLimit.PLAIN, -LADDER, LADDER).climbs(ClimbKind.LADDER),
            ),
            labGoal(0f, 1f, -0.1f),
            listOf(
                LabDrive(440) {
                    walk(ParkourLabEdges.AT_EDGE)
                    crouch(ParkourLabEdges.AT_EDGE + 20, ParkourLabEdges.AT_EDGE + 50)
                    back(290, 415)
                },
            ),
            pad = Vector3f(0f, 3f, ParkourLab.RUN_UP),
        ),
        pole(0.05f, LabLimit.WITHIN),
        pole(0.15f, LabLimit.WITHIN),
        pole(0.5f, LabLimit.AT),
        poleToLedge(1.5f, LabLimit.WITHIN),
        poleToLedge(3f, LabLimit.AT),
        LabStation(
            "climb_wide", listOf(metres(WIDE)), "climbs_aside",
            listOf(labBox(0f, DEPTH, 0f, 3f, LabLimit.WITHIN, -WIDE / 2f, WIDE / 2f).climbs(ClimbKind.WALL)),
            labBox(0f, DEPTH + 1f, 2.95f, 3.6f, LabLimit.PLAIN, -WIDE / 2f, -0.5f),
            listOf(
                LabDrive(820) {
                    near(TOUCHING); jump(TOUCHING); walk(200, from = TOUCHING)
                    right(205, 365); left(370, 680); walk(790, from = 685)
                },
                LabDrive(360) { near(TOUCHING); jump(TOUCHING); walk(335, from = TOUCHING); left(140, 245) },
            ),
        ),
        LabStation(
            "pole_deck", listOf(metres(1f)), "steps_deck",
            listOf(
                labBox(0f, 0.15f, 0f, 3f, LabLimit.WITHIN, -0.08f, 0.08f).climbs(ClimbKind.POLE),
                labBox(DECK_NEAR, DECK_NEAR + 3f, 0f, DECK_TOP, LabLimit.WITHIN),
            ),
            labGoal(DECK_NEAR, DECK_NEAR + 3f, DECK_TOP - 0.05f),
            listOf(LabDrive(290) { near(); jump(100); walk(250, from = LabDrive.NEAR) }),
        ),
    )

    private fun up(frames: Int) = LabDrive(frames + 10) {
        near(TOUCHING); jump(TOUCHING); walk(frames, from = TOUCHING)
    }

    private fun wall(height: Float, lean: Float, limit: LabLimit, frames: Int): LabStation {
        val upright = lean == 0f
        return LabStation(
            if (upright) "climb_wall" else "climb_lean", listOf(if (upright) metres(height) else degrees(lean)),
            "climbs", listOf(labBox(0f, DEPTH, 0f, height, limit).climbs(ClimbKind.WALL).pitched(-lean)),
            labGoal(0f, DEPTH + 1f, height - 0.8f, height + 0.4f),
            listOf(up(frames)),
        )
    }

    private fun ladder(height: Float, angle: Float, limit: LabLimit, frames: Int): LabStation {
        val past = limit == LabLimit.PAST
        val rungs = labBox(-THIN, 0f, 0f, height, limit, -LADDER, LADDER).climbs(ClimbKind.LADDER)
        return LabStation(
            if (angle == 0f) "ladder" else "ladder_turned", listOf(if (angle == 0f) metres(height) else degrees(angle)),
            if (past) "slides_past" else "climbs",
            listOf(rungs, labBox(0f, DEPTH, 0f, height, limit)).map { it.turned(angle) },
            if (past) labGoal(-3f, 6f, -0.1f, 0.4f) else labGoal(-1f, 3f, height - 0.05f),
            listOf(LabDrive(frames + 10) { run(LabDrive.SPRINTED); walk(frames, from = LabDrive.SPRINTED) }),
        )
    }

    private fun pole(thick: Float, limit: LabLimit) = LabStation(
        "pole", listOf(metres(thick)), "holds_pole",
        listOf(labBox(0f, thick, 0f, 3f, limit, -thick / 2f, thick / 2f).climbs(ClimbKind.POLE)),
        labBox(-0.8f, 0.5f, 0.5f, 3f, LabLimit.PLAIN, -0.8f, 0.8f),
        listOf(LabDrive(270) { near(); jump(100); walk(260, from = LabDrive.NEAR) }),
    )

    private fun poleToLedge(away: Float, limit: LabLimit): LabStation {
        val at = PLATE + away
        val there = LabDrive.SPRINTED + ((at + 1.5f) / 2.5f * 60f).toInt()
        return LabStation(
            "pole_ledge", listOf(metres(away)), "leaps_ledge",
            listOf(
                labBox(at, at + 0.15f, 0f, 4.5f, limit, -0.08f, 0.08f).climbs(ClimbKind.POLE),
                labBox(0f, PLATE, PLATE_TOP - 0.2f, PLATE_TOP, limit),
            ),
            labGoal(0f, PLATE, PLATE_TOP - 0.05f),
            listOf(LabDrive(there + if (limit == LabLimit.AT) 400 else 310) {
                near(there); jump(there); walk(there + 200, there); jump(there + 210, there + 216)
                back(there + 212, there + 250)
                if (limit == LabLimit.AT) back(there + 305, there + 340)
            }),
        )
    }
}
